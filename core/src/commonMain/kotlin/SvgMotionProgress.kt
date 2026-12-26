/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element

/** keyPoints changes the distance along a contour, not the contour's own tessellation. */
internal data class SvgMotionProgress(
    private val times: List<Float>,
    private val distances: List<Float>,
    private val discrete: Boolean,
    private val splines: List<SvgEasing>?,
) {
    fun at(progress: Float): Float {
        val i = times.indexOfLast { it <= progress }.coerceAtLeast(0)
        if (discrete || i == times.lastIndex) return distances[i]
        val fraction = (progress - times[i]) / (times[i + 1] - times[i])
        val eased = splines?.get(i)?.evaluate(fraction, false) ?: fraction
        return distances[i] + (distances[i + 1] - distances[i]) * eased
    }
}

private val controlSeparator = Regex("[,\\s]+")

internal fun motionProgress(node: Element, motion: List<Pair<Float, String>>): SvgMotionProgress? {
    fun fractions(attr: String): List<Float>? = node.attr(attr).trimEnd(' ', ';').split(';', limit = 129).map {
        it.trim().toFloatOrNull()?.takeIf { v -> v in 0f..1f } ?: return null
    }
    val mode = node.attr("calcMode")
    val discrete = mode == "discrete"
    val values = node.hasAttr("values") && !node.hasAttr("path") && node.childrenSize() == 0
    val distances = when {
        node.hasAttr("keyPoints") -> fractions("keyPoints") ?: return null
        values -> motion.map { it.first }.distinct()
        else -> listOf(0f, 1f)
    }
    if (distances.size !in 2..128) return null
    val times = when {
        node.hasAttr("keyTimes") -> fractions("keyTimes") ?: return null
        node.hasAttr("keyPoints") -> return null
        else -> List(distances.size) { it.toFloat() / if (discrete) distances.size else distances.lastIndex }
    }
    if (times.size != distances.size || times.first() != 0f || (!discrete && times.last() != 1f)) return null
    for (i in 1..times.lastIndex) if (times[i] < times[i - 1]) return null
    val splines = if (mode == "spline") {
        val entries = node.attr("keySplines").trimEnd(' ', ';').split(';', limit = 129)
        if (entries.size != times.lastIndex) return null
        entries.map { svgBezier(it.trim().split(controlSeparator, limit = 5), css = false) ?: return null }
    } else null
    return SvgMotionProgress(times, distances, discrete, splines)
}
