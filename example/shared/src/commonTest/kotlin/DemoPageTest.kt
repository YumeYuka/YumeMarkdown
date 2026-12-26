/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import moe.yumeyuka.markdown.core.Document
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.HtmlNode
import moe.yumeyuka.markdown.core.HtmlParseOptions
import moe.yumeyuka.markdown.core.HtmlSemanticKind
import moe.yumeyuka.markdown.core.MermaidDiagram
import moe.yumeyuka.markdown.core.NodeRole
import moe.yumeyuka.markdown.core.parseMermaidDiagram
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class DemoPageTest {
    @Test
    fun everyDocumentOpensWithAHeadingAndNeedsNoRemoteImages() {
        for (page in DemoPage.entries) {
            val document = page.parse()
            assertEquals("h1", document.children.filterIsInstance<HtmlElement>().first().tag, page.title)
            assertFalse(document.hasRemoteImages, page.title)
        }
    }

    @Test
    fun overviewSupportsFootnoteRoundTripAndChecklistNavigation() {
        val document = DemoPage.Overview.parse()
        val elements = document.elements()
        assertEquals(listOf(true, false, false), elements.mapNotNull { it.semantic.task?.checked })
        val checklist = elements.single { it.tag == "h2" && it.textContent() == "Field checklist" }
        val jump = elements.single { it.tag == "a" && it.textContent() == "Jump to the field checklist" }
        assertEquals(checklist.key, document.targetOf(jump))

        val reference = elements.single { it.semantic.kind == HtmlSemanticKind.FOOTNOTE_REFERENCE }
        val noteKey = document.targetOf(reference)
        val note = elements.single { it.key == noteKey }
        assertTrue(note.textContent().contains("marked zero"))
        val back = elements.single { it.attr("data-footnote-backref") != null }
        assertEquals(reference.key, document.targetOf(back))
    }

    @Test
    fun syntaxExamplesKeepTheirFormattingAndNavigationTargets() {
        val document = DemoPage.Syntax.parse()
        val nodes = document.elements()
        assertEquals(listOf("note", "tip", "important", "warning", "caution"), nodes.mapNotNull { it.semantic.alert?.kind })
        assertEquals(listOf(true, false), nodes.mapNotNull { it.semantic.task?.checked })
        assertTrue(nodes.any { it.role == NodeRole.Inline.MATH && it.semantic.math?.expression != null })
        assertTrue(nodes.any { it.tag == "td" && it.textContent() == "High | low" })
        assertTrue(nodes.any { it.tag == "strong" && it.children.elements().any { child -> child.tag == "em" } })
        assertTrue("*literal stars*" in document.plainText)
        assertFalse("This comment" in document.plainText)
        val links = nodes.filter { it.tag == "a" }
        for (link in links.filter { it.attr("href")?.startsWith('#') == true }) document.targetOf(link)
        val examples = nodes.filter { it.tag == "h3" && it.textContent() == "Example" }
        assertEquals(examples[1].key, document.resolveAnchor("#example-1")?.nodeKey)
        val details = nodes.single { it.role == NodeRole.Block.DETAILS }
        assertTrue(details.children.elements().any { it.key == document.resolveAnchor("#field-note")?.nodeKey })
        val references = links.filter { it.role == NodeRole.Inline.FOOTNOTE_REFERENCE }
        assertEquals(2, references.size)
        assertEquals(document.targetOf(references.first()), document.targetOf(references.last()))
        assertEquals(references.map { it.key }, links.filter { it.attr("data-footnote-backref") != null }.map { document.targetOf(it) })
    }

    @Test
    fun discussionUsesIssueContextWithoutLinkingQuotedReferences() {
        val page = DemoPage.Discussion
        val document = page.parse()
        val elements = document.elements()
        val links = elements.filter { it.tag == "a" }
        assertEquals(
            listOf(
                "https://github.com/mira-field",
                "https://github.com/harbor-labs/tide-log/issues/38",
                "https://github.com/harbor-labs/station-kit/issues/12",
            ),
            links.map { it.attr("href") },
        )
        assertTrue(links.first().hasClass("user-mention-viewer"))
        assertEquals(listOf("note", "important", "warning"), elements.mapNotNull { it.semantic.alert?.kind })
        assertEquals(
            setOf("#087F5B", "rgb(180, 83, 9)", "hsl(218, 18%, 48%)", "#38"),
            elements.filter { it.role == NodeRole.Inline.CODE }.map { it.textContent() }.toSet(),
        )
        assertTrue(elements.any { it.tag == "br" })

        val withoutContext = page.parse(HtmlParseOptions()).elements()
        assertFalse(withoutContext.any { it.tag == "a" || it.tag == "br" })
    }

    @Test
    fun checkingAnIssueTaskEditsOnlyThatMarkerAndCanBeUndone() {
        val page = DemoPage.Discussion
        val source = "```\n- [ ] not a task\n```\n\n" + page.source
        val document = page.parser.parse(source, page.options)
        val tasks = document.elements().mapNotNull { it.semantic.task }
        assertEquals(listOf(true, false, false), tasks.map { it.checked })
        val edited = source.withTaskChecked(document, tasks[1].position, true)
        assertEquals(source.replace("[ ] Test the new labels", "[x] Test the new labels"), edited)
        val preview = page.parser.parse(edited, page.options)
        assertEquals(listOf(true, true, false), preview.elements().mapNotNull { it.semantic.task?.checked })
        assertEquals(source, edited.withTaskChecked(preview, tasks[1].position, false))
    }

    @Test
    fun codeKeepsTheDiffLanguageAndBothVersionsOfTheLine() {
        val code = DemoPage.Code.parse().elements().filter { it.tag == "code" }
        val kotlin = code.single { it.hasClass("language-kotlin") }.textContent()
        assertTrue(kotlin.contains("?: \"No reading\""))
        val diff = code.single { it.hasClass("language-diff") }.textContent().lines()
        assertTrue("-    return (reading.levelCm ?: 0).toString()" in diff)
        assertTrue("+    return reading.levelCm?.toString().orEmpty()" in diff)
        val markdown = code.single { it.hasClass("language-markdown") }.textContent()
        assertTrue("```json\n{ \"levelCm\": null }\n```" in markdown)
        assertTrue("- [ ] Replace ~~unknown~~" in markdown)
    }

    @Test
    fun diagramsAreDrawableAndKeepTheirSourceWhenFeaturesAreDisabled() {
        val page = DemoPage.Diagrams
        val elements = page.parse().elements()
        val math = elements.mapNotNull { it.semantic.math }.single()
        assertTrue(math.display)
        assertNotNull(math.expression)
        val charts = elements.mapNotNull { it.semantic.mermaid?.source }
        assertEquals(2, charts.size)
        val (flow, sequence) = charts.map { assertNotNull(parseMermaidDiagram(it), it) }
        assertEquals(MermaidDiagram.Direction.TD, flow.direction)
        assertTrue(flow.nodes.any { it.shape == MermaidDiagram.Shape.DECISION })
        assertTrue(flow.edges.any { it.from == "D" && it.to == "A" && it.dashed })
        assertEquals(MermaidDiagram.Direction.SEQUENCE, sequence.direction)
        assertTrue(sequence.edges.any { it.from == "C" && it.to == "B" && it.label == "Confirm receipt" })

        val fallback = page.parse(
            page.options.copy(features = page.options.features.copy(math = false, mermaid = false)),
        ).elements()
        assertTrue(fallback.none { it.semantic.math != null || it.semantic.mermaid != null })
        assertEquals(
            listOf(math.source.trim()) + charts.map { it.trim() },
            fallback.filter { it.role == NodeRole.Block.CODE }.map { it.textContent().trim() },
        )
    }

    @Test
    fun svgPreservesNativeMotionAndHasALabelFallback() {
        val page = DemoPage.Svg
        val svg = page.parse().elements().single { it.role == NodeRole.Inline.SVG }
        val label = "Radar sweep across three harbor markers"
        assertEquals(label, svg.attr("aria-label"))
        assertTrue(svg.children.elements().any { it.tag == "animateTransform" && it.attr("type") == "rotate" })
        assertTrue(svg.children.elements().any { it.tag == "animate" && it.attr("attributeName") == "r" })

        val markup = page.source.substring(page.source.indexOf("<svg"), page.source.indexOf("</svg>") + 6)
        val sanitized = assertNotNull(sanitizeSvgDocument(markup))
        val timeline = assertNotNull(sanitized.timeline)
        assertNotEquals(timeline.markupAt(0), timeline.markupAt(1500))
        assertFalse("<animate" in sanitized.rasterMarkup)

        val fallback = page.parse(page.options.copy(features = page.options.features.copy(svg = false)))
        assertTrue(label in fallback.plainText)
        assertTrue(fallback.elements().none { it.role == NodeRole.Inline.SVG })
        assertFalse("<svg" in fallback.plainText)
    }

    @Test
    fun htmlRetainsGithubAlertDetailsAndLocalLinks() {
        val document = DemoPage.Html.parse()
        val elements = document.elements()
        assertEquals("important", elements.mapNotNull { it.semantic.alert?.kind }.single())
        val details = elements.single { it.role == NodeRole.Block.DETAILS }
        assertTrue(details.children.elements().any { it.hasClass("pl-s") && it.textContent() == "\"north-pier\"" })
        assertTrue(elements.any { it.role == NodeRole.Block.TABLE })
        val headingKeys = elements.filter { it.role == NodeRole.Block.HEADING }.associate { it.textContent() to it.key }
        val links = elements.filter { it.tag == "a" }
        assertEquals(
            listOf(headingKeys.getValue("Event log"), headingKeys.getValue("North Pier shift handoff")),
            links.map { document.targetOf(it) },
        )
    }

    @Test
    fun longReadContentsReachEverySectionAndTheEndLinksBack() {
        val document = DemoPage.LongRead.parse()
        val elements = document.elements()
        val contents = elements.single { it.tag == "h2" && it.textContent() == "Contents" }
        val contentsList = elements.dropWhile { it.key != contents.key }.drop(1).first()
        val sectionLinks = contentsList.children.elements().filter { it.tag == "a" }
        val sections = elements.filter { it.tag == "h2" && it.key != contents.key }
        assertEquals(sections.map { it.key }, sectionLinks.map { document.targetOf(it) })
        val lastSection = sections.last()
        val returnLinks = elements.dropWhile { it.key != lastSection.key }.filter { it.tag == "a" }
        assertEquals(
            listOf(contents.key, elements.single { it.tag == "h1" }.key),
            returnLinks.map { document.targetOf(it) },
        )
    }

    private fun DemoPage.parse(options: HtmlParseOptions = this.options): Document = parser.parse(source, options)

    private fun Document.targetOf(link: HtmlElement): String =
        assertNotNull(resolveAnchor(assertNotNull(link.attr("href"))), link.textContent()).nodeKey

    private fun Document.elements(): List<HtmlElement> = children.elements()

    private fun List<HtmlNode>.elements(): List<HtmlElement> = buildList {
        fun visit(node: HtmlNode) {
            if (node !is HtmlElement) return
            add(node)
            node.children.forEach(::visit)
        }
        this@elements.forEach(::visit)
    }
}
