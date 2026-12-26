/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

/** All inputs produce the same sanitized, immutable tree. No network access or UI dependencies. */
fun interface DocumentParser {
    fun parse(source: String, options: HtmlParseOptions): Document

    companion object {
        val Gfm = DocumentParser { source, options -> MarkdownParser.parse(source, options) }
        val CommonMark = DocumentParser { source, options ->
            MarkdownParser.parse(source, options, MarkdownFlavor.COMMONMARK)
        }
        val Html = DocumentParser(GithubHtmlParser::parse)
    }
}
