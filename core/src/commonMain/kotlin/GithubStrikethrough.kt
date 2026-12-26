/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.sequentialparsers.DelimiterParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.TokensCache
import org.intellij.markdown.parser.sequentialparsers.impl.EmphStrongDelimiterParser

/** An escaped star or underscore is punctuation, not part of the following delimiter run. */
internal object GithubEmphasis : DelimiterParser() {
    private val stock = EmphStrongDelimiterParser()

    override fun scan(tokens: TokensCache, iterator: TokensCache.Iterator, delimiters: MutableList<Info>): Int {
        val count = stock.scan(tokens, iterator, delimiters)
        if (count == 0 || iterator.rawLookup(-1) != MarkdownTokenTypes.TEXT ||
            iterator.charLookup(-1) != delimiters.last().marker || tokens.getRawCharAt(iterator.start - 2) != '\\'
        ) return count
        var end = iterator
        repeat(count - 1) { end = end.advance() }
        if (isWhitespace(end, 1) || isPunctuation(end, 1)) {
            for (i in delimiters.size - count until delimiters.size) delimiters[i].canClose = true
        }
        return count
    }

    override fun process(
        tokens: TokensCache,
        iterator: TokensCache.Iterator,
        delimiters: MutableList<Info>,
        result: SequentialParser.ParsingResultBuilder,
    ) = stock.process(tokens, iterator, delimiters, result)
}

/** One or two tildes must close with a run of exactly the same length. */
internal object GithubStrikethrough : DelimiterParser() {
    // The emphasis balancer keys its stacks by marker, not by token type or run length.
    private const val DoubleMarker = '\u0002'

    override fun scan(tokens: TokensCache, iterator: TokensCache.Iterator, delimiters: MutableList<Info>): Int {
        if (iterator.type != GFMTokenTypes.TILDE) return 0
        if (iterator.rawLookup(-1) == GFMTokenTypes.TILDE) return 1
        val double = iterator.rawLookup(1) == GFMTokenTypes.TILDE
        if (double && iterator.rawLookup(2) == GFMTokenTypes.TILDE) return 2
        val right = if (double) iterator.advance() else iterator
        val (open, close) = canOpenClose(tokens, iterator, right, canSplitText = true)
        delimiters.add(Info(GFMTokenTypes.TILDE, iterator.index, canOpen = open, canClose = close,
            marker = if (double) DoubleMarker else '~'))
        return if (double) 2 else 1
    }

    override fun process(
        tokens: TokensCache,
        iterator: TokensCache.Iterator,
        delimiters: MutableList<Info>,
        result: SequentialParser.ParsingResultBuilder,
    ) {
        for (opener in delimiters) {
            if (opener.tokenType != GFMTokenTypes.TILDE || opener.closerIndex < 0) continue
            val end = delimiters[opener.closerIndex].position + if (opener.marker == DoubleMarker) 2 else 1
            result.withNode(SequentialParser.Node(opener.position..end, GFMElementTypes.STRIKETHROUGH))
        }
    }
}
