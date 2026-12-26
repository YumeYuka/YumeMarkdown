/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.LinkMap
import org.intellij.markdown.parser.LookaheadText
import org.intellij.markdown.parser.MarkerProcessor
import org.intellij.markdown.parser.ProductionHolder
import org.intellij.markdown.parser.markerblocks.MarkerBlock
import org.intellij.markdown.parser.markerblocks.MarkerBlockProvider
import org.intellij.markdown.parser.markerblocks.impl.LinkReferenceDefinitionMarkerBlock
import org.intellij.markdown.parser.markerblocks.providers.LinkReferenceDefinitionProvider
import org.intellij.markdown.parser.sequentialparsers.LocalParsingResult
import org.intellij.markdown.parser.sequentialparsers.RangesListBuilder
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.TokensCache
import org.intellij.markdown.parser.sequentialparsers.impl.InlineLinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.LinkParserUtil
import org.intellij.markdown.parser.sequentialparsers.impl.ReferenceLinkParser

// Case folding can expand a character (for example, German sharp s) into multiple letters.
internal fun referenceKey(label: CharSequence): String = LinkMap.normalizeLabel(label).toString().uppercase()

/** Angle destinations may contain spaces. A title still needs separating whitespace. */
internal class GithubReferenceDefinitions(
    private val stock: LinkReferenceDefinitionProvider,
) : MarkerBlockProvider<MarkerProcessor.StateInfo> by stock {
    override fun createMarkerBlocks(
        pos: LookaheadText.Position,
        productionHolder: ProductionHolder,
        stateInfo: MarkerProcessor.StateInfo,
    ): List<MarkerBlock> {
        if (!MarkerBlockProvider.isStartOfLineWithConstraints(pos, stateInfo.currentConstraints)) return emptyList()
        val text = pos.originalText
        val start = MarkerBlockProvider.passSmallIndent(text, pos.offset)
        val label = LinkReferenceDefinitionProvider.matchLinkLabel(text, start) ?: return emptyList()
        if (text.getOrNull(label.last + 1) != ':') return emptyList()
        fun skipSpace(index: Int): Int {
            var i = index
            while (text.getOrNull(i) == ' ' || text.getOrNull(i) == '\t') i++
            return i
        }
        fun nextPart(index: Int): Int {
            val end = skipSpace(index)
            return if (text.getOrNull(end) == '\n') skipSpace(end + 1) else end
        }
        val from = nextPart(label.last + 2)
        if (text.getOrNull(from) != '<') return stock.createMarkerBlocks(pos, productionHolder, stateInfo)
        var end = from + 1
        while (end < text.length && text[end] != '>') {
            if (text[end] == '\n' || text[end] == '<' || end - from > 999) return emptyList()
            if (text[end] == '\\' && (text.getOrNull(end + 1) == '>' || text.getOrNull(end + 1) == '<' ||
                    text.getOrNull(end + 1) == '\\')) end++
            end++
        }
        if (end >= text.length) return emptyList()
        val after = end + 1
        val titleStart = nextPart(after)
        fun endsLine(index: Int) = text.getOrNull(skipSpace(index)).let { it == null || it == '\n' }
        val title = if (titleStart == after) null else
            LinkReferenceDefinitionProvider.matchLinkTitle(text, titleStart)?.takeIf { endsLine(it.last + 1) }
        if (title == null && !endsLine(after)) return emptyList()
        productionHolder.addProduction(buildList {
            add(SequentialParser.Node(label.first..label.last + 1, MarkdownElementTypes.LINK_LABEL))
            add(SequentialParser.Node(from..after, MarkdownElementTypes.LINK_DESTINATION))
            if (title != null) add(SequentialParser.Node(title.first..title.last + 1, MarkdownElementTypes.LINK_TITLE))
        })
        return listOf(LinkReferenceDefinitionMarkerBlock(
            stateInfo.currentConstraints, productionHolder.mark(), title?.let { it.last + 1 } ?: after,
        ))
    }
}

/** Resolve the innermost link first. Already parsed images and code spans are absent from the ranges. */
internal class GithubInlineLinks(source: String, blocks: () -> ProductionHolder?) : SequentialParser {
    // Block production is complete when the first paragraph is expanded, including forward references.
    private val labels by lazy {
        blocks()?.production.orEmpty().asSequence()
            .filter { it.type == MarkdownElementTypes.LINK_LABEL }
            .map { referenceKey(source.substring(it.range.first, it.range.last)) }
            .toSet()
    }

    override fun parse(tokens: TokensCache, rangesToGlue: List<IntRange>): SequentialParser.ParsingResult {
        val result = SequentialParser.ParsingResultBuilder()
        val open = ArrayDeque<TokensCache.Iterator>()
        val scan by lazy { LinkParserUtil.ScanIndex(tokens, rangesToGlue) }
        val remaining = RangesListBuilder()
        var token: TokensCache.Iterator = tokens.RangesListIterator(rangesToGlue)
        var pending = token
        while (token.type != null) {
            when (token.type) {
                MarkdownTokenTypes.LBRACKET -> open.addLast(token)
                MarkdownTokenTypes.LT -> {
                    // A bracketed URL is already a link. Bare URLs in labels remain plain text.
                    if (open.isNotEmpty() && token.rawLookup(2) == MarkdownTokenTypes.GT) {
                        when (token.rawLookup(1)) {
                            MarkdownTokenTypes.AUTOLINK, MarkdownTokenTypes.EMAIL_AUTOLINK,
                            GFMTokenTypes.GFM_AUTOLINK -> open.clear()
                        }
                    }
                }
                MarkdownTokenTypes.RBRACKET -> {
                    val start = open.removeLastOrNull()
                    if (start != null) {
                        val inline = if (token.rawLookup(1) == MarkdownTokenTypes.LPAREN)
                            InlineLinkParser.parseInlineLink(start, scanIndex = scan)
                                ?.takeIf { validDestination(it.parsedNodes, tokens) }
                        else null
                        val link = inline ?: if (labels.isNotEmpty()) reference(tokens, start, scan) else null
                        if (link != null) {
                            while (pending.index < start.index) {
                                remaining.put(pending.index)
                                pending = pending.advance()
                            }
                            result.withOtherParsingResult(link)
                            open.clear()
                            token = link.iteratorPosition.advance()
                            pending = token
                            continue
                        }
                    }
                }
            }
            token = token.advance()
        }
        while (pending.type != null) {
            remaining.put(pending.index)
            pending = pending.advance()
        }
        return result.withFurtherProcessing(remaining.get())
    }

    private fun reference(
        tokens: TokensCache,
        start: TokensCache.Iterator,
        scan: LinkParserUtil.ScanIndex,
    ): LocalParsingResult? {
        val link = ReferenceLinkParser.parseReferenceLink(start, scan) ?: return null
        val range = link.parsedNodes.firstOrNull { it.type == MarkdownElementTypes.LINK_LABEL }?.range ?: return null
        val from = tokens.filteredTokens[range.first].tokenStart
        val to = tokens.filteredTokens[range.last - 1].tokenEnd
        if (to - from > 1001) return null
        return link.takeIf { referenceKey(tokens.originalText.subSequence(from, to)) in labels }
    }

    private fun validDestination(nodes: Collection<SequentialParser.Node>, tokens: TokensCache): Boolean {
        val range = nodes.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }?.range ?: return true
        val start = tokens.filteredTokens[range.first].tokenStart
        val end = tokens.filteredTokens[range.last - 1].tokenEnd
        val title = nodes.firstOrNull { it.type == MarkdownElementTypes.LINK_TITLE }
        if (title != null && tokens.filteredTokens[title.range.first].tokenStart == end) return false
        val text = tokens.originalText
        if (text[start] == '<') return text[end - 1] == '>' && (start until end).none { text[it] == '\n' }
        return (start until end).none { text[it] <= ' ' || text[it] == '\u007f' }
    }
}
