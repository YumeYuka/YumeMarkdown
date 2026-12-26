/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element

private val originSeparator = Regex("\\s+")

/** CSS transform-origin is relative to the reference box, not always to the document origin. */
internal fun svgTransformOrigin(target: Element, style: Map<String, String>): Pair<Float, Float>? {
    val origin = style["transform-origin"] ?: target.attr("transform-origin")
    val box = style["transform-box"] ?: target.attr("transform-box")
    val words = origin.trim().ifBlank { "0 0" }.split(originSeparator, limit = 4)
    if (words.size > 2) return null
    val first = words.first()
    var x = first
    var y = words.getOrNull(1) ?: "center"
    if (first == "top" || first == "bottom" || y == "left" || y == "right") {
        x = y
        y = first
    }
    fun length(key: String) = (style[key] ?: target.attr(key)).ifEmpty { "0" }.removeSuffix("px").toFloatOrNull()
    val bounds = when (box) {
        "fill-box", "content-box" -> when (target.normalName()) {
            "rect", "image" -> SvgViewBox(length("x") ?: return null, length("y") ?: return null,
                length("width") ?: return null, length("height") ?: return null)
            "circle", "ellipse" -> {
                val rx = length(if (target.normalName() == "circle") "r" else "rx") ?: return null
                val ry = length(if (target.normalName() == "circle") "r" else "ry") ?: return null
                SvgViewBox((length("cx") ?: return null) - rx, (length("cy") ?: return null) - ry, 2 * rx, 2 * ry)
            }
            else -> return null
        }
        "", "view-box" -> {
            var svg = target
            while (svg.normalName() != "svg") svg = svg.parent() ?: return null
            parseSvgViewBox(svg.attr("viewBox")) ?: SvgViewBox(0f, 0f,
                svgLength(svg.attr("width")) ?: return null, svgLength(svg.attr("height")) ?: return null)
        }
        else -> return null
    }
    fun offset(value: String, extent: Float): Float? = when (value) {
        "left", "top" -> 0f
        "center" -> extent / 2
        "right", "bottom" -> extent
        else -> if (value.endsWith('%')) value.dropLast(1).toFloatOrNull()?.let { extent * it / 100 }
            else value.removeSuffix("px").toFloatOrNull()
    }
    val px = bounds.x + (offset(x, bounds.width) ?: return null)
    val py = bounds.y + (offset(y, bounds.height) ?: return null)
    if (px !in -1e7f..1e7f || py !in -1e7f..1e7f) return null
    return px to py
}
