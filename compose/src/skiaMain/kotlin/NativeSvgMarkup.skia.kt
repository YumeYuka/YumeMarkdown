/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser
import com.fleeksoft.ksoup.select.Selector
import kotlin.io.encoding.Base64
import moe.yumeyuka.markdown.core.resolveSvgFontSize
import okio.ByteString.Companion.decodeBase64
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import org.jetbrains.skia.paragraph.TypefaceFontProvider
import org.jetbrains.skia.svg.SVGLengthContext

private const val XlinkNamespace = "http://www.w3.org/1999/xlink"
private val geometry = setOf("width", "height", "x", "y", "cx", "cy", "r", "rx", "ry", "x1", "x2", "y1", "y2", "dx", "dy", "points", "offset")
private val cssIds = Regex("#[\\w-]+")
private val cssClasses = Regex("[.][\\w-]+|\\[[^]]*]|:(?!:)[\\w-]+")
private val cssTypes = Regex("(?:^|[\\s>+~])([a-zA-Z][\\w-]*)")
private val unsupportedSelector = Regex("~=|::|:(?:matches|contains|has)[\\w-]*\\(", RegexOption.IGNORE_CASE)
private val cssVars = Regex("var\\(\\s*(--[\\w-]+)\\s*\\)")
private val cssTransformUnits = Regex("(\\d)(?:px|deg)\\b")
private val fontShorthand = Regex("""(?:(bold|normal|[1-9]00)\s+)?(\d+(?:\.\d+)?px)\s+(.+)""")
private val embeddedFont = Regex(
    """url\(\s*['"]?data:(?:font|application)/[\w.+-]+;base64,([A-Za-z0-9+/]+={0,2})['"]?\s*\)""",
    RegexOption.IGNORE_CASE,
)
private val commonFontStyles = listOf(FontStyle.NORMAL, FontStyle.BOLD, FontStyle.ITALIC, FontStyle.BOLD_ITALIC)

internal class SkiaSvgMarkup(
    val markup: String,
    private val embeddedFonts: List<Pair<String, String>> = emptyList(),
    private val fontFamilies: Set<String> = emptySet(),
) {
    fun <T> withFontManager(render: (FontMgr) -> T): T {
        val system = FontMgr.default
        if (embeddedFonts.isEmpty()) return render(system)
        return TypefaceFontProvider().use { fonts ->
            val customFamilies = mutableSetOf<String>()
            for ((family, encoded) in embeddedFonts) {
                val bytes = encoded.decodeBase64()?.toByteArray() ?: continue
                Data.makeFromBytes(bytes).use { data ->
                    system.makeFromData(data)?.use { typeface ->
                        fonts.registerTypeface(typeface, family)
                        customFamilies.add(family)
                    }
                }
            }
            if (customFamilies.isEmpty()) return@use render(system)
            val families = listOf("sans-serif", "serif", "monospace") + fontFamilies
            for (family in families.distinct()) {
                if (family in customFamilies) continue
                for (style in commonFontStyles) {
                    system.legacyMakeTypeface(family, style)?.use { typeface ->
                        fonts.registerTypeface(typeface, family)
                    }
                }
            }
            render(fonts)
        }
    }
}

/** SVGDOM parses presentation attributes, but does not apply SVG stylesheets. */
internal fun prepareSkiaSvg(markup: String, sampledGeometry: Boolean, imageScale: Float): SkiaSvgMarkup {
    if ("<style" !in markup && " style=" !in markup && " href=" !in markup && " font-family=" !in markup &&
        EmbeddedSvgPrefix !in markup && "<text" !in markup)
        return SkiaSvgMarkup(markup)
    val document = Ksoup.parse(markup, Parser.xmlParser())
    document.outputSettings().prettyPrint(false)
    val root = document.children().singleOrNull() ?: return SkiaSvgMarkup(markup)
    val elements = root.getAllElements()
    val applied = mutableMapOf<Element, MutableMap<String, CssValue>>()
    val fonts = mutableListOf<Pair<String, String>>()
    var budget = 500_000
    var hasXlink = false
    for (sheet in root.getElementsByTag("style")) {
        val css = sheet.data().ifEmpty { sheet.wholeText() }
        for ((selector, body) in cssBlocks(css)) {
            if (selector == "@font-face") {
                val face = declarations(body).toMap()
                val family = face["font-family"]?.trim(' ', '\'', '"')
                val encoded = face["src"]?.let(embeddedFont::find)?.groupValues?.get(1)
                if (!family.isNullOrEmpty() && encoded != null) fonts += family to encoded
            }
            if (selector.startsWith('@') || budget < 0) continue
            val properties = declarations(body)
            for (part in selector.split(',')) {
                budget -= elements.size
                if (budget < 0) break
                val query = part.trim()
                // Ksoup also supports non-CSS selectors that execute arbitrary regexes.
                if (query.isEmpty() || unsupportedSelector.containsMatchIn(query)) continue
                val specificity = cssIds.findAll(query).count() * 1_000_000 +
                    cssClasses.findAll(query).count() * 1_000 + cssTypes.findAll(query).count()
                val matched = try {
                    root.select(query)
                } catch (_: Selector.SelectorParseException) {
                    continue
                }
                for (element in matched) {
                    val target = applied.getOrPut(element) { mutableMapOf() }
                    for ((name, value) in properties) {
                        budget -= name.length + value.length
                        if (budget < 0) break
                        target.applyDeclaration(name, value, specificity)
                    }
                    if (budget < 0) break
                }
            }
        }
        sheet.remove()
    }
    val families = mutableSetOf<String>()
    val variables = mutableMapOf<Element, Map<String, CssValue>>()
    val fontSizes = mutableMapOf<Element, Float>()
    var remainingImagePixels = 2048 * 2048
    for (element in elements) {
        if (element.normalName() == "style") continue
        if (element.hasAttr("href")) {
            element.attr("xlink:href", element.attr("href"))
            hasXlink = true
        }
        val props = applied.remove(element) ?: if (element.hasAttr("style")) mutableMapOf() else null
        if (props != null && element.hasAttr("style")) {
            for ((name, value) in declarations(element.attr("style")))
                props.applyDeclaration(name, value, Int.MAX_VALUE)
            element.removeAttr("style")
        }
        val inherited = element.parent()?.let { variables[it] }
        val defined = props?.filterKeys { it.startsWith("--") }
        val custom = if (defined.isNullOrEmpty()) inherited else inherited.orEmpty() + defined
        if (custom != null) variables[element] = custom
        if (props != null) {
            props["font"]?.let { font ->
                fontShorthand.matchEntire(font.value)?.destructured?.let { (weight, size, family) ->
                    if (weight.isNotEmpty() && "font-weight" !in props)
                        props["font-weight"] = font.copy(value = weight)
                    if ("font-size" !in props) props["font-size"] = font.copy(value = size)
                    if ("font-family" !in props) props["font-family"] = font.copy(value = family)
                }
            }
            for ((name, value) in props) {
                if (name.startsWith("--") || name == "font" || name.startsWith("animation")) continue
                // The timeline writes animated geometry directly to the attribute.
                if (sampledGeometry && name in geometry && element.hasAttr(name)) continue
                var resolved = cssVars.replace(value.value) { match ->
                    custom?.get(match.groupValues[1])?.value.orEmpty()
                }
                if (name == "transform") resolved = cssTransformUnits.replace(resolved, "$1")
                if (resolved.isNotEmpty()) element.attr(name, resolved)
            }
        }
        // SVGDOM does not consistently resolve font-relative units in nested text.
        val parentSize = fontSizes[element.parent()] ?: 16f
        if (element.hasAttr("font-size")) {
            val size = resolveSvgFontSize(element.attr("font-size"), parentSize, fontSizes[root] ?: 16f)
            if (size != null) element.attr("font-size", size.toString())
            fontSizes[element] = size ?: parentSize
        } else {
            if (element === root) element.attr("font-size", "16")
            if (parentSize != 16f) fontSizes[element] = parentSize
        }
        if (imageScale > 0 && element.normalName() == "image" && remainingImagePixels > 0) {
            val uri = element.attr("xlink:href")
            if (uri.startsWith(EmbeddedSvgPrefix)) {
                val width = element.attr("width").removeSuffix("px").toFloatOrNull() ?: continue
                val height = element.attr("height").removeSuffix("px").toFloatOrNull() ?: continue
                if (width !in Float.MIN_VALUE..Float.MAX_VALUE || height !in Float.MIN_VALUE..Float.MAX_VALUE) continue
                val size = svgPixelSize(width, height, imageScale)
                if (size.width * size.height > remainingImagePixels) continue
                remainingImagePixels -= size.width * size.height
                val png = embeddedSvgPng(uri, width, height, size) ?: continue
                element.removeAttr("href").attr("xlink:href", png)
            }
        }
        if (element.hasAttr("font-family")) {
            val family = element.attr("font-family").substringBefore(',').trim(' ', '\'', '"')
            if (family.isNotEmpty()) {
                element.attr("font-family", family)
                if (fonts.isNotEmpty() && families.size < 64) families.add(family)
            }
        }
    }
    if (hasXlink) root.attr("xmlns:xlink", XlinkNamespace)
    return SkiaSvgMarkup(root.outerHtml(), fonts, families)
}

private const val EmbeddedSvgPrefix = "data:image/svg+xml;base64,"

// Skia's data URI provider decodes bitmaps, not SVG. Keep the sanitized child in its own
// document so its CSS and IDs cannot collide with the parent; Skia still places and clips it.
private fun embeddedSvgPng(uri: String, width: Float, height: Float, size: SvgPixelSize): String? {
    val xml = Base64.decode(uri, EmbeddedSvgPrefix.length).decodeToString()
    val svg = prepareSkiaSvg(xml, sampledGeometry = false, imageScale = 0f)
    return withSkiaSvg(svg, width, height) { dom ->
        val intrinsic = dom.root?.use { it.getIntrinsicSize(SVGLengthContext(width, height, 96f)) }
        val w = intrinsic?.x?.takeIf { it > 0f && it.isFinite() } ?: width
        val h = intrinsic?.y?.takeIf { it > 0f && it.isFinite() } ?: height
        val fitted = svgPixelSize(w, h, minOf(size.width / w, size.height / h))
        Surface.makeRasterN32Premul(fitted.width, fitted.height).use { surface ->
            surface.canvas.scale(fitted.width / w, fitted.height / h)
            dom.render(surface.canvas)
            surface.makeImageSnapshot().use { image ->
                image.encodeToData(EncodedImageFormat.PNG)?.use { data ->
                    "data:image/png;base64," + Base64.encode(data.bytes)
                }
            }
        }
    }
}

private data class CssValue(val value: String, val specificity: Int, val important: Boolean)

private fun MutableMap<String, CssValue>.applyDeclaration(name: String, raw: String, specificity: Int) {
    val important = raw.endsWith("!important", ignoreCase = true)
    val old = this[name]
    if (old != null && (if (old.important != important) old.important else old.specificity > specificity)) return
    val value = if (important) raw.dropLast("!important".length).trimEnd() else raw
    this[name] = CssValue(value, specificity, important)
}

/** Sanitized declaration values can contain quoted names and semicolons inside data URIs. */
private fun declarations(css: String): List<Pair<String, String>> = buildList {
    var start = 0
    var quote = '\u0000'
    var depth = 0
    for (i in 0..css.length) {
        val ch = css.getOrNull(i) ?: ';'
        when {
            quote != '\u0000' -> if (ch == quote) quote = '\u0000'
            ch == '\'' || ch == '"' -> quote = ch
            ch == '(' -> depth++
            ch == ')' -> depth--
            ch == ';' && depth == 0 -> {
                val colon = css.indexOf(':', start)
                if (colon in (start + 1) until i) add(css.substring(start, colon).trim() to css.substring(colon + 1, i).trim())
                start = i + 1
            }
        }
    }
}

/** Only top-level selectors apply; nested keyframes cannot become presentation rules. */
private fun cssBlocks(css: String): Sequence<Pair<String, String>> = sequence {
    var start = 0
    var open = -1
    var quote = '\u0000'
    var depth = 0
    for (i in css.indices) {
        val ch = css[i]
        when {
            quote != '\u0000' -> if (ch == quote) quote = '\u0000'
            ch == '\'' || ch == '"' -> quote = ch
            ch == '{' -> {
                if (depth == 0) open = i
                depth++
            }
            ch == '}' && depth > 0 -> {
                if (--depth == 0) {
                    yield(css.substring(start, open).trim() to css.substring(open + 1, i))
                    start = i + 1
                }
            }
        }
    }
}
