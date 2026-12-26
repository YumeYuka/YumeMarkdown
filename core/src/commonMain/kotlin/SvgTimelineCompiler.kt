/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element

private const val token = "__svg_numeric_track_"
private val marker = Regex("$token([0-9]+)__")
private val simpleSelector = Regex("""[.#]?[\w-]+(?:[.#][\w-]+){0,3}(?:(?:\s+|\s*>\s*)[#.]?[\w-]+(?:[.#][\w-]+){0,3}){0,3}""")
private val selectorTypes = Regex("""(?:^|[\s>])[\w-]+""")
private fun specificity(selector: String) =
    selector.count { it == '#' } * 10000 + selector.count { it == '.' } * 100 + selectorTypes.findAll(selector).count()
private val splineSeparator = Regex("[,\\s]+")
private data class SmilEffect(val node: Element, val target: Element, val clock: SvgTiming)
private val gradientTags = setOf("lineargradient", "radialgradient")

/** Bind tracks before the poster pass removes the CSS/SMIL instructions. No DOM survives parsing. */
internal class SvgTimelineCompiler {
    private data class Binding(val target: Element, val property: String, val css: Boolean)

    private val bindings = linkedMapOf<Binding, SvgTrack>()
    private var remaining = 1_000_000
    private val styles = mutableMapOf<Element, MutableMap<String, String>>()
    private val dynamicTargets = mutableSetOf<Element>()
    private var pathAttempts = 64
    private val resolvedOrigins = mutableSetOf<Element>()

    private fun add(
        binding: Binding,
        values: List<Pair<Float, String>>,
        clock: SvgTiming,
        base: String?,
        calculation: SvgCalculation = SvgCalculation.Linear,
        easings: List<SvgEasing>? = null,
        trustedMotion: Boolean = false,
        normalizedBase: String? = null,
        distance: SvgMotionProgress? = null,
    ) {
        if (bindings.size >= 512 || remaining <= 0) return
        remaining -= values.sumOf { it.second.length } + (base?.length ?: 0) + 64
        if (remaining < 0) return
        val lower = bindings[binding]
        if (lower != null && lower.layers >= 32) return
        val property = binding.property
        val fallback = base ?: if (binding.css) {
            if (property in inherited) "inherit" else "initial"
        } else null
        val track = compileTrack(
            property, values, clock, fallback, property == "transform" && (base == null || base == "none"),
            lower, calculation, easings, trustedMotion, normalizedBase, distance,
        ) ?: return
        remaining -= track.estimatedBytes - (lower?.estimatedBytes ?: 0)
        if (remaining >= 0) bindings[binding] = track
    }

    fun collect(root: Element) {
        val elements = root.getAllElements()
        val rules = root.getElementsByTag("style").flatMap { svgCssBlocks(it.wholeText()).toList() }
        val keys = rules.filter { it.first.startsWith("@keyframes ") }
            .associate { it.first.substringAfter(' ') to it.second }
        var scans = 500_000
        val matches = mutableListOf<Pair<String, Map<String, String>>>()
        for ((selector, body) in rules) {
            if (selector.startsWith('@') || body.length > 4096) continue
            val props = body.properties()
            if (props.keys.none { it in supported || it.startsWith("animation") || it.startsWith("transform-") }) continue
            val declarations = mutableMapOf<String, String>()
            applySvgTimelineDeclarations(declarations, props)
            for (part in selector.split(',')) {
                val simple = part.trim()
                if (simple.length > 128 || !simple.matches(simpleSelector)) continue
                scans -= elements.size
                if (scans < 0) return
                matches.add(simple to declarations)
            }
        }
        for ((selector, declarations) in matches.sortedBy { specificity(it.first) }) {
            for (target in root.select(selector)) {
                remaining -= 16 + declarations.size * 8
                if (remaining < 0) return
                styles.getOrPut(target) { mutableMapOf() }.putAll(declarations)
            }
        }
        for (target in elements) {
            if (!target.hasAttr("style")) continue
            val declarations = target.attr("style").properties()
            remaining -= declarations.size * 8
            if (remaining < 0) return
            applySvgTimelineDeclarations(styles.getOrPut(target) { mutableMapOf() }, declarations)
        }
        val effects = mutableListOf<SmilEffect>()
        val schedule = SvgSmilSchedule(elements)
        for (node in elements) {
            if (styles[node]?.containsKey("animation-name") == true) dynamicTargets.add(node)
            if (node.normalName() !in smilTags) continue
            val target = schedule.target(node) ?: continue
            dynamicTargets.add(target)
            for (clock in schedule.resolve(node)) effects.add(SmilEffect(node, target, clock))
        }
        // SMIL sandwich priority is by interval start, with document order breaking ties.
        val ordered = effects.sortedBy { it.clock.delay }
        for ((node, target, clock) in ordered) {
            if (node.normalName() == "animatemotion") continue
            if (remaining <= 0 || bindings.size >= 512) break
            smil(node, target, styles[target].orEmpty(), clock)
        }
        for (target in elements) {
            if (keys.isEmpty()) break
            val style = styles[target] ?: continue
            for ((name, timing) in svgCssAnimations(style)) {
                val body = keys[name] ?: continue
                remaining -= body.length
                if (remaining < 0 || bindings.size >= 512) return
                css(target, style, body, timing)
            }
        }
        // Motion is a supplemental transform outside the element's animated local matrix.
        for ((node, target, clock) in ordered) {
            if (node.normalName() != "animatemotion") continue
            if (remaining <= 0 || bindings.size >= 512) break
            smil(node, target, styles[target].orEmpty(), clock)
        }
        // resvg needs geometry attributes even for the static poster. Sample after collecting
        // all layers so a later animation never inherits an earlier one's final size.
        var size: FloatArray? = null
        for ((binding, track) in bindings) {
            val (target, property, css) = binding
            if (css || !target.isRectSize(property) || track.end == Long.MAX_VALUE) continue
            if (styles[target]?.containsKey("animation-name") != true) continue
            if (track.parts.size != 2 || track.parts[0].isNotEmpty()) continue
            val unit = track.parts[1]
            if (unit != "" && unit != "%") continue
            if (size == null) size = FloatArray(1)
            track.sample(track.end, size)
            if (size[0].isFinite()) target.attr(property, "${size[0]}$unit")
        }
    }

    private fun Element.isRectSize(property: String) =
        (property == "width" || property == "height") && normalName() == "rect"

    private fun css(target: Element, style: Map<String, String>, body: String, timing: SvgTiming) {
        val frames = mutableMapOf<String, MutableMap<Float, String>>()
        val easingAt = mutableMapOf<Float, SvgEasing>()
        for ((step, rule) in svgCssBlocks(body)) {
            val props = rule.properties()
            val easing = props["animation-timing-function"]?.let(::cssSvgEasing)
            for (position in step.split(',')) {
                val t =
                    when (val s = position.trim()) {
                        "from" -> 0f
                        "to" -> 1f
                        else -> s.removeSuffix("%").toFloatOrNull()?.div(100) ?: continue
                    }
                if (easing != null) easingAt[t] = easing
                for ((key, value) in props) {
                    if (key !in supported) continue
                    remaining -= 24
                    if (remaining < 0) return
                    val base = style[key] ?: target.attr(key)
                    frames.getOrPut(key) { mutableMapOf() }[t] =
                        if (value.startsWith("calc(")) base else value
                }
            }
        }
        for ((property, values) in frames) {
            val base = style[property] ?: underlyingAttribute(target, property)
            if (0f !in values || 1f !in values) {
                val endpoint =
                    if (property == "transform" && (base == null || base == "none"))
                        identityFrame(values.values.first()) ?: continue
                    else base ?: continue
                values.getOrPut(0f) { endpoint }
                values.getOrPut(1f) { endpoint }
            }
            val sorted = values.entries.sortedBy { it.key }
            val easings = if (easingAt.isEmpty()) null else List(sorted.lastIndex) {
                easingAt[sorted[it].key] ?: timing.easing
            }
            if (target.isRectSize(property)) {
                // A unitless zero can interpolate with percentages. Preserve the unit so nested
                // SVG viewports, not the outer document, determine the actual bar length.
                val percent = values.values.any { it.endsWith('%') }
                val zero = if (percent) "0%" else "0"
                val keyframes = sorted.map { (time, value) ->
                    time to if (percent && value.removeSuffix("px").toFloatOrNull() == 0f) zero else value
                }
                add(Binding(target, property, false), keyframes, timing, base ?: zero, easings = easings)
            } else {
                val cssStyle = property !in geometric || property in style || property == "width" || property == "height"
                val binding = Binding(target, property, cssStyle)
                val origin = if (property == "transform" &&
                    ("transform-origin" in style || target.hasAttr("transform-origin") || "transform-box" in style)
                ) svgTransformOrigin(target, style) ?: continue else null
                fun transform(value: String): String = if (origin == null) value else
                    "translate(${origin.first} ${origin.second}) $value translate(${-origin.first} ${-origin.second})"
                val keyframes = sorted.map { it.key to transform(it.value) }
                val fallback = if (base == null || base == "none") base else transform(base)
                add(binding, keyframes, timing, fallback, easings = easings)
                if (origin != null && binding in bindings) resolvedOrigins.add(target)
            }
        }
    }

    private fun smil(node: Element, target: Element, style: Map<String, String>, clock: SvgTiming) {
        val additive = node.attr("additive") == "sum"
        if (node.attr("additive") !in setOf("", "replace", "sum") ||
            node.attr("accumulate") !in setOf("", "none") || node.hasAttr("min")) return
        if (node.normalName() == "animatemotion") {
            if (pathAttempts <= 0) return
            pathAttempts--
            val motion = compileSvgMotionPath(node) ?: return
            val base = style["transform"] ?: target.attr("transform").takeIf { it.isNotEmpty() }
            val binding = Binding(target, "transform", "transform" in style || Binding(target, "transform", true) in bindings)
            val mode = node.attr("calcMode")
            val distance = if (mode == "" || mode == "paced") null else motionProgress(node, motion) ?: return
            val frames = if (base == null || base == "none" || binding in bindings) motion else {
                val local = normalizeSvgTransform(base) ?: return
                motion.map { (time, move) -> time to "$move $local" }
            }
            add(binding, frames, clock, base, trustedMotion = true, distance = distance)
            return
        }
        val property = node.attr("attributeName")
        if ((property !in supported && property != "d") || node.hasAttr("keyPoints")) return
        val styled = node.attr("attributeType").equals("CSS", true) || property in style
        if (styled && property == "d") return
        val base = style[property] ?: underlyingAttribute(target, property)
        if (node.normalName() == "set") {
            val value = node.attr("to").trim().takeIf { it.isNotEmpty() } ?: return
            if (property == "d") return
            add(Binding(target, property, styled), listOf(0f to value, 1f to value), clock, base, SvgCalculation.Discrete)
            return
        }
        val calculation = when (node.attr("calcMode")) {
            "", "linear" -> SvgCalculation.Linear
            "discrete" -> SvgCalculation.Discrete
            "paced" -> SvgCalculation.Paced
            "spline" -> SvgCalculation.Spline
            else -> return
        }
        val transform = property == "transform"
        val type = node.attr("type")
        if (transform && (node.normalName() != "animatetransform" || type !in transforms)) return
        fun wrap(value: String): String = if (transform) "$type(${value.trim()})" else value.trim()
        var values =
            if (node.hasAttr("values")) node.attr("values").trimEnd(';', ' ').split(';', limit = 129).map(::wrap)
            else {
                val to = node.attr("to").takeIf { it.isNotBlank() }?.let(::wrap)
                val by = if (to == null) node.attr("by").takeIf { it.isNotBlank() }?.let(::wrap) else null
                val end = to ?: by ?: return
                val from = node.attr("from").takeIf { it.isNotBlank() }?.let(::wrap)
                    ?: if (transform && (additive || by != null)) identityFrame(end) ?: return
                    else base?.takeUnless { it == "none" } ?: if (transform) identityFrame(end) ?: return else return
                listOf(from, to ?: addSvgValues(property, from, end) ?: return)
            }
        if (additive || (transform && node.hasAttr("by") && !node.hasAttr("from"))) {
            if (base != null && base != "none") {
                values = values.map { if (transform) "$base $it" else addSvgValues(property, base, it) ?: return }
            }
        }
        if (values.size !in 2..128) return
        var normalizedBase: String? = null
        if (property == "d") {
            if (pathAttempts <= 0 || calculation == SvgCalculation.Paced || values.any { it.length > 1024 }) return
            pathAttempts--
            remaining -= values.sumOf { it.length }
            if (remaining < 0) return
            val combined = base?.takeIf { clock.needsBase && it.length <= 1024 }
                ?.let { normalizeSvgMorph(values + it) }
            if (combined != null) {
                normalizedBase = combined.last()
                values = combined.dropLast(1)
            } else values = normalizeSvgMorph(values) ?: return
        }
        val times =
            if (calculation != SvgCalculation.Paced && node.hasAttr("keyTimes"))
                node.attr("keyTimes").trimEnd(';', ' ').split(';', limit = 129).map { it.trim().toFloatOrNull() ?: return }
            else {
                val divisions = if (calculation == SvgCalculation.Discrete) values.size else values.lastIndex
                List(values.size) { it.toFloat() / divisions }
            }
        if (times.size != values.size || times.first() != 0f) return
        for (i in times.indices) {
            if (times[i] !in 0f..1f || (i > 0 && times[i] < times[i - 1])) return
        }
        val easings =
            if (calculation == SvgCalculation.Spline) {
                val splines = node.attr("keySplines").trimEnd(';', ' ').split(';', limit = 129)
                if (splines.size != values.lastIndex) return
                splines.map { svgBezier(it.trim().split(splineSeparator, limit = 5), css = false) ?: return }
            } else null
        add(Binding(target, property, styled), times.zip(values), clock, base, calculation, easings, normalizedBase = normalizedBase)
    }

    private fun underlyingAttribute(target: Element, property: String): String? {
        if (target.hasAttr(property)) return target.attr(property)
        if (property in inherited) {
            var parent = target.parent()
            while (parent != null) {
                if (parent in dynamicTargets) return null
                styles[parent]?.get(property)?.let { return it }
                if (parent.hasAttr(property)) return parent.attr(property)
                parent = parent.parent()
            }
        }
        return when (property) {
            "opacity", "stop-opacity", "fill-opacity", "stroke-opacity", "stroke-width" -> "1"
            "fill", "color", "stop-color" -> "black"
            "stroke" -> "none"
            "visibility" -> "visible"
            "display" -> "inline"
            "stroke-dashoffset" -> "0"
            "x", "y", "cx", "cy", "r", "x1", "y1", "x2", "y2", "dx", "dy" ->
                if (target.normalName() in gradientTags) null else "0"
            else -> null
        }
    }

    fun finish(root: Element, poster: String): SvgTimeline? {
        if (bindings.isEmpty() || token in poster) return null
        val tracks = bindings.values.toList()
        val keys = bindings.keys.toList()
        val originals = mutableListOf<Triple<Element, String, String?>>()
        keys.forEachIndexed { i, (target, property, css) ->
            val slot = "$token${i}__"
            val attr = if (css) "style" else property
            originals.add(Triple(target, attr, if (target.hasAttr(attr)) target.attr(attr) else null))
            if (css) {
                val props = target.attr("style").properties()
                props[property] = slot
                if (property == "transform" && target in resolvedOrigins) {
                    props["transform-origin"] = "0 0"
                    props["transform-box"] = "view-box"
                }
                target.attr("style", props.entries.joinToString(";") { "${it.key}:${it.value}" })
            } else target.attr(property, slot)
        }
        val template = root.outerHtml()
        for ((target, attr, original) in originals.asReversed()) {
            if (original == null) target.removeAttr(attr) else target.attr(attr, original)
        }
        if (template.length > 1_000_000) return null
        val fragments = mutableListOf<String>()
        val ordered = mutableListOf<SvgMarkupSlot>()
        var start = 0
        var sceneCompatible = true
        for (match in marker.findAll(template)) {
            val i = match.groupValues[1].toInt()
            val attribute = keys[i].property.takeUnless { keys[i].css }
            val prefix = if (attribute == null) "" else " $attribute=\""
            val valueStart = match.range.first
            val valueEnd = match.range.last + 1
            val slotStart = valueStart - prefix.length
            if (attribute != null &&
                (slotStart < start || !template.startsWith(prefix, slotStart) || template.getOrNull(valueEnd) != '"')
            ) return null
            fragments.add(template.substring(start, slotStart))
            val track = tracks[i]
            ordered.add(SvgMarkupSlot(track, attribute))
            sceneCompatible = sceneCompatible && track.sceneCompatible
            start = valueEnd + if (attribute == null) 0 else 1
        }
        if (ordered.isEmpty()) return null
        fragments.add(template.substring(start))
        val scene = if (sceneCompatible) {
            val grouped = bindings.entries.groupBy { it.key.target }
                .mapValues { (_, items) -> items.associate { it.key.property to it.value } }
            compileSvgScene(root, grouped, resolvedOrigins)
        } else null
        return SvgTimeline(fragments, ordered, scene)
    }
}
