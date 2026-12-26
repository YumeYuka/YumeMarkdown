/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element

internal val smilTags = setOf("animate", "animatetransform", "animatemotion", "set")
private val syncPoint = Regex("""([\w.:-]+)\.(begin|end)(?:\s*([+-])\s*(\S+))?""")

/** Resolve only document-local time dependencies. Event, wall-clock and script triggers stay inert. */
internal class SvgSmilSchedule(elements: List<Element>) {
    private val ids = mutableMapOf<String, Element>()
    private val clocks = mutableMapOf<Element, List<SvgTiming>>()
    private val visiting = mutableSetOf<Element>()
    private var remaining = 4096

    init {
        for (node in elements) {
            val id = node.id()
            if (id.isNotEmpty() && id !in ids) ids[id] = node
        }
    }

    fun target(node: Element): Element? {
        val ref = node.attr("href").ifEmpty { node.attr("xlink:href") }
        val target = if (ref.isEmpty()) node.parent() else ids[ref.removePrefix("#")]
        return target?.takeUnless { it.normalName() in smilTags || it.normalName() == "style" }
    }

    private fun times(raw: String): List<Long> {
        val times = mutableSetOf<Long>()
        for (part in raw.split(';', limit = 33)) {
            if (--remaining < 0) return emptyList()
            val value = part.trim()
            val offset = value.svgSmilMillis()
            if (offset != null) {
                times.add(offset)
                continue
            }
            val (id, point, sign, delta) = syncPoint.matchEntire(value)?.destructured ?: continue
            val other = ids[id]?.takeIf { it.normalName() in smilTags } ?: continue
            val shift = if (sign.isEmpty()) 0L else (sign + delta).svgSmilMillis() ?: continue
            for (clock in resolve(other)) {
                val anchor = if (point == "begin") clock.delay else clock.activeEnd
                if (anchor == Long.MAX_VALUE) continue
                if (--remaining < 0) return emptyList()
                times.add(anchor + shift)
            }
        }
        return if (times.size > 32) emptyList() else times.sorted()
    }

    fun resolve(node: Element): List<SvgTiming> {
        clocks[node]?.let { return it }
        if (remaining <= 0 || visiting.size >= 32 || !visiting.add(node)) return emptyList()
        val result = intervals(node)
        visiting.remove(node)
        clocks[node] = result
        return result
    }

    private fun intervals(node: Element): List<SvgTiming> {
        val constant = node.normalName() == "set"
        val indefinite = constant && node.attr("dur").let { it.isBlank() || it == "indefinite" }
        val duration = if (indefinite) 1L else node.attr("dur").svgSmilMillis()?.takeIf { it > 0 } ?: return emptyList()
        val repeatDur = node.attr("repeatDur").trim()
        val repeatCount = node.attr("repeatCount").trim()
        val count = when {
            indefinite -> Double.POSITIVE_INFINITY
            repeatCount.isNotEmpty() -> svgRepeat(repeatCount, "indefinite", allowZero = false) ?: return emptyList()
            repeatDur.isNotEmpty() -> Double.POSITIVE_INFINITY
            else -> 1.0
        }
        val fill = when (node.attr("fill")) {
            "", "remove" -> SvgFill.None
            "freeze" -> SvgFill.Forwards
            else -> return emptyList()
        }
        val restart = node.attr("restart")
        if (restart != "" && restart != "always" && restart != "whenNotActive" && restart != "never") return emptyList()
        val repeatLimit = if (repeatDur.isEmpty() || repeatDur == "indefinite") Long.MAX_VALUE
            else repeatDur.svgSmilMillis()?.takeIf { it > 0 } ?: return emptyList()
        val maximum = node.attr("max").takeUnless { it.isEmpty() || it == "indefinite" }
            ?.let { it.svgSmilMillis()?.takeIf { ms -> ms > 0 } ?: return emptyList() } ?: Long.MAX_VALUE
        val starts = times(node.attr("begin").ifBlank { "0" })
        val end = node.attr("end")
        val ends = if (end.isEmpty() || end == "indefinite") emptyList() else times(end)
        return buildList {
            for ((i, delay) in starts.withIndex()) {
                if (isNotEmpty() && restart == "never") break
                if (restart == "whenNotActive" && isNotEmpty() && delay < last().activeEnd) continue
                var limit = minOf(repeatLimit, maximum)
                ends.firstOrNull { it > delay }?.let { limit = minOf(limit, it - delay) }
                if ((restart == "" || restart == "always") && i < starts.lastIndex) {
                    limit = minOf(limit, starts[i + 1] - delay)
                }
                add(SvgTiming(duration, delay, count, fill = fill, limit = limit, constant = constant))
            }
        }
    }
}
