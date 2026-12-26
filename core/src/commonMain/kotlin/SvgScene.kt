/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element

/** A cacheable static paint prefix followed by commands in document order. */
@ConsistentCopyVisibility
data class SvgScene
internal constructor(
    val background: String,
    val viewport: SvgViewBox,
    val layers: List<SvgLayer>,
    val gradients: Map<String, SvgGradient>,
    val hasBackground: Boolean,
) {
    internal val estimatedBytes =
        background.length * 2 + layers.sumOf { it.estimatedBytes } +
            gradients.values.sumOf { 256 + 48 * it.colors.size }
}

@ConsistentCopyVisibility
data class SvgLayer
internal constructor(
    val tag: String,
    val attrs: Map<String, String>,
    val text: String,
    val animations: Map<String, SvgTrack>,
    val children: List<SvgLayer>,
) {
    internal val estimatedBytes: Int =
        160 +
            text.length * 2 +
            attrs.entries.sumOf { 64 + (it.key.length + it.value.length) * 2 } +
            children.sumOf { it.estimatedBytes }
}

private val drawnTags =
    setOf("svg", "g", "rect", "circle", "ellipse", "line", "polygon", "polyline", "path", "text")
private val nonPaintingTags =
    setOf("defs", "title", "desc", "style", "lineargradient", "radialgradient", "mask", "clippath")
private val simpleRule = Regex("""[.#]?[\w-]+""")
private val rasterEffects = setOf(
    "filter", "clip-path", "mix-blend-mode", "isolation", "marker-start", "marker-mid", "marker-end",
    "paint-order", "vector-effect", "transform-origin", "transform-box",
)
private val sceneProperties =
    setOf(
        "transform",
        "opacity",
        "fill-opacity",
        "stroke-opacity",
        "stroke-width",
        "stroke-dashoffset",
        "font-size",
        "width",
        "height",
        "d",
        "points",
        "x",
        "x1",
        "x2",
        "y1",
        "y2",
        "rx",
        "ry",
        "y",
        "cx",
        "cy",
        "r",
        "fill",
        "stroke",
    )

internal fun compileSvgScene(
    root: Element,
    tracks: Map<Element, Map<String, SvgTrack>>,
    resolvedOrigins: Set<Element>,
): SvgScene? {
    if (tracks.isEmpty() || tracks.values.any { !sceneProperties.containsAll(it.keys) }) return null
    // Percentage tracks need the full SVG coordinate context.
    if (tracks.values.any { props -> props.values.any { it.parts.any { part -> '%' in part } } })
        return null
    val viewport =
        parseSvgViewBox(root.attr("viewBox"))
            ?: SvgViewBox(
                0f,
                0f,
                svgLength(root.attr("width")) ?: return null,
                svgLength(root.attr("height")) ?: return null,
            )
    if (
        root.hasAttr("preserveAspectRatio") &&
            root.attr("preserveAspectRatio") !in listOf("xMidYMid", "xMidYMid meet")
    )
        return null
    // A <use> in the background can reference a subtree lifted out of it.
    if (root.getElementsByTag("use").isNotEmpty()) return null
    val rules = mutableMapOf<String, MutableMap<String, String>>()
    for (style in root.getElementsByTag("style")) {
        for ((selector, body) in svgCssBlocks(style.wholeText())) {
            val props = body.properties()
            if (props.values.any { "!important" in it }) return null
            for (item in selector.split(',')) {
                val key = item.trim()
                if (!key.matches(simpleRule) || key == "stop") return null
                rules.getOrPut(key) { mutableMapOf() }.putAll(props)
            }
        }
    }
    val gradients = mutableMapOf<String, SvgGradient>()
    val definitions = mutableMapOf<String, Element>()
    val masked = mutableMapOf<String, MutableList<Element>>()
    for (node in root.getAllElements()) {
        if (node.hasAttr("mask")) masked.getOrPut(node.attr("mask")) { mutableListOf() }.add(node)
        if (node.normalName() !in nonPaintingTags || node.id().isEmpty()) continue
        if (definitions.put(node.id(), node) != null) return null
    }
    val animated = tracks.toMutableMap()
    val clipRadii = mutableMapOf<Element, String>()
    // A rect mask used as a progress reveal can be clipped directly on Canvas.
    for ((element, curves) in tracks) {
        val mask = element.parent() ?: return null
        if (mask.normalName() != "mask") continue
        if (rules.isNotEmpty() || curves.keys != setOf("width") || !mask.simpleMask() ||
            mask.childrenSize() != 1 || !element.whiteMaskRect()) return null
        val consumers = masked["url(#${mask.id()})"] ?: return null
        if (consumers.size > 128) return null
        for (rect in consumers) {
            if (rect in animated) return null
            clipRadii[rect] = element.revealRadius(rect) ?: return null
            animated[rect] = mapOf("clipWidth" to curves.getValue("width"))
        }
        animated.remove(element)
    }
    // Never lift animated content above a stationary sibling painted later. Keep the entire
    // first moving branch and everything after it together, including nested group effects.
    val branches = mutableSetOf<Element>()
    for (target in animated.keys) {
        var node = target
        while (node.parent() !== root) node = node.parent() ?: return null
        if (node.normalName() in nonPaintingTags) return null
        branches.add(node)
    }
    val foreground = mutableListOf<Element>()
    var hasBackground = false
    var bound = 0
    var remaining = 2048
    fun layer(node: Element): SvgLayer? {
        val tag = node.normalName()
        if (--remaining < 0 || tag !in drawnTags) return null
        val attrs = node.attributes().asList().associateTo(mutableMapOf()) { it.key to it.value }
        rules[tag]?.let(attrs::putAll)
        var classRule: Map<String, String>? = null
        for (name in node.classNames()) {
            val rule = rules[".$name"] ?: continue
            if (classRule != null) return null // Cascade order matters.
            classRule = rule
        }
        classRule?.let(attrs::putAll)
        if (node.id().isNotEmpty()) rules["#${node.id()}"]?.let(attrs::putAll)
        attrs.remove("style")?.let { attrs.putAll(it.properties()) }
        val curves = animated[node].orEmpty()
        if (node in resolvedOrigins) {
            attrs.remove("transform-origin")
            attrs.remove("transform-box")
        }
        if (curves.isNotEmpty()) bound++
        clipRadii[node]?.let { attrs["clip-radius"] = it }
        if ("stroke-dashoffset" in curves && tag !in listOf("circle", "path")) return null
        if ("d" in curves && tag != "path") return null
        if (("rx" in curves || "ry" in curves) && tag != "rect" && tag != "ellipse") return null
        if (tag != "line" && ("x1" in curves || "x2" in curves || "y1" in curves || "y2" in curves))
            return null
        if ("points" in curves && tag !in listOf("polygon", "polyline")) return null
        if (("height" in curves || "width" in curves) && tag != "rect") return null
        if ("font-size" in curves && tag != "text") return null
        if (attrs.keys.any { it in rasterEffects } || attrs["display"] == "none" ||
            attrs["visibility"] == "hidden" || attrs["visibility"] == "collapse") return null
        for ((paint, value) in attrs) {
            if ((paint != "fill" && paint != "stroke") || !value.startsWith("url(")) continue
            val id = value.removePrefix("url(#").removeSuffix(")")
            if (id !in gradients) {
                if (gradients.size >= 64) return null
                gradients[id] = definitions[id]?.sceneGradient() ?: return null
            }
        }
        val mask = attrs.remove("mask")
        if (mask != null && "clipWidth" !in curves) {
            val id = mask.removePrefix("url(#").removeSuffix(")")
            if (rules.isNotEmpty() || curves.isNotEmpty()) return null
            val hole = definitions[id]?.ovalHole(node) ?: return null
            for (key in listOf("cx", "cy", "rx", "ry")) attrs["hole-$key"] = hole.attr(key)
        }
        if (tag == "svg" && node !== root && node.hasAttr("viewBox")) {
            val box = parseSvgViewBox(node.attr("viewBox")) ?: return null
            if (
                box.x != 0f ||
                    box.y != 0f ||
                    svgLength(node.attr("width")) != box.width ||
                    svgLength(node.attr("height")) != box.height
            )
                return null
        }
        val children = mutableListOf<SvgLayer>()
        for (child in node.children()) {
            if (child.normalName() in nonPaintingTags) continue
            if (node === root) {
                if (foreground.isEmpty() && child !in branches) {
                    hasBackground = true
                    continue
                }
                foreground.add(child)
            }
            children.add(layer(child) ?: return null)
        }
        if (tag == "svg" && node === root) {
            if (hasBackground && attrs["opacity"] != null) return null
            attrs.remove("x")
            attrs.remove("y")
        }
        return SvgLayer(tag, attrs, if (tag == "text") node.ownText() else "", curves, children)
    }
    val tree = layer(root) ?: return null
    if (foreground.isEmpty() || bound != animated.size) return null
    for (node in foreground) node.remove()
    return SvgScene(root.outerHtml(), viewport, listOf(tree), gradients, hasBackground)
}
