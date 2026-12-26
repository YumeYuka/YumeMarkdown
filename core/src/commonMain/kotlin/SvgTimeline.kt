/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Sanitized, immutable SVG fragments with bounded numeric animation tracks. */
@ConsistentCopyVisibility
data class SvgTimeline
internal constructor(
    private val fragments: List<String>,
    private val slots: List<SvgMarkupSlot>,
    val scene: SvgScene?,
) {
    val durationMillis: Long = slots.maxOf { it.track.end }
    // Reserve room for sampled attributes too: omitting them doubles the builder near the end
    // of every otherwise mostly static document.
    private val markupCapacity =
        fragments.sumOf { it.length } + slots.sumOf { slot ->
            (slot.attribute?.length?.plus(4) ?: 0) +
                slot.track.parts.sumOf { it.length } + 12 * slot.track.parts.lastIndex
        }
    val estimatedBytes =
        (scene?.estimatedBytes ?: 0) +
            fragments.sumOf { it.length * 2 } +
            slots.sumOf { it.track.estimatedBytes }

    fun markupAt(elapsedMillis: Long): String = buildString(markupCapacity) {
        val time = elapsedMillis.coerceAtLeast(0)
        for (i in slots.indices) {
            append(fragments[i])
            val slot = slots[i]
            slot.track.write(this, time, slot.attribute)
        }
        append(fragments.last())
    }
}

internal data class SvgMarkupSlot(val track: SvgTrack, val attribute: String?)

@ConsistentCopyVisibility
data class SvgTrack
internal constructor(
    internal val clock: SvgTiming,
    val parts: List<String>,
    val frames: List<Pair<Float, List<Float>>>,
    val color: Boolean,
    private val base: List<Float>?,
    private val baseMarkup: String?,
    private val discrete: Boolean,
    private val easings: List<SvgEasing>?,
    private val path: Boolean,
    private val lower: SvgTrack?,
    private val keywords: List<String>? = null,
    private val arcFlags: Set<Int> = emptySet(),
    private val distance: SvgMotionProgress? = null,
    private val prependMotion: Boolean = false,
) {
    internal val end: Long = maxOf(clock.end, lower?.end ?: 0L)
    internal val layers: Int = 1 + (lower?.layers ?: 0)
    internal val sceneCompatible: Boolean =
        !prependMotion && keywords == null && (!clock.needsBase || base != null) &&
            (lower == null || (lower.sceneCompatible && lower.parts == parts && lower.color == color))
    val estimatedBytes: Int =
        256 + parts.sumOf { 48 + it.length * 2 } + frames.sumOf { 80 + it.second.size * 24 } +
            (baseMarkup?.length ?: 0) * 2 + (lower?.estimatedBytes ?: 0)

    private fun active(time: Long): SvgTrack? {
        var track: SvgTrack? = this
        while (track != null && !track.clock.applies(time)) track = track.lower
        return track
    }

    private inline fun interpolate(time: Long, emit: (Int, Float) -> Unit) {
        val fraction = clock.progress(time)
        val t = distance?.at(fraction) ?: fraction
        // Upper bound handles both discrete transitions and repeated SMIL keyTimes.
        var lo = 0
        var hi = frames.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (frames[mid].first <= t) lo = mid + 1 else hi = mid
        }
        val index = (lo - 1).coerceAtLeast(0)
        val a = frames[index].second
        if (discrete) {
            for (i in a.indices) emit(i, a[i])
            return
        }
        val segment = index.coerceAtMost(frames.lastIndex - 1)
        val start = frames[segment]
        val end = frames[segment + 1]
        val easing = easings?.get(segment) ?: clock.easing
        val progress = if (start.first == end.first) 1f else (t - start.first) / (end.first - start.first)
        val f = easing.evaluate(progress, easing is SvgEasing.Steps && clock.beforeStep(time))
        val from = start.second
        val to = end.second
        for (i in from.indices) {
            val value = when (f) {
                0f -> from[i]
                1f -> to[i]
                else -> from[i] + (to[i] - from[i]) * f
            }
            emit(i, if (i !in arcFlags) value else if (value > 0f) 1f else 0f)
        }
    }

    /** Samples into the caller's buffer. Values without a numeric representation are NaN. */
    fun sample(time: Long, output: FloatArray) {
        val elapsed = time.coerceAtLeast(0)
        val track = active(elapsed)
        if (track != null && track.keywords == null && (track === this || (track.parts == parts && track.color == color))) {
            track.interpolate(elapsed) { i, value -> output[i] = value }
        } else {
            for (i in 0 until parts.lastIndex) output[i] = if (track == null) base?.get(i) ?: Float.NaN else Float.NaN
        }
    }

    internal fun write(out: StringBuilder, time: Long, attribute: String?) {
        val track = active(time)
        if (track == null && base == null && baseMarkup == null) return
        if (attribute != null) out.append(' ').append(attribute).append("=\"")
        when {
            track != null -> {
                track.interpolate(time) { i, value -> track.appendNumber(out, i, value) }
                out.append(track.parts.last())
                if (track.prependMotion) {
                    out.append(' ')
                    track.lower?.write(out, time, null)
                }
            }
            base != null -> {
                for (i in base.indices) appendNumber(out, i, base[i])
                out.append(parts.last())
            }
            else -> out.append(baseMarkup)
        }
        if (attribute != null) out.append('"')
    }

    private fun appendNumber(out: StringBuilder, index: Int, number: Float) {
        out.append(parts[index])
        if (keywords != null) {
            out.append(keywords[number.toInt()])
        } else if (color && index < 3) {
            out.append(number.roundToInt().coerceIn(0, 255))
        } else if (color) {
            out.append(number.coerceIn(0f, 1f))
        } else if (path && number == number.toInt().toFloat()) {
            // In particular, SVG arc flags accept only integer tokens.
            out.append(number.toInt())
        } else {
            val literal = number.toString()
            out.append(literal)
            // Keep the same decimal form when JS stringifies an integral Float as an Int.
            if (literal.none { it == '.' || it == 'e' || it == 'E' }) out.append(".0")
        }
    }
}

private val numeric = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""")
internal val geometric =
    setOf(
        "width",
        "height",
        "x",
        "y",
        "cx",
        "cy",
        "r",
        "rx",
        "ry",
        "x1",
        "y1",
        "x2",
        "y2",
        "dx",
        "dy",
        "points",
        "offset",
        "viewBox",
        "startOffset",
        "textLength",
    )
private val colors = setOf("fill", "stroke", "color", "stop-color")
private val keywordValues = mapOf(
    "visibility" to listOf("visible", "hidden", "collapse"),
    "display" to listOf("inline", "none", "block"),
)
internal val supported =
    geometric +
        colors +
        keywordValues.keys +
        setOf(
            "opacity",
            "fill-opacity",
            "stroke-opacity",
            "stroke-dashoffset",
            "stroke-dasharray",
            "stroke-width",
            "font-size",
            "transform",
            "stop-opacity",
            "letter-spacing",
        )
internal val inherited = setOf("fill", "stroke", "color", "visibility", "fill-opacity", "stroke-opacity", "stroke-width", "stroke-dasharray", "stroke-dashoffset", "font-size", "letter-spacing")
internal val transforms = setOf("rotate", "scale", "translate", "skewX", "skewY", "matrix")
private val translateAxis = Regex("""translate([XY])\(([-+.\d]+)\)""")
private val transformList = Regex("""(?:[A-Za-z]+\([0-9.,+\s-]+\)\s*)+""")

private fun escapeAttribute(value: String): String = buildString(value.length) {
    for (c in value) {
        when (c) {
            '&' -> append("&amp;")
            '"' -> append("&quot;")
            '<' -> append("&lt;")
            else -> append(c)
        }
    }
}

internal fun normalizeSvgTransform(raw: String): String? = normalizeValue("transform", raw)

private fun normalizeValue(property: String, raw: String, alpha: Boolean = false): String? {
    if (property in colors) {
        val argb = parseSvgColor(raw) ?: return null
        val channels = "${argb ushr 16 and 255},${argb ushr 8 and 255},${argb and 255}"
        return if (alpha) "rgba($channels,${(argb ushr 24) / 255f})" else "rgb($channels)"
    }
    val value = raw.trim().replace("px", "")
    if (property.endsWith("opacity") && value.endsWith('%')) {
        val percent = value.dropLast(1).toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        return (percent / 100f).toString()
    }
    if (property == "transform") {
        val normalized =
            translateAxis.replace(value.replace("deg", "").replace(transformSeparator, " ")) { m ->
                val n = m.groupValues[2]
                if (m.groupValues[1] == "X") "translate($n 0)" else "translate(0 $n)"
            }
        if (
            !normalized.matches(transformList) ||
                transformName.findAll(normalized).any { it.value !in transforms }
        )
            return null
        return normalized
    }
    if (value.any { it !in "0123456789+-., eE%" }) return null
    return if (property == "font-size" && !value.endsWith('%')) "${value}px" else value
}

private data class NumericValue(val parts: List<String>, val numbers: List<Float>)

private fun numericValue(value: String): NumericValue? {
    val parts = mutableListOf<String>()
    val numbers = mutableListOf<Float>()
    var start = 0
    for (match in numeric.findAll(value)) {
        if (numbers.size == 64) return null
        numbers.add(match.value.toFloatOrNull()?.takeIf { it in -1e7f..1e7f } ?: return null)
        parts.add(value.substring(start, match.range.first))
        start = match.range.last + 1
    }
    if (numbers.isEmpty()) return null
    parts.add(value.substring(start))
    return NumericValue(parts, numbers)
}

private val transformSeparator = Regex("""[,\s]+""")

/** Only like units and argument lists can be added without resolving a viewport or font. */
internal fun addSvgValues(property: String, start: String, delta: String): String? {
    if (property in colors || property in keywordValues || property == "d") return null
    val a = numericValue(normalizeValue(property, start) ?: return null) ?: return null
    val b = numericValue(normalizeValue(property, delta) ?: return null) ?: return null
    if (a.parts != b.parts) return null
    return buildString {
        for (i in a.numbers.indices) append(a.parts[i]).append(a.numbers[i] + b.numbers[i])
        append(a.parts.last())
    }
}
private val transformName = Regex("[A-Za-z]+(?=\\()")

private fun transformIdentity(parts: List<String>): List<Float>? {
    // A missing transform can share a frame template only when its identity is unambiguous.
    var operation = ""
    var argument = 0
    return List(parts.lastIndex) { i ->
        val next = transformName.find(parts[i])?.value
        if (next != null) {
            operation = next
            argument = 0
        }
        val initial = when (operation) {
            "translate", "rotate", "skewX", "skewY" -> 0f
            "scale" -> 1f
            "matrix" -> if (argument == 0 || argument == 3) 1f else 0f
            else -> return null
        }
        argument++
        initial
    }
}

internal enum class SvgCalculation { Linear, Discrete, Paced, Spline }

private fun pacedFrames(property: String, parts: List<String>, frames: List<Pair<Float, List<Float>>>): List<Pair<Float, List<Float>>>? {
    if (property == "d" || (property == "transform" && parts.first() == "matrix(")) return null
    val distances = DoubleArray(frames.size)
    for (i in 1 until frames.size) {
        val a = frames[i - 1].second
        val b = frames[i].second
        var squares = 0.0
        for (j in a.indices) {
            val delta = (b[j] - a[j]).toDouble()
            if (property == "transform" && parts.first() == "rotate(" && j > 0) {
                if (delta != 0.0) return null
            } else {
                squares += delta * delta
            }
        }
        distances[i] = distances[i - 1] + sqrt(squares)
    }
    val total = distances.last()
    if (total == 0.0) return frames
    return List(frames.size) { i -> (distances[i] / total).toFloat() to frames[i].second }
}

internal fun compileTrack(
    property: String,
    values: List<Pair<Float, String>>,
    clock: SvgTiming,
    fallback: String?,
    hasImplicitIdentity: Boolean,
    lower: SvgTrack?,
    calculation: SvgCalculation,
    easings: List<SvgEasing>?,
    trustedMotion: Boolean,
    normalizedBase: String? = null,
    distance: SvgMotionProgress? = null,
): SvgTrack? {
    if (values.size !in 2..128 || values.first().first != 0f) return null
    if (calculation != SvgCalculation.Discrete && values.last().first != 1f) return null
    val path = property == "d"
    val keywords = keywordValues[property]
    fun translucent(value: String) = parseSvgColor(value)?.let { it ushr 24 != 255 } == true
    val alpha = property in colors && (values.any { translucent(it.second) } ||
        (clock.needsBase && fallback != null && translucent(fallback)))
    var parts: List<String>? = null
    val frames =
        values.map { (time, raw) ->
            if (time !in 0f..1f || raw.length > 1024) return null
            val value = when {
                path || trustedMotion -> raw
                keywords != null -> keywords.indexOf(raw).takeIf { it >= 0 }?.toString() ?: return null
                else -> normalizeValue(property, raw, alpha) ?: return null
            }
            val parsed = numericValue(value) ?: return null
            if (parts != null && parts != parsed.parts) return null
            parts = parsed.parts
            time to parsed.numbers
        }
    val literals = parts ?: return null
    val timed = if (calculation == SvgCalculation.Paced) pacedFrames(property, literals, frames) ?: return null else frames
    val base =
        if (!clock.needsBase && lower == null) null
        else if (hasImplicitIdentity) transformIdentity(literals)
        else fallback?.let {
            val value = if (path) normalizedBase else if (keywords == null) normalizeValue(property, it, alpha) else null
            value?.let(::numericValue)?.takeIf { it.parts == literals }?.numbers
        }
    return SvgTrack(
        clock, literals, timed, property in colors, base,
        fallback?.takeIf { base == null && clock.needsBase }?.let(::escapeAttribute),
        keywords != null || calculation == SvgCalculation.Discrete, easings, path, lower, keywords,
        if (path) svgMorphFlagIndices(values.first().second) else emptySet(),
        distance, trustedMotion && lower != null,
    )
}

internal fun identityFrame(raw: String): String? {
    val value = normalizeValue("transform", raw) ?: return null
    val parts = numericValue(value)?.parts ?: return null
    val identity = transformIdentity(parts) ?: return null
    return buildString(value.length) {
        for (i in identity.indices) append(parts[i]).append(identity[i].toInt())
        append(parts.last())
    }
}
