/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

/** DOM postprocessing must not autolink a suffix separated from its escape by Markdown lexer tokens. */
internal class MarkdownEscapedWords(source: String) {
    private val ranges = buildList {
        var start = 0
        var offset = 0
        var escaped = false
        while (offset < source.length) {
            val char = source[offset]
            when {
                char.isWhitespace() -> {
                    if (escaped) add(start until offset)
                    start = ++offset
                    escaped = false
                }
                char == '\\' && source.getOrNull(offset + 1)?.isAsciiPunctuation() == true -> {
                    escaped = true
                    offset += 2
                }
                char == '&' && !escaped && source.isReferenceEntity(offset) -> {
                    escaped = true
                    offset++
                }
                else -> offset++
            }
        }
        if (escaped) add(start until offset)
    }

    fun intersects(start: Int, end: Int): Boolean {
        var low = 0
        var high = ranges.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (ranges[middle].last < start) low = middle + 1 else high = middle
        }
        return low < ranges.size && ranges[low].first < end
    }
}

private fun Char.isAsciiPunctuation(): Boolean = this in '!'..'/' || this in ':'..'@' || this in '['..'`' || this in '{'..'~'

private fun String.isReferenceEntity(start: Int): Boolean {
    var end = start + 1
    while (end < length && end - start <= 12) {
        val char = this[end]
        if (char == ';') break
        if (char != '#' && char !in '0'..'9' && char !in 'a'..'z' && char !in 'A'..'Z') return false
        end++
    }
    if (getOrNull(end) != ';') return false
    val body = substring(start + 1, end)
    if (body in ReferenceEntities) return true
    if (!body.startsWith('#')) return false
    val decoded = if (body.startsWith("#x", ignoreCase = true)) body.substring(2).toIntOrNull(16)
        else body.substring(1).toIntOrNull()
    return decoded == '@'.code || decoded == '#'.code || decoded == '/'.code || decoded == '.'.code || decoded == ':'.code
}

private val ReferenceEntities = setOf("commat", "num", "sol", "period", "colon")
