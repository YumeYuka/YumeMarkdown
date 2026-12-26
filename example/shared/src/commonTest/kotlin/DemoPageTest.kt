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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import moe.yumeyuka.markdown.compose.HtmlStyles
import moe.yumeyuka.markdown.compose.MarkdownDefaults
import moe.yumeyuka.markdown.compose.SyntaxHighlighting
import moe.yumeyuka.markdown.core.Document
import moe.yumeyuka.markdown.core.DocumentParser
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
    fun everyDocumentOpensWithAHeadingAndAllImagesAreAvailableOffline() {
        for (page in DemoPage.entries) {
            val document = page.parse()
            assertEquals("h1", document.children.filterIsInstance<HtmlElement>().first().tag, page.title)
            if (page != DemoPage.Images && page != DemoPage.Profile) assertFalse(document.hasRemoteImages, page.title)
            for (node in document.elements()) {
                val media = node.semantic.media ?: continue
                if (node.tag == "img" && media.url != profileCardUrl) assertNotNull(bundledImage(media.url), media.url)
                for (candidate in media.candidates) assertNotNull(bundledImage(candidate.url), candidate.url)
            }
        }
    }

    @Test
    fun profileLinksToTheBundledCardAndBothFeaturedRepositories() {
        val document = DemoPage.Profile.parse()
        val nodes = document.elements()
        assertEquals(profileCardUrl, nodes.single { it.tag == "img" }.semantic.media?.url)
        val links = nodes.filter { it.tag == "a" }
        val projects = links.single { it.attr("href") == "#featured-projects" }
        assertEquals("Featured projects", nodes.single { it.key == document.targetOf(projects) }.textContent())
        assertEquals(
            listOf("https://github.com/YumeYuka/YumeMarkdown", "https://github.com/ShiinaSaku/Github-Card"),
            links.filter { it.children.elements().any { child -> child.tag == "svg" } }.map { it.attr("href") },
        )
    }

    @Test
    fun overviewSupportsFootnotesChecklistNavigationAndBothDisclosureStates() {
        val document = DemoPage.Overview.parse()
        val elements = document.elements()
        assertEquals(listOf(true, false, false), elements.mapNotNull { it.semantic.task?.checked })
        val guide = elements.single { it.tag == "h2" && it.textContent() == "Example guide" }
        val jump = elements.single { it.tag == "a" && it.textContent() == "Jump to the examples" }
        assertEquals(guide.key, document.targetOf(jump))
        val sections = elements.filter { it.role == NodeRole.Block.DETAILS }
        assertEquals(listOf(true, false), sections.map { it.attr("open") != null })
        assertTrue(sections.last().children.elements().any { it.hasClass("language-kotlin") })

        val reference = elements.single { it.semantic.kind == HtmlSemanticKind.FOOTNOTE_REFERENCE }
        val noteKey = document.targetOf(reference)
        val note = elements.single { it.key == noteKey }
        assertTrue(note.textContent().contains("Reset restores"))
        val back = elements.single { it.attr("data-footnote-backref") != null }
        assertEquals(reference.key, document.targetOf(back))
    }

    @Test
    fun syntaxExamplesKeepTheirFormattingAndNavigationTargets() {
        val document = DemoPage.Syntax.parse()
        val nodes = document.elements()
        assertEquals((1..6).map { "h$it" }.toSet(), nodes.filter { it.role == NodeRole.Block.HEADING }.map { it.tag }.toSet())
        assertTrue(nodes.any { it.tag == "ol" && it.attr("start") == "100" })
        assertEquals(3, nodes.single { it.tag == "p" && it.textContent().startsWith("Two trailing spaces") }
            .children.elements().count { it.tag == "br" })
        assertEquals(2, nodes.count { it.role == NodeRole.Block.TABLE })
        assertEquals(listOf("left", "center", "right"), nodes.filter { it.tag == "th" }.take(3).map { it.attr("align") })
        assertTrue(nodes.any { it.tag == "del" && it.textContent() == "deleted" })
        assertTrue(nodes.any { it.tag == "ins" && it.textContent() == "underlined" })
        assertTrue(nodes.any { it.tag == "sub" && it.textContent() == "2" })
        assertTrue(nodes.any { it.tag == "sup" && it.textContent() == "2" })
        assertTrue(":+1: becomes \uD83D\uDC4D" in document.plainText)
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
    fun imagesResolveAgainstTheReadmeAndKeepThemeCandidatesAndAnchor() {
        val document = DemoPage.Images.parse()
        val nodes = document.elements()
        val root = "https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/hokusai/"
        val picture = nodes.single { it.tag == "picture" }.children.elements()
        assertEquals(
            mapOf("(prefers-color-scheme: dark)" to "${root}storm.jpg", "(prefers-color-scheme: light)" to "${root}red_fuji.jpg"),
            picture.filter { it.tag == "source" }.associate {
                assertNotNull(it.attr("media")) to assertNotNull(it.semantic.media).candidates.single().url
            },
        )
        val images = nodes.filter { it.tag == "img" }
        assertEquals(listOf("red_fuji", "wave", "ejiri", "kajikazawa").map { "$root$it.jpg" }, images.map { it.attr("src") })
        assertTrue(images.all { !it.attr("alt").isNullOrBlank() })
        val links = nodes.filter { it.tag == "a" }
        assertEquals(
            listOf("docs/guide.md", "README.md", "LICENSE").map { "https://github.com/YumeYuka/YumeMarkdown/blob/main/$it" },
            links.take(3).map { it.attr("href") },
        )
        val linkedImage = links.single { it.children.elements().any { child -> child.tag == "img" } }
        assertEquals(nodes.first().key, document.targetOf(linkedImage))
    }

    @Test
    fun referencesPreserveTargetsWhenShortenedAndKeepEscapesLiteral() {
        val document = DemoPage.References.parse()
        val nodes = document.elements()
        val links = nodes.filter { it.tag == "a" }
        val repo = "https://github.com/octo-org/octo-repo"
        val destinations = links.map { it.attr("href") }
        assertTrue("https://github.com/orgs/github/teams/docs" in destinations)
        assertTrue("$repo/issues/13" in destinations)
        assertTrue("mailto:help@example.org" in destinations)
        assertTrue("mailto:review@example.org" in destinations)
        assertTrue(links.any { it.textContent() == "github/docs#16" && it.attr("href") == "https://github.com/github/docs/pull/16" })
        val commits = links.filter { it.attr("href")?.startsWith("$repo/commit/") == true }
        assertEquals(listOf("bc6c0e4", "octo-org@bc6c0e4", "octo-org/octo-repo@bc6c0e4", "bc6c0e4"), commits.map { it.textContent() })
        assertEquals(1, commits.map { it.attr("href") }.distinct().size)
        assertTrue(destinations.any { it?.endsWith("?plain=1#L5") == true })
        assertEquals(1, destinations.count { it == "https://github.com/YumeYuka" })
        val tasks = nodes.mapNotNull { it.semantic.task }
        assertEquals(listOf(true, false, false, false, false, true, true), tasks.map { it.checked })
        val tracked = links.filter { it.semantic.listReference != null }
        assertEquals(
            listOf("$repo/issues/739", "$repo/issues/740", "$repo/pull/741", "$repo/pull/742", "$repo/pull/743",
                "https://github.com/octo-org/tools/pull/44", "$repo/discussions/745", "$repo/discussions/746", "$repo/discussions/747"),
            tracked.map { it.attr("href") },
        )
        assertTrue("Convert text into issues #739" in document.plainText)
        assertTrue("Ship the new checklist #743" in document.plainText)
        assertTrue("How do I export a list? #746" in document.plainText)
        assertTrue(nodes.any { it.hasClass("language-suggestion") && "tasks.filter" in it.textContent() })
        assertTrue(nodes.any { it.hasClass("language-diff") && "-return tasks" in it.textContent() })
        assertTrue("Add delight to the experience when all tasks are complete" in document.plainText)
        assertFalse(":tada:" in document.plainText)
        assertTrue("(Optional) Ask for a second review" in document.plainText)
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
    fun editableIssueAndPullRequestTasksOnlyChangeTheMatchingSourceMarker() {
        val source = "```\n- [ ] not a task\n```\n\n- [x] Parent\n  - [ ] Child\n- [ ] Last"
        for (page in listOf(DemoPage.Discussion, DemoPage.References)) {
            var draft = source
            val document = page.parser.parse(draft, page.options)
            val tasks = document.elements().mapNotNull { it.semantic.task }
            assertEquals(listOf(true, false, false), tasks.map { it.checked })
            assertNotNull(page.taskHandler(document, draft) { draft = it })(tasks[1].position, true)
            assertEquals(source.replace("[ ] Child", "[x] Child"), draft)
            val preview = page.parser.parse(draft, page.options)
            assertEquals(listOf(true, true, false), preview.elements().mapNotNull { it.semantic.task?.checked })
            assertNotNull(page.taskHandler(preview, draft) { draft = it })(tasks[1].position, false)
            assertEquals(source, draft)
        }
    }

    @Test
    fun documentPreviewsCannotChangeTasksEvenWhenTheSourceIsEditable() {
        val source = "- [ ] First\n- [x] Second"
        for (page in DemoPage.entries - setOf(DemoPage.Discussion, DemoPage.References)) {
            val document = DocumentParser.Gfm.parse(source, page.options)
            assertEquals(2, document.taskCount)
            assertNull(page.taskHandler(document, source) { error("Unexpected edit") }, page.title)
        }
    }

    @Test
    fun rawHtmlAndUnmappedTasksCannotEditTheIssueDraft() {
        val page = DemoPage.Discussion
        val input = """<input type="checkbox" class="task-list-item-checkbox" disabled>"""
        for (parser in listOf(DocumentParser.Html, DocumentParser.CommonMark, DocumentParser.Gfm)) {
            val source = "$input\n\n- [ ] Second"
            val document = parser.parse(source, page.options)
            assertTrue(document.taskCount > 0)
            assertNull(page.taskHandler(document, source) { error("Unexpected edit") })
        }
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
        assertTrue(code.any { it.textContent().trim() == "tide-log check --station north" })
        assertTrue(code.any { it.hasClass("language-shell") })
    }

    @Test
    fun languageSamplesProduceHighlightingAndNavigationTargets() {
        val document = DemoPage.Languages.parse()
        val nodes = document.elements()
        val style = HtmlStyles(MarkdownDefaults.githubPalette(false))
        val blocks = nodes.filter { it.tag == "code" }
        val languages = blocks.map { assertNotNull(it.attr("class")).removePrefix("language-") }
        assertEquals(24, languages.distinct().size)
        blocks.forEachIndexed { index, block ->
            val language = languages[index]
            val spans = SyntaxHighlighting.highlight(block.textContent(), language, style)
            assertFalse(spans.isNullOrEmpty(), language)
        }
        for (link in nodes.filter { it.tag == "a" }) document.targetOf(link)
    }

    @Test
    fun mathPageRendersBothInlineDelimitersDisplaysAndLiteralDollars() {
        val document = DemoPage.Math.parse()
        val expressions = document.elements().mapNotNull { it.semantic.math }
        assertEquals(4, expressions.count { it.display })
        assertEquals(5, expressions.count { !it.display })
        for (math in expressions) assertNotNull(math.expression, math.source)
        assertTrue(expressions.any { it.source == """\sqrt{3x-1}+(1+x)^2""" })
        assertTrue(expressions.any { it.source == """\sqrt{\$4}""" })
        assertTrue("Split $100" in document.plainText)
        assertTrue("escaped \$x\$ with code \$x\$" in document.plainText)
    }

    @Test
    fun diagramsAreDrawableAndKeepTheirSourceWhenFeaturesAreDisabled() {
        val page = DemoPage.Diagrams
        val elements = page.parse().elements()
        val math = elements.mapNotNull { it.semantic.math }.single()
        assertTrue(math.display)
        assertNotNull(math.expression)
        val charts = elements.mapNotNull { it.semantic.mermaid?.source }
        val (flow, groups, parallel, sequence, compact) = charts.map { assertNotNull(parseMermaidDiagram(it), it) }
        assertEquals(listOf("North Pier", "Archive"), groups.nodes.mapNotNull { it.group?.label }.distinct())
        assertTrue(groups.edges.any { it.startMarker == MermaidDiagram.Marker.ARROW && it.endMarker == MermaidDiagram.Marker.ARROW })
        assertEquals(listOf(0, 1, 1, 2), parallel.nodes.map { it.rank })
        assertEquals(MermaidDiagram.Shape.DOUBLE_CIRCLE, compact.nodes.last().shape)
        assertEquals(MermaidDiagram.Direction.LR, compact.direction)
        assertEquals(2, compact.edges.size)
        val otherFormats = elements.filter { it.role == NodeRole.Block.CODE }
        assertEquals(listOf("geojson", "topojson", "stl"), otherFormats.map { block ->
            block.children.elements().single { it.tag == "code" }.attr("class")?.removePrefix("language-")
        })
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
            listOf(math.source.trim()) + charts.map { it.trim() } + otherFormats.map { it.textContent().trim() },
            fallback.filter { it.role == NodeRole.Block.CODE }.map { it.textContent().trim() },
        )
    }

    @Test
    fun svgPreservesNativeMotionAndHasALabelFallback() {
        val page = DemoPage.Svg
        val svg = page.parse().elements().single { it.role == NodeRole.Inline.SVG }
        val label = "A lantern-lit sailboat crossing the lake below Mount Fuji at moonrise"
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
