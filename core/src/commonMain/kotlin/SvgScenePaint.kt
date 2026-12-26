/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element
import kotlin.math.roundToInt

/** Normalized object bounding box: (cx, cy, r) or (x1, y1, x2, y2), with ARGB stops. */
@ConsistentCopyVisibility
data class SvgGradient
internal constructor(
    val radial: Boolean,
    val coordinates: List<Float>,
    val colors: List<Int>,
    val stops: List<Float>,
)

private val gradientAttributes = setOf(
    "id", "gradientUnits", "spreadMethod", "cx", "cy", "r", "x1", "x2", "y1", "y2",
)
private val stopAttributes = setOf("stop-color", "stop-opacity", "offset")
private val maskRectAttributes = setOf("fill", "x", "y", "width", "height", "rx", "ry")
private val maskHoleAttributes = setOf("fill", "cx", "cy", "rx", "ry")

private fun Element.number(key: String, default: Float = 0f): Float? {
    val value = attr(key).ifEmpty { return default }
    val scale = if (value.endsWith('%')) .01f else 1f
    return value.removeSuffix("%").toFloatOrNull()?.takeIf { it.isFinite() }?.times(scale)
}

/** Leave user-space, inherited, transformed and focal gradients to the full SVG renderer. */
internal fun Element.sceneGradient(): SvgGradient? {
    val radial = normalName() == "radialgradient"
    if (!radial && normalName() != "lineargradient") return null
    if (attr("gradientUnits") !in listOf("", "objectBoundingBox") ||
        attr("spreadMethod") !in listOf("", "pad") ||
        attributes().any { it.key !in gradientAttributes } || childrenSize() !in 2..64) return null
    val coords = if (radial) {
        listOf(number("cx", .5f), number("cy", .5f), number("r", .5f))
    } else {
        listOf(number("x1"), number("y1"), number("x2", 1f), number("y2"))
    }
    if (coords.any { it == null || it !in -16f..16f }) return null
    if (radial && coords[2]!! <= 0f || !radial && coords[0] == coords[2] && coords[1] == coords[3]) return null
    val colors = ArrayList<Int>(childrenSize())
    val stops = ArrayList<Float>(childrenSize())
    for (stop in children()) {
        if (stop.normalName() != "stop" || stop.attributes().any { it.key !in stopAttributes }) return null
        val offset = stop.number("offset")?.takeIf { it in 0f..1f } ?: return null
        if (stops.isNotEmpty() && offset <= stops.last()) return null
        val alpha = stop.number("stop-opacity", 1f)?.takeIf { it in 0f..1f } ?: return null
        val fill = stop.attr("stop-color").ifEmpty { "#000000" }
        if (!fill.startsWith('#') || (fill.length != 4 && fill.length != 7)) return null
        val hex = fill.drop(1)
        if (hex.any { it.digitToIntOrNull(16) == null }) return null
        val rgb = if (hex.length == 6) hex else hex.map { "$it$it" }.joinToString("")
        colors += rgb.toInt(16) or ((alpha * 255).roundToInt() shl 24)
        stops += offset
    }
    return SvgGradient(radial, coords.requireNoNulls(), colors, stops)
}

internal fun Element.simpleMask() =
    normalName() == "mask" && attributes().all { it.key == "id" } && id().isNotEmpty()

internal fun Element.whiteMaskRect() =
    normalName() == "rect" && attr("fill") in listOf("white", "#fff", "#ffffff") &&
        attributes().all { it.key in maskRectAttributes && '%' !in it.value } &&
        number("x") == 0f && number("y") == 0f

internal fun Element.revealRadius(rect: Element): String? {
    if (rect.normalName() != "rect" || rect.hasAttr("style") || rect.hasAttr("transform") ||
        rect.attributes().any { '%' in it.value }) return null
    val y = rect.number("y") ?: return null
    val height = rect.number("height") ?: return null
    val radius = number("rx") ?: return null
    if (y < 0f || height <= 0f || number("height") != y + height ||
        radius < 0f || number("ry", radius) != radius) return null
    return radius.toString()
}

internal fun Element.ovalHole(rect: Element): Element? {
    if (!simpleMask() || childrenSize() != 2 || rect.normalName() != "rect") return null
    val (base, hole) = children()
    if (!base.whiteMaskRect() || base.hasAttr("rx") || base.hasAttr("ry") ||
        rect.hasAttr("transform") || rect.hasAttr("style") || rect.attributes().any { '%' in it.value } ||
        hole.normalName() != "ellipse" || hole.attr("fill") != "black" ||
        hole.attributes().any { it.key !in maskHoleAttributes || '%' in it.value }) return null
    for ((axis, extent) in listOf("x" to "width", "y" to "height")) {
        val origin = rect.number(axis) ?: return null
        val size = rect.number(extent) ?: return null
        if (origin < 0f || size <= 0f || origin + size > (base.number(extent) ?: return null)) return null
    }
    return hole
}
