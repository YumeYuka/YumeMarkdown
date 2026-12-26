/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.collection.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.yumeyuka.markdown.core.SanitizedSvgDocument
import moe.yumeyuka.markdown.core.SvgScene
import moe.yumeyuka.markdown.core.SvgTimeline
import moe.yumeyuka.markdown.core.resolveSvgIntrinsicDimensions
import okio.ByteString.Companion.encodeUtf8

internal data class SvgPixelSize(val width: Int, val height: Int)

internal fun svgPixelSize(
    cssWidth: Float,
    cssHeight: Float,
    density: Float,
    viewportWidth: Int = 0,
    maxEdge: Int = 2048,
): SvgPixelSize {
    val scale =
        minOf(
            density.toDouble(),
            maxEdge.toDouble() / max(cssWidth, cssHeight).toDouble(),
            if (viewportWidth > 0) viewportWidth.toDouble() / cssWidth else Double.MAX_VALUE,
        )
    return SvgPixelSize(
        max(1, (cssWidth * scale).roundToInt()),
        max(1, (cssHeight * scale).roundToInt()),
    )
}

internal fun svgBoundarySize(cssPixels: Float): Int = max(1, cssPixels.roundToInt())

/** 在解析线程创建一次，预取和显示共享相同的尺寸、位图键和已清洗文档。 */
class NativeSvgSource(val document: SanitizedSvgDocument) {
    internal val dimensions = resolveSvgIntrinsicDimensions(document)
    val intrinsicSize: IntSize? =
        dimensions?.let { (w, h) -> IntSize(svgBoundarySize(w), svgBoundarySize(h)) }
    internal val contentHash = document.markup.encodeUtf8().sha256().hex()

    suspend fun prefetch(density: Float, viewportWidth: Int) {
        if (document.typing != null || document.rectAnimation != null) return
        val (width, height) = dimensions ?: return
        val pixels = svgPixelSize(width, height, density, viewportWidth)
        val scene = document.timeline?.scene
        if (document.timeline == null) SvgBitmapCache.load(this, pixels, dimensions)
        else if (scene != null && scene.hasBackground)
            SvgBitmapCache.background(contentHash, scene.background, pixels, dimensions)
    }
}

fun trimNativeSvgBitmapCache(clear: Boolean) = SvgBitmapCache.trim(clear)

internal fun svgCacheKeyFromHash(
    hash: String,
    pixels: SvgPixelSize,
    dimensions: Pair<Float, Float>,
): String = "$hash:${pixels.width}x${pixels.height}:${dimensions.first}x${dimensions.second}"

private object SvgBitmapCache {
    private val bitmaps =
        object : LruCache<String, ImageBitmap>(20 * 1024 * 1024) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                value.width * value.height * 4
        }

    fun trim(clear: Boolean) = bitmaps.trimToSize(if (clear) 0 else bitmaps.size() / 2)

    fun get(key: String): ImageBitmap? = bitmaps.get(key)

    // Prefetch and display may request the same bitmap concurrently. Bound peak native memory
    // and recheck the LRU after acquiring a stripe. No per-document jobs survive cancellation.
    private val renders = Semaphore(2)
    private val locks = Array(32) { Mutex() }

    suspend fun prepare(scene: SvgScene) = renders.withPermit {
        withContext(Dispatchers.Default) { NativeSvgScene.prepare(scene) }
    }

    suspend fun load(
        source: NativeSvgSource,
        pixels: SvgPixelSize,
        dimensions: Pair<Float, Float>,
    ): ImageBitmap? {
        return load(
            svgCacheKeyFromHash(source.contentHash, pixels, dimensions),
            source.document.rasterMarkup,
            pixels,
            dimensions,
        )
    }

    suspend fun background(
        hash: String,
        markup: String,
        pixels: SvgPixelSize,
        dimensions: Pair<Float, Float>,
    ) = load("bg:" + svgCacheKeyFromHash(hash, pixels, dimensions), markup, pixels, dimensions)

    private suspend fun load(
        key: String,
        markup: String,
        pixels: SvgPixelSize,
        dimensions: Pair<Float, Float>,
    ): ImageBitmap? {
        get(key)?.let {
            return it
        }
        return locks[key.hashCode() and locks.lastIndex].withLock {
            get(key)
                ?: renders.withPermit {
                    withContext(Dispatchers.Default) {
                        renderSvg(markup, pixels, dimensions)?.also {
                            it.prepareToDraw()
                            bitmaps.put(key, it)
                        }
                    }
                }
        }
    }

    /** Keep at most one sampled document per active player. Never cache one-shot frames in the LRU. */
    class Sampler(
        private val timeline: SvgTimeline,
        private val pixels: SvgPixelSize,
        private val dimensions: Pair<Float, Float>,
    ) {
        private var previous: String? = null
        private var last: ImageBitmap? = null

        suspend fun frame(time: Long): ImageBitmap? = renders.withPermit {
            withContext(Dispatchers.Default) {
                val markup = timeline.markupAt(time)
                if (markup != previous) {
                    last = renderSvg(markup, pixels, dimensions, sampledGeometry = true)
                        ?.also { it.prepareToDraw() }
                    previous = markup
                }
                last
            }
        }
    }

    private fun renderSvg(
        markup: String,
        pixels: SvgPixelSize,
        dimensions: Pair<Float, Float>,
        sampledGeometry: Boolean = false,
    ): ImageBitmap? =
        try {
            renderNativeSvg(markup, pixels, dimensions, sampledGeometry)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
}

internal expect fun renderNativeSvg(
    markup: String,
    pixels: SvgPixelSize,
    dimensions: Pair<Float, Float>,
    sampledGeometry: Boolean,
): ImageBitmap?

private sealed interface SvgRenderState {
    data object Loading : SvgRenderState

    data object Failed : SvgRenderState

    data object Raster : SvgRenderState

    data class Ready(val bitmap: ImageBitmap) : SvgRenderState
    class Vector(val commands: NativeSvgScene, val background: ImageBitmap?) : SvgRenderState
}

@Composable
fun NativeSvgImage(
    source: NativeSvgSource,
    request: NativeHtmlImageRequest,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    isCurrentDocument: () -> Boolean = { true },
    failureText: String = "SVG",
    failureStyle: TextStyle = TextStyle.Default,
) {
    val clock = LocalNativeSvgAnimationClock.current
    val doc = source.document
    if (clock == null || request.nodeKey.isEmpty() ||
        (doc.motion == null && doc.timeline == null && doc.typing == null && doc.rectAnimation == null)
    ) {
        NativeSvgContent(source, request, modifier, active, isCurrentDocument, failureText, failureStyle)
        return
    }
    // Fullscreen and inline are separate compositions. Keep their clocks local to this node,
    // never to a cached source (the same image may appear in several places or accounts).
    val id = remember(request.nodeKey, source) { request.nodeKey to source.contentHash }
    val position = remember(clock, id) { clock.positions[id] ?: SvgPlaybackPosition() }
    DisposableEffect(clock, id) {
        clock.positions[id] = position
        position.owners++
        onDispose {
            if (--position.owners == 0 && clock.positions[id] === position) clock.positions.remove(id)
        }
    }
    CompositionLocalProvider(LocalSvgPlaybackPosition provides position) {
        key(id) { NativeSvgContent(source, request, modifier, active, isCurrentDocument, failureText, failureStyle) }
    }
}

@Composable
private fun NativeSvgContent(
    source: NativeSvgSource,
    request: NativeHtmlImageRequest,
    modifier: Modifier,
    active: Boolean,
    isCurrentDocument: () -> Boolean,
    failureText: String,
    failureStyle: TextStyle,
) {
    val document = source.document
    if (!isCurrentDocument()) return
    val currentDocument by rememberUpdatedState(isCurrentDocument)
    val latestRequest by rememberUpdatedState(request)
    val dimensions =
        remember(document, request.width, request.height) {
            source.dimensions
                ?: run {
                    val width = request.width?.takeIf { it.isFinite() && it > 0f }
                    val height = request.height?.takeIf { it.isFinite() && it > 0f }
                    when {
                        width != null && height != null -> width to height
                        width != null -> width to width
                        height != null -> height to height
                        else -> null
                    }
                }
        }
    if (dimensions == null) {
        LaunchedEffect(source.contentHash) {
            if (currentDocument()) latestRequest.onError?.invoke(failureText)
        }
        SvgFallbackText(request, modifier, failureText, failureStyle)
        return
    }
    val contentHash = source.contentHash
    var intrinsicReported by remember(contentHash, dimensions) { mutableStateOf(false) }
    val reportIntrinsic: () -> Unit = {
        if (!intrinsicReported && currentDocument()) {
            intrinsicReported = true
            latestRequest.onIntrinsicSize?.invoke(
                svgBoundarySize(dimensions.first),
                svgBoundarySize(dimensions.second),
            )
        }
    }
    val rects = document.rectAnimation
    val typing = document.typing
    if (rects != null || typing != null) {
        LaunchedEffect(contentHash, dimensions) { reportIntrinsic() }
        key(contentHash) {
            if (rects != null) {
                NativeSvgRectAnimation(rects, request.alt, active, modifier, dimensions)
            } else if (typing != null) {
                NativeSvgTyping(typing, request.alt, active, modifier, dimensions)
            }
        }
        return
    }
    val density = LocalDensity.current.density
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val pixels =
        remember(dimensions, density, windowWidth) {
            svgPixelSize(dimensions.first, dimensions.second, density, windowWidth)
        }
    val timeline = document.timeline
    val animate = timeline != null && timeline.durationMillis > 0L && svgMotionEnabled()
    val scene = timeline?.scene
    val cacheKey = remember(contentHash, pixels, dimensions) { svgCacheKeyFromHash(contentHash, pixels, dimensions) }
    val fitted = modifier.svgIntrinsicSize(dimensions)
    // Image identity owns playback; a new decode size for the same image does not reset it.
    key(contentHash) {
        val initialRender = remember {
            when {
                animate && scene != null -> SvgRenderState.Loading
                animate -> SvgRenderState.Raster
                else -> SvgBitmapCache.get(cacheKey)?.let(SvgRenderState::Ready) ?: SvgRenderState.Loading
            }
        }
        val rendered by produceState<SvgRenderState>(initialRender, cacheKey, animate) {
            if (animate && value == SvgRenderState.Raster) return@produceState
            // Mutable path/paint buffers belong to this image and survive background resizes.
            if (animate && scene != null) {
                val existing = value as? SvgRenderState.Vector
                val commands = existing?.commands ?: SvgBitmapCache.prepare(scene)
                if (commands != null) {
                    if (!scene.hasBackground && existing != null) return@produceState
                    val background = if (scene.hasBackground)
                        SvgBitmapCache.background(contentHash, scene.background, pixels, dimensions)
                    else null
                    if (!scene.hasBackground || background != null || existing != null) {
                        value = SvgRenderState.Vector(commands, background ?: existing?.background)
                        return@produceState
                    }
                }
            }
            if (animate) {
                value = SvgRenderState.Raster
                return@produceState
            }
            val bitmap = SvgBitmapCache.load(source, pixels, dimensions)
            value = bitmap?.let(SvgRenderState::Ready) ?: SvgRenderState.Failed
        }
        LaunchedEffect(rendered, dimensions) {
            if (!currentDocument()) return@LaunchedEffect
            when (rendered) {
                is SvgRenderState.Ready, is SvgRenderState.Vector -> reportIntrinsic()
                SvgRenderState.Failed -> latestRequest.onError?.invoke(failureText)
                SvgRenderState.Loading, SvgRenderState.Raster -> Unit
            }
        }
        when (val image = rendered) {
            is SvgRenderState.Vector ->
                VectorTimeline(
                    image,
                    requireNotNull(timeline),
                    request.alt,
                    active && animate,
                    dimensions,
                    fitted,
                )
            SvgRenderState.Raster ->
                RasterTimeline(
                    source,
                    requireNotNull(timeline),
                    pixels,
                    dimensions,
                    request.alt,
                    active && animate,
                    fitted,
                    onReady = reportIntrinsic,
                    onFailure = { if (currentDocument()) latestRequest.onError?.invoke(failureText) },
                    fallback = { SvgFallbackText(request, modifier, failureText, failureStyle) },
                )
            is SvgRenderState.Ready -> {
                val motion = document.motion
                if (motion == null) {
                    val paint = rememberSvgBitmapPaint()
                    Canvas(fitted.semantics { request.alt?.let { contentDescription = it } }) {
                        withSvgViewport(dimensions.first, dimensions.second) { canvas ->
                            drawSvgBitmap(canvas, image.bitmap, dimensions, paint)
                        }
                    }
                } else {
                    NativeSvgMotion(image.bitmap, request.alt, motion, active, fitted, dimensions.first / dimensions.second)
                }
            }
            SvgRenderState.Failed ->
                SvgFallbackText(request, modifier, failureText, failureStyle)
            SvgRenderState.Loading ->
                Box(fitted)
        }
    }
}

@Composable
private fun SvgFallbackText(
    request: NativeHtmlImageRequest,
    modifier: Modifier,
    failure: String,
    style: TextStyle,
) {
    BasicText(
        request.alt?.takeIf { it.isNotBlank() } ?: failure,
        modifier,
        style = style,
    )
}

@Composable
private fun VectorTimeline(
    image: SvgRenderState.Vector,
    timeline: SvgTimeline,
    alt: String?,
    active: Boolean,
    dimensions: Pair<Float, Float>,
    modifier: Modifier,
) {
    val box = requireNotNull(timeline.scene).viewport
    val duration = timeline.durationMillis
    val paint = rememberSvgBitmapPaint()
    var visible by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val playing = active && visible && !finished
    val elapsed = rememberNativeSvgElapsed(playing)
    if (playing && duration != Long.MAX_VALUE) {
        LaunchedEffect(elapsed) {
            snapshotFlow { elapsed() >= duration }.first { it }
            finished = true
        }
    }
    Canvas(
        modifier.clipToBounds()
            .onSvgVisibilityChanged { visible = it }
            .semantics { if (alt != null) contentDescription = alt },
    ) {
        withSvgViewport(dimensions.first, dimensions.second) { canvas ->
            image.background?.let { drawSvgBitmap(canvas, it, dimensions, paint) }
            withSvgViewBox(canvas, dimensions.first, dimensions.second, box) {
                image.commands.draw(canvas, if (finished) duration else elapsed().coerceAtMost(duration))
            }
        }
    }
}

@Composable
private fun rememberSvgBitmapPaint() = remember { Paint().apply { filterQuality = FilterQuality.Low } }

/** Raster pixels cover the SVG viewport, not the viewBox or the rounded bitmap aspect ratio. */
private fun drawSvgBitmap(
    canvas: GraphicsCanvas,
    bitmap: ImageBitmap,
    dimensions: Pair<Float, Float>,
    paint: Paint,
) {
    canvas.save()
    canvas.scale(dimensions.first / bitmap.width, dimensions.second / bitmap.height)
    canvas.drawImage(bitmap, Offset.Zero, paint)
    canvas.restore()
}

/** Keep frame zero and the exact endpoint on the same renderer as intermediate frames. */
@Composable
private fun RasterTimeline(
    source: NativeSvgSource,
    timeline: SvgTimeline,
    pixels: SvgPixelSize,
    dimensions: Pair<Float, Float>,
    alt: String?,
    active: Boolean,
    modifier: Modifier,
    onReady: () -> Unit,
    onFailure: () -> Unit,
    fallback: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var finished by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val shouldPlay = active && visible && ready && !finished
    val playing = rememberUpdatedState(shouldPlay)
    val duration = timeline.durationMillis
    val elapsed = rememberNativeSvgElapsed(shouldPlay)
    val target = remember(pixels) { svgPixelSize(pixels.width.toFloat(), pixels.height.toFloat(), 1f, maxEdge = 1024) }
    val paint = rememberSvgBitmapPaint()

    LaunchedEffect(target, dimensions) {
        val sampler = SvgBitmapCache.Sampler(timeline, target, dimensions)
        var lastTime = elapsed().coerceAtMost(duration)
        val initial = sampler.frame(lastTime)
        if (initial != null) frame = initial
        val needsPoster = initial == null && frame == null
        // A failed sample must not replace a good frame or flash the static poster mid-playback.
        if (needsPoster) frame = SvgBitmapCache.load(source, target, dimensions)
        failed = frame == null
        ready = !failed
        if (failed) return@LaunchedEffect
        if (needsPoster || lastTime == duration) {
            finished = true
            return@LaunchedEffect
        }
        snapshotFlow { if (finished) null else playing.value }.takeWhile { it != null }.collectLatest { running ->
            if (running == true) {
                // One render at a time, observing the newest timestamp after a slow render.
                snapshotFlow { elapsed().coerceAtMost(duration) }.first { time ->
                    if (time != lastTime) {
                        sampler.frame(time)?.let { frame = it }
                        lastTime = time
                    }
                    if (time == duration) finished = true
                    time == duration
                }
            }
        }
    }
    LaunchedEffect(ready, failed, dimensions) {
        if (ready) onReady() else if (failed) onFailure()
    }
    if (failed) {
        fallback()
    } else {
        Canvas(
            modifier.clipToBounds()
                .onSvgVisibilityChanged { visible = it }
                .semantics { if (alt != null) contentDescription = alt },
        ) {
            val bitmap = frame ?: return@Canvas
            withSvgViewport(dimensions.first, dimensions.second) { canvas ->
                drawSvgBitmap(canvas, bitmap, dimensions, paint)
            }
        }
    }
}
