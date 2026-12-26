/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.MarkdownFlavourDescriptor
import org.intellij.markdown.flavours.commonmark.CommonMarkFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkerProcessor
import org.intellij.markdown.parser.MarkerProcessorFactory
import org.intellij.markdown.parser.ProductionHolder
import org.intellij.markdown.parser.sequentialparsers.EmphasisLikeParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParserManager
import org.intellij.markdown.parser.sequentialparsers.impl.AutolinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.InlineLinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.ReferenceLinkParser
import org.intellij.markdown.parser.MarkdownParser as IntelliJMarkdownParser

/** The Markdown grammar used for local documents. */
enum class MarkdownFlavor {
    COMMONMARK,
    GFM,
}

/** Parses local Markdown without executing or requesting any of its content. */
object MarkdownParser {
    fun parse(
        markdown: String,
        options: HtmlParseOptions = HtmlParseOptions(),
        flavor: MarkdownFlavor = MarkdownFlavor.GFM,
    ): Document {
        require(options.maxHtmlBytes > 0 && options.maxNodes > 0 && options.maxDepth > 0)
        if (markdown.exceedsUtf8Limit(options.maxHtmlBytes)) {
            throw HtmlParseException("Markdown 超过允许的字节数")
        }
        val source = markdown.replace("\r\n", "\n").replace('\r', '\n').replace('\u0000', '\uFFFD')
        val github = flavor == MarkdownFlavor.GFM
        val mayHaveFootnotes = github && "[^" in source
        val descriptor = when (flavor) {
            MarkdownFlavor.COMMONMARK -> CommonMarkFlavourDescriptor(useSafeLinks = false)
            MarkdownFlavor.GFM -> GFMFlavourDescriptor(
                useSafeLinks = false,
                // The URL policy accepts only HTTPS; bare www links must remain clickable.
                makeHttpsAutoLinks = true,
                // MarkdownTagRenderer applies the GFM tag filter outside inline SVG.
                useTagFilter = false,
            )
        }
        val budget = MarkdownBudget(source.length, options)
        val boundedDescriptor = object : MarkdownFlavourDescriptor by descriptor {
            override val sequentialParserManager = object : SequentialParserManager() {
                private val parsers = buildList {
                    for (parser in descriptor.sequentialParserManager.getParserSequence()) {
                        if (parser is AutolinkParser) continue
                        if (parser is InlineLinkParser) {
                            add(if (github) GithubInlineLinks(source) { budget.production } else parser)
                            // A destination in angle brackets belongs to its link or image, including its title.
                            add(AutolinkParser(buildList {
                                add(MarkdownTokenTypes.AUTOLINK)
                                add(MarkdownTokenTypes.EMAIL_AUTOLINK)
                                if (github) add(GFMTokenTypes.GFM_AUTOLINK)
                            }))
                            continue
                        }
                        if (mayHaveFootnotes && parser is ReferenceLinkParser) add(FootnoteReferenceParser)
                        if (github && parser is ReferenceLinkParser) continue
                        if (github && parser is EmphasisLikeParser) {
                            // GitHub accepts ~text~ and ~~text~~, but not the IDE's ==mark== extension.
                            add(EmphasisLikeParser(GithubEmphasis, GithubStrikethrough))
                            continue
                        }
                        add(parser)
                    }
                }

                override fun getParserSequence() = parsers
            }

            override val markerProcessorFactory = object : MarkerProcessorFactory {
                override fun createMarkerProcessor(productionHolder: ProductionHolder): MarkerProcessor<*> {
                    budget.production = productionHolder
                    return if (github) GithubMarkerProcessor(productionHolder, options.maxDepth)
                    else descriptor.markerProcessorFactory.createMarkerProcessor(productionHolder)
                }
            }
        }
        val tree = IntelliJMarkdownParser(
            boundedDescriptor,
            assertionsEnabled = false,
            cancellationToken = budget,
        ).buildMarkdownTreeFromString(source as CharSequence)
        budget.checkTree(tree)
        // HTML tags can span Markdown blocks. Only those documents need HTML tree repair.
        val markers = mutableListOf<Int>()
        val document = generateMarkdownDocument(
            source, tree, descriptor, options, github, mayHaveFootnotes, markers, budget.hasRawHtml,
        )
        // Raw HTML can introduce extra checkboxes. Never apply a mismatched ordinal to Markdown.
        if (markers.isEmpty() || markers.size != document.taskCount) return document
        if (source.length != markdown.length) {
            // Restore CRLF offsets in source order, even when footnotes render out of order.
            var extra = 0
            var crlf = markdown.indexOf("\r\n")
            val order = if (mayHaveFootnotes) markers.indices.sortedBy { markers[it] } else markers.indices
            for (index in order) {
                while (crlf >= 0 && crlf < markers[index] + extra) {
                    extra++
                    crlf = markdown.indexOf("\r\n", crlf + 2)
                }
                markers[index] += extra
            }
        }
        return document.copy(taskMarkerOffsets = freeze(markers))
    }
}

private class MarkdownBudget(sourceLength: Int, private val options: HtmlParseOptions) : CancellationToken {
    // The syntax tree includes delimiters, wrappers and trivia that are absent from the HTML tree.
    private val maxSyntaxNodes = options.maxNodes * 8L + 1_024
    private val maxSyntaxDepth = (options.maxDepth * 2L + 4).coerceAtMost(512).toInt()
    private var remainingSteps = sourceLength * 16L + maxSyntaxNodes * 16L
    var production: ProductionHolder? = null
    var hasRawHtml = false
        private set
    private var checkedNodes = 0
    private var markerEnd = -1
    private var markerDepth = 0

    override fun checkCancelled() {
        if (--remainingSteps < 0) tooManyNodes()
        val nodes = production?.production ?: return
        if (nodes.size > maxSyntaxNodes) tooManyNodes()
        while (checkedNodes < nodes.size) {
            val node = nodes[checkedNodes++]
            when (node.type) {
                MarkdownTokenTypes.BLOCK_QUOTE,
                MarkdownTokenTypes.LIST_BULLET,
                MarkdownTokenTypes.LIST_NUMBER -> {
                    // Bound runs of explicit nested block markers while the parser is still opening them.
                    if (node.range.first != markerEnd) markerDepth = 0
                    markerEnd = node.range.last
                    if (++markerDepth > options.maxDepth) tooDeep()
                }
                GFMTokenTypes.CHECK_BOX -> if (node.range.first == markerEnd) markerEnd = node.range.last
            }
        }
    }

    fun checkTree(root: ASTNode) {
        production = null
        var remaining = maxSyntaxNodes
        fun visit(node: ASTNode, depth: Int) {
            if (depth > maxSyntaxDepth) tooDeep()
            if (--remaining < 0) tooManyNodes()
            if (node.type == MarkdownElementTypes.HTML_BLOCK || node.type == MarkdownTokenTypes.HTML_TAG) {
                hasRawHtml = true
            }
            if (node.type == GFMElementTypes.TABLE) {
                // GFM pads every short row to the header width, which can amplify sparse input.
                val header = node.children.firstOrNull { it.type == GFMElementTypes.HEADER }
                val columns = header?.children?.count { it.type == GFMTokenTypes.CELL } ?: 0
                val rows = 1 + node.children.count { it.type == GFMElementTypes.ROW }
                if (columns.toLong() * rows > options.maxNodes) tooManyNodes()
            }
            for (child in node.children) visit(child, depth + 1)
        }
        visit(root, 0)
    }

    private fun tooManyNodes(): Nothing = throw HtmlParseException("Markdown 节点数超过允许范围")

    private fun tooDeep(): Nothing = throw HtmlParseException("Markdown 嵌套深度超过允许范围")
}
