/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import moe.yumeyuka.markdown.core.MermaidDiagram.Direction
import moe.yumeyuka.markdown.core.MermaidDiagram.Edge
import moe.yumeyuka.markdown.core.MermaidDiagram.Marker
import moe.yumeyuka.markdown.core.MermaidDiagram.Node
import moe.yumeyuka.markdown.core.MermaidDiagram.Shape

/** Deliberately rejects unsupported statements rather than drawing a partial diagram. */
data class MermaidDiagram(val direction: Direction, val nodes: List<Node>, val edges: List<Edge>) {
    enum class Direction { LR, RL, TD, BT, SEQUENCE }

    enum class Shape {
        BOX, ROUND, STADIUM, CIRCLE, DOUBLE_CIRCLE, DECISION, HEXAGON, SUBROUTINE, DATABASE,
        ASYMMETRIC, PARALLELOGRAM, PARALLELOGRAM_ALT, TRAPEZOID, TRAPEZOID_ALT,
    }

    enum class Marker { NONE, ARROW, CIRCLE, CROSS }

    data class Group(val id: String, val label: String)

    data class Node(val id: String, val label: String, val shape: Shape, val rank: Int, val group: Group? = null)

    data class Edge(
        val from: String,
        val to: String,
        val label: String,
        val dashed: Boolean,
        val endMarker: Marker,
        val thick: Boolean = false,
        val startMarker: Marker = Marker.NONE,
        val minLength: Int = 1,
        val invisible: Boolean = false,
    )
}

private val graphHeader = Regex("(?:graph|flowchart)(?:\\s+(LR|RL|TD|TB|BT))?")
private const val ID = """[\p{L}\p{N}_]+(?:-[\p{L}\p{N}_]+)*"""
private val graphId = Regex(ID)
private val subgraph = Regex("""subgraph\s+(?:($ID)\s*\[([^\[\]]+)\]|([^\[\]]+))""")
private val reserved = setOf("end", "subgraph", "style", "click", "classDef", "class", "direction", "linkStyle")
private val lineBreak = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private fun String.label() = trim().removeSurrounding("\"").replace(lineBreak, "\n")

private val participant = Regex("participant\\s+($ID)(?:\\s+as\\s+(.+))?")
private val message = Regex("($ID)\\s*(--?>>)\\s*($ID)\\s*:\\s*(.+)")

// Split statements, not punctuation inside quoted node or edge labels.
private fun statements(source: String) = sequence {
    for (raw in source.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("%%")) continue
        var start = 0
        var quoted = false
        for (i in line.indices) {
            if (line[i] == '"') quoted = !quoted
            if (line[i] == ';' && !quoted) {
                val part = line.substring(start, i).trim()
                if (part.isNotEmpty()) yield(part)
                start = i + 1
            }
        }
        if (start < line.length) yield(line.substring(start).trimStart())
    }
}

fun parseMermaidDiagram(source: String): MermaidDiagram? {
    if (source.length > 8192) return null
    val lines = statements(source).iterator()
    if (!lines.hasNext()) return null
    val header = lines.next()
    if (header == "sequenceDiagram") return parseSequence(lines)
    val direction = when (val code = graphHeader.matchEntire(header)?.groupValues?.get(1) ?: return null) {
        "", "TB" -> Direction.TD
        else -> Direction.valueOf(code)
    }
    return FlowchartParser().parse(direction, lines)
}

private fun parseSequence(lines: Iterator<String>): MermaidDiagram? {
    val nodes = linkedMapOf<String, Node>()
    val edges = mutableListOf<Edge>()
    fun add(id: String, label: String = "") {
        if (id !in nodes || label.isNotEmpty()) nodes[id] = Node(id, label.ifEmpty { id }.label(), Shape.BOX, 0)
    }
    for (line in lines) {
        val declaration = participant.matchEntire(line)
        if (declaration != null) add(declaration.groupValues[1], declaration.groupValues[2])
        else {
            val (from, type, to, label) = message.matchEntire(line)?.destructured ?: return null
            if (from == to || label.length > 100) return null
            add(from)
            add(to)
            edges += Edge(from, to, label, type.startsWith("--"), Marker.ARROW)
        }
        if (nodes.size > 32 || edges.size > 48) return null
    }
    if (nodes.isEmpty() || nodes.values.any { it.label.length > 80 }) return null
    return MermaidDiagram(Direction.SEQUENCE, nodes.values.toList(), edges)
}

private data class Delimiters(val open: String, val close: String, val shape: Shape)

// Longest prefix first; the closing slash distinguishes slanted boxes from trapezoids.
private val delimiters = listOf(
    Delimiters("(((", ")))", Shape.DOUBLE_CIRCLE), Delimiters("((", "))", Shape.CIRCLE),
    Delimiters("([", "])", Shape.STADIUM), Delimiters("(", ")", Shape.ROUND),
    Delimiters("[[", "]]", Shape.SUBROUTINE), Delimiters("[(", ")]", Shape.DATABASE),
    Delimiters("[/", "/]", Shape.PARALLELOGRAM), Delimiters("[\\", "\\]", Shape.PARALLELOGRAM_ALT),
    Delimiters("[/", "\\]", Shape.TRAPEZOID), Delimiters("[\\", "/]", Shape.TRAPEZOID_ALT),
    Delimiters("[", "]", Shape.BOX), Delimiters("{{", "}}", Shape.HEXAGON),
    Delimiters("{", "}", Shape.DECISION), Delimiters(">", "]", Shape.ASYMMETRIC),
)

private val directLink = Regex("""([<ox]?)(-{2,}[>ox]|-{3,}|={2,}>|={3,}|-\.+->?|~{3,})""")
private val namedLink = Regex("""(--|==|-\.)\s+("[^"]+"|[^>]+?)\s+(-{2,}>|-{3,}|={2,}>|={3,}|\.+->?)""")
private val pipeLabel = Regex("""\|("[^"]+"|[^|]+)\|""")

private fun marker(c: Char?) = when (c) {
    '<', '>' -> Marker.ARROW
    'o' -> Marker.CIRCLE
    'x' -> Marker.CROSS
    else -> Marker.NONE
}

private class FlowchartParser {
    private val nodes = linkedMapOf<String, Node>()
    private val edges = mutableListOf<Edge>()
    private val groupIds = mutableSetOf<String>()
    private var group: MermaidDiagram.Group? = null
    private var line = ""
    private var cursor = 0

    fun parse(direction: Direction, lines: Iterator<String>): MermaidDiagram? {
        for (statement in lines) {
            if (statement == "end") {
                val current = group ?: return null
                if (nodes.values.none { it.group == current }) return null
                group = null
                continue
            }
            val declaration = subgraph.matchEntire(statement)
            if (declaration != null) {
                val (name, title, plain) = declaration.destructured
                val label = title.ifEmpty { plain }.label()
                val id = name.ifEmpty { label }
                if (group != null || label.isBlank() || label.length > 80 || id in nodes || !groupIds.add(id)) return null
                group = MermaidDiagram.Group(id, label)
                continue
            }
            line = statement
            cursor = 0
            var from = takeNodes() ?: return null
            while (cursor < line.length) from = takeLink(from) ?: return null
        }
        if (group != null || nodes.isEmpty()) return null
        // DFS postorder lets each forward edge contribute once. Keep back edges for the renderer.
        val outgoing = edges.groupBy { it.from }
        val visited = mutableSetOf<String>()
        val order = mutableListOf<String>()
        fun visit(id: String) {
            if (!visited.add(id)) return
            for (edge in outgoing[id].orEmpty()) visit(edge.to)
            order += id
        }
        nodes.keys.forEach(::visit)
        visited.clear()
        for (id in order.asReversed()) {
            visited += id
            val rank = nodes.getValue(id).rank
            for (edge in outgoing[id].orEmpty()) {
                if (edge.to in visited) continue
                val target = nodes.getValue(edge.to)
                if (target.rank < rank + edge.minLength) nodes[edge.to] = target.copy(rank = rank + edge.minLength)
            }
        }
        return MermaidDiagram(direction, nodes.values.toList(), edges)
    }

    private fun advance(count: Int) {
        cursor += count
        while (cursor < line.length && line[cursor].isWhitespace()) cursor++
    }

    private fun takeNodes(): List<String>? {
        val ids = mutableListOf<String>()
        while (true) {
            val id = graphId.matchAt(line, cursor)?.value ?: return null
            if (id in reserved || id in groupIds || ids.size >= 32) return null
            cursor += id.length
            val previous = nodes[id]
            if (previous?.group != null && group != null && group != previous.group) return null
            val owner = previous?.group ?: group
            val shape = delimiters.firstOrNull { line.startsWith(it.open, cursor) }
            if (shape != null) {
                cursor += shape.open.length
                val quoted = line.getOrNull(cursor) == '"'
                val close = when {
                    quoted -> line.indexOf('"', cursor + 1) + 1
                    shape.open == "[/" || shape.open == "[\\" -> line.indexOf(']', cursor) - 1
                    else -> line.indexOf(shape.close, cursor)
                }
                if (close <= cursor) return null
                val matched = if (line.startsWith(shape.close, close)) shape else delimiters.firstOrNull {
                    it.open == shape.open && line.startsWith(it.close, close)
                } ?: return null
                val label = line.substring(cursor, close).label()
                if (label.isBlank() || label.length > 80) return null
                nodes[id] = Node(id, label, matched.shape, 0, owner)
                cursor = close + matched.close.length
            } else if (previous == null) {
                if (id.length > 80) return null
                nodes[id] = Node(id, id, Shape.BOX, 0, owner)
            } else if (owner != previous.group) nodes[id] = previous.copy(group = owner)
            if (nodes.size > 32) return null
            ids += id
            advance(0)
            if (line.getOrNull(cursor) != '&') return ids
            advance(1)
        }
    }

    private fun takeLink(from: List<String>): List<String>? {
        val direct = directLink.matchAt(line, cursor)
        val start: Marker
        val type: String
        val label: String
        if (direct != null) {
            start = marker(direct.groupValues[1].firstOrNull())
            type = direct.groupValues[2]
            advance(direct.value.length)
            val text = pipeLabel.matchAt(line, cursor)
            label = text?.groupValues?.get(1)?.label().orEmpty()
            if (text != null) advance(text.value.length)
        } else {
            val named = namedLink.matchAt(line, cursor) ?: return null
            val (prefix, text, suffix) = named.destructured
            type = if (suffix.startsWith('.')) "-$suffix" else suffix
            if (!type.startsWith(prefix)) return null
            start = Marker.NONE
            label = text.label()
            advance(named.value.length)
        }
        val end = marker(type.last())
        val hidden = type.startsWith('~')
        if (label.length > 100 || hidden && (label.isNotEmpty() || start != Marker.NONE)) return null
        val length = type.length - 2 - if (type.startsWith("-.") && end == Marker.ARROW) 1 else 0
        if (length !in 1..32) return null
        val to = takeNodes() ?: return null
        if (edges.size + from.size * to.size > 48) return null
        for (a in from) for (b in to) {
            edges += Edge(a, b, label, type.startsWith("-."), end, type.startsWith('='), start, length, hidden)
        }
        return to
    }
}
