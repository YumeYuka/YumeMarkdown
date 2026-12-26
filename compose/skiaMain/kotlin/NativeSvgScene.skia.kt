/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.skiaCanvas
import kotlin.math.roundToInt
import moe.yumeyuka.markdown.core.SvgLayer
import moe.yumeyuka.markdown.core.SvgScene
import moe.yumeyuka.markdown.core.SvgTrack
import moe.yumeyuka.markdown.core.SvgViewBox

actual class NativeSvgScene private constructor(
    private val box: SvgViewBox,
    private val layers: List<SkiaSvgLayer>,
) {
    actual fun draw(canvas: Canvas, time: Long) {
        val markup = buildString {
            append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"")
            append(box.x).append(' ').append(box.y).append(' ').append(box.width).append(' ').append(box.height)
            append("\">")
            for (layer in layers) layer.appendTo(this, time)
            append("</svg>")
        }
        canvas.save()
        try {
            canvas.translate(box.x, box.y)
            withSkiaSvg(SkiaSvgMarkup(markup), box.width, box.height) { it.render(canvas.skiaCanvas) }
        } finally {
            canvas.restore()
        }
    }

    actual companion object {
        actual fun prepare(scene: SvgScene): NativeSvgScene? {
            var id = 0
            fun compile(layer: SvgLayer, root: Boolean): SkiaSvgLayer = SkiaSvgLayer(
                layer,
                root,
                "ym-scene-clip-${id++}",
                layer.children.map { compile(it, false) },
            )
            return NativeSvgScene(scene.viewport, scene.layers.map { compile(it, true) })
        }
    }
}

private val internalAttributes = setOf(
    "style", "class", "id", "xmlns", "xmlns:xlink", "mask", "clip-path", "clip-radius",
    "hole-cx", "hole-cy", "hole-rx", "hole-ry",
)
private val viewportAttributes = setOf("x", "y", "width", "height", "viewBox", "preserveAspectRatio")

private class SkiaSvgLayer(
    layer: SvgLayer,
    root: Boolean,
    private val clipId: String,
    private val children: List<SkiaSvgLayer>,
) {
    private val tag = if (root && layer.tag == "svg") "g" else layer.tag
    private val attributes = buildString {
        for ((key, value) in layer.attrs) {
            if (key !in internalAttributes && key !in layer.animations && !(root && key in viewportAttributes))
                appendAttribute(key, value)
        }
    }
    private val text = buildString { appendEscapedXml(layer.text) }
    private val curves = layer.animations.mapValues { SampledAttribute(it.value) }
    private val width = curves["clipWidth"]
    private val clipHeight = (layer.attrs["y"].numericLength() ?: 0f) + (layer.attrs["height"].numericLength() ?: 0f)
    private val clipRadius = layer.attrs["clip-radius"].numericLength() ?: 0f
    private val hole = buildString {
        val cx = layer.attrs["hole-cx"].numericLength() ?: return@buildString
        val cy = layer.attrs["hole-cy"].numericLength() ?: return@buildString
        val rx = layer.attrs["hole-rx"].numericLength() ?: return@buildString
        val ry = layer.attrs["hole-ry"].numericLength() ?: return@buildString
        append("<path clip-rule=\"evenodd\" d=\"M -1e9 -1e9 H 1e9 V 1e9 H -1e9 Z M ")
        append(cx - rx).append(' ').append(cy).append(" a ").append(rx).append(' ').append(ry)
        append(" 0 1 0 ").append(2 * rx).append(" 0 a ").append(rx).append(' ').append(ry)
        append(" 0 1 0 ").append(-2 * rx).append(" 0 Z\"/>")
    }

    fun appendTo(out: StringBuilder, time: Long) {
        with(out) {
            val clip = width != null || hole.isNotEmpty()
            if (clip) {
                append("<defs><clipPath id=\"").append(clipId).append("\">")
                if (width != null) {
                    append("<rect width=\"")
                    width.appendTo(this, time)
                    append("\" height=\"").append(clipHeight).append("\" rx=\"").append(clipRadius).append("\"/>")
                } else append(hole)
                append("</clipPath></defs>")
            }
            append('<').append(tag).append(attributes)
            if (clip) append(" clip-path=\"url(#").append(clipId).append(")\"")
            for ((name, sample) in curves) {
                if (name == "clipWidth") continue
                append(' ').append(name).append("=\"")
                sample.appendTo(this, time)
                append('"')
            }
            if (text.isEmpty() && children.isEmpty()) append("/>")
            else {
                append('>').append(text)
                for (child in children) child.appendTo(this, time)
                append("</").append(tag).append('>')
            }
        }
    }
}

private fun String?.numericLength() = this?.removeSuffix("px")?.toFloatOrNull()

private class SampledAttribute(private val track: SvgTrack) {
    private val values = FloatArray(track.parts.size - 1)

    fun appendTo(out: StringBuilder, time: Long) {
        track.sample(time.coerceAtLeast(0), values)
        for (i in values.indices) {
            out.append(track.parts[i])
            if (track.color) out.append(values[i].roundToInt().coerceIn(0, 255))
            else out.append(values[i])
        }
        out.append(track.parts.last())
    }
}

private fun StringBuilder.appendAttribute(name: String, value: String) {
    append(' ').append(name).append("=\"")
    appendEscapedXml(value)
    append('"')
}

private fun StringBuilder.appendEscapedXml(text: String) {
    for (ch in text) when (ch) {
        '&' -> append("&amp;")
        '"' -> append("&quot;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        else -> append(ch)
    }
}
