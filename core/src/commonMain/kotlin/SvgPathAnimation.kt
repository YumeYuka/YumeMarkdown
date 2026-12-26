/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val MaxPathValueLength = 1024
private const val MaxPathFrames = 128
private const val MaxPathNumbers = 64
private const val MaxPathCommands = 64
private const val MotionLengthSteps = 64
private const val MaxPathNumber = 1e7
private const val MaxMotionReferenceNodes = 1024
private val pathNumber = Regex("""[+-]?(?:[0-9]+\.?[0-9]*|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")
private val motionFragment = Regex("#[-A-Za-z0-9_.:]{1,127}")
private val motionCoordinates = Regex("""[,\s]+""")

/** Sample drawable contours at approximately constant speed in their local coordinates. */
internal fun compileSvgMotionPath(node: Element): List<Pair<Float, String>>? {
    if (
        node.attr("calcMode") !in listOf("", "paced", "linear", "spline", "discrete") ||
            node.attr("accumulate") !in listOf("", "none") ||
            node.attr("additive") !in listOf("", "replace")
    ) return null

    val rotation = node.attr("rotate").trim()
    val auto = rotation == "auto" || rotation == "auto-reverse"
    val angle =
        when {
            rotation == "auto-reverse" -> 180.0
            rotation == "auto" || !node.hasAttr("rotate") -> 0.0
            rotation.length <= MaxPathValueLength && pathNumber.matches(rotation) ->
                rotation.toDoubleOrNull()?.takeIf(::boundedPathNumber) ?: return null
            else -> return null
        }
    val commands = PathReader(motionPathData(node) ?: return null).parse(motion = true) ?: return null
    val segments = ArrayList<MotionSegment>(commands.size - 1)
    var point = commands.first().end()
    var contourStart = point
    var firstDrawableStart: PathPoint? = null
    var curveCount = 0
    var curveWeight = 0.0
    var seams = 0
    for (index in 1..commands.lastIndex) {
        val command = commands[index]
        if (command.kind == 'M') {
            point = command.end()
            contourStart = point
            continue
        }
        val end = if (command.kind == 'Z') contourStart else command.end()
        if (firstDrawableStart == null) firstDrawableStart = point
        val arc =
            if (command.kind == 'A' && point != end && command.args[0] != 0.0 && command.args[1] != 0.0)
                MotionArc.create(point, end, command.args) ?: return null
            else null
        val segment = MotionSegment(point, end, command, arc)
        point = end
        if (!segment.length.isFinite()) return null
        if (segment.length == 0.0) continue
        val previous = segments.lastOrNull()
        if (previous != null && (auto || previous.end != segment.start)) seams++
        segments.add(segment)
        if (segment.curved) {
            curveCount++
            curveWeight += segment.length
            if (!curveWeight.isFinite()) return null
        }
    }
    if (segments.isEmpty()) {
        val transform = motionTransform(firstDrawableStart ?: point, angle)
        return listOf(0f to transform, 1f to transform)
    }

    // Reserve curve interiors and a frame for each possible jump in position or tangent.
    val extra = MaxPathFrames - 1 - segments.size - 2 * curveCount - seams
    if (extra < 0) return null
    val samples = ArrayList<MotionSample>(MaxPathFrames)
    var distance = 0.0
    var lastAngle = angle
    for (segment in segments) {
        val steps =
            if (segment.curved) 3 + (segment.length / curveWeight * extra).toInt().coerceAtMost(29)
            else 1
        var previous = segment.start
        if (samples.isEmpty() || auto || previous != samples.last().point) {
            val heading = if (auto) unwrapAngle(segment.heading(0.0) + angle, lastAngle) else angle
            if (samples.isEmpty() || heading != lastAngle || previous != samples.last().point) {
                samples.add(MotionSample(distance, previous, heading))
                lastAngle = heading
            }
        }
        for (step in 1..steps) {
            val localDistance = if (step == steps) segment.length else segment.length * step / steps
            val t = if (step == steps) 1.0 else segment.parameterAt(localDistance)
            val next = if (step == steps) segment.end else segment.at(t)
            if (auto && segment.curved) lastAngle = unwrapAngle(segment.heading(t, previous, next) + angle, lastAngle)
            samples.add(MotionSample(distance + localDistance, next, lastAngle))
            previous = next
        }
        distance += segment.length
    }

    val frames = ArrayList<Pair<Float, String>>(samples.size)
    for ((index, sample) in samples.withIndex()) {
        var time = (sample.distance / distance).toFloat()
        if (index != 0 && sample.distance == samples[index - 1].distance && time < 1f) {
            // Chrome keeps the incoming position and tangent at the boundary itself. Switch on
            // the next representable time rather than interpolating across a gap or a corner.
            val nextTime = samples.getOrNull(index + 1)?.let { (it.distance / distance).toFloat() } ?: 1f
            time = minOf(Float.fromBits(time.toBits() + 1), nextTime)
        }
        if (!boundedPathNumber(sample.point.x) || !boundedPathNumber(sample.point.y)) return null
        frames.add(time to motionTransform(sample.point, sample.angle))
    }
    return frames
}

private fun motionTransform(point: PathPoint, angle: Double): String =
    "translate(${pathLiteral(point.x)} ${pathLiteral(point.y)}) rotate(${pathLiteral(angle)})"

/** Canonicalize relative coordinates and separators while keeping arc flags integral. */
internal fun normalizeSvgMorph(values: List<String>): List<String>? {
    if (values.size !in 2..MaxPathFrames) return null
    val first = PathReader(values.first()).parse(motion = false) ?: return null
    return values.mapIndexed { index, raw ->
        val path = if (index == 0) first else PathReader(raw).parse(motion = false) ?: return null
        if (first.size != path.size) return null
        buildString {
            for (i in path.indices) {
                val command = path[i]
                val base = first[i]
                if (command.kind != base.kind) return null
                if (i != 0) append(' ')
                append(command.kind)
                for ((j, value) in command.args.withIndex()) {
                    append(' ')
                    if (command.kind == 'A' && j in 3..4) {
                        append(value.toInt())
                    } else {
                        append(pathLiteral(value))
                    }
                }
            }
        }.takeIf { it.length <= MaxPathValueLength } ?: return null
    }
}

/** Numeric slots for the arc flags of a path emitted by [normalizeSvgMorph]. */
internal fun svgMorphFlagIndices(normalized: String): Set<Int> {
    if ('A' !in normalized) return emptySet()
    return buildSet {
        var index = 0
        var arg = 0
        var arc = false
        for (token in normalized.split(' ')) {
            if (token[0] in 'A'..'Z') {
                arc = token[0] == 'A'
                arg = 0
            } else {
                if (arc && arg in 3..4) add(index)
                index++
                arg++
            }
        }
    }
}

private fun boundedPathNumber(value: Double): Boolean = value in -MaxPathNumber..MaxPathNumber

private fun pathLiteral(value: Double): String = if (value == 0.0) "0" else value.toFloat().toString()

private class PathCommand(val kind: Char, val args: DoubleArray) {
    fun end() = PathPoint(args[args.size - 2], args.last())
}

private class PathReader(private val path: String) {
    private var cursor = 0

    fun parse(motion: Boolean): List<PathCommand>? {
        if (path.length !in 1..MaxPathValueLength) return null
        val commands = ArrayList<PathCommand>()
        var repeat: Char? = null
        var x = 0.0
        var y = 0.0
        var startX = 0.0
        var startY = 0.0
        var numbers = 0
        while (true) {
            skipSpace()
            if (cursor == path.length) break
            if (commands.size == MaxPathCommands) return null
            val token = path[cursor]
            val explicit = token in 'A'..'Z' || token in 'a'..'z'
            val command = if (explicit) path[cursor++] else repeat ?: return null
            val kind = command.uppercaseChar()
            if (commands.isEmpty() && kind != 'M') return null
            val arity = when (kind) {
                'M', 'L', 'T' -> 2
                'H', 'V' -> 1
                'C' -> 6
                'S', 'Q' -> 4
                'A' -> 7
                'Z' -> 0
                else -> return null
            }
            // H and V become two-coordinate L commands in the canonical representation.
            numbers += if (arity == 1) 2 else arity
            if (!motion && numbers > MaxPathNumbers) return null
            val relative = command.isLowerCase()
            val args = DoubleArray(if (arity == 1) 2 else arity)
            for (i in 0 until arity) {
                val flag = kind == 'A' && i in 3..4
                val value = readNumber(allowComma = i > 0 || !explicit, flag = flag) ?: return null
                when (kind) {
                    'H' -> {
                        args[0] = if (relative) x + value else value
                        args[1] = y
                    }
                    'V' -> {
                        args[0] = x
                        args[1] = if (relative) y + value else value
                    }
                    'A' -> {
                        if (!motion && i < 2 && value < 0.0) return null
                        args[i] = when {
                            motion && i < 2 -> abs(value)
                            relative && i >= 5 -> value + (if (i == 5) x else y)
                            else -> value
                        }
                    }
                    else -> args[i] = if (relative) value + (if (i % 2 == 0) x else y) else value
                }
            }
            if (args.any { !boundedPathNumber(it) }) return null
            val canonical = when {
                kind == 'H' || kind == 'V' -> PathCommand('L', args)
                motion && (kind == 'S' || kind == 'T') -> {
                    val curve = if (kind == 'S') 'C' else 'Q'
                    val previous = commands.last().takeIf { it.kind == curve }
                    val controlX = previous?.args?.let { 2 * x - it[it.size - 4] } ?: x
                    val controlY = previous?.args?.let { 2 * y - it[it.size - 3] } ?: y
                    PathCommand(curve, doubleArrayOf(controlX, controlY, *args))
                }
                else -> PathCommand(kind, args)
            }
            if (kind == 'Z') {
                x = startX
                y = startY
            } else {
                x = args[args.lastIndex - 1]
                y = args.last()
                if (kind == 'M') {
                    startX = x
                    startY = y
                }
            }
            commands.add(canonical)
            repeat = when (kind) {
                'M' -> if (relative) 'l' else 'L'
                'Z' -> null
                else -> command
            }
        }
        return commands.takeIf { it.isNotEmpty() }
    }

    private fun readNumber(allowComma: Boolean, flag: Boolean): Double? {
        skipSpace()
        if (allowComma && path.getOrNull(cursor) == ',') {
            cursor++
            skipSpace()
        }
        if (flag) {
            val bit = path.getOrNull(cursor)?.takeIf { it == '0' || it == '1' } ?: return null
            cursor++
            return (bit - '0').toDouble()
        }
        val token = pathNumber.matchAt(path, cursor) ?: return null
        cursor = token.range.last + 1
        return token.value.toDoubleOrNull()?.takeIf(::boundedPathNumber)
    }

    private fun skipSpace() {
        while (cursor < path.length && path[cursor] in " \t\r\n") cursor++
    }
}

private fun motionPathData(node: Element): String? {
    if (node.childrenSize() == 0) {
        if (node.hasAttr("path")) return node.attr("path")
        fun pair(raw: String): String? {
            val coords = raw.trim().split(motionCoordinates, limit = 3)
            if (coords.size != 2 || coords.any { !pathNumber.matches(it) }) return null
            return "${coords[0]} ${coords[1]}"
        }
        if (node.hasAttr("values")) {
            val points = node.attr("values").trimEnd(';', ' ').split(';', limit = MaxPathCommands + 1)
            if (points.size !in 2..MaxPathCommands) return null
            return "M" + points.map { pair(it) ?: return null }.joinToString("L")
        }
        val start = pair(node.attr("from").ifBlank { "0 0" }) ?: return null
        return if (node.hasAttr("to")) "M${start}L${pair(node.attr("to")) ?: return null}"
            else "M${start}l${pair(node.attr("by")) ?: return null}"
    }
    if (node.childrenSize() != 1) return null
    val reference = node.child(0)
    if (reference.normalName() != "mpath") return null
    val href = reference.attr("href").ifEmpty { reference.attr("xlink:href") }
    if (href.length !in 2..128 || !motionFragment.matches(href)) return null
    val id = href.substring(1)
    var root: Element? = null
    var ancestor = node.parent()
    for (depth in 1..MaxSvgDepth) {
        val element = ancestor ?: break
        if (element.normalName() == "svg") root = element
        ancestor = element.parent()
    }
    val svg = root ?: return null
    var remaining = MaxMotionReferenceNodes
    fun find(node: Element, depth: Int): Element? {
        if (--remaining < 0 || depth > MaxSvgDepth) return null
        if (node.id() == id) return node
        for (i in 0 until node.childrenSize()) {
            if (remaining <= 0) break
            find(node.child(i), depth + 1)?.let { return it }
        }
        return null
    }
    return find(svg, 0)?.takeIf { it.normalName() == "path" }?.attr("d")
}

private data class PathPoint(val x: Double, val y: Double) {
    fun distanceTo(other: PathPoint) = hypot(other.x - x, other.y - y)
}

private class MotionSegment(
    val start: PathPoint,
    val end: PathPoint,
    command: PathCommand,
    private val arc: MotionArc?,
) {
    private val firstControl = if (command.kind in "CQ") PathPoint(command.args[0], command.args[1]) else null
    private val secondControl = if (command.kind == 'C') PathPoint(command.args[2], command.args[3]) else null
    private val distances =
        if (arc != null ||
            (firstControl != null && (start != end || firstControl != start || (secondControl ?: start) != start))
        ) {
            val table = DoubleArray(MotionLengthSteps + 1)
            var previous = start
            for (i in 1..MotionLengthSteps) {
                val next = if (i == MotionLengthSteps) end else at(i.toDouble() / MotionLengthSteps)
                table[i] = table[i - 1] + previous.distanceTo(next)
                previous = next
            }
            table
        } else null
    val curved = distances != null
    val length = distances?.last() ?: start.distanceTo(end)

    fun parameterAt(distance: Double): Double {
        val table = distances ?: return distance / length
        if (distance <= 0.0) return 0.0
        if (distance >= length) return 1.0
        var lo = 0
        var hi = table.lastIndex
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (table[mid] <= distance) lo = mid else hi = mid
        }
        val f = (distance - table[lo]) / (table[hi] - table[lo])
        return (lo + f) / MotionLengthSteps
    }

    fun at(t: Double): PathPoint {
        if (arc != null) return arc.at(start, t)
        val first = firstControl ?: return end
        val u = 1 - t
        val second = secondControl ?: return PathPoint(
            u * u * start.x + 2 * u * t * first.x + t * t * end.x,
            u * u * start.y + 2 * u * t * first.y + t * t * end.y,
        )
        return PathPoint(
            u * u * u * start.x + 3 * u * u * t * first.x + 3 * u * t * t * second.x + t * t * t * end.x,
            u * u * u * start.y + 3 * u * u * t * first.y + 3 * u * t * t * second.y + t * t * t * end.y,
        )
    }

    fun heading(t: Double, previous: PathPoint = start, next: PathPoint = start): Double {
        if (arc != null) return arc.heading(t)
        val first = firstControl ?: return direction(start, end)
        val second = secondControl
        val u = 1 - t
        fun derivative(a: Double, b: Double, c: Double, d: Double) =
            if (second == null) u * (b - a) + t * (d - b)
            else u * u * (b - a) + 2 * u * t * (c - b) + t * t * (d - c)
        val dx = derivative(start.x, first.x, second?.x ?: 0.0, end.x)
        val dy = derivative(start.y, first.y, second?.y ?: 0.0, end.y)
        if (dx != 0.0 || dy != 0.0) return atan2(dy, dx) * 180 / PI
        return when (t) {
            0.0 -> direction(start, second?.takeIf { it != start } ?: end)
            1.0 -> direction(first.takeIf { it != end } ?: start, end)
            else -> direction(previous, next)
        }
    }

    private fun direction(from: PathPoint, to: PathPoint) = atan2(to.y - from.y, to.x - from.x) * 180 / PI
}

private class MotionArc(
    private val rx: Double,
    private val ry: Double,
    private val cosPhi: Double,
    private val sinPhi: Double,
    private val cosStart: Double,
    private val sinStart: Double,
    private val sweep: Double,
) {
    fun at(start: PathPoint, t: Double): PathPoint {
        val theta = sweep * t
        // Compute the offset from the start directly: a shallow arc may be much smaller
        // than its radius, so subtracting two ellipse points would lose precision.
        val sinHalf = sin(theta / 2)
        val cosMinusOne = -2 * sinHalf * sinHalf
        val sinTheta = sin(theta)
        val x = rx * (cosStart * cosMinusOne - sinStart * sinTheta)
        val y = ry * (sinStart * cosMinusOne + cosStart * sinTheta)
        return PathPoint(start.x + (cosPhi * x - sinPhi * y), start.y + (sinPhi * x + cosPhi * y))
    }

    fun heading(t: Double): Double {
        val theta = sweep * t
        val c = cos(theta)
        val s = sin(theta)
        val sign = if (sweep < 0.0) -1 else 1
        val x = -sign * rx * (sinStart * c + cosStart * s)
        val y = sign * ry * (cosStart * c - sinStart * s)
        return atan2(sinPhi * x + cosPhi * y, cosPhi * x - sinPhi * y) * 180 / PI
    }

    companion object {
        fun create(start: PathPoint, end: PathPoint, args: DoubleArray): MotionArc? {
            val phi = (args[2] % 360) * PI / 180
            val c = cos(phi)
            val s = sin(phi)
            val dx = (start.x - end.x) / 2
            val dy = (start.y - end.y) / 2
            val x = (c * dx + s * dy) / args[0]
            val y = (c * dy - s * dx) / args[1]
            val scale = hypot(x, y)
            if (!scale.isFinite() || scale == 0.0) return null
            // In unit ellipse space, scale is half the chord length. If it exceeds one,
            // enlarge both radii proportionally so the chord becomes a diameter.
            val radiusScale = maxOf(1.0, scale)
            val rx = args[0] * radiusScale
            val ry = args[1] * radiusScale
            if (!rx.isFinite() || !ry.isFinite()) return null
            val chord = minOf(1.0, scale)
            val large = args[3] == 1.0
            val forward = args[4] == 1.0
            val height = sqrt((1 - chord) * (1 + chord)) * if (large == forward) -1 else 1
            val ux = x / scale
            val uy = y / scale
            val small = 2 * asin(chord)
            val sweep = (if (large) 2 * PI - small else small) * if (forward) 1 else -1
            return MotionArc(rx, ry, c, s, ux * chord - uy * height, uy * chord + ux * height, sweep)
        }
    }
}

private data class MotionSample(val distance: Double, val point: PathPoint, val angle: Double)

private fun unwrapAngle(angle: Double, previous: Double): Double {
    val delta = (angle - previous) % 360
    return previous + when {
        delta < -180 -> delta + 360
        delta > 180 -> delta - 360
        else -> delta
    }
}
