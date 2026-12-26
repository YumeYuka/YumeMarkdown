/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.UnplacedAwareModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.yumeyuka.markdown.core.SvgAnimatedRect
import moe.yumeyuka.markdown.core.SvgMotion
import moe.yumeyuka.markdown.core.SvgRectAnimation
import moe.yumeyuka.markdown.core.SvgRectFrame
import moe.yumeyuka.markdown.core.SvgTyping
import moe.yumeyuka.markdown.core.SvgTypingLine
import moe.yumeyuka.markdown.core.SvgViewBox

/**
 * One frame source per mounted Markdown document. Individual SVGs only subscribe while they are
 * visible, so a document with no visible animation does not keep a frame loop alive.
 */
@Stable
internal class NativeSvgAnimationClock(private val scope: CoroutineScope) {
    // Retain a position only while this document node has a mounted presentation.
    val positions = mutableMapOf<Pair<String, String>, SvgPlaybackPosition>()
    private var subscribers = 0
    private var ticker: Job? = null
    var timeMillis by mutableLongStateOf(0L)
        private set

    // Subscriptions and callbacks run on the composition's main thread.
    fun subscribe(): AutoCloseable {
        if (++subscribers == 1) {
            ticker = scope.launch {
                var previous = withFrameMillis { it }
                while (isActive) withFrameMillis { now ->
                    timeMillis += (now - previous).coerceAtLeast(0L)
                    previous = now
                }
            }
        }
        var closed = false
        return AutoCloseable {
            if (!closed && --subscribers == 0) {
                ticker?.cancel()
                ticker = null
            }
            closed = true
        }
    }
}

internal val LocalNativeSvgAnimationClock =
    staticCompositionLocalOf<NativeSvgAnimationClock?> { null }

internal class SvgPlaybackPosition {
    var elapsed by mutableLongStateOf(0L)
    var owners = 0
}

internal val LocalSvgPlaybackPosition = staticCompositionLocalOf<SvgPlaybackPosition?> { null }

@Composable
internal fun rememberNativeSvgAnimationClock(): NativeSvgAnimationClock {
    val scope = rememberCoroutineScope()
    return remember(scope) { NativeSvgAnimationClock(scope) }
}

@Composable
internal fun svgMotionEnabled(): Boolean =
    (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f

internal fun Modifier.onSvgVisibilityChanged(onVisible: (Boolean) -> Unit): Modifier =
    this then SvgVisibilityElement(onVisible)

private data class SvgVisibilityElement(val onVisible: (Boolean) -> Unit) : ModifierNodeElement<SvgVisibilityNode>() {
    override fun create() = SvgVisibilityNode(onVisible)
    override fun update(node: SvgVisibilityNode) {
        node.onVisible = onVisible
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "svgVisibility"
    }
}

private class SvgVisibilityNode(var onVisible: (Boolean) -> Unit) :
    Modifier.Node(), GlobalPositionAwareModifierNode, UnplacedAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        onVisible(!coordinates.boundsInWindow().isEmpty)
    }

    // A lazy/precomposed child can stop being placed without leaving composition.
    override fun onUnplaced() = onVisible(false)
    override fun onReset() = onVisible(false)
    override fun onDetach() = onVisible(false)
}

// Modifier.aspectRatio can remeasure a fixed-size host with a larger, overflowing child.
// Obey both layout axes and fit the intrinsic viewport inside the measured bounds at draw time.
internal fun Modifier.svgIntrinsicSize(dimensions: Pair<Float, Float>): Modifier = layout { measurable, constraints ->
    val width = dimensions.first.toDouble()
    val height = dimensions.second.toDouble()
    val scale = when {
        constraints.hasBoundedWidth && constraints.hasBoundedHeight ->
            minOf(constraints.maxWidth / width, constraints.maxHeight / height)
        constraints.hasBoundedWidth -> constraints.maxWidth / width
        constraints.hasBoundedHeight -> constraints.maxHeight / height
        else -> density.toDouble()
    }
    val w = constraints.constrainWidth((width * scale).roundToInt())
    val h = constraints.constrainHeight((height * scale).roundToInt())
    val fixed = if (constraints.hasBoundedHeight && !constraints.hasBoundedWidth)
        Constraints.fitPrioritizingHeight(w, w, h, h) else Constraints.fitPrioritizingWidth(w, w, h, h)
    val child = measurable.measure(fixed)
    layout(child.width, child.height) { child.place(0, 0) }
}

internal inline fun DrawScope.withSvgViewport(width: Float, height: Float, draw: (GraphicsCanvas) -> Unit) {
    val canvas = drawContext.canvas
    canvas.save()
    val scale = minOf(size.width / width, size.height / height)
    canvas.translate((size.width - width * scale) / 2, (size.height - height * scale) / 2)
    canvas.scale(scale, scale)
    canvas.clipRect(0f, 0f, width, height)
    draw(canvas)
    canvas.restore()
}

internal inline fun withSvgViewBox(
    canvas: GraphicsCanvas,
    width: Float,
    height: Float,
    box: SvgViewBox,
    draw: () -> Unit,
) {
    canvas.save()
    val scale = minOf(width / box.width, height / box.height)
    canvas.translate((width - box.width * scale) / 2, (height - box.height * scale) / 2)
    canvas.scale(scale, scale)
    canvas.translate(-box.x, -box.y)
    draw()
    canvas.restore()
}

/**
 * Read only in draw/layer scopes or snapshotFlow. Freeze each image independently even when another
 * subscriber keeps the document ticker alive.
 */
@Composable
fun rememberNativeSvgElapsed(playing: Boolean): () -> Long {
    val clock = LocalNativeSvgAnimationClock.current ?: rememberNativeSvgAnimationClock()
    val position = LocalSvgPlaybackPosition.current ?: remember(clock) { SvgPlaybackPosition() }
    var start by remember(clock) { mutableLongStateOf(0L) }
    var running by remember(clock) { mutableStateOf(false) }
    DisposableEffect(clock, position, playing) {
        if (!playing) return@DisposableEffect onDispose {}
        start = clock.timeMillis - position.elapsed
        running = true
        val subscription = clock.subscribe()
        onDispose {
            position.elapsed = clock.timeMillis - start
            running = false
            subscription.close()
        }
    }
    return remember(clock, position) { { if (running) clock.timeMillis - start else position.elapsed } }
}

@Composable
private fun rememberSvgPhase(duration: Long, active: Boolean, visible: Boolean): () -> Float {
    val elapsed = rememberNativeSvgElapsed(active && visible && duration > 0L)
    return remember(elapsed, duration) {
        { if (duration > 0L) (elapsed() % duration).toFloat() / duration else 0f }
    }
}

/** Play a single layer without decoding its SVG again on each frame. */
@Composable
fun NativeSvgMotion(
    bitmap: ImageBitmap,
    alt: String?,
    motion: SvgMotion,
    active: Boolean,
    modifier: Modifier = Modifier,
) = NativeSvgMotion(bitmap, alt, motion, active, modifier, bitmap.width.toFloat() / bitmap.height)

@Composable
internal fun NativeSvgMotion(
    bitmap: ImageBitmap,
    alt: String?,
    motion: SvgMotion,
    active: Boolean,
    modifier: Modifier,
    aspectRatio: Float,
) {
    var visible by remember { mutableStateOf(false) }
    val motionEnabled = svgMotionEnabled()
    val phase = key(motion) {
        rememberSvgPhase(motion.durationMillis, active && motionEnabled, visible)
    }
    Box(
        modifier.clipToBounds().onSvgVisibilityChanged { visible = it },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.aspectRatio(aspectRatio).clipToBounds()) {
            Image(
                bitmap,
                alt,
                Modifier.fillMaxSize().then(
                    if (motionEnabled) {
                        Modifier.graphicsLayer {
                            val t = phase()
                            translationX = size.width * motion.dx * t
                            translationY = size.height * motion.dy * t
                            rotationZ = motion.rotation * t
                            transformOrigin = TransformOrigin(motion.pivotX, motion.pivotY)
                            alpha = motion.startAlpha + (motion.endAlpha - motion.startAlpha) * t
                        }
                    } else Modifier
                ),
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/** Render a parsed CSS rectangle timeline in SVG user coordinates, with xMidYMid meet sizing. */
@Composable
fun NativeSvgRectAnimation(
    animation: SvgRectAnimation,
    alt: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
) = NativeSvgRectAnimation(animation, alt, active, modifier, animation.viewport.width to animation.viewport.height)

@Composable
internal fun NativeSvgRectAnimation(
    animation: SvgRectAnimation,
    alt: String?,
    active: Boolean,
    modifier: Modifier,
    dimensions: Pair<Float, Float>,
) {
    var visible by remember { mutableStateOf(false) }
    val motionEnabled = svgMotionEnabled()
    val grid = remember(animation) { GridLayer(animation) }
    val phase = key(animation) {
        rememberSvgPhase(animation.durationMillis, active && motionEnabled && grid.animated, visible)
    }
    val box = animation.viewport
    DisposableEffect(grid) { onDispose(grid::close) }
    Canvas(
        modifier
            .svgIntrinsicSize(dimensions)
            .clipToBounds()
            .onSvgVisibilityChanged { visible = it }
            .semantics { if (alt != null) contentDescription = alt },
    ) {
        withSvgViewport(dimensions.first, dimensions.second) { canvas ->
            withSvgViewBox(canvas, dimensions.first, dimensions.second, box) {
                if (motionEnabled) grid.draw(canvas, phase()) else grid.drawStatic(canvas)
            }
        }
    }
}

private fun blendGridColors(a: Int, b: Int, f: Float) = lerp(Color(a), Color(b), f).toArgb()

private fun SvgAnimatedRect.hasFixedGeometry(): Boolean {
    val first = frames.first()
    return frames.all { it.dx == first.dx && it.dy == first.dy && it.scaleX == first.scaleX }
}

/** Recheck only interpolating colors and tracks whose transition boundaries were crossed. */
internal class GridColorTimeline(
    private val tracks: List<SvgAnimatedRect>,
    private val recordedTrackCount: Int,
) {
    private class Boundary(val time: Float, val track: Int)

    private val boundaries = buildList {
        for ((track, rect) in tracks.withIndex()) {
            var previous = rect.frames.first()
            for (i in 1 until rect.frames.size) {
                val next = rect.frames[i]
                if (previous.argb != next.argb) {
                    add(Boundary(previous.time, track))
                    add(Boundary(next.time, track))
                }
                previous = next
            }
        }
    }.sortedBy { it.time }
    private val colors = IntArray(tracks.size) { tracks[it].frames.first().argb }
    private val pending = BooleanArray(tracks.size)
    private val active = IntArray(tracks.size)
    private var activeCount = 0
    private var cursor = -1
    private var lastTime = Float.NaN

    val animated: Boolean get() = tracks.isNotEmpty()

    operator fun get(track: Int): Int = colors[track]

    private fun enqueue(track: Int) {
        if (!pending[track]) {
            pending[track] = true
            active[activeCount++] = track
        }
    }

    fun sample(time: Float): Boolean {
        if (time == lastTime) return false
        lastTime = time
        if (
            cursor < 0 ||
                (cursor < boundaries.size && boundaries[cursor].time <= time) ||
                (cursor > 0 && boundaries[cursor - 1].time > time)
        ) {
            var low = 0
            var high = boundaries.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (boundaries[mid].time <= time) low = mid + 1 else high = mid
            }
            val from = minOf(cursor, low)
            val end = maxOf(cursor, low)
            if (cursor < 0 || end - from > tracks.size) {
                for (track in tracks.indices) enqueue(track)
            } else {
                for (i in from until end) enqueue(boundaries[i].track)
            }
            cursor = low
        }
        var dirty = false
        var i = 0
        while (i < activeCount) {
            val track = active[i]
            val cell = tracks[track]
            val index = cell.frameIndex(time)
            val a = cell.frames[index]
            val b = cell.frames.getOrNull(index + 1) ?: a
            val interpolating = a.argb != b.argb && b.time > a.time
            val color =
                if (interpolating)
                    blendGridColors(a.argb, b.argb, (time - a.time) / (b.time - a.time))
                else a.argb
            if (colors[track] != color) {
                colors[track] = color
                if (track < recordedTrackCount) dirty = true
            }
            if (interpolating) {
                i++
            } else {
                pending[track] = false
                active[i] = active[--activeCount]
            }
        }
        return dirty
    }
}

private class GridLayer(animation: SvgRectAnimation) {
    private val cells = animation.rects
    private val fixedGeometry = BooleanArray(cells.size) { cells[it].hasFixedGeometry() }
    // Cache one contiguous run to preserve SVG paint order without allocating a display per run.
    private val recorded = longestRun()
    private val trackIndices = IntArray(cells.size) { -1 }
    private val colors = createColorTimeline()
    val animated = colors.animated || fixedGeometry.any { !it }
    private val display = lazy(LazyThreadSafetyMode.NONE) {
        if (recorded.isEmpty()) null else createSvgGridDisplay(animation.viewport)
    }
    private var needsRecording = true
    private var drawTarget: GraphicsCanvas? = null
    private val fill = Paint().apply { isAntiAlias = true }
    private val border = Paint().apply {
        isAntiAlias = true
        style = PaintingStyle.Stroke
    }
    private val drawFixed: (GraphicsCanvas) -> Unit = { canvas ->
        for (i in recorded) drawFixedCell(canvas, i)
        // Android software canvases record directly and leave the hardware display stale.
        if (canvas !== drawTarget) needsRecording = false
    }

    private fun longestRun(): IntRange {
        var longest = IntRange.EMPTY
        var start = 0
        for (i in 0..cells.size) {
            if (i < cells.size && fixedGeometry[i]) continue
            if (i - start > longest.last - longest.first + 1) longest = start until i
            start = i + 1
        }
        return longest
    }

    private fun createColorTimeline(): GridColorTimeline {
        val tracks = mutableListOf<SvgAnimatedRect>()
        val indices = mutableMapOf<List<SvgRectFrame>, Int>()
        fun register(i: Int) {
            val cell = cells[i]
            val frames = cell.frames
            if (frames.all { it.argb == frames.first().argb }) return
            trackIndices[i] = indices.getOrPut(frames) {
                tracks.add(cell)
                tracks.lastIndex
            }
        }
        for (i in recorded) register(i)
        val recordedTrackCount = tracks.size
        for (i in cells.indices) {
            if (i !in recorded && fixedGeometry[i]) register(i)
        }
        return GridColorTimeline(tracks, recordedTrackCount)
    }

    fun close() {
        if (display.isInitialized()) display.value?.close()
    }

    fun drawStatic(canvas: GraphicsCanvas) {
        val baseVisible = cells.any { it.hasVisiblePaint(it.baseFrame) }
        for (cell in cells) {
            val frame =
                if (baseVisible) cell.baseFrame
                else cell.frames.firstOrNull { cell.hasVisiblePaint(it) } ?: cell.baseFrame
            rect(canvas, cell, frame.argb, frame.dx, frame.dy, frame.scaleX)
        }
    }

    private fun SvgAnimatedRect.hasVisiblePaint(frame: SvgRectFrame): Boolean =
        frame.scaleX > 0f &&
            (frame.argb ushr 24 != 0 || ((stroke ?: 0) ushr 24 != 0 && strokeWidth > 0f))

    fun draw(canvas: GraphicsCanvas, time: Float) {
        if (colors.sample(time)) needsRecording = true
        if (recorded.isEmpty()) {
            for (i in cells.indices) drawCell(canvas, i, time)
            return
        }
        for (i in 0 until recorded.first) drawCell(canvas, i, time)
        val cached = display.value
        if (cached == null) {
            drawFixed(canvas)
        } else {
            drawTarget = canvas
            try {
                cached.draw(canvas, needsRecording, drawFixed)
            } finally {
                drawTarget = null
            }
        }
        for (i in recorded.last + 1 until cells.size) drawCell(canvas, i, time)
    }

    private fun drawFixedCell(canvas: GraphicsCanvas, i: Int) {
        val cell = cells[i]
        val frame = cell.frames.first()
        val track = trackIndices[i]
        val color = if (track < 0) frame.argb else colors[track]
        rect(canvas, cell, color, frame.dx, frame.dy, frame.scaleX)
    }

    private fun drawCell(canvas: GraphicsCanvas, i: Int, time: Float) {
        if (fixedGeometry[i]) {
            drawFixedCell(canvas, i)
            return
        }
        val cell = cells[i]
        val index = cell.frameIndex(time)
        val a = cell.frames[index]
        val b = cell.frames.getOrNull(index + 1) ?: a
        val f = if (b.time > a.time) (time - a.time) / (b.time - a.time) else 0f
        val color = if (a.argb == b.argb) a.argb else blendGridColors(a.argb, b.argb, f)
        rect(
            canvas,
            cell,
            color,
            a.dx + (b.dx - a.dx) * f,
            a.dy + (b.dy - a.dy) * f,
            a.scaleX + (b.scaleX - a.scaleX) * f,
        )
    }

    private fun rect(
        canvas: GraphicsCanvas,
        cell: SvgAnimatedRect,
        color: Int,
        dx: Float,
        dy: Float,
        sx: Float,
    ) {
        val x = cell.x + dx
        val y = cell.y + dy
        fill.color = Color(color)
        canvas.drawRoundRect(x, y, x + cell.width * sx, y + cell.height, cell.rx, cell.ry, fill)
        cell.stroke?.let {
            border.color = Color(it)
            border.strokeWidth = cell.strokeWidth
            canvas.drawRoundRect(
                x,
                y,
                x + cell.width * sx,
                y + cell.height,
                cell.rx,
                cell.ry,
                border,
            )
        }
    }
}

internal interface SvgGridDisplay : AutoCloseable {
    fun draw(canvas: GraphicsCanvas, dirty: Boolean, record: (GraphicsCanvas) -> Unit)
}

internal expect fun createSvgGridDisplay(box: SvgViewBox): SvgGridDisplay?

internal fun interface SvgTypingPainter {
    fun draw(
        scope: DrawScope,
        line: SvgTypingLine,
        scale: Float,
        start: Float,
        width: Float,
        centerY: Float,
    )
}

@Composable
internal expect fun rememberSvgTypingPainter(lineCount: Int): SvgTypingPainter

/** Draw each complete line once per frame with an animated text-path clipping edge. */
@Composable
fun NativeSvgTyping(
    typing: SvgTyping,
    alt: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
) = NativeSvgTyping(typing, alt, active, modifier, typing.viewport.width to typing.viewport.height)

@Composable
internal fun NativeSvgTyping(
    typing: SvgTyping,
    alt: String?,
    active: Boolean,
    modifier: Modifier,
    dimensions: Pair<Float, Float>,
) {
    var visible by remember { mutableStateOf(false) }
    val motionEnabled = svgMotionEnabled()
    val phase = key(typing) {
        rememberSvgPhase(typing.lineMillis * typing.lines.size, active && motionEnabled, visible)
    }
    val box = typing.viewport
    val painter = rememberSvgTypingPainter(typing.lines.size)
    Canvas(
        modifier
            .svgIntrinsicSize(dimensions)
            .clipToBounds()
            .onSvgVisibilityChanged { visible = it }
            .semantics { contentDescription = alt ?: typing.lines.first().text },
    ) {
        val time = if (motionEnabled) phase() * typing.lines.size else 0f
        val index = time.toInt().coerceAtMost(typing.lines.lastIndex)
        val line = typing.lines[index]
        val t = time - index
        val fraction =
            when {
                !motionEnabled -> 1f
                t < line.reveal -> t / line.reveal
                t <= line.erase -> 1f
                else -> (1f - t) / (1f - line.erase)
            }
        if (fraction <= 0f) return@Canvas
        val viewportScale = minOf(size.width / dimensions.first, size.height / dimensions.second)
        val scale = viewportScale * minOf(dimensions.first / box.width, dimensions.second / box.height)
        val width = box.width * scale
        val start = (size.width - width) / 2
        val centerY = (size.height - box.height * scale) / 2 + (line.y - box.y) * scale
        val top = (size.height - dimensions.second * viewportScale) / 2
        clipRect(start, top, start + width * fraction, size.height - top) {
            painter.draw(this, line, scale, start, width, centerY)
        }
    }
}
