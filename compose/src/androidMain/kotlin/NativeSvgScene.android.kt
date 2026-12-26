/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.nativePaint

internal actual fun saveSvgSceneLayer(canvas: Canvas, paint: Paint) {
    canvas.nativeCanvas.saveLayer(null, paint.nativePaint)
}

internal actual fun prepareSvgSceneText(input: SvgSceneInput): SvgSceneText? {
    val attrs = input.attrs
    if (attrs["font-variant"]?.let { it != "normal" } == true) return null
    val italic = when (attrs["font-style"]) {
        null, "normal" -> false
        "italic", "oblique" -> true
        else -> return null
    }
    val weight = when (val raw = attrs["font-weight"]) {
        null, "normal" -> 400
        "bold" -> 700
        else -> raw.toIntOrNull()?.takeIf { it in 1..1000 } ?: return null
    }
    val family = attrs["font-family"]?.trim()?.lowercase()
    if (family != null && family !in setOf("sans-serif", "serif", "monospace")) return null
    val align = when (attrs["text-anchor"]) {
        null, "start" -> AndroidPaint.Align.LEFT
        "middle" -> AndroidPaint.Align.CENTER
        "end" -> AndroidPaint.Align.RIGHT
        else -> return null
    }
    val centered = when (attrs["dominant-baseline"]) {
        null, "auto", "alphabetic" -> false
        "middle", "central" -> true
        else -> return null
    }
    val typeface = if (Build.VERSION.SDK_INT >= 28) {
        Typeface.create(Typeface.create(family, Typeface.NORMAL), weight, italic)
    } else {
        val bold = if (weight >= 600) Typeface.BOLD else Typeface.NORMAL
        Typeface.create(family, if (italic) bold or Typeface.ITALIC else bold)
    }
    val x = input.number("x")
    val y = input.number("y")
    val size = input.number("font-size", 16f)
    val text = input.text
    return SvgSceneText { canvas, brush ->
        val px = size.value
        if (px > 0f) {
            val paint = brush.nativePaint
            if (paint.typeface !== typeface) paint.typeface = typeface
            if (paint.textAlign != align) paint.textAlign = align
            if (paint.textSize != px) paint.textSize = px
            val baseline = if (centered) y.value - (paint.ascent() + paint.descent()) / 2f else y.value
            canvas.nativeCanvas.drawText(text, x.value, baseline, paint)
        }
    }
}
