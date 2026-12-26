package moe.yumeyuka.markdown.core

import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.DUMMY_ATTRIBUTES_CUSTOMIZER
import org.intellij.markdown.html.EqualDelimiterTrimmingInlineTagProvider
import org.intellij.markdown.html.GeneratingProvider
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.html.entities.EntityConverter
import org.intellij.markdown.parser.LinkMap

internal fun generateMarkdownHtml(
    source: String,
    root: ASTNode,
    descriptor: MarkdownFlavourDescriptor,
    options: HtmlParseOptions,
): String {
    val links = LinkMap.buildLinkMap(root, source)
    val providers = descriptor.createHtmlGeneratingProviders(links, null).toMutableMap()
    providers.remove(MarkdownElementTypes.MARKDOWN_FILE) // Generate a fragment, not a body tag.
    providers[MarkdownTokenTypes.TEXT] = LiteralMarkdownText
    providers[GFMTokenTypes.DOLLAR] = LiteralMarkdownText
    val autolink = providers.getValue(MarkdownElementTypes.AUTOLINK)
    providers[MarkdownElementTypes.AUTOLINK] = object : GeneratingProvider {
        override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
            val email = node.findChildOfType(MarkdownTokenTypes.EMAIL_AUTOLINK)
            if (email == null) {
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
    if (GFMElementTypes.INLINE_MATH in providers) {
        providers[GFMElementTypes.INLINE_MATH] =
            if (options.features.math) MathProvider(display = false) else LiteralMarkdownText
        providers[GFMElementTypes.BLOCK_MATH] =
            if (options.features.math) MathProvider(display = true) else LiteralMarkdownText
        providers[GFMElementTypes.STRIKETHROUGH] = EqualDelimiterTrimmingInlineTagProvider("del", GFMTokenTypes.TILDE)
        val listItem = providers.getValue(MarkdownElementTypes.LIST_ITEM)
        providers[MarkdownElementTypes.LIST_ITEM] = object : GeneratingProvider {
            override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
                val checkbox = node.findChildOfType(GFMTokenTypes.CHECK_BOX)
                if (checkbox == null || node.children.any { it !is LeafASTNode }) {
                    listItem.processNode(visitor, text, node)
                    return
                }
                // The upstream provider inserts the checkbox when visiting the item's first block.
                visitor.consumeTagOpen(node, "li", "class=\"task-list-item\"")
                visitor.consumeTagOpen(
                    checkbox, "input", "type=\"checkbox\"", "class=\"task-list-item-checkbox\"",
                    "checked".takeIf { checkbox.getTextInNode(text).getOrNull(1)?.equals('x', ignoreCase = true) == true },
                    "disabled", autoClose = true,
                )
                visitor.consumeTagClose("li")
            }
        }
    }
    return HtmlGenerator(source, root, providers).generateHtml(MarkdownTagRenderer(source, options))
}

private object LiteralMarkdownText : GeneratingProvider {
    override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
        val literal = HtmlGenerator.leafText(text, node)
        // Don't let the server-HTML prose fallback reinterpret a Markdown escape or literal dollar.
        val delimiters = '$' in literal || '\\' in literal
        if (delimiters) visitor.consumeTagOpen(node, "span")
        visitor.consumeHtml(literal)
        if (delimiters) visitor.consumeTagClose("span")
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
    options: HtmlParseOptions,
) : HtmlGenerator.DefaultTagRenderer(DUMMY_ATTRIBUTES_CUSTOMIZER, false) {
    private val headings = mutableMapOf<String, Int>()
    private var remainingChars = options.maxHtmlBytes
    private var remainingElements = options.maxNodes

    override fun openTag(
        node: ASTNode,
        tagName: CharSequence,
        vararg attributes: CharSequence?,
        autoClose: Boolean,
    ): CharSequence {
        if (--remainingElements < 0) throw HtmlParseException("Markdown 节点数超过允许范围")
        val extraAttribute = when {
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
        return bound(when {
            language != null -> super.openTag(node, tagName, language, autoClose = autoClose)
            extraAttribute != null -> super.openTag(node, tagName, *attributes, extraAttribute, autoClose = autoClose)
            else -> super.openTag(node, tagName, *attributes, autoClose = autoClose)
        })
    }

    override fun closeTag(tagName: CharSequence): CharSequence = bound(super.closeTag(tagName))

    override fun printHtml(html: CharSequence): CharSequence = bound(html)

    private fun bound(html: CharSequence): CharSequence {
        // The final HTML pass accounts for exact UTF-8 bytes; cap intermediate allocation as it is emitted.
        remainingChars -= html.length
        if (remainingChars < 0) throw HtmlParseException("Markdown 生成的 HTML 超过允许的字节数")
        return html
    }

    private fun headingId(node: ASTNode): String? {
        val content = node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT)
            ?: node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)
            ?: return null
        val visible = buildString { appendHeadingText(content, source) }
        val slug = buildString {
            for (char in visible.trim().lowercase().replace(SlugHtmlEscapes, "")) {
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

private val SlugHtmlEscapes = Regex("&(?:amp|quot|lt|gt);")

private fun StringBuilder.appendHeadingText(node: ASTNode, source: String) {
    fun appendLabel(type: IElementType) {
        node.findChildOfType(type)?.let { appendHeadingText(it, source) }
    }
    val children = node.children
    when (node.type) {
        MarkdownTokenTypes.HTML_TAG -> return
        MarkdownTokenTypes.EOL, MarkdownTokenTypes.HARD_LINE_BREAK -> append(' ')
        MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.IMAGE -> appendLabel(MarkdownElementTypes.LINK_TEXT)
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
            if (children.isEmpty()) append(HtmlGenerator.leafText(source, node))
            else for (child in children) appendHeadingText(child, source)
        }
    }
}
