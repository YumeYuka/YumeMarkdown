/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Path
import moe.yumeyuka.markdown.core.SvgTrack

/** Morph tracks have an invariant absolute command sequence. Arcs need the full SVG backend. */
internal class AnimatedSvgPath(track: SvgTrack) {
    private val commands = track.parts.joinToString("").filterNot { it.isWhitespace() }

    init {
        require(commands.startsWith('M') && "ZS" !in commands && "ZT" !in commands)
        var count = 0
        for (command in commands) {
            count += when (command) {
                'M', 'L', 'T' -> 2
                'S', 'Q' -> 4
                'C' -> 6
                'Z' -> 0
                else -> throw IllegalArgumentException("Unsupported morph command")
            }
        }
        require(count == track.parts.size - 1)
    }

    fun update(values: FloatArray, path: Path) {
        path.rewind()
        var i = 0
        var controlX = 0f
        var controlY = 0f
        var previous = ' '
        for (command in commands) {
            when (command) {
                'M' -> path.moveTo(values[i++], values[i++])
                'L' -> path.lineTo(values[i++], values[i++])
                'C', 'S' -> {
                    val smooth = previous == 'C' || previous == 'S'
                    val x = if (command == 'C') values[i++] else if (smooth) controlX else values[i - 2]
                    val y = if (command == 'C') values[i++] else if (smooth) controlY else values[i - 1]
                    val x2 = values[i++]
                    val y2 = values[i++]
                    val endX = values[i++]
                    val endY = values[i++]
                    path.cubicTo(x, y, x2, y2, endX, endY)
                    controlX = 2 * endX - x2
                    controlY = 2 * endY - y2
                }
                'Q', 'T' -> {
                    val smooth = previous == 'Q' || previous == 'T'
                    val x = if (command == 'Q') values[i++] else if (smooth) controlX else values[i - 2]
                    val y = if (command == 'Q') values[i++] else if (smooth) controlY else values[i - 1]
                    val endX = values[i++]
                    val endY = values[i++]
                    path.quadraticTo(x, y, endX, endY)
                    controlX = 2 * endX - x
                    controlY = 2 * endY - y
                }
                'Z' -> path.close()
            }
            previous = command
        }
    }
}
