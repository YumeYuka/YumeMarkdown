/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import moe.yumeyuka.markdown.core.MermaidDiagram.Marker
import moe.yumeyuka.markdown.core.MermaidDiagram.Shape

internal fun Shape.nodeSize(text: IntSize, unit: Float): Size {
    val width = text.width.toFloat()
    val height = text.height.toFloat()
    return when (this) {
        Shape.CIRCLE, Shape.DOUBLE_CIRCLE -> {
            val diameter = Offset(width, height).getDistance() + unit * if (this == Shape.CIRCLE) 20 else 30
            Size(diameter, diameter)
        }
        Shape.DECISION -> Size(width * 2 + unit * 24, height * 2 + unit * 20)
        Shape.STADIUM -> Size(width + height + unit * 24, height + unit * 20)
        Shape.DATABASE -> Size(width + unit * 32, height + unit * 34)
        Shape.ROUND, Shape.BOX -> Size(width + unit * 32, height + unit * 20)
        else -> Size(width + unit * 48, height + unit * 20)
    }
}

/** Distance to the boundary along a horizontal ray from the label center. */
internal fun Shape.sideInset(left: Boolean, unit: Float): Float = when (this) {
    Shape.PARALLELOGRAM, Shape.PARALLELOGRAM_ALT, Shape.TRAPEZOID, Shape.TRAPEZOID_ALT -> 6 * unit
    Shape.ASYMMETRIC -> if (left) 12 * unit else 0f
    else -> 0f
}

internal fun DrawScope.drawMermaidNode(shape: Shape, center: Offset, box: Size, palette: HtmlPalette) {
    val fill = palette.codeBackground
    val ink = palette.link
    val stroke = Stroke(density * 1.5f)
    val w = box.width
    val h = box.height
    val cut = 12 * density
    translate(center.x - w / 2, center.y - h / 2) {
        when (shape) {
            Shape.CIRCLE, Shape.DOUBLE_CIRCLE -> {
                val middle = Offset(w / 2, h / 2)
                drawCircle(fill, w / 2, middle)
                drawCircle(ink, w / 2, middle, style = stroke)
                if (shape == Shape.DOUBLE_CIRCLE) drawCircle(ink, w / 2 - 5 * density, middle, style = stroke)
            }
            Shape.BOX, Shape.ROUND, Shape.STADIUM, Shape.SUBROUTINE -> {
                val radius = CornerRadius(when (shape) {
                    Shape.STADIUM -> h / 2
                    Shape.ROUND -> 9 * density
                    else -> 0f
                })
                drawRoundRect(fill, size = box, cornerRadius = radius)
                drawRoundRect(ink, size = box, cornerRadius = radius, style = stroke)
                if (shape == Shape.SUBROUTINE) {
                    drawLine(ink, Offset(cut, 0f), Offset(cut, h), stroke.width)
                    drawLine(ink, Offset(w - cut, 0f), Offset(w - cut, h), stroke.width)
                }
            }
            Shape.DATABASE -> {
                val ry = 7 * density
                val body = Path().apply {
                    moveTo(0f, ry)
                    cubicTo(0f, -ry / 3, w, -ry / 3, w, ry)
                    lineTo(w, h - ry)
                    cubicTo(w, h + ry / 3, 0f, h + ry / 3, 0f, h - ry)
                    close()
                }
                drawPath(body, fill)
                drawPath(body, ink, style = stroke)
                drawArc(ink, 0f, 180f, false, size = Size(w, ry * 2), style = stroke)
            }
            else -> {
                val path = Path().apply {
                    when (shape) {
                        Shape.DECISION -> {
                            moveTo(0f, h / 2); lineTo(w / 2, 0f); lineTo(w, h / 2); lineTo(w / 2, h)
                        }
                        Shape.HEXAGON -> {
                            moveTo(0f, h / 2); lineTo(cut, 0f); lineTo(w - cut, 0f)
                            lineTo(w, h / 2); lineTo(w - cut, h); lineTo(cut, h)
                        }
                        Shape.ASYMMETRIC -> {
                            moveTo(cut, h / 2); lineTo(0f, 0f); lineTo(w, 0f); lineTo(w, h); lineTo(0f, h)
                        }
                        else -> {
                            val left = if (shape == Shape.PARALLELOGRAM || shape == Shape.TRAPEZOID) cut else 0f
                            val right = if (shape == Shape.PARALLELOGRAM_ALT || shape == Shape.TRAPEZOID) cut else 0f
                            moveTo(left, 0f); lineTo(w - right, 0f)
                            lineTo(w - cut + right, h); lineTo(cut - left, h)
                        }
                    }
                    close()
                }
                drawPath(path, fill)
                drawPath(path, ink, style = stroke)
            }
        }
    }
}

internal fun DrawScope.drawMermaidMarker(marker: Marker, tip: Offset, direction: Offset, width: Float, palette: HtmlPalette) {
    val length = direction * (density * 9)
    val wing = Offset(length.y, -length.x) * .5f
    val color = palette.textSecondary
    when (marker) {
        Marker.NONE -> Unit
        Marker.ARROW -> {
            drawLine(color, tip, tip - length + wing, width)
            drawLine(color, tip, tip - length - wing, width)
        }
        Marker.CROSS -> {
            drawLine(color, tip + wing, tip - length - wing, width)
            drawLine(color, tip - wing, tip - length + wing, width)
        }
        Marker.CIRCLE -> {
            val center = tip - length * .5f
            drawCircle(palette.background, density * 4, center)
            drawCircle(color, density * 4, center, style = Stroke(width))
        }
    }
}
