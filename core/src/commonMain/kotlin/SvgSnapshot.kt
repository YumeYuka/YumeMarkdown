/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element

private val finalProperties =
    setOf(
        "opacity",
        "fill-opacity",
        "stroke-opacity",
        "stroke-dashoffset",
        "stroke-dasharray",
        "font-size",
        "visibility",
        "fill",
        "stroke",
        "width",
        "height",
        "transform",
    )
internal val variablePresentationAttributes = setOf(
    "fill", "stroke", "color", "opacity", "fill-opacity", "stroke-opacity", "stroke-width",
    "stop-color", "stop-opacity", "font-size", "font-family", "font-style", "font-weight", "letter-spacing",
)
private val cssVariable = Regex("""var\(\s*(--[\w-]+)\s*(?:,\s*([^()]*(?:\([^()]*\)[^()]*)?))?\)""")
private val fontShorthand = Regex(
    """((?:(?:italic|oblique|normal|bold|[1-9]00|small-caps)\s+){0,4})(\d*\.?\d+(?:px|pt|pc|in|cm|mm|q|em|rem|%))(?:\s*/\s*(?:normal|\d*\.?\d+(?:px|pt|em|rem|%)?))?\s+(.+)""",
    RegexOption.IGNORE_CASE,
)
private val cssTranslate = Regex("""translate\((-?[0-9.]+)px,\s*(-?[0-9.]+)px\)""")
private val cssRotation = Regex("""rotate\((-?[0-9.]+)deg\)""")

/** Resolve the visible state of entrance effects before handing the sanitized tree to resvg. */
internal fun nativeSvgSnapshot(root: Element): String {
    val rules = root.getElementsByTag("style").flatMap { svgCssBlocks(it.wholeText()).toList() }
    val variables = mutableMapOf<String, String>()
    val ends = mutableMapOf<String, Map<String, String>>()
    for ((selector, body) in rules) {
        if (selector == ":root" || selector == "svg")
            variables.putAll(body.properties().filterKeys { it.startsWith("--") })
        if (!selector.startsWith("@keyframes ")) continue
        for ((times, frame) in svgCssBlocks(body)) {
            if (times.split(',').none { it.trim() in setOf("to", "100%") }) continue
            ends[selector.substringAfter(' ')] =
                frame.properties().filter { (key, value) ->
                    key in finalProperties && !value.contains("calc(")
                }
        }
    }
    variables.putAll(root.attr("style").properties().filterKeys { it.startsWith("--") })
    // Bound repeated substitutions even when many rules reference the same keyframe or variable.
    var budget = 1_000_000
    val scoped = mutableMapOf<Element, Map<String, String>>()
    fun inherited(element: Element?, name: String): String? {
        var parent = element?.parent()
        while (parent != null && parent !== root && budget > 0) {
            budget--
            scoped[parent]?.get(name)?.let { return it }
            parent = parent.parent()
        }
        return variables[name]
    }
    fun substitute(value: String, local: Map<String, String>, element: Element? = null): String {
        var current = value
        repeat(8) {
            if ("var(" !in current || budget <= 0) return current
            val next = cssVariable.replace(current) { match ->
                val name = match.groupValues[1]
                val replacement = local[name] ?: inherited(element, name) ?: match.groups[2]?.value?.trim()
                    ?: return@replace match.value
                budget -= replacement.length
                if (budget < 0) match.value else replacement
            }
            if (next == current || ';' in next || !isSafeSvgPresentationValue(next)) return current
            current = next
        }
        return current
    }
    fun declarations(body: String, element: Element? = null): MutableMap<String, String> {
        if ("var(" !in body) return body.properties()
        val local = body.properties()
        // Resolve before expanding font so later longhands still override the shorthand.
        return body.properties { substitute(it, local, element) }
    }
    fun resolve(props: MutableMap<String, String>, element: Element? = null): String {
        val animation = props["animation-name"] ?: props["animation"]
        val end = animation?.split(' ')?.firstNotNullOfOrNull { ends[it] }
        if (end != null)
            for ((name, value) in end) {
                budget -= value.length
                if (budget >= 0) props[name] = substitute(value, props, element)
            }
        props.keys.removeAll { it.startsWith("animation") || it.startsWith("--") }
        props["transform"]?.let { transform ->
            props["transform"] = cssTranslate.replace(transform, "translate($1 $2)")
        }
        props["transform"]?.let {
            cssRotation.matchEntire(it)?.let { match ->
                val pivot = props.remove("transform-origin")?.replace("px", "").orEmpty()
                props["transform"] = "rotate(${match.groupValues[1]} $pivot)"
            }
        }
        return props.entries.joinToString("; ") { (key, value) ->
            "$key: $value"
        }
    }
    val textStyles = rules.filter { it.first.startsWith('.') }
        .associate { it.first.drop(1) to declarations(it.second) }
    for (element in root.getAllElements()) {
        val inline = if (element.hasAttr("style")) declarations(element.attr("style"), element) else null
        if (inline != null && inline.keys.any { it.startsWith("--") }) {
            scoped[element] = inline.filterKeys { it.startsWith("--") }
        }
        for (attr in element.attributes()) {
            if (attr.key in variablePresentationAttributes && "var(" in attr.value) {
                element.attr(attr.key, substitute(attr.value, inline.orEmpty(), element))
            }
        }
        when (element.normalName()) {
            "style" -> {
                val css =
                    svgCssBlocks(element.wholeText())
                        .filterNot { it.first.startsWith('@') && it.first != "@font-face" }
                        .mapNotNull { (selector, body) ->
                            if (selector == "@font-face") return@mapNotNull "$selector {$body}"
                            val style = resolve(declarations(body))
                            if (style.isBlank()) null
                            else (if (selector == ":root") "svg" else selector) + " {$style}"
                        }.joinToString("\n")
                if (css.isBlank()) element.remove() else element.text(css)
            }
            "animate",
            "animatetransform",
            "animatemotion",
            "set" -> element.remove()
            "foreignobject" -> {
                element.getElementsByTag("style").remove()
                val text = element.text().trim().take(1024)
                if (text.isEmpty()) element.remove()
                else {
                    val height = element.attr("height").removeSuffix("px").toFloatOrNull() ?: 32f
                    val y = element.attr("y").removeSuffix("px").toFloatOrNull() ?: 0f
                    val child = element.children().firstOrNull()
                    val style = inline ?: mutableMapOf()
                    element.removeAttr("style")
                    if (child != null) {
                        for (cls in child.classNames()) {
                            if (budget <= 0) break
                            val rule = textStyles[cls] ?: continue
                            budget -= rule.values.sumOf { it.length }
                            if (budget < 0) break
                            style.putAll(rule)
                        }
                        style.putAll(declarations(child.attr("style"), child))
                    }
                    val width = element.attr("width").removeSuffix("px").toFloatOrNull()
                    val align = style["text-align"]
                    if ((align == "center" || align == "right") && width != null) {
                        val x = element.attr("x").removeSuffix("px").toFloatOrNull() ?: 0f
                        val offset = if (align == "center") width / 2 else width
                        element.attr("x", (x + offset).toString()).attr("text-anchor", if (align == "center") "middle" else "end")
                    }
                    child
                        ?.className()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { element.attr("class", it) }
                    for (name in listOf("font-family", "font-size", "font-style", "font-weight", "letter-spacing")) {
                        style[name]?.let { element.attr(name, it) }
                    }
                    if (!element.hasAttr("font-family")) element.attr("font-family", "sans-serif")
                    element
                        .tagName("text")
                        .attr("y", (y + height * .66f).toString())
                        .attr("fill", style["color"] ?: "black")
                        .text(text)
                }
            }
            else ->
                if (inline != null) element.attr("style", resolve(inline, element))
        }
    }
    return root.outerHtml()
}

internal fun String.properties(resolve: (String) -> String = { it }): MutableMap<String, String> {
    val props = linkedMapOf<String, String>()
    for (declaration in splitSvgDeclarations(this)) {
        val colon = declaration.indexOf(':')
        if (colon < 0) continue
        val name = declaration.substring(0, colon).trim()
        val raw = declaration.substring(colon + 1).trim()
        val value = if (name.startsWith("--")) raw else resolve(raw)
        if (name == "font" && props.applySvgFont(value)) continue
        props[name] = value
    }
    return props
}

/** Expand in source order so a later longhand wins, and a later shorthand resets it. */
private fun MutableMap<String, String>.applySvgFont(value: String): Boolean {
    val (modifiers, size, family) = fontShorthand.matchEntire(value)?.destructured ?: return false
    val tokens = modifiers.lowercase().split(' ')
    this["font-style"] = tokens.firstOrNull { it == "italic" || it == "oblique" } ?: "normal"
    this["font-weight"] = tokens.firstOrNull { it == "bold" || it.toIntOrNull() != null } ?: "normal"
    this["font-variant"] = if ("small-caps" in tokens) "small-caps" else "normal"
    this["font-size"] = size.lowercase()
    this["font-family"] = family.substringAfterLast(',').trim().lowercase().takeIf {
        it == "sans-serif" || it == "serif" || it == "monospace"
    } ?: family
    return true
}
