/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathSegment
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.abs
import kotlin.math.sqrt

internal fun interface SvgSceneText {
    fun draw(canvas: Canvas, paint: Paint)
}

internal expect fun prepareSvgSceneText(input: SvgSceneInput): SvgSceneText?

internal fun prepareSvgSceneShape(input: SvgSceneInput, shaders: SvgSceneShaders): SvgSceneContent {
    val fill = prepareSvgScenePaint(input, shaders, stroke = false)
    val stroke = prepareSvgScenePaint(input, shaders, stroke = true)
    val geometry = when (input.tag) {
        "path", "polyline", "polygon" -> pathGeometry(input, fill?.gradient == true, stroke?.dashed == true)
        "rect" -> rectGeometry(input, stroke?.dashed == true)
        "circle", "ellipse" -> ovalGeometry(input, stroke?.dashed == true)
        "line" -> lineGeometry(input, stroke?.dashed == true)
        "text" -> {
            require(stroke?.dashed != true)
            val text = requireNotNull(prepareSvgSceneText(input))
            SvgSceneGeometry { canvas, paint -> text.draw(canvas, paint.paint) }
        }
        else -> error("Unsupported SVG shape")
    }
    return SvgSceneContent(isolateOpacity = fill != null && stroke != null) { canvas, _, alpha ->
        geometry.update?.invoke()
        if (fill != null && fill.update(alpha)) geometry.draw(canvas, fill)
        if (stroke != null && stroke.update(alpha)) geometry.draw(canvas, stroke)
    }
}

private class SvgSceneGeometry(val update: (() -> Unit)? = null, val draw: (Canvas, SvgScenePaint) -> Unit)

private fun pathGeometry(input: SvgSceneInput, gradient: Boolean, dashed: Boolean): SvgSceneGeometry {
    val fillType = when (input.attrs["fill-rule"]) {
        null, "nonzero" -> PathFillType.NonZero
        "evenodd" -> PathFillType.EvenOdd
        else -> error("Unsupported SVG fill rule")
    }
    val path: Path
    val update: (() -> Unit)?
    if (input.tag == "path") {
        val sample = input.sample("d")
        if (sample == null) {
            path = PathParser().parsePathString(input.attrs.getValue("d")).toPath()
            update = null
        } else {
            require(!gradient && !dashed)
            val morph = AnimatedSvgPath(sample.source)
            path = Path()
            update = {
                morph.update(sample.values, path)
                path.fillType = fillType
            }
        }
    } else {
        val sample = input.sample("points")
        val coords = sample?.values ?: input.attrs["points"]?.let(::svgSceneNumbers) ?: FloatArray(0)
        require(coords.size % 2 == 0)
        require(sample == null || !gradient && !sample.color)
        path = Path()
        val closed = input.tag == "polygon"
        if (sample == null) {
            writePoints(path, coords, closed)
            update = null
        } else {
            update = {
                path.rewind()
                path.fillType = fillType
                writePoints(path, coords, closed)
            }
        }
    }
    path.fillType = fillType
    val bounds = if (gradient) tightSvgPathBounds(path) else Rect.Zero
    val normalized = if (gradient && bounds.width > 0f && bounds.height > 0f) {
        val inverse = Matrix().apply {
            this[0, 0] = 1f / bounds.width
            this[1, 1] = 1f / bounds.height
            this[3, 0] = -bounds.left / bounds.width
            this[3, 1] = -bounds.top / bounds.height
        }
        Path().apply {
            addPath(path)
            this.fillType = path.fillType
            transform(inverse)
        }
    } else null
    return SvgSceneGeometry(update) { canvas, brush ->
        if (brush.gradient) {
            if (normalized != null) canvas.drawInSvgBounds(bounds.left, bounds.top, bounds.width, bounds.height) {
                canvas.drawPath(normalized, brush.paint)
            }
        } else {
            canvas.drawPath(path, brush.paint)
        }
    }
}

private fun writePoints(path: Path, coords: FloatArray, closed: Boolean) {
    if (coords.isEmpty()) return
    path.moveTo(coords[0], coords[1])
    var i = 2
    while (i < coords.size) {
        path.lineTo(coords[i], coords[i + 1])
        i += 2
    }
    if (closed) path.close()
}

private fun rectGeometry(input: SvgSceneInput, dashed: Boolean): SvgSceneGeometry {
    require(!dashed) // The rounded-rect primitive does not specify the SVG dash origin.
    val x = input.number("x")
    val y = input.number("y")
    val width = input.number("width")
    val height = input.number("height")
    val r1 = input.number("rx")
    val r2 = input.number("ry")
    val rx = if (r1.animated || input.attrs["rx"] != null) r1 else r2
    val ry = if (r2.animated || input.attrs["ry"] != null) r2 else r1
    return SvgSceneGeometry { canvas, brush ->
        val w = width.value
        val h = height.value
        if (w > 0f && h > 0f) {
            val a = rx.value.coerceIn(0f, w / 2f)
            val b = ry.value.coerceIn(0f, h / 2f)
            val l = x.value
            val t = y.value
            if (brush.gradient) canvas.drawInSvgBounds(l, t, w, h) {
                canvas.drawSvgRect(0f, 0f, 1f, 1f, a / w, b / h, brush.paint)
            } else {
                canvas.drawSvgRect(l, t, l + w, t + h, a, b, brush.paint)
            }
        }
    }
}

private fun Canvas.drawSvgRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint) {
    if (rx > 0f && ry > 0f) drawRoundRect(left, top, right, bottom, rx, ry, paint)
    else drawRect(left, top, right, bottom, paint)
}

private fun ovalGeometry(input: SvgSceneInput, dashed: Boolean): SvgSceneGeometry {
    val cx = input.number("cx")
    val cy = input.number("cy")
    val circle = input.tag == "circle"
    val rx = input.number(if (circle) "r" else "rx")
    val ry = if (circle) rx else input.number("ry")
    val dashPath = if (dashed) Path() else null
    var dashBounds = Rect.Zero
    return SvgSceneGeometry { canvas, brush ->
        val a = rx.value
        val b = ry.value
        if (a > 0f && b > 0f) {
            val x = cx.value
            val y = cy.value
            when {
                brush.gradient -> canvas.drawInSvgBounds(x - a, y - b, 2f * a, 2f * b) {
                    canvas.drawCircle(Offset(0.5f, 0.5f), 0.5f, brush.paint)
                }
                brush.dashed && dashPath != null -> {
                    val bounds = Rect(x - a, y - b, x + a, y + b)
                    if (dashBounds != bounds) {
                        dashBounds = bounds
                        dashPath.rewind()
                        // SVG ellipses start at the right vertex and proceed clockwise.
                        dashPath.arcTo(bounds, 0f, 180f, true)
                        dashPath.arcTo(bounds, 180f, 180f, false)
                        dashPath.close()
                    }
                    canvas.drawPath(dashPath, brush.paint)
                }
                circle -> canvas.drawCircle(Offset(x, y), a, brush.paint)
                else -> canvas.drawOval(x - a, y - b, x + a, y + b, brush.paint)
            }
        }
    }
}

private fun lineGeometry(input: SvgSceneInput, dashed: Boolean): SvgSceneGeometry {
    val x1 = input.number("x1")
    val y1 = input.number("y1")
    val x2 = input.number("x2")
    val y2 = input.number("y2")
    val dashedPath = if (dashed) Path() else null
    var lastStart = Offset.Unspecified
    var lastEnd = Offset.Unspecified
    return SvgSceneGeometry { canvas, brush ->
        val a = Offset(x1.value, y1.value)
        val b = Offset(x2.value, y2.value)
        if (dashedPath == null) canvas.drawLine(a, b, brush.paint)
        else {
            if (lastStart != a || lastEnd != b) {
                dashedPath.rewind()
                dashedPath.moveTo(a.x, a.y)
                dashedPath.lineTo(b.x, b.y)
                lastStart = a
                lastEnd = b
            }
            canvas.drawPath(dashedPath, brush.paint)
        }
    }
}

private inline fun Canvas.drawInSvgBounds(x: Float, y: Float, w: Float, h: Float, draw: () -> Unit) {
    save()
    translate(x, y)
    scale(w, h)
    draw()
    restore()
}

// Compose's Path.getBounds includes Bézier control points. SVG's object bounding box only
// includes points on the outline, so find the segment extrema before normalizing the shader.
private fun tightSvgPathBounds(path: Path): Rect {
    val x = SvgSceneAxisBounds()
    val y = SvgSceneAxisBounds()
    val points = FloatArray(8)
    val iterator = path.iterator()
    while (iterator.hasNext()) {
        when (iterator.next(points)) {
            PathSegment.Type.Line -> {
                x.include(points[0]); x.include(points[2])
                y.include(points[1]); y.include(points[3])
            }
            PathSegment.Type.Quadratic -> {
                x.quadratic(points[0], points[2], points[4])
                y.quadratic(points[1], points[3], points[5])
            }
            PathSegment.Type.Cubic -> {
                x.cubic(points[0], points[2], points[4], points[6])
                y.cubic(points[1], points[3], points[5], points[7])
            }
            PathSegment.Type.Move, PathSegment.Type.Close, PathSegment.Type.Done -> Unit
            PathSegment.Type.Conic -> error("Unexpected conic in SVG path")
        }
    }
    return if (x.min <= x.max && y.min <= y.max) Rect(x.min, y.min, x.max, y.max) else Rect.Zero
}

private class SvgSceneAxisBounds {
    var min = Float.POSITIVE_INFINITY
        private set
    var max = Float.NEGATIVE_INFINITY
        private set

    fun include(value: Float) {
        min = minOf(min, value)
        max = maxOf(max, value)
    }

    fun quadratic(p0: Float, p1: Float, p2: Float) {
        include(p0)
        include(p2)
        val t = (p0.toDouble() - p1) / (p0.toDouble() - 2.0 * p1 + p2)
        if (t > 0.0 && t < 1.0) {
            val s = 1.0 - t
            include((s * s * p0 + 2.0 * s * t * p1 + t * t * p2).toFloat())
        }
    }

    fun cubic(p0: Float, p1: Float, p2: Float, p3: Float) {
        include(p0)
        include(p3)
        val a = -p0 + 3.0 * p1 - 3.0 * p2 + p3
        val b = 2.0 * (p0.toDouble() - 2.0 * p1 + p2)
        val c = p1.toDouble() - p0
        fun includeAt(t: Double) {
            if (t > 0.0 && t < 1.0) {
                val s = 1.0 - t
                include((s * s * s * p0 + 3.0 * s * s * t * p1 + 3.0 * s * t * t * p2 + t * t * t * p3).toFloat())
            }
        }
        if (abs(a) < 1e-12) {
            if (b != 0.0) includeAt(-c / b)
        } else {
            val discriminant = b * b - 4.0 * a * c
            if (discriminant >= 0.0) {
                val root = sqrt(discriminant)
                includeAt((-b + root) / (2.0 * a))
                includeAt((-b - root) / (2.0 * a))
            }
        }
    }
}
