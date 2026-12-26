/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Matrix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

private val numberToken = Regex("""[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?""")
private val transformToken = Regex("""([A-Za-z]+)\s*\(([^()]*)\)""")
private val separator = Regex("""\s*,?\s*""")

internal fun svgSceneNumbers(raw: String): FloatArray {
    var end = 0
    val numbers = numberToken.findAll(raw).map { match ->
        val gap = raw.substring(end, match.range.first)
        require(if (end == 0) gap.isBlank() else gap.matches(separator))
        if (end != 0 && gap.isEmpty()) require(match.value.first() in "+-.")
        end = match.range.last + 1
        svgSceneLength(match.value)
    }.toList()
    require(raw.substring(end).isBlank())
    return numbers.toFloatArray()
}

internal fun prepareSvgSceneTransform(sample: SvgSceneSample?, raw: String?): SvgSceneTransform? {
    val text = sample?.parts?.joinToString("0") ?: raw?.trim() ?: return null
    if (sample == null && text == "none") return null
    var end = 0
    var count = 0
    val ops = transformToken.findAll(text).map { match ->
        val gap = text.substring(end, match.range.first)
        require(if (end == 0) gap.isBlank() else gap.matches(separator))
        end = match.range.last + 1
        val args = svgSceneNumbers(match.groupValues[2])
        SvgSceneTransformOp(SvgSceneTransformKind.valueOf(match.groupValues[1]), args, count)
            .also { count += args.size }
    }.toList().toTypedArray()
    require(ops.isNotEmpty() && text.substring(end).isBlank())
    if (sample != null) require(!sample.color && count == sample.values.size)
    return SvgSceneTransform(sample, ops)
}

internal enum class SvgSceneTransformKind { translate, scale, rotate, skewX, skewY, matrix }

internal class SvgSceneTransformOp(
    val kind: SvgSceneTransformKind,
    val args: FloatArray,
    val offset: Int,
) {
    init {
        require(when (kind) {
            SvgSceneTransformKind.translate, SvgSceneTransformKind.scale -> args.size in 1..2
            SvgSceneTransformKind.rotate -> args.size == 1 || args.size == 3
            SvgSceneTransformKind.skewX, SvgSceneTransformKind.skewY -> args.size == 1
            SvgSceneTransformKind.matrix -> args.size == 6
        })
    }
}

internal class SvgSceneTransform(
    private val sample: SvgSceneSample?,
    private val ops: Array<SvgSceneTransformOp>,
) {
    private val result = Matrix()

    init {
        if (sample == null) update()
    }

    fun matrix(): Matrix {
        if (sample != null) update()
        return result
    }

    private fun update() {
        var aa = 1f
        var ab = 0f
        var ac = 0f
        var ad = 1f
        var ax = 0f
        var ay = 0f
        for (i in ops.indices) {
            val op = ops[i]
            val v = sample?.values ?: op.args
            val start = if (sample == null) 0 else op.offset
            val first = v[start]
            var a = 1f
            var b = 0f
            var c = 0f
            var d = 1f
            var x = 0f
            var y = 0f
            when (op.kind) {
                SvgSceneTransformKind.translate -> {
                    x = first
                    if (op.args.size == 2) y = v[start + 1]
                }
                SvgSceneTransformKind.scale -> {
                    a = first
                    d = if (op.args.size == 2) v[start + 1] else first
                }
                SvgSceneTransformKind.rotate -> {
                    val angle = first * (PI / 180.0)
                    a = cos(angle).toFloat()
                    b = sin(angle).toFloat()
                    c = -b
                    d = a
                    if (op.args.size == 3) {
                        val px = v[start + 1]
                        val py = v[start + 2]
                        x = px - a * px - c * py
                        y = py - b * px - d * py
                    }
                }
                SvgSceneTransformKind.skewX -> c = tan(first * (PI / 180.0)).toFloat()
                SvgSceneTransformKind.skewY -> b = tan(first * (PI / 180.0)).toFloat()
                SvgSceneTransformKind.matrix -> {
                    a = first
                    b = v[start + 1]
                    c = v[start + 2]
                    d = v[start + 3]
                    x = v[start + 4]
                    y = v[start + 5]
                }
            }
            // SVG appends each operation to the right of the preceding affine transform.
            ax += aa * x + ac * y
            ay += ab * x + ad * y
            val na = aa * a + ac * b
            val nb = ab * a + ad * b
            ac = aa * c + ac * d
            ad = ab * c + ad * d
            aa = na
            ab = nb
        }
        result[0, 0] = aa
        result[0, 1] = ab
        result[1, 0] = ac
        result[1, 1] = ad
        result[3, 0] = ax
        result[3, 1] = ay
    }
}
