/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RenderNode
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import com.hashsequence.coilresvg.SvgRenderer
import java.nio.ByteBuffer
import kotlin.math.ceil
import moe.yumeyuka.markdown.core.SvgViewBox

internal actual val useNativeSvgScene: Boolean = true

internal actual fun renderNativeSvg(
    markup: String,
    pixels: SvgPixelSize,
    dimensions: Pair<Float, Float>,
    sampledGeometry: Boolean,
): ImageBitmap? = SvgRenderer.fromData(markup.encodeToByteArray()).use { renderer ->
    // resvg fits the parsed tree to these pixels and returns premultiplied RGBA.
    val result = renderer.render(pixels.width.toUInt(), pixels.height.toUInt())
    Bitmap.createBitmap(pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
        .apply { copyPixelsFromBuffer(ByteBuffer.wrap(result.pixels)) }
        .asImageBitmap()
}

internal actual fun createSvgGridDisplay(box: SvgViewBox): SvgGridDisplay? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || box.width > 2048 || box.height > 2048) return null
    return RenderNodeGridDisplay(box)
}

@RequiresApi(Build.VERSION_CODES.Q)
private class RenderNodeGridDisplay(private val box: SvgViewBox) : SvgGridDisplay {
    private val display = RenderNode("SVG grid").apply {
        setPosition(0, 0, ceil(box.width).toInt(), ceil(box.height).toInt())
        setUseCompositingLayer(true, null)
    }

    override fun draw(canvas: Canvas, dirty: Boolean, record: (Canvas) -> Unit) {
        val native = canvas.nativeCanvas
        if (!native.isHardwareAccelerated) return record(canvas)
        if (dirty || !display.hasDisplayList()) {
            val recording = display.beginRecording()
            try {
                recording.translate(-box.x, -box.y)
                record(Canvas(recording))
            } finally {
                display.endRecording()
            }
        }
        native.translate(box.x, box.y)
        native.drawRenderNode(display)
        native.translate(-box.x, -box.y)
    }

    override fun close() = display.discardDisplayList()
}

@Composable
internal actual fun rememberSvgTypingPainter(lineCount: Int): SvgTypingPainter = remember {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    SvgTypingPainter { scope, line, scale, start, width, centerY ->
        paint.textSize = line.size * scale
        paint.color = line.color
        val x = start + if (line.centered) (width - paint.measureText(line.text)) / 2 else 0f
        val baseline = centerY - (paint.ascent() + paint.descent()) / 2
        scope.drawContext.canvas.nativeCanvas.drawText(line.text, x, baseline, paint)
    }
}
