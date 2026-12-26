/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.math.ceil
import kotlin.math.floor

internal enum class SvgDirection {
    Normal,
    Reverse,
    Alternate,
    AlternateReverse;

    fun reversed(cycle: Long): Boolean =
        when (this) {
            Normal -> false
            Reverse -> true
            Alternate -> cycle % 2L == 1L
            AlternateReverse -> cycle % 2L == 0L
        }
}

internal enum class SvgFill(val before: Boolean, val after: Boolean) {
    None(false, false),
    Forwards(false, true),
    Backwards(true, false),
    Both(true, true),
}

internal data class SvgTiming(
    val duration: Long,
    val delay: Long,
    val repeats: Double,
    val easing: SvgEasing = SvgEasing.Linear,
    private val direction: SvgDirection = SvgDirection.Normal,
    private val fill: SvgFill = SvgFill.None,
    private val limit: Long = Long.MAX_VALUE,
    private val constant: Boolean = false,
    private val paused: Boolean = false,
) {
    private val activeDuration =
        if (limit == Long.MAX_VALUE) duration * repeats else minOf(duration * repeats, limit.toDouble())
    private val cycles = activeDuration / duration
    val activeEnd = if (activeDuration.isInfinite()) Long.MAX_VALUE else ceil(delay + activeDuration).toLong()
    val end = when {
        paused -> 0L
        constant && (fill.after || activeEnd == Long.MAX_VALUE) -> delay.coerceAtLeast(0)
        else -> activeEnd.coerceAtLeast(0)
    }
    val needsBase = (delay > 0 && !fill.before) || (activeEnd != Long.MAX_VALUE && !fill.after)

    fun applies(elapsed: Long): Boolean {
        val time = if (paused) 0L else elapsed
        return when {
            time < delay -> fill.before
            activeEnd != Long.MAX_VALUE && time >= activeEnd -> fill.after
            else -> true
        }
    }

    fun progress(elapsed: Long): Float {
        val time = if (paused) 0L else elapsed
        return when {
            time < delay -> if (direction.reversed(0)) 1f else 0f
            activeEnd != Long.MAX_VALUE && time >= activeEnd -> {
                val cycle = (ceil(cycles).toLong() - 1).coerceAtLeast(0)
                val progress = (cycles - cycle).toFloat()
                if (direction.reversed(cycle)) 1f - progress else progress
            }
            else -> {
                val local = time.coerceAtMost(Long.MAX_VALUE - MaxClockMillis) - delay
                val progress = (local % duration).toFloat() / duration
                if (direction.reversed(local / duration)) 1f - progress else progress
            }
        }
    }

    // The before flag selects the lower side of a discontinuity at a fill boundary.
    fun beforeStep(elapsed: Long): Boolean {
        val time = if (paused) 0L else elapsed
        return when {
            time < delay -> !direction.reversed(0)
            activeEnd != Long.MAX_VALUE && time >= activeEnd ->
                direction.reversed((ceil(cycles).toLong() - 1).coerceAtLeast(0))
            else -> false
        }
    }
}

internal sealed interface SvgEasing {
    fun evaluate(t: Float, before: Boolean): Float

    data object Linear : SvgEasing {
        override fun evaluate(t: Float, before: Boolean): Float = t
    }

    data class Bezier(private val x1: Float, private val y1: Float, private val x2: Float, private val y2: Float) : SvgEasing {
        override fun evaluate(t: Float, before: Boolean): Float {
            if (t <= 0f || t >= 1f) return t
            var lo = 0f
            var hi = 1f
            repeat(16) {
                val mid = (lo + hi) * .5f
                if (curve(mid, x1, x2) < t) lo = mid else hi = mid
            }
            return curve((lo + hi) * .5f, y1, y2)
        }

        private fun curve(u: Float, a: Float, b: Float): Float {
            val v = 1f - u
            return 3f * u * v * (v * a + u * b) + u * u * u
        }
    }

    data class Steps(private val count: Int, private val start: Boolean, private val end: Boolean) : SvgEasing {
        private val jumps = count + (if (start) 1 else 0) - (if (end) 0 else 1)

        override fun evaluate(t: Float, before: Boolean): Float {
            val position = t * count
            var step = floor(position).toInt()
            if (start) step++
            if (before && position == floor(position)) step--
            return step.coerceIn(0, jumps).toFloat() / jumps
        }
    }
}

private const val MaxClockMillis = 86_400_000L
private val cssEase = SvgEasing.Bezier(.25f, .1f, .25f, 1f)
private val cssEaseIn = SvgEasing.Bezier(.42f, 0f, 1f, 1f)
private val cssEaseOut = SvgEasing.Bezier(0f, 0f, .58f, 1f)
private val cssEaseInOut = SvgEasing.Bezier(.42f, 0f, .58f, 1f)
private val stepStart = SvgEasing.Steps(1, start = true, end = false)
private val stepEnd = SvgEasing.Steps(1, start = false, end = true)

internal fun String.svgMillis(): Long? {
    val value = trim()
    if (value.length > 32) return null
    val number =
        when {
            value.endsWith("ms") -> value.dropLast(2).toDoubleOrNull()
            value.endsWith('s') -> value.dropLast(1).toDoubleOrNull()?.times(1000)
            else -> null
        }
    return number?.takeIf { it in -MaxClockMillis.toDouble()..MaxClockMillis.toDouble() }?.toLong()
}

private val clockValue = Regex("""([+-])?(?:(\d+):)?([0-5]\d):([0-5]\d(?:\.\d+)?)""")

internal fun String.svgSmilMillis(): Long? {
    val value = trim()
    if (value.length > 32) return null
    val time =
        when {
            ':' in value -> {
                val (sign, hours, minutes, seconds) = clockValue.matchEntire(value)?.destructured ?: return null
                val total = (hours.ifEmpty { "0" }.toDouble() * 60 + minutes.toInt()) * 60 + seconds.toDouble()
                total * if (sign == "-") -1000 else 1000
            }
            value.endsWith("min") -> value.dropLast(3).toDoubleOrNull()?.times(60_000)
            value.endsWith('h') -> value.dropLast(1).toDoubleOrNull()?.times(3_600_000)
            value.endsWith('s') -> return value.svgMillis()
            else -> value.toDoubleOrNull()?.times(1000)
        }
    return time?.takeIf { it in -MaxClockMillis.toDouble()..MaxClockMillis.toDouble() }?.toLong()
}

internal fun svgRepeat(raw: String, infinite: String, allowZero: Boolean): Double? =
    if (raw == infinite) Double.POSITIVE_INFINITY
    else raw.takeIf { it.length <= 32 }?.toDoubleOrNull()?.takeIf {
        it in 0.0..100_000.0 && (allowZero || it > 0.0)
    }

internal fun svgBezier(values: List<String>, css: Boolean): SvgEasing.Bezier? {
    if (values.size != 4) return null
    val x1 = values[0].trim().toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null
    val x2 = values[2].trim().toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null
    val yRange = if (css) -1000f..1000f else 0f..1f
    val y1 = values[1].trim().toFloatOrNull()?.takeIf { it in yRange } ?: return null
    val y2 = values[3].trim().toFloatOrNull()?.takeIf { it in yRange } ?: return null
    return SvgEasing.Bezier(x1, y1, x2, y2)
}

internal fun cssSvgEasing(value: String): SvgEasing? {
    return when (val word = value.lowercase()) {
        "linear" -> SvgEasing.Linear
        "ease" -> cssEase
        "ease-in" -> cssEaseIn
        "ease-out" -> cssEaseOut
        "ease-in-out" -> cssEaseInOut
        "step-start" -> stepStart
        "step-end" -> stepEnd
        else -> {
            if (word.length > 128 || !word.endsWith(')')) return null
            val opening = word.indexOf('(')
            if (opening < 0) return null
            val args = word.substring(opening + 1, word.lastIndex).split(',', limit = 5)
            when (word.substring(0, opening)) {
                "cubic-bezier" -> svgBezier(args, css = true)
                "steps" -> {
                    if (args.size > 2) return null
                    val count = args.first().trim().toIntOrNull()?.takeIf { it in 1..100_000 } ?: return null
                    when (args.getOrNull(1)?.trim() ?: "end") {
                        "start", "jump-start" -> SvgEasing.Steps(count, start = true, end = false)
                        "end", "jump-end" -> SvgEasing.Steps(count, start = false, end = true)
                        "jump-both" -> SvgEasing.Steps(count, start = true, end = true)
                        "jump-none" -> if (count > 1) SvgEasing.Steps(count, start = false, end = false) else null
                        else -> null
                    }
                }
                else -> null
            }
        }
    }
}

private fun cssDirection(word: String): SvgDirection? =
    when (word.lowercase()) {
        "normal" -> SvgDirection.Normal
        "reverse" -> SvgDirection.Reverse
        "alternate" -> SvgDirection.Alternate
        "alternate-reverse" -> SvgDirection.AlternateReverse
        else -> null
    }

private fun cssFill(word: String): SvgFill? =
    when (word.lowercase()) {
        "none" -> SvgFill.None
        "forwards" -> SvgFill.Forwards
        "backwards" -> SvgFill.Backwards
        "both" -> SvgFill.Both
        else -> null
    }

private const val MaxCssAnimations = 16
private val animationFields = listOf("name", "duration", "delay", "timing-function", "iteration-count", "direction", "fill-mode", "play-state")
private val animationDefaults = listOf("none", "0s", "0s", "ease", "1", "normal", "none", "running")

/** Split only at the top level: commas and whitespace in an easing function are not separators. */
private fun splitAnimation(value: String, words: Boolean, limit: Int): List<String>? {
    if (value.length > (if (words) 256 else 4096)) return null
    val result = mutableListOf<String>()
    var depth = 0
    var start = 0
    for (i in value.indices) {
        val c = value[i]
        when {
            c == '(' -> depth++
            c == ')' -> if (--depth < 0) return null
            depth == 0 && (if (words) c.isWhitespace() else c == ',') -> {
                if (!words || i > start) result.add(value.substring(start, i).trim())
                if (result.size >= limit) return null
                start = i + 1
            }
        }
    }
    if (depth != 0) return null
    if (!words || start < value.length) result.add(value.substring(start).trim())
    return result.takeIf { it.isNotEmpty() && it.none(String::isEmpty) }
}

private fun shorthandFields(value: String): Array<String>? {
    val words = splitAnimation(value, words = true, limit = animationFields.size + 1) ?: return null
    val fields = arrayOfNulls<String>(animationFields.size)
    for (word in words) {
        val keyword = word.lowercase()
        val index =
            when {
                keyword.svgMillis() != null -> if (fields[1] == null) 1 else 2
                fields[3] == null && cssSvgEasing(keyword) != null -> 3
                fields[4] == null && svgRepeat(keyword, "infinite", allowZero = true) != null -> 4
                fields[5] == null && cssDirection(keyword) != null -> 5
                fields[6] == null && cssFill(keyword) != null -> 6
                fields[7] == null && (keyword == "running" || keyword == "paused") -> 7
                word.first().let { it.isLetter() || it == '_' || it == '-' } &&
                    word.all { it.isLetterOrDigit() || it == '_' || it == '-' } -> 0
                else -> return null
            }
        if (fields[index] != null) return null
        fields[index] = word
    }
    return Array(fields.size) { fields[it] ?: animationDefaults[it] }
}

/** Expand shorthands while applying declarations, so later longhands cycle independently. */
internal fun applySvgTimelineDeclarations(target: MutableMap<String, String>, props: Map<String, String>) {
    for ((property, value) in props) {
        if (property != "animation") {
            target[property] = value
            continue
        }
        val entries = splitAnimation(value, words = false, limit = MaxCssAnimations)
        val fields = entries?.map { shorthandFields(it) }
        // Do not play earlier declarations with a guessed clock when a shorthand is unsupported.
        for (i in animationFields.indices) {
            target["animation-${animationFields[i]}"] =
                if (fields == null || fields.any { it == null }) animationDefaults[i]
                else fields.joinToString(",") { it!![i] }
        }
    }
}

internal fun svgCssAnimations(style: Map<String, String>): List<Pair<String, SvgTiming>> {
    if ("animation-name" !in style) return emptyList()
    val fields = Array(animationFields.size) { i ->
        splitAnimation(style["animation-${animationFields[i]}"] ?: animationDefaults[i], words = false, limit = MaxCssAnimations)
    }
    if (fields.any { it == null }) return emptyList()
    val names = fields[0]!!
    return buildList {
        for ((i, name) in names.withIndex()) {
            if (name.equals("none", true)) continue
            fun field(index: Int): String {
                val values = fields[index]!!
                return values[i % values.size].lowercase()
            }
            val state = field(7)
            if (state != "running" && state != "paused") continue
            val duration = field(1).svgMillis()?.takeIf { it > 0 } ?: continue
            val delay = field(2).svgMillis() ?: continue
            val easing = cssSvgEasing(field(3)) ?: continue
            val count = svgRepeat(field(4), "infinite", allowZero = true) ?: continue
            val direction = cssDirection(field(5)) ?: continue
            val fill = cssFill(field(6)) ?: continue
            add(name to SvgTiming(duration, delay, count, easing, direction, fill, paused = state == "paused"))
        }
    }
}
