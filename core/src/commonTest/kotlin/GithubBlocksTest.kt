/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GithubBlocksTest {
    @Test
    fun githubAlertsHaveTitlesAndRetainBlockMarkdown() {
        val source = """
            > [!NOTE]
            > **Bold** text.
            >
            > - Item

            > [!TIP]
            > Tip body

            > [!IMPORTANT]
            > Important body

            > [!WARNING]
            > Warning body

            > [!CAUTION]
            > Caution body
        """.trimIndent()
        val alerts = MarkdownParser.parse(source).elements().filter { it.semantic.kind == HtmlSemanticKind.ALERT }
        assertEquals(listOf("note", "tip", "important", "warning", "caution"), alerts.map { it.semantic.alert?.kind })
        assertEquals(listOf("Note", "Tip", "Important", "Warning", "Caution"), alerts.map { alert ->
            assertEquals("div", alert.tag)
            val title = alert.children.filterIsInstance<HtmlElement>().first()
            assertEquals("p", title.tag)
            assertEquals("markdown-alert-title", title.attr("class"))
            title.text()
        })
        assertEquals("markdown-alert markdown-alert-note", alerts.first().attr("class"))
        assertTrue(alerts.first().children.elements().any { it.tag == "strong" && it.text() == "Bold" })
        assertTrue(alerts.first().children.elements().any { it.tag == "li" && it.text().trim() == "Item" })
        assertTrue(alerts.none { alert -> alert.children.elements().any { it.tag == "svg" } })
    }

    @Test
    fun footnotesAreOrderedByReferenceAndEveryOccurrenceCanNavigateBothWays() {
        val document = MarkdownParser.parse("""
            [^first]: Definition with **formatting**.
            [^unused]: Should not appear.

            First use[^second], next[^first], then[^second].

            [^second]: Definition presented first.${"  "}
            Unindented lazy continuation.

                Another paragraph with [a link](https://example.org).
        """.trimIndent())
        val elements = document.elements()
        val refs = elements.filter { it.semantic.kind == HtmlSemanticKind.FOOTNOTE_REFERENCE }
        assertEquals(listOf("1", "2", "1"), refs.map { it.text() })
        assertEquals(listOf("#user-content-fn-second", "#user-content-fn-first", "#user-content-fn-second"), refs.map { it.attr("href") })
        assertEquals(3, refs.map { it.attr("id") }.toSet().size)
        val section = elements.single { it.semantic.kind == HtmlSemanticKind.FOOTNOTE }
        assertEquals("section", section.tag)
        assertNotNull(section.attr("data-footnotes"))
        assertEquals(section.key, document.children.last { it is HtmlElement }.key)
        val notes = section.children.elements().filter { it.tag == "li" }
        assertEquals(listOf("user-content-fn-second", "user-content-fn-first"), notes.map { it.attr("id") })
        assertTrue(notes.first().text().contains("Unindented lazy continuation."))
        assertTrue(notes.first().children.elements().any { it.tag == "br" })
        assertTrue(notes.first().children.elements().any { it.attr("href") == "https://example.org" })
        assertTrue(notes.last().children.elements().any { it.tag == "strong" && it.text() == "formatting" })
        assertFalse(document.plainText.contains("Should not appear"))
        for ((note, occurrences) in notes.zip(listOf(listOf(refs[0], refs[2]), listOf(refs[1])))) {
            val backlinks = note.children.elements().filter { it.attr("data-footnote-backref") != null }
            assertEquals(occurrences.map { "#${it.attr("id")}" }, backlinks.map { it.attr("href") })
            for ((reference, back) in occurrences.zip(backlinks)) {
                assertEquals(note.key, document.resolveAnchor(assertNotNull(reference.attr("href")))?.nodeKey)
                assertEquals(reference.key, document.resolveAnchor(assertNotNull(back.attr("href")))?.nodeKey)
            }
        }
    }

    @Test
    fun escapedMalformedAndCodeExamplesDoNotCreateBlocksOrReferences() {
        val source = """
            > \[!NOTE]
            > Remains a quote.

            > [!UNKNOWN]
            > Remains a quote too.

            > > [!TIP]
            > > Nested quotation, not an alert.

            Escaped \[^real], unbound [^missing], invalid [^two words], and `[^real]`.

            ```markdown
            > [!CAUTION]
            [^real]: Fence must not supply the definition.
            [^real]
            ```

                > [!WARNING]
                [^real]: Indented code must not supply the definition.

            <div>
            [^real]: Raw HTML must not supply the definition.
            [^real]
            </div>

            Actual[^real].

            [^real]: This definition wins.
            [^real]: Duplicate does not win.
        """.trimIndent()
        val document = MarkdownParser.parse(source)
        assertTrue(document.elements().none { it.semantic.kind == HtmlSemanticKind.ALERT })
        assertEquals(1, document.elements().count { it.semantic.kind == HtmlSemanticKind.FOOTNOTE_REFERENCE })
        assertTrue(document.elements().single { it.semantic.kind == HtmlSemanticKind.FOOTNOTE }.text().contains("This definition wins."))
        assertFalse(document.plainText.contains("Duplicate does not win."))
        assertTrue(document.plainText.contains("[^missing]"))
        assertTrue(document.plainText.contains("[^two words]"))
        assertTrue(document.elements().any { it.tag == "code" && it.text() == "[^real]" })
    }

    @Test
    fun fragmentLabelsAreSafeAndSuffixCollisionsDoNotBreakBacklinks() {
        val document = MarkdownParser.parse("""
            Repeated[^p], suffixed[^p-2], repeated[^p], special[^É&\"#].

            [^p]: Repeated target.
            [^p-2]: Suffixed target.
            [^é&\"#]: Special target.
        """.trimIndent())
        val refs = document.elements().filter { it.semantic.kind == HtmlSemanticKind.FOOTNOTE_REFERENCE }
        val backs = document.elements().filter { it.attr("data-footnote-backref") != null }
        assertEquals(listOf("1", "2", "1", "3"), refs.map { it.text() })
        assertEquals(refs.map { it.key }.toSet(), backs.map {
            document.resolveAnchor(assertNotNull(it.attr("href")))?.nodeKey
        }.toSet())
        assertNotNull(document.resolveAnchor(assertNotNull(refs.last().attr("href"))))
    }

    @Test
    fun cyclicReferencesInsideNotesKeepOneDefinitionPerLabel() {
        val document = MarkdownParser.parse("""
            Start[^a].

            [^a]: First points to [^b].
            [^b]: Second points back to [^a].
        """.trimIndent())
        val elements = document.elements()
        assertEquals(listOf("1", "2", "1"), elements.filter { it.semantic.kind == HtmlSemanticKind.FOOTNOTE_REFERENCE }.map { it.text() })
        val notes = elements.single { it.semantic.kind == HtmlSemanticKind.FOOTNOTE }.children.elements().filter { it.tag == "li" }
        assertEquals(2, notes.size)
        assertEquals(listOf(2, 1), notes.map { note -> note.children.elements().count { it.attr("data-footnote-backref") != null } })
    }

    @Test
    fun commonMarkAndRawHtmlDoNotEnableGithubMarkdownSyntax() {
        val source = "> [!NOTE]\n> Quoted\n\nUse[^x].\n\n[^x]: https://example.org/reference"
        val commonMark = MarkdownParser.parse(source, flavor = MarkdownFlavor.COMMONMARK)
        assertTrue(commonMark.elements().none { it.semantic.kind in GithubKinds })
        assertTrue(commonMark.elements().any { it.tag == "blockquote" })
        assertEquals("https://example.org/reference", commonMark.elements().single { it.tag == "a" }.attr("href"))
        val rawHtml = GithubHtmlParser.parse("<blockquote>[!NOTE]</blockquote><p>[^x]: note</p>")
        assertTrue(rawHtml.elements().none { it.semantic.kind in GithubKinds })
        assertTrue(rawHtml.plainText.contains("[^x]: note"))
    }

    @Test
    fun alertsAndRepeatedFootnoteBacklinksShareTheHtmlLimits() {
        assertFailsWith<HtmlParseException> {
            MarkdownParser.parse("> [!TIP]\n> text", HtmlParseOptions(maxHtmlBytes = 40))
        }
        assertFailsWith<HtmlParseException> {
            MarkdownParser.parse("[^x]".repeat(10) + "\n\n[^x]: body", HtmlParseOptions(maxNodes = 35))
        }
        assertFailsWith<HtmlParseException> {
            MarkdownParser.parse((1..80).joinToString("") { "[^n$it]: " } + "body", HtmlParseOptions(maxDepth = 20))
        }
    }

    private fun Document.elements(): List<HtmlElement> = children.elements()

    private fun List<HtmlNode>.elements(): List<HtmlElement> = buildList {
        fun visit(nodes: List<HtmlNode>) {
            for (node in nodes) if (node is HtmlElement) {
                add(node)
                visit(node.children)
            }
        }
        visit(this@elements)
    }

    private fun HtmlElement.text(): String = buildString {
        for (node in children) when (node) {
            is HtmlText -> append(node.text)
            is HtmlElement -> append(node.text())
        }
    }

    private companion object {
        val GithubKinds = setOf(HtmlSemanticKind.ALERT, HtmlSemanticKind.FOOTNOTE, HtmlSemanticKind.FOOTNOTE_REFERENCE)
    }
}
