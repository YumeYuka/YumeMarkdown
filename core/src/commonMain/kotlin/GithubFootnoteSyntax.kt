/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import org.intellij.markdown.MarkdownElementType
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.commonmark.CommonMarkMarkerProcessor
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.flavours.gfm.alert.GitHubAlertMarkerProvider
import org.intellij.markdown.flavours.gfm.table.GitHubTableMarkerProvider
import org.intellij.markdown.parser.LookaheadText
import org.intellij.markdown.parser.MarkerProcessor
import org.intellij.markdown.parser.ProductionHolder
import org.intellij.markdown.parser.constraints.CommonMarkdownConstraints
import org.intellij.markdown.parser.constraints.MarkdownConstraints
import org.intellij.markdown.parser.constraints.extendsPrev
import org.intellij.markdown.parser.constraints.getCharsEaten
import org.intellij.markdown.parser.markerblocks.MarkerBlock
import org.intellij.markdown.parser.markerblocks.MarkerBlockImpl
import org.intellij.markdown.parser.markerblocks.MarkerBlockProvider
import org.intellij.markdown.parser.markerblocks.impl.SetextHeaderMarkerBlock
import org.intellij.markdown.parser.markerblocks.providers.CodeFenceProvider
import org.intellij.markdown.parser.markerblocks.providers.LinkReferenceDefinitionProvider
import org.intellij.markdown.parser.markerblocks.providers.SetextHeaderProvider
import org.intellij.markdown.parser.sequentialparsers.RangesListBuilder
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.TokensCache

internal val FootnoteDefinition = MarkdownElementType("FOOTNOTE_DEFINITION")
internal val FootnoteLabel = MarkdownElementType("FOOTNOTE_LABEL", true)
internal val FootnoteReference = MarkdownElementType("FOOTNOTE_REFERENCE")

// Footnotes are containers with a four-column continuation indent, not link definitions.
private const val FootnoteContainer = '^'
private const val MaxFootnoteLabelLength = 999
private const val MaxMarkerDepth = 512

private fun labelEnd(text: CharSequence, start: Int): Int {
    if (text.getOrNull(start) != '[' || text.getOrNull(start + 1) != '^') return -1
    val begin = start + 2
    var end = begin
    while (end < text.length && end - begin <= MaxFootnoteLabelLength) {
        val char = text[end]
        if (char == ']') return if (end == begin) -1 else end
        if (char.isWhitespace() || char == '[') return -1
        if (char == '\\' && text.getOrNull(end + 1)?.let { it in EscapableBrackets } == true) end++
        end++
    }
    return -1
}

private val EscapableBrackets = setOf('[', ']', '\\')

internal object FootnoteReferenceParser : SequentialParser {
    override fun parse(tokens: TokensCache, rangesToGlue: List<IntRange>): SequentialParser.ParsingResult {
        val result = SequentialParser.ParsingResultBuilder()
        val remainder = RangesListBuilder()
        var token: TokensCache.Iterator = tokens.RangesListIterator(rangesToGlue)
        while (token.type != null) {
            if (token.type == MarkdownTokenTypes.LBRACKET) {
                val end = labelEnd(tokens.originalText, token.start)
                if (end >= 0) {
                    var closing = token
                    while (closing.type != null && closing.start < end) {
                        val next = closing.advance()
                        if (next.start != closing.end) break // Another parser has claimed part of the label.
                        closing = next
                    }
                    if (closing.start == end && closing.type == MarkdownTokenTypes.RBRACKET) {
                        result.withNode(SequentialParser.Node(token.index..closing.index + 1, FootnoteReference))
                        token = closing.advance()
                        continue
                    }
                }
            }
            remainder.put(token.index)
            token = token.advance()
        }
        return result.withFurtherProcessing(remainder.get())
    }
}

internal class GithubMarkerProcessor(production: ProductionHolder, maxDepth: Int) :
    CommonMarkMarkerProcessor(production, GithubConstraints.Base) {
    private val alert = GitHubAlertMarkerProvider()
    private val maxMarkerDepth = maxDepth.coerceAtMost(MaxMarkerDepth)
    private val blockStarters = listOf(FootnoteProvider, object : MarkerBlockProvider<StateInfo> by alert {
        override fun createMarkerBlocks(
            pos: LookaheadText.Position,
            productionHolder: ProductionHolder,
            stateInfo: StateInfo,
        ): List<MarkerBlock> = if (stateInfo.currentConstraints.types.isEmpty()) {
            alert.createMarkerBlocks(pos, productionHolder, stateInfo)
        } else emptyList()
    }) + super.getMarkerBlockProviders()
        .filterNot { it is SetextHeaderProvider }
        .map {
            when (it) {
                is CodeFenceProvider -> GithubFenceProvider
                is LinkReferenceDefinitionProvider -> GithubReferenceDefinitions(it)
                else -> it
            }
        }
    // A setext underline can only promote a paragraph, not an ATX heading or a link definition.
    private val providers = blockStarters + GithubTableProvider(blockStarters) +
        SetextHeaderProvider() + GithubSetextProvider(blockStarters)

    override fun getMarkerBlockProviders(): List<MarkerBlockProvider<StateInfo>> = providers

    override fun createNewMarkerBlocks(pos: LookaheadText.Position, productionHolder: ProductionHolder): List<MarkerBlock> {
        if (stateInfo.nextConstraints.types.size > maxMarkerDepth) throw HtmlParseException("Markdown 嵌套深度超过允许范围")
        return super.createNewMarkerBlocks(pos, productionHolder)
    }

    override fun populateConstraintsTokens(
        pos: LookaheadText.Position,
        constraints: MarkdownConstraints,
        productionHolder: ProductionHolder,
    ) {
        if (constraints !is GithubConstraints) {
            super.populateConstraintsTokens(pos, constraints, productionHolder)
            return
        }
        if (constraints.types.lastOrNull() == FootnoteContainer) return // The definition owns its label token.
        if (!constraints.checkbox) {
            super.populateConstraintsTokens(pos, constraints, productionHolder)
            return
        }
        val checkboxStart = pos.currentLine.indexOf('[', pos.offsetInCurrentLine)
        if (checkboxStart < 0) {
            super.populateConstraintsTokens(pos, constraints, productionHolder)
            return
        }
        val lineStart = pos.offset - pos.offsetInCurrentLine
        val marker = if (constraints.types.lastOrNull() == ')' || constraints.types.lastOrNull() == '.') {
            MarkdownTokenTypes.LIST_NUMBER
        } else MarkdownTokenTypes.LIST_BULLET
        productionHolder.addProduction(listOf(
            SequentialParser.Node(pos.offset..lineStart + checkboxStart, marker),
            SequentialParser.Node(
                lineStart + checkboxStart..lineStart + constraints.getCharsEaten(pos.currentLine),
                GFMTokenTypes.CHECK_BOX,
            ),
        ))
    }
}

/** Only backtick fences prohibit backticks in their info string. */
private object GithubFenceProvider : CodeFenceProvider() {
    private val tilde = Regex("^ {0,3}(~{3,})(.*)$")

    override fun obtainFenceOpeningInfo(pos: LookaheadText.Position, constraints: MarkdownConstraints): OpeningInfo? {
        if (!MarkerBlockProvider.isStartOfLineWithConstraints(pos, constraints)) return null
        val match = tilde.matchEntire(pos.currentLineFromPosition) ?: return super.obtainFenceOpeningInfo(pos, constraints)
        return OpeningInfo(match.groupValues[1], match.groupValues[2])
    }
}

/** The stock setext provider only examines the immediately following line. */
private class GithubSetextProvider(
    private val starters: List<MarkerBlockProvider<MarkerProcessor.StateInfo>>,
) : MarkerBlockProvider<MarkerProcessor.StateInfo> {
    override fun interruptsParagraph(pos: LookaheadText.Position, constraints: MarkdownConstraints) = false

    override fun createMarkerBlocks(
        pos: LookaheadText.Position,
        productionHolder: ProductionHolder,
        stateInfo: MarkerProcessor.StateInfo,
    ): List<MarkerBlock> {
        val constraints = stateInfo.currentConstraints
        if (stateInfo.paragraphBlock != null || constraints != stateInfo.nextConstraints ||
            pos.currentLineFromPosition.isBlank()
        ) return emptyList()
        var line = pos.nextLinePosition()
        while (line != null) {
            val next = constraints.applyToNextLine(line)
            if (!next.extendsPrev(constraints)) break
            val content = line.nextPosition(1 + next.getCharsEaten(line.currentLine)) ?: break
            if (content.offsetInCurrentLine < 0 || content.currentLineFromPosition.isBlank()) break
            if (SetextHeaderProvider.REGEX.matches(content.currentLineFromPosition)) {
                if (content.currentLineFromPosition.trim().contentEquals("-") && constraints.types.isNotEmpty()) break
                val underline = line.offset
                val heading = SetextHeaderMarkerBlock(constraints, productionHolder)
                return listOf(object : MarkerBlock by heading {
                    override fun processToken(pos: LookaheadText.Position, currentConstraints: MarkdownConstraints) =
                        if (pos.offset < underline) MarkerBlock.ProcessingResult.CANCEL
                        else heading.processToken(pos, currentConstraints)
                })
            }
            if (next.addModifierIfNeeded(content, interruptsParagraph = true) != null ||
                starters.any { it.interruptsParagraph(content, next) }
            ) break
            line = line.nextLinePosition()
        }
        return emptyList()
    }
}

/** GFM permits a body row with only its first cell, even without any pipe characters. */
private class GithubTableProvider(
    private val providers: List<MarkerBlockProvider<MarkerProcessor.StateInfo>>,
    private val tables: GitHubTableMarkerProvider = GitHubTableMarkerProvider(),
) : MarkerBlockProvider<MarkerProcessor.StateInfo> by tables {
    override fun createMarkerBlocks(
        pos: LookaheadText.Position,
        productionHolder: ProductionHolder,
        stateInfo: MarkerProcessor.StateInfo,
    ): List<MarkerBlock> {
        val table = tables.createMarkerBlocks(pos, productionHolder, stateInfo).singleOrNull() ?: return emptyList()
        return listOf(object : MarkerBlock by table {
            override fun processToken(
                pos: LookaheadText.Position,
                currentConstraints: MarkdownConstraints,
            ): MarkerBlock.ProcessingResult {
                val result = table.processToken(pos, currentConstraints)
                if (result !== MarkerBlock.ProcessingResult.DEFAULT || pos.offsetInCurrentLine != -1 ||
                    '|' in pos.currentLine || pos.currentLine.isBlank()
                ) return result
                val constraints = table.getBlockConstraints()
                val next = constraints.applyToNextLine(pos)
                if (!next.extendsPrev(constraints)) return result
                val start = next.getCharsEaten(pos.currentLine)
                val content = pos.nextPosition(start + 1) ?: return result
                if (content.offsetInCurrentLine < 0 || content.currentLineFromPosition.isBlank() ||
                    next.addModifierIfNeeded(content, interruptsParagraph = true) != null ||
                    providers.any { it.interruptsParagraph(content, next) }
                ) return result
                val range = content.offset..pos.nextLineOrEofOffset
                productionHolder.addProduction(listOf(
                    // Equal spans close in insertion order: the cell must close before the row.
                    SequentialParser.Node(range, GFMTokenTypes.CELL),
                    SequentialParser.Node(range, GFMElementTypes.ROW),
                ))
                return MarkerBlock.ProcessingResult.CANCEL
            }
        })
    }
}

private class GithubConstraints(
    private val levels: IntArray,
    types: CharArray,
    isExplicit: BooleanArray,
    charsEaten: Int,
    val checkbox: Boolean = false,
) : CommonMarkdownConstraints(levels, types, isExplicit, charsEaten) {
    override val base: CommonMarkdownConstraints get() = Base

    override fun createNewConstraints(
        indents: IntArray,
        types: CharArray,
        isExplicit: BooleanArray,
        charsEaten: Int,
    ): CommonMarkdownConstraints {
        // Match GFMConstraints: the checkbox extends the opening token but not the list marker's indent.
        val type = types.last()
        val hasCheckbox = type.code >= 128
        if (hasCheckbox) types[types.lastIndex] = (type.code - 100).toChar()
        return GithubConstraints(indents, types, isExplicit, charsEaten, hasCheckbox)
    }

    override fun addModifierIfNeeded(pos: LookaheadText.Position?, interruptsParagraph: Boolean): CommonMarkdownConstraints? {
        if (pos != null && pos.offsetInCurrentLine >= 0) {
            val line = pos.currentLine
            val start = MarkerBlockProvider.passSmallIndent(line, pos.offsetInCurrentLine)
            val end = labelEnd(line, start)
            if (end >= 0 && line.getOrNull(end + 1) == ':') {
                if (types.size >= MaxMarkerDepth) throw HtmlParseException("Markdown 嵌套深度超过允许范围")
                var content = end + 2
                while (line.getOrNull(content) == ' ' || line.getOrNull(content) == '\t') content++
                return GithubConstraints(
                    levels + (indent + 4), types + FootnoteContainer, isExplicit + true, content,
                )
            }
        }
        return super.addModifierIfNeeded(pos, interruptsParagraph)
    }

    override fun fetchListMarker(pos: LookaheadText.Position): ListMarkerInfo? {
        val marker = super.fetchListMarker(pos) ?: return null
        val line = pos.currentLine
        var start = pos.offsetInCurrentLine + marker.markerLength
        while (line.getOrNull(start) == ' ' || line.getOrNull(start) == '\t') start++
        val check = line.getOrNull(start + 1)
        return if (line.getOrNull(start) == '[' && line.getOrNull(start + 2) == ']' &&
            (check == ' ' || check == 'x' || check == 'X')) {
            ListMarkerInfo(start + 3 - pos.offsetInCurrentLine, (marker.markerType.code + 100).toChar(), marker.markerLength)
        } else marker
    }

    companion object {
        val Base = GithubConstraints(IntArray(0), CharArray(0), BooleanArray(0), 0)
    }
}

private object FootnoteProvider : MarkerBlockProvider<MarkerProcessor.StateInfo> {
    override fun createMarkerBlocks(
        pos: LookaheadText.Position,
        productionHolder: ProductionHolder,
        stateInfo: MarkerProcessor.StateInfo,
    ): List<MarkerBlock> {
        val constraints = stateInfo.nextConstraints
        if (constraints.types.lastOrNull() != FootnoteContainer || constraints == stateInfo.currentConstraints) {
            return emptyList()
        }
        val lineStart = pos.offset - pos.offsetInCurrentLine
        val start = MarkerBlockProvider.passSmallIndent(pos.currentLine, pos.offsetInCurrentLine)
        val end = labelEnd(pos.currentLine, start)
        if (end < 0) return emptyList()
        productionHolder.addProduction(listOf(SequentialParser.Node(lineStart + start..lineStart + end + 1, FootnoteLabel)))
        return listOf(FootnoteBlock(constraints, productionHolder.mark()))
    }

    override fun interruptsParagraph(pos: LookaheadText.Position, constraints: MarkdownConstraints): Boolean = false
}

private class FootnoteBlock(constraints: MarkdownConstraints, marker: ProductionHolder.Marker) :
    MarkerBlockImpl(constraints, marker) {
    override fun allowsSubBlocks(): Boolean = true
    override fun isInterestingOffset(pos: LookaheadText.Position): Boolean = pos.offsetInCurrentLine == -1
    override fun calcNextInterestingOffset(pos: LookaheadText.Position): Int = pos.nextLineOffset ?: -1
    override fun getDefaultAction(): MarkerBlock.ClosingAction = MarkerBlock.ClosingAction.DONE
    override fun getDefaultNodeType() = FootnoteDefinition

    override fun doProcessToken(pos: LookaheadText.Position, currentConstraints: MarkdownConstraints): MarkerBlock.ProcessingResult =
        if (constraints.applyToNextLine(pos).extendsPrev(constraints)) MarkerBlock.ProcessingResult.PASS
        else MarkerBlock.ProcessingResult.DEFAULT
}
