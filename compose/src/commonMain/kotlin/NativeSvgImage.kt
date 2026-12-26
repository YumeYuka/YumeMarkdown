/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.collection.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
): SvgPixelSize {
    val scale =
        minOf(
            density.toDouble(),
            2048.0 / max(cssWidth, cssHeight).toDouble(),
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
        if (scene == null) SvgBitmapCache.load(this, pixels, dimensions)
        else if (scene.hasBackground)
            SvgBitmapCache.background(contentHash, scene.background, pixels, dimensions)
    }
}

fun trimNativeSvgBitmapCache(clear: Boolean) = SvgBitmapCache.trim(clear)

internal fun svgCacheKeyFromHash(hash: String, pixels: SvgPixelSize): String =
    "$hash:${pixels.width}x${pixels.height}"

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
            svgCacheKeyFromHash(source.contentHash, pixels),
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
    ) = load("bg:" + svgCacheKeyFromHash(hash, pixels), markup, pixels, dimensions)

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

@Composable
internal fun svgMotionEnabled(): Boolean =
    (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f

private sealed interface SvgRenderState {
    data object Loading : SvgRenderState

    data object Failed : SvgRenderState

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
        LaunchedEffect(document) {
            if (currentDocument()) latestRequest.onError?.invoke(failureText)
        }
        SvgFallbackText(request, modifier, failureText, failureStyle)
        return
    }
    var intrinsicReported by remember(document) { mutableStateOf(false) }
    if (document.rectAnimation != null || document.typing != null) {
        LaunchedEffect(document) {
            if (currentDocument())
                latestRequest.onIntrinsicSize?.invoke(
                    svgBoundarySize(dimensions.first),
                    svgBoundarySize(dimensions.second),
                )
        }
        document.rectAnimation?.let {
            NativeSvgRectAnimation(it, request.alt, active, modifier)
        }
        document.typing?.let { NativeSvgTyping(it, request.alt, active, modifier) }
        return
    }
    val density = LocalDensity.current.density
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val pixels =
        remember(dimensions, density, windowWidth) {
            svgPixelSize(dimensions.first, dimensions.second, density, windowWidth)
        }
    val contentHash = source.contentHash
    val timeline = document.timeline?.takeIf { svgMotionEnabled() }
    val scene = timeline?.scene
    val cacheKey = remember(contentHash, pixels) { svgCacheKeyFromHash(contentHash, pixels) }
    // A new pixel target must not briefly expose the previous document's bitmap or failure.
    key(cacheKey, timeline != null) {
        val initialRender =
            remember(cacheKey) {
                if (scene == null) SvgBitmapCache.get(cacheKey)?.let(SvgRenderState::Ready) ?: SvgRenderState.Loading
                else SvgRenderState.Loading
            }
        val rendered by
            produceState<SvgRenderState>(initialRender, cacheKey) {
                if (initialRender is SvgRenderState.Ready) {
                    value = initialRender
                    return@produceState
                }
                // Prepare once per mounted image. Mutable path/paint buffers must not be shared
                // between readers. A pure vector scene never needs a poster or an empty bitmap.
                if (scene != null) {
                    val commands = SvgBitmapCache.prepare(scene)
                    if (commands != null) {
                        val background = if (scene.hasBackground)
                            SvgBitmapCache.background(contentHash, scene.background, pixels, dimensions)
                        else null
                        if (!scene.hasBackground || background != null) {
                            value = SvgRenderState.Vector(commands, background)
                            return@produceState
                        }
                    }
                }
                val bitmap = SvgBitmapCache.load(source, pixels, dimensions)
                value = bitmap?.let(SvgRenderState::Ready) ?: SvgRenderState.Failed
            }
        LaunchedEffect(rendered) {
            if (!currentDocument()) return@LaunchedEffect
            when (rendered) {
                is SvgRenderState.Ready, is SvgRenderState.Vector ->
                    if (!intrinsicReported) {
                        intrinsicReported = true
                        latestRequest.onIntrinsicSize?.invoke(
                            svgBoundarySize(dimensions.first),
                            svgBoundarySize(dimensions.second),
                        )
                    }
                SvgRenderState.Failed ->
                    latestRequest.onError?.invoke(failureText)
                SvgRenderState.Loading -> Unit
            }
        }
        when (val image = rendered) {
            is SvgRenderState.Vector ->
                VectorTimeline(
                    image,
                    requireNotNull(timeline),
                    request.alt,
                    active,
                    modifier.aspectRatio(dimensions.first / dimensions.second),
                )
            is SvgRenderState.Ready -> {
                val motion = document.motion
                if (timeline != null) {
                    RasterTimeline(
                        timeline,
                        image.bitmap,
                        dimensions,
                        request.alt,
                        active,
                        modifier.aspectRatio(dimensions.first / dimensions.second),
                    )
                } else if (motion == null)
                    Image(
                        image.bitmap,
                        request.alt,
                        modifier.aspectRatio(dimensions.first / dimensions.second),
                        contentScale = ContentScale.Fit,
                    )
                else NativeSvgMotion(image.bitmap, request.alt, motion, active, modifier)
            }
            SvgRenderState.Failed ->
                SvgFallbackText(request, modifier, failureText, failureStyle)
            SvgRenderState.Loading ->
                Box(modifier.aspectRatio(dimensions.first / dimensions.second))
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
    modifier: Modifier,
) {
    val box = requireNotNull(timeline.scene).viewport
    val duration = timeline.durationMillis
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
            .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
            .semantics { if (alt != null) contentDescription = alt },
    ) {
        image.background?.let { drawFitted(it) }
        drawIntoCanvas { canvas ->
            canvas.save()
            val scale = minOf(size.width / box.width, size.height / box.height)
            canvas.translate((size.width - box.width * scale) / 2, (size.height - box.height * scale) / 2)
            canvas.scale(scale, scale)
            canvas.translate(-box.x, -box.y)
            image.commands.draw(canvas, if (finished) duration else elapsed().coerceAtMost(duration))
            canvas.restore()
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFitted(bitmap: ImageBitmap) {
    val scale = minOf(size.width / bitmap.width, size.height / bitmap.height)
    val w = (bitmap.width * scale).roundToInt()
    val h = (bitmap.height * scale).roundToInt()
    drawImage(
        bitmap,
        dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()),
        dstSize = IntSize(w, h),
    )
}

/** Keep the final frame on the same renderer. The poster can differ in glyphs and resolution. */
@Composable
private fun RasterTimeline(
    timeline: SvgTimeline,
    poster: ImageBitmap,
    dimensions: Pair<Float, Float>,
    alt: String?,
    active: Boolean,
    modifier: Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var finished by remember { mutableStateOf(false) }
    val playing = active && visible && !finished
    val duration = timeline.durationMillis
    val elapsed = rememberNativeSvgElapsed(playing)
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val w = poster.width.toFloat()
        val h = poster.height.toFloat()
        val target = svgPixelSize(w, h, minOf(1f, 1024f / maxOf(w, h)))
        val sampler = SvgBitmapCache.Sampler(timeline, target, dimensions)
        // Conflate slow renders rather than queue frames. Always sample the exact endpoint.
        snapshotFlow {
            val time = elapsed()
            if (time >= duration) duration else time / 33L * 33L
        }.first { time ->
            frame = sampler.frame(time)
            frame == null || time == duration
        }
        finished = true
    }
    Image(
        poster,
        alt,
        modifier
            .clipToBounds()
            .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
            .drawWithContent {
                frame?.let { drawFitted(it) } ?: drawContent()
            },
        contentScale = ContentScale.Fit,
    )
}
