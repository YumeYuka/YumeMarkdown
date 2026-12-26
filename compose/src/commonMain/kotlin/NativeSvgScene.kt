/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import moe.yumeyuka.markdown.core.SvgLayer
import moe.yumeyuka.markdown.core.SvgScene
import moe.yumeyuka.markdown.core.SvgTrack

/** Prepared foreground commands, in SVG user coordinates. Mutable scratch belongs to one image. */
class NativeSvgScene private constructor(
    private val viewport: Rect,
    private val layers: List<SvgSceneCommand>,
) {
    fun draw(canvas: Canvas, time: Long) {
        canvas.save()
        canvas.clipRect(viewport)
        for (i in layers.indices) layers[i].draw(canvas, time)
        canvas.restore()
    }

    companion object {
        fun prepare(scene: SvgScene): NativeSvgScene? =
            try {
                val shaders = SvgSceneShaders(scene.gradients)
                val box = scene.viewport
                NativeSvgScene(
                    Rect(box.x, box.y, box.x + box.width, box.y + box.height),
                    scene.layers.map { prepareSvgLayer(it, emptyMap(), shaders, root = true) },
                )
            } catch (_: RuntimeException) {
                null
            }
    }
}

// An unspecified layer extent uses the current clip, rather than clipping to a rectangle in a
// possibly rotated or translated local coordinate space.
internal expect fun saveSvgSceneLayer(canvas: Canvas, paint: Paint)

internal class SvgSceneSample(val source: SvgTrack) {
    val values = FloatArray(source.parts.size - 1)
    val parts get() = source.parts
    val color get() = source.color
    fun update(time: Long) = source.sample(time, values)
}

internal class SvgSceneNumber(private val base: Float, private val sample: SvgSceneSample?) {
    val value get() = sample?.values?.get(0) ?: base
    val animated get() = sample != null
}

internal fun svgSceneLength(text: String): Float =
    text.trim().removeSuffix("px").toFloat().also { require(it.isFinite() && kotlin.math.abs(it) <= 1e7f) }

private val emptySvgSceneSamples = emptyArray<SvgSceneSample>()

internal class SvgSceneInput(layer: SvgLayer, inherited: Map<String, String>) {
    val attrs = if (inherited.isEmpty()) layer.attrs else inherited + layer.attrs
    private val samples = layer.animations.takeUnless { it.isEmpty() }?.mapValuesTo(mutableMapOf()) {
        SvgSceneSample(it.value)
    }
    val allSamples = samples?.values?.toTypedArray() ?: emptySvgSceneSamples
    val tag = layer.tag
    val text = layer.text

    fun sample(name: String): SvgSceneSample? = samples?.remove(name)

    fun number(name: String, default: Float = 0f, opacity: Boolean = false): SvgSceneNumber {
        val sample = sample(name)
        if (sample != null) {
            require(!sample.color && sample.values.size == 1)
            return SvgSceneNumber(default, sample)
        }
        val raw = attrs[name]?.trim()
        val value = when {
            raw == null -> default
            opacity && raw.endsWith('%') -> svgSceneLength(raw.dropLast(1)) / 100f
            else -> svgSceneLength(raw)
        }
        return SvgSceneNumber(value, null)
    }

    fun validate() = require(samples.isNullOrEmpty())
}

private val inheritedPresentation = setOf(
    "fill", "stroke", "fill-rule", "fill-opacity", "stroke-opacity", "stroke-width",
    "stroke-linecap", "stroke-linejoin", "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset",
    "font-size", "font-weight", "font-family", "font-style", "font-variant", "text-anchor", "dominant-baseline",
)
private val viewportAttributes = setOf("x", "y", "width", "height", "viewBox", "viewbox", "preserveAspectRatio")
private val maskAttributes = setOf("mask", "hole-cx", "hole-cy", "hole-rx", "hole-ry", "clip-radius")
private val commonAttributes = setOf("style", "id", "class", "role", "transform", "opacity", "version", "focusable")
private val shapeAttributes = mapOf(
    "path" to setOf("d"), "line" to setOf("x1", "y1", "x2", "y2"),
    "rect" to setOf("x", "y", "width", "height", "rx", "ry"),
    "circle" to setOf("cx", "cy", "r"), "ellipse" to setOf("cx", "cy", "rx", "ry"),
    "polyline" to setOf("points"), "polygon" to setOf("points"), "text" to setOf("x", "y"),
    "g" to emptySet(), "svg" to viewportAttributes,
)

private fun prepareSvgLayer(
    layer: SvgLayer,
    inherited: Map<String, String>,
    shaders: SvgSceneShaders,
    root: Boolean = false,
): SvgSceneCommand {
    val geometry = shapeAttributes.getValue(layer.tag)
    require(layer.attrs.keys.all {
        it in geometry || it in inheritedPresentation || it in maskAttributes ||
            it in commonAttributes ||
            it == "xmlns" || it.startsWith("xmlns:") || it.startsWith("aria-") || it.startsWith("data-")
    })
    val input = SvgSceneInput(layer, inherited)
    val transform = prepareSvgSceneTransform(input.sample("transform"), input.attrs["transform"])
    val opacity = input.number("opacity", 1f, opacity = true)
    val group = layer.tag == "g" || layer.tag == "svg"
    val nested = if (layer.tag == "svg" && !root) nestedViewport(input) else null
    val mask = prepareSvgSceneMask(input)
    val content = if (group) {
        val presentation = input.attrs.filterKeys { it in inheritedPresentation }
        val children = layer.children.map { prepareSvgLayer(it, presentation, shaders) }
        // One paint operation cannot overlap itself. Fold outer opacity through single-child
        // groups instead of allocating a viewport-sized compositing layer every frame.
        val isolate = children.size != 1 || children[0].isolateOpacity
        SvgSceneContent(isolateOpacity = isolate) { canvas, time, alpha ->
            for (i in children.indices) children[i].draw(canvas, time, alpha)
        }
    } else {
        require(layer.children.isEmpty())
        prepareSvgSceneShape(input, shaders)
    }
    input.validate()
    return SvgSceneCommand(
        input.allSamples,
        opacity, transform, nested, mask, content,
    )
}

internal fun interface SvgSceneDrawer {
    fun draw(canvas: Canvas, time: Long, alpha: Float)
}

internal class SvgSceneContent(val isolateOpacity: Boolean, val drawer: SvgSceneDrawer)

private class SvgSceneCommand(
    private val samples: Array<SvgSceneSample>,
    private val opacity: SvgSceneNumber,
    private val transform: SvgSceneTransform?,
    private val nested: ((Canvas) -> Boolean)?,
    private val mask: ((Canvas) -> Boolean)?,
    private val content: SvgSceneContent,
) {
    val isolateOpacity get() = content.isolateOpacity
    private val layerPaint = if (content.isolateOpacity && (opacity.animated || opacity.value < 1f)) Paint() else null

    fun draw(canvas: Canvas, time: Long, parentAlpha: Float = 1f) {
        for (i in samples.indices) samples[i].update(time)
        val alpha = opacity.value.coerceIn(0f, 1f) * parentAlpha
        if (alpha == 0f) return
        val save = transform != null || nested != null || mask != null
        if (save) canvas.save()
        if (transform != null) canvas.concat(transform.matrix())
        if (nested?.invoke(canvas) != false && mask?.invoke(canvas) != false) {
            if (layerPaint != null && alpha < 1f) {
                layerPaint.alpha = alpha
                saveSvgSceneLayer(canvas, layerPaint)
                content.drawer.draw(canvas, time, 1f)
                canvas.restore()
            } else {
                content.drawer.draw(canvas, time, alpha)
            }
        }
        if (save) canvas.restore()
    }
}

private fun nestedViewport(input: SvgSceneInput): (Canvas) -> Boolean {
    val x = input.number("x")
    val y = input.number("y")
    val width = input.attrs.getValue("width").let(::svgSceneLength)
    val height = input.attrs.getValue("height").let(::svgSceneLength)
    val box = input.attrs["viewBox"] ?: input.attrs["viewbox"]
    if (box != null) {
        val coordinates = svgSceneNumbers(box)
        require(coordinates.contentEquals(floatArrayOf(0f, 0f, width, height)))
    }
    return { canvas ->
        if (width <= 0f || height <= 0f) false
        else {
            canvas.translate(x.value, y.value)
            canvas.clipRect(0f, 0f, width, height)
            true
        }
    }
}

private fun prepareSvgSceneMask(input: SvgSceneInput): ((Canvas) -> Boolean)? {
    val reveal = input.number("clipWidth")
    val attrs = input.attrs
    if (reveal.animated) {
        require(input.tag == "rect")
        val radius = attrs.getValue("clip-radius").let(::svgSceneLength)
        val bottom = (attrs["height"]?.let(::svgSceneLength) ?: 0f) +
            (attrs["y"]?.let(::svgSceneLength) ?: 0f)
        val path = if (radius > 0f) Path() else null
        return { canvas ->
            val width = reveal.value
            if (width <= 0f || bottom <= 0f) false
            else {
                if (path == null) canvas.clipRect(0f, 0f, width, bottom)
                else {
                    val r = CornerRadius(minOf(radius, width / 2f), minOf(radius, bottom / 2f))
                    path.rewind()
                    path.addRoundRect(RoundRect(Rect(0f, 0f, width, bottom), r))
                    canvas.clipPath(path)
                }
                true
            }
        }
    }
    if ("hole-cx" !in attrs) {
        require(attrs["mask"] == null)
        return null
    }
    val cx = attrs.getValue("hole-cx").let(::svgSceneLength)
    val cy = attrs.getValue("hole-cy").let(::svgSceneLength)
    val rx = attrs.getValue("hole-rx").let(::svgSceneLength)
    val ry = attrs.getValue("hole-ry").let(::svgSceneLength)
    val hole = Path().apply { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }
    return { canvas ->
        // Difference maps to Region.Op.DIFFERENCE even on Android API 24–25.
        canvas.clipPath(hole, ClipOp.Difference)
        true
    }
}
