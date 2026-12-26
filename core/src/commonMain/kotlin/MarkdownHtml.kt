/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Document as DomDocument
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getParentOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.ast.impl.ListCompositeNode
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.DUMMY_ATTRIBUTES_CUSTOMIZER
import org.intellij.markdown.html.EqualDelimiterTrimmingInlineTagProvider
import org.intellij.markdown.html.GeneratingProvider
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.html.LinkGeneratingProvider
import org.intellij.markdown.html.entities.EntityConverter
import org.intellij.markdown.parser.LinkMap

internal fun generateMarkdownDocument(
    source: String,
    root: ASTNode,
    descriptor: MarkdownFlavourDescriptor,
    options: HtmlParseOptions,
    github: Boolean,
    mayHaveFootnotes: Boolean,
    taskMarkerOffsets: MutableList<Int>,
    hasRawHtml: Boolean,
): Document {
    // MarkdownLinks resolves definitions itself, avoiding the upstream UTF-16 entity conversion.
    val providers = descriptor.createHtmlGeneratingProviders(LinkMap(emptyMap()), null).toMutableMap()
    providers.remove(MarkdownElementTypes.MARKDOWN_FILE) // Generate a fragment, not a body tag.
    val escapes = if (github) MarkdownEscapedWords(source) else null
    val literalText = LiteralMarkdownText(escapes)
    providers[MarkdownTokenTypes.TEXT] = literalText
    val links = MarkdownLinks(root, source)
    providers[MarkdownElementTypes.INLINE_LINK] = links
    providers[MarkdownElementTypes.FULL_REFERENCE_LINK] = links
    providers[MarkdownElementTypes.SHORT_REFERENCE_LINK] = links
    providers[MarkdownElementTypes.IMAGE] = links
    if (github && isGithubConversation(options)) {
        providers[MarkdownTokenTypes.EOL] = object : GeneratingProvider {
            override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
                val end = node.startOffset
                val hardBreak = text.getOrNull(end - 1) == '\\' ||
                    (end >= 2 && text[end - 1] == ' ' && text[end - 2] == ' ')
                if (!hardBreak && node.getParentOfType(MarkdownElementTypes.PARAGRAPH) != null) {
                    visitor.consumeTagOpen(node, "br", autoClose = true)
                } else visitor.consumeHtml("\n")
            }
        }
    }
    providers[GFMTokenTypes.DOLLAR] = literalText
    val autolink = providers.getValue(MarkdownElementTypes.AUTOLINK)
    providers[MarkdownElementTypes.AUTOLINK] = object : GeneratingProvider {
        override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
            val email = node.findChildOfType(MarkdownTokenTypes.EMAIL_AUTOLINK)
            if (email == null) {
                val literal = node.getTextInNode(text)
                if (literal.indexOf(':') == 2 || literal.any { it <= ' ' }) {
                    visitor.consumeHtml(EntityConverter.replaceEntities(literal, processEntities = false, processEscapes = false))
                    return
                }
                autolink.processNode(visitor, text, node)
                return
            }
            val address = email.getTextInNode(text)
            val encoded = LinkMap.normalizeDestination(address, processEscapes = false)
                .toString().replace("?", "%3F").replace("#", "%23")
            visitor.consumeTagOpen(node, "a", "href=\"mailto:$encoded\"")
            visitor.consumeHtml(EntityConverter.replaceEntities(address, processEntities = false, processEscapes = false))
            visitor.consumeTagClose("a")
        }
    }
    val footnotes = if (mayHaveFootnotes) GithubFootnotes(source, root) else null
    if (footnotes != null) {
        providers[FootnoteDefinition] = footnotes
        providers[FootnoteReference] = footnotes
    }
    if (github) {
        val rawBlock = providers.getValue(MarkdownElementTypes.HTML_BLOCK)
        providers[MarkdownElementTypes.HTML_BLOCK] = object : GeneratingProvider {
            override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
                if (node.startOffset > 0) visitor.consumeHtml("\n")
                rawBlock.processNode(visitor, text, node)
            }
        }
        providers[GFMElementTypes.ALERT] = GithubAlertProvider
        val bareAutolink = providers.getValue(GFMTokenTypes.GFM_AUTOLINK)
        providers[GFMTokenTypes.GFM_AUTOLINK] = object : GeneratingProvider {
            override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
                if (escapes?.intersects(node.startOffset, node.endOffset) == true) {
                    literalText.processNode(visitor, text, node)
                } else {
                    bareAutolink.processNode(visitor, text, node)
                }
            }
        }
    }
    if (GFMElementTypes.INLINE_MATH in providers) {
        providers[GFMElementTypes.INLINE_MATH] =
            if (options.features.math) MathProvider(display = false) else literalText
        providers[GFMElementTypes.BLOCK_MATH] =
            if (options.features.math) MathProvider(display = true) else literalText
        providers[GFMElementTypes.STRIKETHROUGH] = EqualDelimiterTrimmingInlineTagProvider("del", GFMTokenTypes.TILDE)
        if ('\t' in source) providers[MarkdownElementTypes.CODE_BLOCK] = TabbedCodeBlock
        providers[MarkdownElementTypes.LIST_ITEM] = object : GeneratingProvider {
            override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
                val checkbox = node.findChildOfType(GFMTokenTypes.CHECK_BOX)
                // Follow rendering order: unused footnotes are skipped and referenced ones move to the end.
                if (checkbox != null) taskMarkerOffsets.add(checkbox.startOffset + 1)
                visitor.consumeTagOpen(node, "li", "class=\"task-list-item\"".takeIf { checkbox != null })
                val loose = (node.parent as? ListCompositeNode)?.loose == true
                var pending = checkbox
                fun emitCheckbox() {
                    val box = pending ?: return
                    visitor.consumeTagOpen(
                        box, "input", "type=\"checkbox\"", "class=\"task-list-item-checkbox\"",
                        "checked".takeIf { box.getTextInNode(text).getOrNull(1)?.equals('x', ignoreCase = true) == true },
                        "disabled", autoClose = true,
                    )
                    pending = null
                }
                // Thematic breaks are leaves too. Tight lists unwrap every direct paragraph.
                var first = true
                for (block in node.children) {
                    if (block is LeafASTNode && block.type != MarkdownTokenTypes.HORIZONTAL_RULE) continue
                    if (block.type == MarkdownElementTypes.PARAGRAPH) {
                        if (loose) visitor.consumeTagOpen(block, "p")
                        else if (!first) visitor.consumeHtml("\n")
                        val checked = pending != null
                        emitCheckbox()
                        if (checked) visitor.consumeHtml(" ")
                        for (child in block.children) {
                            if (child is LeafASTNode) visitor.visitLeaf(child) else visitor.visitNode(child)
                        }
                        if (loose) visitor.consumeTagClose("p")
                    } else {
                        emitCheckbox()
                        visitor.visitNode(block)
                    }
                    first = false
                }
                emitCheckbox()
                visitor.consumeTagClose("li")
            }
        }
    }
    val session = ParseSession(options, github)
    val budget = MarkdownOutputBudget(options)
    val renderer = MarkdownTagRenderer(source, budget, github, hasRawHtml)
    fun render(node: ASTNode, target: Element) {
        val dom = renderer.dom
        dom?.start(target)
        val html = HtmlGenerator(source, node, providers).generateHtml(renderer)
        if (dom != null) dom.flush() else session.parseBody(html, target)
    }
    val document = DomDocument.createShell("")
    val body = document.body()
    render(root, body)
    footnotes?.appendSection(body, budget, ::render)
    return session.convert(document, expandEmoji = ':' in source)
}

private class MarkdownLinks(root: ASTNode, source: String) : LinkGeneratingProvider(null) {
    private val definitions by lazy {
        val result = mutableMapOf<String, ASTNode>()
        fun collect(node: ASTNode) {
            if (node.type == MarkdownElementTypes.LINK_DEFINITION) {
                val label = node.findChildOfType(MarkdownElementTypes.LINK_LABEL) ?: return
                result.getOrPut(referenceKey(label.getTextInNode(source))) { node }
            } else for (child in node.children) if (child !is LeafASTNode) collect(child)
        }
        collect(root)
        result
    }

    override fun getRenderInfo(text: String, node: ASTNode): RenderInfo? {
        val link = if (node.type == MarkdownElementTypes.IMAGE)
            node.children.firstOrNull { it !is LeafASTNode } ?: return null
        else node
        val reference = link.findChildOfType(MarkdownElementTypes.LINK_LABEL)
        val label = link.findChildOfType(MarkdownElementTypes.LINK_TEXT) ?: reference ?: return null
        val target = if (reference == null) link
        else definitions[referenceKey(reference.getTextInNode(text))] ?: return null
        val raw = target.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.getTextInNode(text)?.toString().orEmpty()
        val destination = if ('&' !in raw) LinkMap.normalizeDestination(raw, true) else {
            val unescaped = Parser.unescapeEntities(markdownTextHtml(raw.removeSurrounding("<", ">")), false)
            // LinkMap also decodes entities. Protect literal ampersands from a second pass.
            LinkMap.normalizeDestination(unescaped.replace("&", "&amp;"), processEscapes = false)
        }
        val title = target.findChildOfType(MarkdownElementTypes.LINK_TITLE)?.getTextInNode(text)?.let {
            markdownTextHtml(it.subSequence(1, it.lastIndex))
        }
        return RenderInfo(label, destination, title)
    }

    override fun renderLink(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode, info: RenderInfo) {
        if (node.type != MarkdownElementTypes.IMAGE) return super.renderLink(visitor, text, node, info)
        val alt = buildString { appendHeadingText(info.label, text) }
        visitor.consumeTagOpen(
            node, "img", "src=\"${info.destination}\"", "alt=\"$alt\"",
            info.title?.let { "title=\"$it\"" }, autoClose = true,
        )
    }
}

/** Tabs advance to a four-column stop in the source line, even across a list or quote marker. */
private object TabbedCodeBlock : GeneratingProvider {
    override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
        visitor.consumeTagOpen(node, "pre")
        visitor.consumeTagOpen(node, "code")
        val listMarker = node.getParentOfType(MarkdownElementTypes.LIST_ITEM)?.children?.firstOrNull {
            it.type == MarkdownTokenTypes.LIST_BULLET || it.type == MarkdownTokenTypes.LIST_NUMBER
        }
        for (line in node.children) {
            if (line.type == MarkdownTokenTypes.EOL) visitor.consumeHtml("\n")
            if (line.type != MarkdownTokenTypes.CODE_LINE) continue
            val raw = HtmlGenerator.leafText(text, line, false)
            val start = line.startOffset
            val lineStart = text.lastIndexOf('\n', start - 1) + 1
            var column = 0
            for (i in lineStart until start) column += if (text[i] == '\t') 4 - column % 4 else 1
            val base = when {
                start == lineStart || text[start - 1] != '\t' -> column
                listMarker != null && listMarker.endOffset <= lineStart ->
                    listMarker.endOffset - (text.lastIndexOf('\n', listMarker.startOffset - 1) + 1)
                else -> start - lineStart
            }
            val stop = base + 4
            var i = 0
            while (column < stop && i < raw.length) {
                column += when (raw[i]) {
                    ' ' -> 1
                    '\t' -> 4 - column % 4
                    else -> break
                }
                i++
            }
            if (column > stop) visitor.consumeHtml(" ".repeat(column - stop))
            visitor.consumeHtml(raw.subSequence(i, raw.length))
        }
        visitor.consumeHtml("\n")
        visitor.consumeTagClose("code")
        visitor.consumeTagClose("pre")
    }
}

private class LiteralMarkdownText(private val escapes: MarkdownEscapedWords?) : GeneratingProvider {
    override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
        val literal = markdownLeafHtml(text, node)
        // Don't let the server-HTML prose fallback reinterpret a Markdown escape or literal dollar.
        val delimiters = '$' in literal || '\\' in literal
        val escaped = escapes?.intersects(node.startOffset, node.endOffset) == true
        if (delimiters || escaped) visitor.consumeTagOpen(node, "span", "data-yume-no-autolink".takeIf { escaped })
        visitor.consumeHtml(literal)
        if (delimiters || escaped) visitor.consumeTagClose("span")
    }
}

// Preserve complete character references for the shared HTML decoder. The upstream converter
// truncates supplementary and multi-codepoint entities to a single UTF-16 code unit.
private val markdownEntities = Regex("""\\[!-\/:-@\[-\x60{-~]|&(?:#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[A-Za-z][A-Za-z0-9]{1,31});|[&"<>]""")

private fun markdownLeafHtml(source: String, node: ASTNode): CharSequence {
    val raw = node.getTextInNode(source)
    if ('&' !in raw || node.type == MarkdownTokenTypes.BLOCK_QUOTE) return HtmlGenerator.leafText(source, node)
    return markdownTextHtml(raw)
}

private fun markdownTextHtml(raw: CharSequence): String {
    return markdownEntities.replace(raw) { match ->
        val value = match.value
        if (value.length > 2) {
            if (value.startsWith("&#")) {
                val hex = value[2] == 'x' || value[2] == 'X'
                val code = value.substring(if (hex) 3 else 2, value.lastIndex).toInt(if (hex) 16 else 10)
                if (code == 0 || code in 0xd800..0xdfff || code > 0x10ffff) return@replace "\uFFFD"
            } else if (Parser.unescapeEntities(value, true) == value) {
                return@replace "&amp;" + value.drop(1)
            }
            return@replace value
        }
        when (val char = value.last()) {
            '&' -> "&amp;"
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            else -> char.toString()
        }
    }
}

private class MathProvider(private val display: Boolean) : GeneratingProvider {
    override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
        val source = buildString {
            for (index in 1 until node.children.lastIndex) {
                val child = node.children[index]
                if (child.type != MarkdownTokenTypes.BLOCK_QUOTE) append(child.getTextInNode(text))
            }
        }.trim().removeSurrounding("`").trim()
        visitor.consumeTagOpen(node, "math-renderer", "data-type=\"display\"".takeIf { display })
        visitor.consumeHtml(EntityConverter.replaceEntities(source, processEntities = false, processEscapes = false))
        visitor.consumeTagClose("math-renderer")
    }
}

private class MarkdownTagRenderer(
    private val source: String,
    private val budget: MarkdownOutputBudget,
    private val github: Boolean,
    hasRawHtml: Boolean,
) : HtmlGenerator.DefaultTagRenderer(DUMMY_ATTRIBUTES_CUSTOMIZER, false) {
    private val headings = mutableMapOf<String, Int>()
    val dom = if (hasRawHtml) null else MarkdownDom(budget)
    private var leftAlignedColumns = emptyList<Boolean>()
    private var column = 0

    override fun openTag(
        node: ASTNode,
        tagName: CharSequence,
        vararg attributes: CharSequence?,
        autoClose: Boolean,
    ): CharSequence {
        budget.element()
        // The GFM provider omits align for both :--- and ---. They differ for headers,
        // which are centered by default. Only inline content can occur inside GFM cells.
        when (tagName) {
            "table" -> {
                val separator = node.findChildOfType(GFMTokenTypes.TABLE_SEPARATOR)?.getTextInNode(source)
                leftAlignedColumns = if (separator == null || ':' !in separator) {
                    emptyList()
                } else {
                    separator.trim().removePrefix("|").removeSuffix("|").splitToSequence('|').map {
                        val marker = it.trim()
                        marker.startsWith(':') && !marker.endsWith(':')
                    }.toList()
                }
            }
            "tr" -> column = 0
        }
        val extraAttribute = when {
            (tagName == "th" || tagName == "td") && leftAlignedColumns.getOrNull(column++) == true ->
                "align=\"left\""
            github && tagName == "a" && (node.type == GFMTokenTypes.GFM_AUTOLINK ||
                node.type == MarkdownElementTypes.AUTOLINK && node.findChildOfType(MarkdownTokenTypes.EMAIL_AUTOLINK) == null) ->
                "data-yume-autolink"
            tagName.length == 2 && tagName[0] == 'h' && tagName[1] in '1'..'6' -> headingId(node)
            (tagName == "ul" || tagName == "ol") && node.children.any(::isTaskItem) ->
                "class=\"contains-task-list\""
            else -> null
        }
        val language = if (node.type == MarkdownElementTypes.CODE_FENCE && tagName == "code") {
            // Only the outer <pre> should acquire math/Mermaid semantics. It reads the code's data-language.
            when (attributes.firstOrNull()?.toString()?.lowercase()) {
                "class=\"language-math\"" -> "data-language=\"math\""
                "class=\"language-mermaid\"" -> "data-language=\"mermaid\""
                else -> null
            }
        } else null
        if (github && (tagName == "ul" || tagName == "ol") && node.parent?.type == MarkdownElementTypes.LIST_ITEM) {
            if (dom == null) return bound("\n" + super.openTag(node, tagName, *attributes, extraAttribute, autoClose = autoClose))
            printHtml("\n")
        }
        if (dom != null) {
            dom.open(tagName.toString(), attributes, extraAttribute, language, autoClose)
            return ""
        }
        return bound(when {
            language != null -> super.openTag(node, tagName, language, autoClose = autoClose)
            extraAttribute != null -> super.openTag(node, tagName, *attributes, extraAttribute, autoClose = autoClose)
            else -> super.openTag(node, tagName, *attributes, autoClose = autoClose)
        })
    }

    override fun closeTag(tagName: CharSequence): CharSequence {
        if (dom == null) return bound(super.closeTag(tagName))
        dom.close(tagName)
        return ""
    }

    private var svgDepth = 0

    override fun printHtml(html: CharSequence): CharSequence {
        if (dom != null) {
            dom.content(html)
            return ""
        }
        if (github && html.startsWith("<input type=\"checkbox\" class=\"task-list-item-checkbox\"")) {
            return bound("$html ")
        }
        if (!github || '<' !in html) return bound(html)
        // Keep SVG titles and styles in the SVG sanitizer. GFM's HTML filter would
        // otherwise turn them into text and disable existing SVG animations.
        var start = 0
        var escaped: StringBuilder? = null
        for (match in FilteredTag.findAll(html)) {
            val tag = match.groupValues[2]
            if (tag.equals("svg", ignoreCase = true)) {
                if (match.groupValues[1].isNotEmpty()) svgDepth = (svgDepth - 1).coerceAtLeast(0)
                else {
                    val end = html.indexOf('>', match.range.last + 1)
                    if (end < 0 || html[end - 1] != '/') svgDepth++
                }
            } else if (svgDepth == 0) {
                val out = escaped ?: StringBuilder().also { escaped = it }
                out.append(html, start, match.range.first).append("&lt;")
                start = match.range.first + 1
            }
        }
        return bound(escaped?.append(html, start, html.length) ?: html)
    }

    private fun bound(html: CharSequence): CharSequence {
        budget.consume(html)
        return html
    }

    private companion object {
        val FilteredTag = Regex(
            """<(/?)(svg|title|textarea|style|xmp|iframe|noembed|noframes|script|plaintext)(?=\s|/?>|$)""",
            RegexOption.IGNORE_CASE,
        )
    }

    private fun headingId(node: ASTNode): String? {
        val content = node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT)
            ?: node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)
            ?: return null
        val visible = Parser.unescapeEntities(
            buildString { appendHeadingText(content, source) }, false,
        )
        val slug = buildString {
            for (char in visible.trim().lowercase()) {
                when {
                    char == ' ' -> append('-')
                    char == '_' || char == '-' || char.isLetterOrDigit() -> append(char)
                    char.category == CharCategory.NON_SPACING_MARK ||
                        char.category == CharCategory.COMBINING_SPACING_MARK ||
                        char.category == CharCategory.ENCLOSING_MARK ||
                        char.category == CharCategory.LETTER_NUMBER ||
                        char.category == CharCategory.OTHER_NUMBER -> append(char)
                }
            }
        }
        if (slug.isEmpty()) return null
        val next = headings[slug]
        if (next == null) {
            headings[slug] = 1
            return "id=\"$slug\""
        }
        var suffix = next
        var id: String
        do {
            id = "$slug-${suffix++}"
        } while (id in headings)
        headings[slug] = suffix
        headings[id] = 1
        return "id=\"$id\""
    }
}

private fun isTaskItem(node: ASTNode): Boolean =
    node.type == MarkdownElementTypes.LIST_ITEM && node.findChildOfType(GFMTokenTypes.CHECK_BOX) != null

private fun StringBuilder.appendHeadingText(node: ASTNode, source: String) {
    fun appendLabel(type: IElementType) {
        node.findChildOfType(type)?.let { appendHeadingText(it, source) }
    }
    val children = node.children
    when (node.type) {
        MarkdownTokenTypes.HTML_TAG -> return
        MarkdownTokenTypes.EOL, MarkdownTokenTypes.HARD_LINE_BREAK -> append(' ')
        MarkdownElementTypes.AUTOLINK -> {
            val literal = node.getTextInNode(source).removeSurrounding("<", ">")
            append(EntityConverter.replaceEntities(literal, processEntities = false, processEscapes = false))
        }
        MarkdownElementTypes.IMAGE -> children.firstOrNull { it !is LeafASTNode }?.let { appendHeadingText(it, source) }
        MarkdownElementTypes.INLINE_LINK -> appendLabel(MarkdownElementTypes.LINK_TEXT)
        MarkdownElementTypes.LINK_TEXT, MarkdownElementTypes.LINK_LABEL -> {
            for (index in 1 until children.lastIndex) {
                // Inside image descriptions the lexer emits a nested image as '!' plus a link.
                if (children[index].type == MarkdownTokenTypes.EXCLAMATION_MARK &&
                    children[index + 1].type == MarkdownElementTypes.INLINE_LINK
                ) continue
                appendHeadingText(children[index], source)
            }
        }
        GFMElementTypes.STRIKETHROUGH -> {
            for (child in children) if (child.type != GFMTokenTypes.TILDE) appendHeadingText(child, source)
        }
        MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK ->
            if (node.findChildOfType(MarkdownElementTypes.LINK_TEXT) != null) appendLabel(MarkdownElementTypes.LINK_TEXT)
            else appendLabel(MarkdownElementTypes.LINK_LABEL)
        MarkdownElementTypes.CODE_SPAN -> for (index in 1 until children.lastIndex) {
            append(HtmlGenerator.leafText(source, children[index], replaceEscapesAndEntities = false))
        }
        MarkdownElementTypes.EMPH, MarkdownElementTypes.STRONG -> {
            val delimiterCount = if (node.type == MarkdownElementTypes.EMPH) 1 else 2
            for (index in delimiterCount until children.size - delimiterCount) appendHeadingText(children[index], source)
        }
        else -> {
            if (children.isEmpty()) append(markdownLeafHtml(source, node))
            else for (child in children) appendHeadingText(child, source)
        }
    }
}
