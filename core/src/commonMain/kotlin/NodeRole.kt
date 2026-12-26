/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

/** Input-independent roles. HTML attributes remain available for layout and custom renderers. */
sealed interface NodeRole {
    enum class Block : NodeRole {
        HEADING, PARAGRAPH, QUOTE, LIST, LIST_ITEM, CODE, TABLE, DIVIDER, DETAILS, ALERT,
        SUGGESTION, MATH, MERMAID, FOOTNOTES, CONTAINER,
    }

    enum class Inline : NodeRole {
        TEXT, STRONG, EMPHASIS, STRIKETHROUGH, CODE, LINK, IMAGE, SVG, MATH, CHECKBOX,
        FOOTNOTE_REFERENCE, BREAK, KEYBOARD, MEDIA, SPAN,
    }
}

internal fun HtmlElement.documentRole(): NodeRole = when (semantic.kind) {
    HtmlSemanticKind.ALERT -> NodeRole.Block.ALERT
    HtmlSemanticKind.SUGGESTION -> NodeRole.Block.SUGGESTION
    HtmlSemanticKind.MATH -> if (semantic.math?.display == true) NodeRole.Block.MATH else NodeRole.Inline.MATH
    HtmlSemanticKind.MERMAID -> NodeRole.Block.MERMAID
    HtmlSemanticKind.FOOTNOTE -> NodeRole.Block.FOOTNOTES
    HtmlSemanticKind.FOOTNOTE_REFERENCE -> NodeRole.Inline.FOOTNOTE_REFERENCE
    HtmlSemanticKind.TASK_CHECKBOX -> NodeRole.Inline.CHECKBOX
    HtmlSemanticKind.GENERIC, HtmlSemanticKind.TASK_LIST_BLOCK -> when (tag) {
        "h1", "h2", "h3", "h4", "h5", "h6" -> NodeRole.Block.HEADING
        "p" -> NodeRole.Block.PARAGRAPH
        "blockquote" -> NodeRole.Block.QUOTE
        "ul", "ol" -> NodeRole.Block.LIST
        "li" -> NodeRole.Block.LIST_ITEM
        "pre" -> NodeRole.Block.CODE
        "table" -> NodeRole.Block.TABLE
        "hr" -> NodeRole.Block.DIVIDER
        "details" -> NodeRole.Block.DETAILS
        "div", "section", "article", "main", "figure", "aside", "header", "footer", "nav",
        "address", "center", "summary", "figcaption", "dl", "dt", "dd", "thead", "tbody",
        "tfoot", "tr", "th", "td" -> NodeRole.Block.CONTAINER
        "b", "strong" -> NodeRole.Inline.STRONG
        "i", "em" -> NodeRole.Inline.EMPHASIS
        "s", "del", "strike" -> NodeRole.Inline.STRIKETHROUGH
        "code" -> NodeRole.Inline.CODE
        "a" -> NodeRole.Inline.LINK
        "img", "picture" -> NodeRole.Inline.IMAGE
        "svg" -> NodeRole.Inline.SVG
        "br" -> NodeRole.Inline.BREAK
        "kbd" -> NodeRole.Inline.KEYBOARD
        "audio", "video" -> NodeRole.Inline.MEDIA
        else -> NodeRole.Inline.SPAN
    }
}
