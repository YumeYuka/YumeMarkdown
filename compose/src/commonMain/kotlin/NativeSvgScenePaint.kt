/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import moe.yumeyuka.markdown.core.SvgGradient
import kotlin.math.roundToInt

internal class SvgSceneShaders(private val gradients: Map<String, SvgGradient>) {
    private val prepared = mutableMapOf<String, SvgSceneGradient>()

    fun get(id: String): SvgSceneGradient = prepared.getOrPut(id) {
        val svg = gradients.getValue(id)
        val values = svg.coordinates
        val colors = svg.colors.map { Color(it) }
        val start = Offset(values[0], values[1])
        val shader = when {
            colors.size < 2 -> null
            svg.radial && values[2] == 0f -> null
            svg.radial -> RadialGradientShader(start, values[2], colors, svg.stops)
            else -> {
                val end = Offset(values[2], values[3])
                if (start == end) null else LinearGradientShader(start, end, colors, svg.stops)
            }
        }
        SvgSceneGradient(shader, colors.lastOrNull() ?: Color.Transparent)
    }
}

internal class SvgSceneGradient(val shader: Shader?, val color: Color)

internal class SvgScenePaint(
    val paint: Paint,
    private val color: Color,
    private val tint: SvgSceneSample?,
    private val opacity: SvgSceneNumber,
    private val width: SvgSceneNumber?,
    private val dash: SvgSceneDash?,
) {
    val gradient = paint.shader != null
    val dashed get() = dash != null
    private var previousColor = Color.Unspecified
    private var previousAlpha = -1f
    private var previousWidth = -1f

    fun update(alpha: Float): Boolean {
        val opacity = opacity.value.coerceIn(0f, 1f) * alpha
        if (opacity <= 0f) return false
        if (width != null) {
            val strokeWidth = width.value
            if (strokeWidth <= 0f) return false // A zero-width SVG stroke is not a hairline.
            if (previousWidth != strokeWidth) {
                paint.strokeWidth = strokeWidth
                previousWidth = strokeWidth
            }
        }
        if (gradient) {
            if (previousAlpha != opacity) paint.alpha = opacity
        } else {
            val c = tint?.values?.let { rgb(it[0], it[1], it[2]) } ?: color
            if (previousColor != c || previousAlpha != opacity) {
                paint.color = c.copy(alpha = c.alpha * opacity)
                previousColor = c
            }
        }
        previousAlpha = opacity
        if (dash?.animated == true) dash.applyTo(paint)
        return true
    }
}

internal class SvgSceneDash(private val intervals: FloatArray, private val offset: SvgSceneNumber) {
    val animated get() = offset.animated
    private val period = intervals.sum()
    private var previousPhase = Float.NaN

    fun applyTo(paint: Paint) {
        var phase = offset.value % period
        if (phase < 0f) phase += period
        if (phase != previousPhase) {
            paint.pathEffect = PathEffect.dashPathEffect(intervals, phase)
            previousPhase = phase
        }
    }
}

private val gradientReference = Regex("""url\(\s*#([\w.:-]+)\s*\)""")

internal fun prepareSvgScenePaint(input: SvgSceneInput, shaders: SvgSceneShaders, stroke: Boolean): SvgScenePaint? {
    val key = if (stroke) "stroke" else "fill"
    val tint = input.sample(key)
    if (tint != null) require(tint.color && tint.values.size == 3)
    val value = input.attrs[key]?.trim() ?: if (stroke) "none" else "black"
    val opacity = input.number("$key-opacity", 1f, opacity = true)
    val width = if (stroke) input.number("stroke-width", 1f) else null
    val dash = if (stroke) prepareDash(input) else null
    if (!stroke && input.tag == "line" || tint == null && value == "none") return null
    val gradient = if (tint == null) gradientReference.matchEntire(value)?.let { shaders.get(it.groupValues[1]) } else null
    require(gradient == null || !stroke && input.tag != "text")
    val color = gradient?.color ?: if (tint == null) parseSvgSceneColor(value) else Color.Black
    val paint = Paint().apply {
        isAntiAlias = true
        shader = gradient?.shader
        if (stroke) {
            style = PaintingStyle.Stroke
            strokeCap = when (input.attrs["stroke-linecap"]) {
                null, "butt" -> StrokeCap.Butt
                "round" -> StrokeCap.Round
                "square" -> StrokeCap.Square
                else -> error("Unsupported SVG stroke cap")
            }
            strokeJoin = when (input.attrs["stroke-linejoin"]) {
                null, "miter" -> StrokeJoin.Miter
                "round" -> StrokeJoin.Round
                "bevel" -> StrokeJoin.Bevel
                else -> error("Unsupported SVG stroke join")
            }
            strokeMiterLimit = input.attrs["stroke-miterlimit"]?.let(::svgSceneLength) ?: 4f
            require(strokeMiterLimit >= 1f)
        }
        if (dash != null && !dash.animated) dash.applyTo(this)
    }
    return SvgScenePaint(paint, color, tint, opacity, width, dash)
}

private fun prepareDash(input: SvgSceneInput): SvgSceneDash? {
    val offset = input.number("stroke-dashoffset")
    val raw = input.attrs["stroke-dasharray"]?.trim()?.takeUnless { it == "none" } ?: return null
    val values = raw.split(Regex("""[\s,]+""")).map(::svgSceneLength).toFloatArray()
    require(values.size <= 128 && values.all { it >= 0f })
    if (values.all { it == 0f }) return null
    val intervals = if (values.size % 2 == 0) values else values + values
    return SvgSceneDash(intervals, offset)
}

private val cssColors = mapOf(
    "black" to 0x000000, "white" to 0xffffff, "red" to 0xff0000, "green" to 0x008000,
    "blue" to 0x0000ff, "yellow" to 0xffff00, "cyan" to 0x00ffff, "aqua" to 0x00ffff,
    "magenta" to 0xff00ff, "fuchsia" to 0xff00ff, "lime" to 0x00ff00, "maroon" to 0x800000,
    "navy" to 0x000080, "olive" to 0x808000, "purple" to 0x800080, "silver" to 0xc0c0c0,
    "teal" to 0x008080, "gray" to 0x808080, "grey" to 0x808080, "darkgray" to 0xa9a9a9,
    "darkgrey" to 0xa9a9a9, "lightgray" to 0xd3d3d3, "lightgrey" to 0xd3d3d3,
)
private val rgbFunction = Regex("""rgba?\(([^()]*)\)""")
private val rgbSeparator = Regex("""[\s,]+""")

private fun parseSvgSceneColor(raw: String): Color {
    val text = raw.lowercase()
    if (text == "transparent") return Color.Transparent
    cssColors[text]?.let { return Color(it or 0xff000000.toInt()) }
    if (text.startsWith('#')) {
        require(text.length in setOf(4, 5, 7, 9))
        val n = if (text.length < 6) 1 else 2
        fun channel(i: Int): Int {
            val value = text.substring(i, i + n).toInt(16)
            return if (n == 1) 17 * value else value
        }
        val a = if (text.length == 1 + 4 * n) channel(1 + 3 * n) else 255
        return Color(channel(1), channel(1 + n), channel(1 + 2 * n), a)
    }
    val components = rgbFunction.matchEntire(text)?.groupValues?.get(1)?.trim() ?: error("Unsupported SVG color")
    val sides = components.split('/')
    require(sides.size <= 2)
    val values = sides[0].split(rgbSeparator)
    require(values.size == 3 || values.size == 4 && sides.size == 1)
    fun channel(raw: String, max: Float): Float =
        if (raw.endsWith('%')) svgSceneLength(raw.dropLast(1)) / 100f * max else svgSceneLength(raw)
    return rgb(
        channel(values[0], 255f), channel(values[1], 255f), channel(values[2], 255f),
        (values.getOrNull(3) ?: sides.getOrNull(1)?.trim())?.let { channel(it, 1f) } ?: 1f,
    )
}

private fun rgb(r: Float, g: Float, b: Float, a: Float = 1f) = Color(
    r.coerceIn(0f, 255f).roundToInt(), g.coerceIn(0f, 255f).roundToInt(), b.coerceIn(0f, 255f).roundToInt(),
    (a.coerceIn(0f, 1f) * 255f).roundToInt(),
)
