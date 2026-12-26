/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.math.roundToInt

private val cssColors = mapOf(
    "black" to 0x000000, "white" to 0xffffff, "red" to 0xff0000, "green" to 0x008000,
    "blue" to 0x0000ff, "yellow" to 0xffff00, "cyan" to 0x00ffff, "aqua" to 0x00ffff,
    "magenta" to 0xff00ff, "fuchsia" to 0xff00ff, "lime" to 0x00ff00, "maroon" to 0x800000,
    "navy" to 0x000080, "olive" to 0x808000, "purple" to 0x800080, "silver" to 0xc0c0c0,
    "teal" to 0x008080, "gray" to 0x808080, "grey" to 0x808080, "darkgray" to 0xa9a9a9,
    "darkgrey" to 0xa9a9a9, "lightgray" to 0xd3d3d3, "lightgrey" to 0xd3d3d3,
    "orange" to 0xffa500, "pink" to 0xffc0cb, "gold" to 0xffd700, "rebeccapurple" to 0x663399,
    "indigo" to 0x4b0082, "violet" to 0xee82ee, "coral" to 0xff7f50, "tomato" to 0xff6347,
)
private val rgbFunction = Regex("""rgba?\(([^()]*)\)""")
private val rgbSeparator = Regex("""[\s,]+""")

/** A solid sRGB SVG paint as packed ARGB. Paint servers and inherited values require a renderer. */
fun parseSvgColor(raw: String): Int? {
    if (raw.length > 128) return null
    val text = raw.trim().lowercase()
    if (text == "transparent") return 0
    cssColors[text]?.let { return it or 0xff000000.toInt() }
    if (text.startsWith('#')) {
        if (text.length !in listOf(4, 5, 7, 9) || text.drop(1).any { it.digitToIntOrNull(16) == null }) return null
        val n = if (text.length < 6) 1 else 2
        fun channel(i: Int): Int {
            val value = text.substring(i, i + n).toInt(16)
            return if (n == 1) 17 * value else value
        }
        val a = if (text.length == 1 + 4 * n) channel(1 + 3 * n) else 255
        return (a shl 24) or (channel(1) shl 16) or (channel(1 + n) shl 8) or channel(1 + 2 * n)
    }
    val components = rgbFunction.matchEntire(text)?.groupValues?.get(1)?.trim() ?: return null
    val sides = components.split('/', limit = 3)
    if (sides.size > 2) return null
    val values = sides[0].trim().split(rgbSeparator, limit = 5)
    if (values.size != 3 && !(values.size == 4 && sides.size == 1)) return null
    fun byte(value: String, max: Float): Int? {
        val v = value.removeSuffix("%").toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        val scale = if (value.endsWith('%')) 100f else max
        return ((v / scale).coerceIn(0f, 1f) * 255f).roundToInt()
    }
    val r = byte(values[0], 255f) ?: return null
    val g = byte(values[1], 255f) ?: return null
    val b = byte(values[2], 255f) ?: return null
    val alpha = values.getOrNull(3) ?: sides.getOrNull(1)?.trim()
    val a = if (alpha == null) 255 else byte(alpha, 1f) ?: return null
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}
