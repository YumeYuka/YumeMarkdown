/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextDecoration

/** Source highlighting only: all offsets refer to the unchanged code fence text. */
internal class MarkdownFenceLexer(
    private val source: String,
    private val style: HtmlStyles,
    private val maxSpans: Int,
) {
    private enum class Token(val selector: String) {
        Heading("pl-mh"), Quote("pl-c"), ListMarker("pl-ml"), Task("pl-c1"),
        Code("pl-s"), Link("pl-corl"), Label("pl-ent"), Emphasis("pl-mi"),
        Strong("pl-mb"), Strike("pl-mi"),
    }

    private data class Fence(val start: Int, val marker: Char, val width: Int, val quotes: Int, val indent: Int)
    private data class Delimiter(val marker: Char, val start: Int, var end: Int, val canClose: Boolean, val width: Int)

    private val spans = ArrayList<AnnotatedString.Range<SpanStyle>>()
    private val styles = mutableMapOf<Token, SpanStyle>()
    // Failed lookaheads share a budget. A hostile paste stays readable without partial styles.
    private var work = source.length * 16
    private val exhausted get() = work < 0 || spans.size > maxSpans
    private var paragraphStart = -1
    private var paragraphEnd = -1
    private var quoteDepth = 0
    private var listIndent = 0
    private var fence: Fence? = null

    fun highlight(): List<AnnotatedString.Range<SpanStyle>> {
        var start = 0
        while (start < source.length && !exhausted) {
            var end = start
            while (end < source.length && source[end] != '\r' && source[end] != '\n') end++
            line(start, end)
            start = end + if (source.getOrNull(end) == '\r' && source.getOrNull(end + 1) == '\n') 2 else 1
        }
        flushParagraph()
        fence?.let { emit(it.start, source.length, Token.Code) }
        if (exhausted) return emptyList()
        // Enclosing styles precede nested ones (e.g. code inside bold text or a quote inside a fence).
        spans.sortWith(compareBy<AnnotatedString.Range<SpanStyle>> { it.start }.thenByDescending { it.end })
        return spans
    }

    private fun line(start: Int, end: Int) {
        val active = fence
        var base = start
        var quotes = 0
        var content = spaces(base, end)
        val maxQuotes = active?.quotes ?: Int.MAX_VALUE
        while (quotes < maxQuotes && indentWidth(base, content) <= 3 && charAt(content, end) == '>') {
            emit(content, content + 1, Token.Quote)
            quotes++
            base = content + 1
            if (charAt(base, end).isHorizontalSpace()) base++
            content = spaces(base, end)
        }
        val indent = indentWidth(base, content)
        val blank = content == end
        val first = charAt(content, end)
        if (active != null) {
            if (quotes == active.quotes && (blank || indent >= active.indent)) {
                if (indent - active.indent <= 3 && first == active.marker) {
                    val runEnd = run(content, end, active.marker)
                    if (runEnd - content >= active.width && spaces(runEnd, end) == end) {
                        emit(active.start, end, Token.Code)
                        fence = null
                    }
                }
                return
            }
            emit(active.start, start, Token.Code)
            fence = null
        }
        if (quotes != quoteDepth) {
            flushParagraph()
            listIndent = 0
            quoteDepth = quotes
        }
        if (blank) {
            flushParagraph()
            return
        }
        val inList = listIndent > 0
        val outsideList = indent < listIndent
        if (outsideList) listIndent = 0
        if (indent - listIndent >= 4) {
            if (paragraphStart < 0) {
                emit(content, end, Token.Code)
                return
            }
            paragraphEnd = end
            return
        }
        if (paragraphStart >= 0 && !outsideList && (first == '=' || first == '-')) {
            val underline = run(content, end, first)
            if (spaces(underline, end) == end) {
                emit(paragraphStart, end, Token.Heading)
                flushParagraph()
                return
            }
        }
        if (first == '-' || first == '*' || first == '_') {
            var cursor = content
            var markers = 0
            while (charAt(cursor, end) == first) {
                markers++
                cursor = spaces(cursor + 1, end)
            }
            if (markers >= 3 && cursor == end) {
                flushParagraph()
                emit(content, end, Token.ListMarker)
                return
            }
        }
        var markerEnd = listMarkerEnd(content, end)
        // Only an ordered list starting at 1 can interrupt a plain paragraph.
        if (markerEnd > content && paragraphStart >= 0 && !inList && first in '0'..'9' &&
            (first != '1' || markerEnd - content != 2)
        ) markerEnd = content
        if (markerEnd > content) {
            flushParagraph()
            emit(content, markerEnd, Token.ListMarker)
            content = spaces(markerEnd, end)
            val markerIndent = indentWidth(base, markerEnd)
            val contentIndent = indentWidth(base, content)
            val excessPadding = contentIndent - markerIndent > 4
            listIndent = if (content == end || excessPadding) markerIndent + 1 else contentIndent
            if (excessPadding) {
                emit(content, end, Token.Code)
                return
            }
            if (charAt(content, end) == '[' && charAt(content + 1, end) in " xX" &&
                charAt(content + 2, end) == ']' && boundary(content + 3, end)
            ) {
                emit(content, content + 3, Token.Task)
                content = spaces(content + 3, end)
                if (content < end) startParagraph(content, end)
                return
            }
        }
        val marker = charAt(content, end)
        if (marker == '`' || marker == '~') {
            val delimiterEnd = run(content, end, marker)
            if (delimiterEnd - content >= 3 && (marker == '~' || !containsBacktick(delimiterEnd, end))) {
                flushParagraph()
                fence = Fence(content, marker, delimiterEnd - content, quotes, listIndent)
                return
            }
        }
        if (marker == '#') {
            val headingEnd = run(content, end, marker)
            if (headingEnd - content <= 6 && boundary(headingEnd, end)) {
                flushParagraph()
                emit(content, end, Token.Heading)
                inline(spaces(headingEnd, end), end)
                return
            }
        }
        if (content < end) startParagraph(content, end)
    }

    private fun startParagraph(start: Int, end: Int) {
        if (paragraphStart < 0) paragraphStart = start
        paragraphEnd = end
    }

    private fun flushParagraph() {
        if (paragraphStart >= 0 && !exhausted) inline(paragraphStart, paragraphEnd)
        paragraphStart = -1
    }

    private fun inline(start: Int, end: Int) {
        var cursor = start
        var brackets: ArrayDeque<Int>? = null
        var delimiters: ArrayList<Delimiter>? = null
        var missingCodeWidths: MutableSet<Int>? = null
        while (cursor < end && !exhausted) {
            val at = cursor++
            val marker = source[at]
            when (marker) {
                '\\' -> if (charAt(cursor, end).isEscapable()) cursor++
                '`' -> {
                    cursor = run(cursor, end, marker)
                    val width = cursor - at
                    if (missingCodeWidths?.contains(width) != true) {
                        val close = closeCode(cursor, end, width)
                        if (close > cursor) {
                            emit(at, close, Token.Code)
                            cursor = close
                        } else {
                            val missing = missingCodeWidths ?: mutableSetOf<Int>().also { missingCodeWidths = it }
                            missing.add(width)
                        }
                    }
                }
                '[', '!' -> if (marker == '[' || charAt(cursor, end) == '[') {
                    if (marker == '!') cursor++
                    val open = brackets ?: ArrayDeque<Int>().also { brackets = it }
                    open.addLast(at)
                }
                ']' -> {
                    val open = brackets?.removeLastOrNull()
                    if (open != null && charAt(cursor, end) == '(') {
                        val after = link(open, at, end)
                        if (after != null) {
                            cursor = after
                            val pending = delimiters
                            if (pending != null) {
                                while (pending.lastOrNull()?.start?.let { it > open } == true) {
                                    pending.removeAt(pending.lastIndex)
                                }
                            }
                        }
                    }
                }
                '*', '_', '~' -> {
                    cursor = run(cursor, end, marker)
                    val width = cursor - at
                    if (marker == '~' && width > 2) continue
                    val left = if (at == start) ' ' else source[at - 1]
                    val right = if (cursor == end) ' ' else source[cursor]
                    val leftPunctuation = left.isDelimiterPunctuation()
                    val rightPunctuation = right.isDelimiterPunctuation()
                    val leftFlanking = !right.isWhitespace() && (!rightPunctuation || left.isWhitespace() || leftPunctuation)
                    val rightFlanking = !left.isWhitespace() && (!leftPunctuation || right.isWhitespace() || rightPunctuation)
                    val canOpen = leftFlanking && (marker != '_' || !rightFlanking || leftPunctuation)
                    val canClose = rightFlanking && (marker != '_' || !leftFlanking || rightPunctuation)
                    val pending = delimiters ?: ArrayList<Delimiter>().also { delimiters = it }
                    val remaining = if (canClose) closeEmphasis(pending, marker, at, width, canOpen) else at
                    if (canOpen && remaining < cursor) pending.add(Delimiter(marker, remaining, cursor, canClose, width))
                }
            }
        }
    }

    private fun closeEmphasis(pending: ArrayList<Delimiter>, marker: Char, start: Int, width: Int, canOpen: Boolean): Int {
        var cursor = start
        var index = pending.lastIndex
        while (index >= 0 && cursor < start + width && !exhausted && work-- >= 0) {
            val open = pending[index]
            val available = minOf(open.end - open.start, start + width - cursor)
            val excluded = marker != '~' && (canOpen || open.canClose) && (open.width + width) % 3 == 0 &&
                (open.width % 3 != 0 || width % 3 != 0)
            if (open.marker == marker && !excluded && (marker != '~' || open.width == width)) {
                while (pending.lastIndex > index) pending.removeAt(pending.lastIndex)
                val used = if (available >= 2) 2 else 1
                emit(open.end - used, cursor + used, when {
                    marker == '~' -> Token.Strike
                    used == 2 -> Token.Strong
                    else -> Token.Emphasis
                })
                open.end -= used
                cursor += used
                if (open.end == open.start) pending.removeAt(index--)
            } else {
                index--
            }
        }
        return cursor
    }

    private fun closeCode(from: Int, end: Int, width: Int): Int {
        var cursor = from
        while (cursor < end && work-- >= 0) {
            if (source[cursor] != '`') {
                cursor++
            } else {
                val next = run(cursor, end, '`')
                work -= next - cursor - 1
                if (next - cursor == width) return next
                cursor = next
            }
        }
        return -1
    }

    private fun link(open: Int, close: Int, end: Int): Int? {
        val start = spaces(close + 2, end)
        val angle = charAt(start, end) == '<'
        var cursor = start + if (angle) 1 else 0
        var depth = 0
        while (cursor < end && work-- >= 0) {
            val char = source[cursor]
            if (char == '\\' && charAt(cursor + 1, end).isEscapable()) {
                cursor += 2
                continue
            }
            if (angle) {
                if (char == '>' || char == '<' || char == '\r' || char == '\n') break
            } else {
                if (char.isWhitespace()) break
                if (char == '(') depth++
                if (char == ')') {
                    if (depth == 0) break
                    depth--
                }
            }
            cursor++
        }
        if (depth > 0 || angle && charAt(cursor, end) != '>') return null
        if (angle) cursor++
        val destinationEnd = cursor
        cursor = spaces(cursor, end)
        if (cursor > destinationEnd && charAt(cursor, end) in "\"'(") {
            val titleEnd = if (source[cursor] == '(') ')' else source[cursor]
            cursor++
            while (cursor < end && source[cursor] != titleEnd && work-- >= 0) {
                if (source[cursor] == '\\' && charAt(cursor + 1, end).isEscapable()) cursor++
                cursor++
            }
            if (charAt(cursor++, end) != titleEnd) return null
            cursor = spaces(cursor, end)
        }
        if (charAt(cursor, end) != ')') return null
        emit(open, close + 1, Token.Label)
        emit(start, destinationEnd, Token.Link)
        return cursor + 1
    }

    private fun emit(start: Int, end: Int, token: Token) {
        if (start >= end || exhausted) return
        val span = styles.getOrPut(token) {
            val base = style.inlineStyleForClasses(setOf(token.selector))
            if (token == Token.Strike) base.copy(fontStyle = null, textDecoration = TextDecoration.LineThrough) else base
        }
        spans += AnnotatedString.Range(span, start, end)
    }

    private fun listMarkerEnd(start: Int, end: Int): Int {
        val marker = charAt(start, end)
        if (marker == '-' || marker == '+' || marker == '*') return if (boundary(start + 1, end)) start + 1 else start
        if (marker !in '0'..'9') return start
        var cursor = start + 1
        while (cursor - start < 10 && charAt(cursor, end) in '0'..'9') cursor++
        return if (cursor - start <= 9 && (charAt(cursor, end) == '.' || charAt(cursor, end) == ')') &&
            boundary(cursor + 1, end)
        ) cursor + 1 else start
    }

    private fun containsBacktick(start: Int, end: Int): Boolean {
        for (i in start until end) if (source[i] == '`') return true
        return false
    }

    private fun spaces(start: Int, end: Int): Int {
        var cursor = start
        while (cursor < end && source[cursor].isHorizontalSpace()) cursor++
        return cursor
    }

    private fun indentWidth(start: Int, end: Int): Int {
        var width = 0
        for (i in start until end) width += if (source[i] == '\t') 4 - width % 4 else 1
        return width
    }

    private fun run(start: Int, end: Int, marker: Char): Int {
        var cursor = start
        while (cursor < end && source[cursor] == marker) cursor++
        return cursor
    }

    private fun boundary(at: Int, end: Int) = at == end || charAt(at, end).isHorizontalSpace()
    private fun charAt(at: Int, end: Int) = if (at < end) source[at] else '\u0000'
    private fun Char.isHorizontalSpace() = this == ' ' || this == '\t'
    private fun Char.isEscapable() = this in '!'..'/' || this in ':'..'@' || this in '['..'`' || this in '{'..'~'
    private fun Char.isDelimiterPunctuation() = isEscapable() || when (category) {
        CharCategory.CONNECTOR_PUNCTUATION, CharCategory.DASH_PUNCTUATION, CharCategory.START_PUNCTUATION,
        CharCategory.END_PUNCTUATION, CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION,
        CharCategory.OTHER_PUNCTUATION, CharCategory.MATH_SYMBOL, CharCategory.CURRENCY_SYMBOL,
        CharCategory.MODIFIER_SYMBOL, CharCategory.OTHER_SYMBOL -> true
        else -> false
    }
}
