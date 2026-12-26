/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.MermaidDiagram.Direction
import moe.yumeyuka.markdown.core.MermaidDiagram.Marker
import moe.yumeyuka.markdown.core.parseMermaidDiagram

@Composable
internal fun NativeMermaid(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier,
) {
    val source = element.semantic.mermaid?.source.orEmpty()
    val diagram = remember(source) { parseMermaidDiagram(source) }
    if (diagram == null) {
        NativeHtmlCode(element = element, context = context, modifier = modifier, source = source)
        return
    }
    val palette = context.style.palette
    val density = LocalDensity.current
    val unit = density.density
    val measurer = rememberTextMeasurer()
    val labels =
        remember(diagram, measurer, palette, density) {
            (diagram.nodes.map { it.label } + diagram.edges.map { it.label } +
                diagram.nodes.mapNotNull { it.group?.label })
                .distinct()
                .associateWith {
                    measurer.measure(
                        it,
                        TextStyle(
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        ),
                        constraints = Constraints(maxWidth = (unit * 180).toInt()),
                    )
                }
        }
    val sequence = diagram.direction == Direction.SEQUENCE
    val horizontal = diagram.direction == Direction.LR || diagram.direction == Direction.RL
    val reverse = diagram.direction == Direction.RL || diagram.direction == Direction.BT
    val ranks = diagram.nodes.maxOf { it.rank } + 1
    // Each subgraph gets a band of lanes so that unrelated nodes cannot fall inside its border.
    val bands = diagram.nodes.groupBy { it.group }
    val layers = bands.mapValues { (_, members) -> members.groupBy { it.rank } }
    val laneCounts = layers.mapValues { (_, layer) -> layer.values.maxOf { it.size } }
    val lanes = laneCounts.values.sum()
    val sizes = diagram.nodes.associate { it.id to it.shape.nodeSize(labels.getValue(it.label).size, unit) }
    val width = maxOf(
        sizes.values.maxOf { it.width },
        bands.keys.maxOf { group -> if (group == null) 0f else labels.getValue(group.label).size.width.toFloat() },
    )
    val height = sizes.values.maxOf { it.height }
    val header = bands.keys.maxOf { group ->
        if (group == null) 0f else labels.getValue(group.label).size.height + unit * 8
    }
    val edgeWidth = diagram.edges.maxOfOrNull { labels.getValue(it.label).size.width } ?: 0
    val edgeHeight =
        diagram.edges
            .filter { it.label.isNotEmpty() }
            .maxOfOrNull { labels.getValue(it.label).size.height } ?: 0
    val stepX = when {
        // A message occupies the full distance between lifelines. Branch labels share that space.
        sequence -> maxOf(width + unit * 16, edgeWidth + unit * 20)
        horizontal -> width + edgeWidth + unit * 32
        else -> maxOf(width, edgeWidth.toFloat() * 2) + unit * 32
    }
    val stepY = if (sequence) edgeHeight + unit * 32
        else height + unit * 44 + header * 2 + if (!horizontal) edgeHeight else 0
    val gridWidth = if (horizontal) ranks * stepX else lanes * stepX
    val gridHeight =
        when {
            sequence -> height + (diagram.edges.size + 1) * stepY
            horizontal -> lanes * stepY
            else -> ranks * stepY
        }
    val nodes = diagram.nodes.associateBy { it.id }
    val outer =
        diagram.edges
            .withIndex()
            .filter { (_, edge) ->
                val from = nodes.getValue(edge.from).rank
                val to = nodes.getValue(edge.to).rank
                !sequence && !edge.invisible && (to <= from || diagram.nodes.any { it.rank in (from + 1) until to })
            }
            .map { it.index }
    val track = unit * 18 + if (horizontal) edgeHeight else edgeWidth
    val canvasWidth = gridWidth + if (horizontal) 0f else track * outer.size
    val canvasHeight = gridHeight + if (horizontal) track * outer.size else 0f
    if (canvasWidth > 24000 || canvasHeight > 16000) {
        NativeHtmlCode(element = element, context = context, modifier = modifier, source = source)
        return
    }
    val centers = buildMap {
        var firstLane = 0
        for ((group, layer) in layers) {
            val count = laneCounts.getValue(group)
            for ((level, members) in layer) {
                val rank = (if (reverse) ranks - 1 - level else level) + .5f
                members.forEachIndexed { index, node ->
                    val lane = firstLane + index + .5f + (count - members.size) / 2f
                    put(node.id, when {
                        sequence -> Offset(lane * stepX, height / 2 + unit * 6)
                        horizontal -> Offset(rank * stepX, lane * stepY)
                        else -> Offset(lane * stepX, rank * stepY)
                    })
                }
            }
            firstLane += count
        }
    }
    Box(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier.size(
                    with(density) { canvasWidth.toDp() },
                    with(density) { canvasHeight.toDp() },
                )
                .semantics { contentDescription = source },
        ) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(unit * 5, unit * 4))
            val stroke = unit * 1.5f
            for ((group, members) in bands) {
                if (group == null) continue
                val title = labels.getValue(group.label)
                val pad = unit * 10
                val left = members.minOf { centers.getValue(it.id).x } - width / 2 - pad
                val top = members.minOf { centers.getValue(it.id).y } - height / 2 - pad - header
                val right = members.maxOf { centers.getValue(it.id).x } + width / 2 + pad
                val bottom = members.maxOf { centers.getValue(it.id).y } + height / 2 + pad
                val bounds = Size(right - left, bottom - top)
                val radius = CornerRadius(unit * 6)
                drawRoundRect(palette.codeBackground, Offset(left, top), bounds, radius)
                drawRoundRect(palette.border, Offset(left, top), bounds, radius, style = Stroke(unit))
                drawText(title, topLeft = Offset(left + pad, top + pad))
            }
            for (node in diagram.nodes) {
                val center = centers.getValue(node.id)
                if (sequence)
                    drawLine(
                        palette.textSecondary,
                        center,
                        Offset(center.x, size.height),
                        stroke,
                        pathEffect = dash,
                    )
                drawMermaidNode(node.shape, center, sizes.getValue(node.id), palette)
                val label = labels.getValue(node.label)
                drawText(
                    label,
                    topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f),
                )
            }
            diagram.edges.forEachIndexed { index, edge ->
                if (edge.invisible) return@forEachIndexed
                val from = centers.getValue(edge.from)
                val to = centers.getValue(edge.to)
                val direction =
                    (if (horizontal) Offset(1f, 0f) else Offset(0f, 1f)) *
                        (if (reverse) -1f else 1f)
                val extent = if (horizontal) width / 2 else height / 2
                fun radius(id: String, left: Boolean): Float {
                    val box = sizes.getValue(id)
                    return if (horizontal) box.width / 2 - nodes.getValue(id).shape.sideInset(left, unit)
                    else box.height / 2
                }
                val y = height + (index + 1) * stepY
                val a = if (sequence) Offset(from.x, y) else from + direction * radius(edge.from, reverse)
                val b = if (sequence) Offset(to.x, y) else to - direction * radius(edge.to, !reverse)
                val lane = outer.indexOf(index)
                val gap = extent + 12 * unit
                val start = from + direction * gap
                val end = to - direction * gap
                val points =
                    when {
                        sequence -> listOf(a, b)
                        lane < 0 -> listOf(a, start, end, b)
                        else -> {
                            val offset = (lane + .5f) * track
                            fun outside(p: Offset) =
                                if (horizontal) Offset(p.x, gridHeight + offset)
                                else Offset(gridWidth + offset, p.y)
                            listOf(a, start, outside(start), outside(end), end, b)
                        }
                    }
                val lineWidth = if (edge.thick) stroke * 2 else stroke
                val path =
                    Path().apply {
                        moveTo(a.x, a.y)
                        for (i in 1..points.lastIndex) lineTo(points[i].x, points[i].y)
                    }
                drawPath(
                    path,
                    palette.textSecondary,
                    style = Stroke(lineWidth, pathEffect = if (edge.dashed) dash else null),
                )
                val tangent = if (sequence) (b - a) / (b - a).getDistance() else direction
                if (edge.startMarker != Marker.NONE) drawMermaidMarker(edge.startMarker, a, -tangent, lineWidth, palette)
                if (edge.endMarker != Marker.NONE) drawMermaidMarker(edge.endMarker, b, tangent, lineWidth, palette)
                if (edge.label.isNotEmpty()) {
                    val label = labels.getValue(edge.label)
                    val middle = points.size / 2
                    val pos =
                        (points[middle - 1] + points[middle]) * .5f -
                            Offset(
                                label.size.width / 2f,
                                if (sequence) label.size.height + 4 * unit
                                else label.size.height / 2f,
                            )
                    drawRect(
                        palette.background,
                        pos,
                        Size(label.size.width.toFloat(), label.size.height.toFloat()),
                    )
                    drawText(label, topLeft = pos)
                }
            }
        }
    }
}
