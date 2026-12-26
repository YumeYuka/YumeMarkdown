/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import moe.yumeyuka.markdown.core.SvgViewBox
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Data
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGResourceProvider

internal actual fun renderNativeSvg(
    markup: String,
    pixels: SvgPixelSize,
    dimensions: Pair<Float, Float>,
    sampledGeometry: Boolean,
): ImageBitmap? {
    val (width, height) = dimensions
    val scale = maxOf(pixels.width / width, pixels.height / height)
    return withSkiaSvg(prepareSkiaSvg(markup, sampledGeometry, scale), width, height) { dom ->
        val bitmap = Bitmap()
        var retained = false
        try {
            if (!bitmap.allocN32Pixels(pixels.width, pixels.height)) return@withSkiaSvg null
            Canvas(bitmap).use { canvas ->
                canvas.clear(0)
                canvas.scale(pixels.width / width, pixels.height / height)
                dom.render(canvas)
            }
            val image = bitmap.setImmutable().asComposeImageBitmap()
            retained = true
            image
        } finally {
            if (!retained) bitmap.close()
        }
    }
}

// Only data URIs are decoded. This provider never reads files or fetches URLs.
private val svgDataImages by lazy { SVGResourceProvider.makeDataURI() }

internal fun <T> withSkiaSvg(
    svg: SkiaSvgMarkup,
    width: Float,
    height: Float,
    render: (SVGDOM) -> T,
): T? = Data.makeFromBytes(svg.markup.encodeToByteArray()).use { data ->
    svg.withFontManager { fonts ->
        SVGDOM.Builder().use build@{ builder ->
            val dom = builder.setFontManager(fonts).setResourceProvider(svgDataImages)
                .buildFromData(data) ?: return@build null
            dom.use {
                it.setContainerSize(width, height)
                render(it)
            }
        }
    }
}

internal actual fun createSvgGridDisplay(box: SvgViewBox): SvgGridDisplay? {
    if (box.width > 2048 || box.height > 2048) return null
    return object : SvgGridDisplay {
        private var picture: Picture? = null

        override fun draw(canvas: ComposeCanvas, dirty: Boolean, record: (ComposeCanvas) -> Unit) {
            val current = picture
            val commands = if (current == null || dirty) {
                PictureRecorder().use { recorder ->
                    val recording = recorder.beginRecording(box.x, box.y, box.x + box.width, box.y + box.height)
                    record(recording.asComposeCanvas())
                    recorder.finishRecordingAsPicture()
                }.also {
                    current?.close()
                    picture = it
                }
            } else current
            canvas.skiaCanvas.drawPicture(commands)
        }

        override fun close() {
            picture?.close()
            picture = null
        }
    }
}

@Composable
internal actual fun rememberSvgTypingPainter(lineCount: Int): SvgTypingPainter {
    val measurer = rememberTextMeasurer(cacheSize = lineCount)
    return remember(measurer) {
        SvgTypingPainter { scope, line, scale, start, width, centerY ->
            with(scope) {
                val layout = measurer.measure(
                    line.text,
                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = (line.size * scale).toSp()),
                    softWrap = false,
                    maxLines = 1,
                )
                val x = start + if (line.centered) (width - layout.size.width) / 2 else 0f
                drawText(layout, color = Color(line.color), topLeft = Offset(x, centerY - layout.size.height / 2f))
            }
        }
    }
}
