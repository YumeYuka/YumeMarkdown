/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GithubProseTest {
    @Test
    fun respectsStrikethroughDelimiterWidthAndDoesNotTreatEqualsAsHighlighting() {
        val doc = MarkdownParser.parse("~first~ and ~~**second**~~ and ==literal==")
        val elements = doc.children.filterIsInstance<HtmlElement>().single().children.filterIsInstance<HtmlElement>()
        assertEquals(listOf("del", "del"), elements.map { it.tag })
        assertEquals("first and second and ==literal==", doc.plainText)
        for (source in listOf("~mixed~~", "~~mixed~", "a ~~~triple~~~", "~ padded ~", "`~code~`")) {
            val paragraph = MarkdownParser.parse(source).children.single() as HtmlElement
            assertFalse(paragraph.children.filterIsInstance<HtmlElement>().any { it.tag == "del" }, source)
        }
    }

    @Test
    fun expandsUnicodeAndCustomAliasesOnlyInGfmProse() {
        val doc = MarkdownParser.parse(":wave: :+1: :shipit: :rocket: :unknown: `:wave:` \\:wave:")
        assertEquals("\uD83D\uDC4B \uD83D\uDC4D :shipit: \uD83D\uDE80 :unknown: :wave: :wave:", doc.plainText)
        val image = (doc.children.single() as HtmlElement).children.filterIsInstance<HtmlElement>().single { it.tag == "img" }
        assertEquals("https://github.githubassets.com/images/icons/emoji/shipit.png?v8", image.attr("src"))
        assertTrue(doc.hasRemoteImages)
        assertEquals(":wave:", MarkdownParser.parse(":wave:", flavor = MarkdownFlavor.COMMONMARK).plainText)
        assertEquals(":wave:", GithubHtmlParser.parse("<p>:wave:</p>").plainText)
        assertEquals(":shipit:", MarkdownParser.parse("```\n:shipit:\n```").plainText.trim())
    }

    @Test
    fun lineBreaksAndColorChipsRequireConversationContext() {
        val source = "one\ntwo  \nthree `#0969da`"
        for (path in listOf("issues/1", "pull/2", "discussions/3", "blob/main/file.md", "commit/" + "a".repeat(40))) {
            val options = HtmlParseOptions(pageUrl = "https://github.com/user/project/$path")
            val doc = MarkdownParser.parse(source, options)
            val children = (doc.children.single() as HtmlElement).children.filterIsInstance<HtmlElement>()
            val conversation = path.substringBefore('/') in setOf("issues", "pull", "discussions")
            assertEquals(if (conversation) 2 else 1, children.count { it.tag == "br" }, path)
            assertEquals(conversation, children.single { it.tag == "code" }.hasClass("color-preview"), path)
        }
    }
}
