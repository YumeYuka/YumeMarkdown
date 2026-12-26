/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

private const val MaxPathValueLength = 1024
private const val MaxPathFrames = 128
private const val MaxPathNumbers = 64
private const val MaxPathCommands = 64
private const val MaxPathNumber = 1e7
private const val MaxMotionReferenceNodes = 1024
private val pathNumber = Regex("""[+-]?(?:[0-9]+\.?[0-9]*|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")
private val motionFragment = Regex("#[-A-Za-z0-9_.:]{1,127}")

/** A single drawable contour, sampled at approximately constant speed in its local coordinates. */
internal fun compileSvgMotionPath(node: Element): List<Pair<Float, String>>? {
    if (
        node.attr("calcMode") !in listOf("", "paced") ||
            node.hasAttr("keyPoints") ||
            node.hasAttr("keyTimes") ||
            node.hasAttr("keySplines") ||
            node.hasAttr("href") ||
            node.hasAttr("xlink:href") ||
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
    val start = point
    var curveCount = 0
    var curveWeight = 0.0
    for (index in 1..commands.lastIndex) {
        val command = commands[index]
        val end = if (command.kind == 'Z') start else command.end()
        val segment = MotionSegment(point, end, command)
        point = end
        if (segment.weight == 0.0) continue
        segments.add(segment)
        if (segment.curved) {
            curveCount++
            curveWeight += segment.weight
        }
    }
    if (segments.isEmpty()) return null

    // Reserve endpoints, curve interiors, and one frame for each possible change of tangent.
    val seams = if (auto) segments.lastIndex else 0
    val extra = MaxPathFrames - 1 - segments.size - 2 * curveCount - seams
    if (extra < 0) return null
    val samples = ArrayList<MotionSample>(MaxPathFrames)
    var distance = 0.0
    var lastAngle = angle
    for (segment in segments) {
        val steps =
            if (segment.curved) 3 + (extra * segment.weight / curveWeight).toInt().coerceAtMost(29)
            else 1
        var previous = segment.start
        if (samples.isEmpty() || auto) {
            val heading = if (auto) unwrapAngle(segment.heading(0.0) + angle, lastAngle) else angle
            if (samples.isEmpty() || heading != lastAngle) {
                samples.add(MotionSample(distance, previous, heading))
                lastAngle = heading
            }
        }
        for (step in 1..steps) {
            val t = step.toDouble() / steps
            val next = if (step == steps) segment.end else segment.at(t)
            val length = if (segment.curved) previous.distanceTo(next) else segment.weight
            if (length != 0.0) {
                distance += length
                if (auto && segment.curved) {
                    lastAngle = unwrapAngle(segment.heading(t, previous, next) + angle, lastAngle)
                }
                samples.add(MotionSample(distance, next, lastAngle))
            }
            previous = next
        }
    }
    if (distance == 0.0) return null

    val frames = ArrayList<Pair<Float, String>>(samples.size)
    for ((index, sample) in samples.withIndex()) {
        var time = (sample.distance / distance).toFloat()
        if (index != 0 && sample.distance == samples[index - 1].distance && time < 1f) {
            // Preserve the incoming tangent through the corner; switch to the outgoing tangent
            // at the next representable time instead of rotating along an entire straight edge.
            time = Float.fromBits(time.toBits() + 1)
        }
        if (
            index != samples.lastIndex && (time >= 1f || time <= (frames.lastOrNull()?.first ?: -1f))
        ) continue
        val (x, y) = sample.point
        frames.add(time to "translate(${pathLiteral(x)} ${pathLiteral(y)}) rotate(${pathLiteral(sample.angle)})")
    }
    return frames
}

/** Canonicalize relative coordinates and separators without interpolating path command letters or arc flags. */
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
                        if (value != base.args[j]) return null
                        append(value.toInt())
                    } else {
                        append(pathLiteral(value))
                    }
                }
            }
        }.takeIf { it.length <= MaxPathValueLength } ?: return null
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
            if (motion && (kind in "AST" || (kind == 'M' && commands.isNotEmpty()))) return null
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
                        if (i < 2 && value < 0.0) return null
                        args[i] = if (relative && i >= 5) value + (if (i == 5) x else y) else value
                    }
                    else -> args[i] = if (relative) value + (if (i % 2 == 0) x else y) else value
                }
            }
            if (args.any { !boundedPathNumber(it) }) return null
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
            commands.add(PathCommand(if (kind == 'H' || kind == 'V') 'L' else kind, args))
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
    if (node.childrenSize() == 0) return node.attr("path")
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

private class MotionSegment(val start: PathPoint, val end: PathPoint, command: PathCommand) {
    private val firstControl = if (command.kind in "CQ") PathPoint(command.args[0], command.args[1]) else null
    private val secondControl = if (command.kind == 'C') PathPoint(command.args[2], command.args[3]) else null
    val curved = firstControl != null
    val weight = when {
        firstControl == null -> start.distanceTo(end)
        secondControl == null -> start.distanceTo(firstControl) + firstControl.distanceTo(end)
        else -> start.distanceTo(firstControl) + firstControl.distanceTo(secondControl) + secondControl.distanceTo(end)
    }

    fun at(t: Double): PathPoint {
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

private data class MotionSample(val distance: Double, val point: PathPoint, val angle: Double)

private fun unwrapAngle(angle: Double, previous: Double): Double {
    val delta = (angle - previous) % 360
    return previous + when {
        delta < -180 -> delta + 360
        delta > 180 -> delta - 360
        else -> delta
    }
}
