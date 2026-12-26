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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkdownParserTest {
    @Test
    fun linkTargetsAndImageTitlesPreserveUnicodeAndAngleDestinations() {
        val markdown = """
            [page](<https://example.org/page 2> "&#128512;") ![pin](<https://example.org/icon.svg>)
            [ß] ![alt][SS]

            [ss]: https://example.org/&#x1f600; "a &amp; b &#128512;"
        """.trimIndent()
        for (suffix in listOf("", "\n\n<!-- html -->")) {
            val nodes = MarkdownParser.parse(markdown + suffix).elements()
            val links = nodes.filter { it.tag == "a" }
            val images = nodes.filter { it.tag == "img" }
            assertEquals("https://example.org/page%202", links.first().attr("href"))
            assertEquals("😀", links.first().attr("title"))
            assertEquals("https://example.org/icon.svg", images.first().attr("src"))
            assertEquals("https://example.org/%F0%9F%98%80", links.last().attr("href"))
            assertEquals("a & b 😀", images.last().attr("title"))
        }
    }

    @Test
    fun autolinksRemainIndependentInsideBracketsButBareUrlsCanLabelLinks() {
        val doc = MarkdownParser.parse(
            "[<https://inner.example>](outer.md) [<name@example.org>](outer.md) " +
                "[https://label.example](https://destination.example) ![<https://label.example>](pic.svg)",
        )
        assertEquals(
            listOf("https://inner.example", "mailto:name@example.org", "https://destination.example"),
            doc.elements().filter { it.tag == "a" }.map { it.attr("href") },
        )
        assertEquals("https://label.example", doc.elements().single { it.tag == "img" }.attr("alt"))
    }

    @Test
    fun angleReferenceDefinitionsAllowSpacesAndRequireTitleSeparation() {
        val doc = MarkdownParser.parse(
            "[article]:\n<https://example.org/two words>\n'page title'\n\n" +
                "[bad]: <https://example.org>(title)\n\n[article] [bad]",
        )
        val link = doc.elements().single { it.tag == "a" && it.textContent() == "article" }
        assertEquals("https://example.org/two%20words", link.attr("href"))
        assertEquals("page title", link.attr("title"))
        assertTrue("[bad]" in doc.plainText)
    }

    @Test
    fun referenceLinksOnlyClaimDefinedLabelsAndNeverNestAnchors() {
        val doc = MarkdownParser.parse(
            "[outer [docs](https://example.org/docs)][r] [x][y][r] *open [bracket* close]\n\n" +
                "[r]: https://example.org/ref",
        )
        val links = doc.elements().filter { it.tag == "a" }
        assertEquals(listOf("docs", "r", "y"), links.map { it.textContent() })
        assertEquals("https://example.org/ref", links.last().attr("href"))
        assertEquals("open [bracket", doc.elements().single { it.tag == "em" }.textContent())
    }

    @Test
    fun escapedDelimitersInsideEmphasisAreLiteral() {
        val doc = MarkdownParser.parse("Examples *\\** and __\\___ and **\\*** and _\\__")
        val formatted = doc.elements().filter { it.tag == "em" || it.tag == "strong" }
        assertEquals(listOf("em", "strong", "strong", "em"), formatted.map { it.tag })
        assertEquals(listOf("*", "_", "*", "_"), formatted.map { it.textContent() })
    }

    @Test
    fun tabsKeepColumnsAcrossListAndQuotePrefixes() {
        for (prefix in listOf(">\t", "-\t", "- item\n\n\t")) {
            val doc = MarkdownParser.parse("$prefix\talpha\tbeta")
            assertEquals("  alpha\tbeta\n", doc.elements().single { it.tag == "code" }.textContent())
        }
        val list = MarkdownParser.parse("- One\n- * * *\n- # Two\n  Three")
        assertEquals(1, list.elements().count { it.tag == "hr" })
        assertTrue(list.elements().none { it.tag == "p" })
    }

    @Test
    fun inlineLinksPreferNestedDestinationsWithoutConsumingMalformedProse() {
        val doc = MarkdownParser.parse(
            "[outer [inner](https://inner.example)](relative.md) " +
                "[two words](a b) <x:abc> <https://example.org/a b> [last](https://last.example)",
        )
        assertEquals(
            listOf("https://inner.example", "https://last.example"),
            doc.elements().filter { it.tag == "a" }.map { it.attr("href") },
        )
        assertTrue("[outer inner](relative.md)" in doc.plainText)
        assertTrue("[two words](a b)" in doc.plainText)
        assertTrue("<https://example.org/a b>" in doc.plainText)
    }

    @Test
    fun multilineSetextKeepsInlineFormattingAndStopsAtOtherBlocks() {
        val doc = MarkdownParser.parse("First *two\nlines*\n===\n\nSecond\nline\n---\n\nText\n# ATX\n---")
        val blocks = doc.children.filterIsInstance<HtmlElement>()
        assertEquals(listOf("h1", "h2", "p", "h1", "hr"), blocks.map { it.tag })
        assertEquals("first-two-lines", blocks[0].attr("id"))
        assertEquals("second-line", blocks[1].attr("id"))
        assertEquals("em", blocks[0].children.filterIsInstance<HtmlElement>().single().tag)
        assertEquals("p", MarkdownParser.parse("a\nb\n\n---").elements().first().tag)
    }

    @Test
    fun tildeFenceAcceptsBackticksInInfo() {
        val doc = MarkdownParser.parse("~~~ kotlin ``` extra\n**literal**\n~~~")
        assertEquals("**literal**", doc.elements().single { it.tag == "code" }.textContent().trim())
    }

    @Test
    fun fullUnicodeEntitiesSurviveBothMarkdownRenderingPaths() {
        val line = "&#128512; &#x1F600; &NotEqualTilde; &#0; &#87654321; &amp;lt; \\&copy;"
        for (suffix in listOf("", "\n\n<!-- html -->")) {
            val doc = MarkdownParser.parse("$line$suffix")
            assertEquals("😀 😀 ≂̸ � &#87654321; &lt; &copy;", doc.plainText.trim())
        }
        assertEquals("café", MarkdownParser.parse("# Caf&eacute;").elements().first().attr("id"))
        assertEquals("&#128512;", MarkdownParser.parse("`&#128512;`").plainText.trim())
    }

    @Test
    fun imageDescriptionsOnlyUseVisibleLabels() {
        val md = "![A **bold** [link](https://example.org) ![icon](b.png) &amp; x](a.png)"
        for (suffix in listOf("", "\n\n<!-- html -->")) {
            val doc = MarkdownParser.parse(md + suffix)
            assertEquals("A bold link icon & x", doc.elements().single { it.tag == "img" }.attr("alt"))
        }
    }

    @Test
    fun explicitMailtoAutolinksKeepTheirSchemeAndTrailingPunctuation() {
        val doc = MarkdownParser.parse("mailto:me@example.org. `mailto:other@example.org`")
        val link = doc.elements().single { it.tag == "a" }
        assertEquals("mailto:me@example.org", link.attr("href"))
        assertEquals("mailto:me@example.org", link.textContent())
    }

    @Test
    fun markdownAndMixedHtmlAgreeOnEntitiesCodeAndStructuralTokens() {
        val source = """
            # Rock &amp; Roll

            A &lt;tag&gt; &amp;amp; [link](https://example.org/?a=1&b=2 "a &amp; b")${"  "}
            next ![a &amp; b](https://example.org/logo.png)

            ---

            - [x] first
            - [ ] second

            | A | B |
            | --- | --- |
            | one |

            ```diff
            +<i>&amp;</i>
            ```

                <hr />
        """.trimIndent()
        for (flavor in MarkdownFlavor.entries) {
            val direct = MarkdownParser.parse(source, flavor = flavor)
            val mixed = MarkdownParser.parse("$source\n\n<!-- end -->", flavor = flavor)
            assertEquals(mixed.plainText, direct.plainText)
            assertEquals(mixed.elements(), direct.elements())
            assertEquals(mixed.taskMarkerOffsets, direct.taskMarkerOffsets)
            assertTrue("A <tag> &amp;" in direct.plainText)
            assertEquals(1, direct.elements().count { it.tag == "hr" })
            assertTrue(direct.elements().none { it.tag == "i" })
        }
    }

    @Test
    fun markdownHonorsExpandedUtf8BudgetAndCrossBlockHtmlNesting() {
        assertEquals("雪", MarkdownParser.parse("雪", HtmlParseOptions(maxHtmlBytes = 10)).plainText)
        assertFailsWith<HtmlParseException> {
            MarkdownParser.parse("雪", HtmlParseOptions(maxHtmlBytes = 9))
        }
        val mixed = MarkdownParser.parse("<details>\n\n**inside**\n\n</details>\n\noutside")
        val details = mixed.elements().single { it.tag == "details" }
        assertEquals("inside", details.textContent().trim())
        assertTrue(mixed.plainText.endsWith("outside"))
    }

    @Test
    fun parsesGfmTasksTablesAndAutolinksWithoutChangingCommonMark() {
        val markdown = """
            3. [X] shipped
               - [ ] pending
            4. ordinary

            | Name | Value |
            | --- | ---: |
            | **bold** and ~~old~~ | 2 |
            | only one |

            www.example.org
        """.trimIndent()
        val gfm = MarkdownParser.parse(markdown)
        val elements = gfm.elements()
        assertEquals("3", elements.first { it.tag == "ol" }.attr("start"))
        assertEquals(2, gfm.taskCount)
        assertEquals(listOf(markdown.indexOf("[X]") + 1, markdown.indexOf("[ ]") + 1), gfm.taskMarkerOffsets)
        assertEquals(
            listOf(HtmlTask(0, checked = true, disabled = true), HtmlTask(1, checked = false, disabled = true)),
            elements.mapNotNull { it.semantic.task },
        )
        assertEquals(2, elements.count { it.semantic.kind == HtmlSemanticKind.TASK_LIST_BLOCK })
        val rows = elements.filter { it.tag == "tr" }
        assertEquals(3, rows.size)
        assertEquals(listOf("th", "th"), rows.first().children.filterIsInstance<HtmlElement>().map { it.tag })
        assertEquals(listOf("td", "td"), rows.last().children.filterIsInstance<HtmlElement>().map { it.tag })
        assertEquals("right", elements.first { it.tag == "th" && it.attr("align") != null }.attr("align"))
        assertTrue(elements.any { it.tag == "strong" })
        assertTrue(elements.any { it.tag == "del" })
        assertEquals("https://www.example.org", elements.single { it.tag == "a" }.attr("href"))

        val commonMark = MarkdownParser.parse(markdown, flavor = MarkdownFlavor.COMMONMARK)
        assertEquals(0, commonMark.taskCount)
        assertTrue(commonMark.plainText.contains("[X] shipped"))
        assertTrue(commonMark.elements().none { it.tag == "table" || it.tag == "a" })
    }

    @Test
    fun distinguishesExplicitLeftAlignmentFromAnUnspecifiedColumn() {
        for ((start, end) in listOf("|" to "|", "" to "", "|" to "", "" to "|")) {
            val table = """
                ${start}Name | Kind | Value | Note$end
                ${start}:--- | :---: | ---: | ---$end
                ${start}Pier | A | 12 | Low$end
            """.trimIndent()
            val nodes = MarkdownParser.parse("$table\n\nNext | Table\n--- | ---\nA | B").elements()
            for (tag in listOf("th", "td")) {
                assertEquals(
                    listOf("left", "center", "right", null, null, null),
                    nodes.filter { it.tag == tag }.map { it.attr("align") },
                    "$tag: $table",
                )
            }
        }
    }

    @Test
    fun taskMarkersFollowRenderedTasksNotCodeOrFootnoteSourceOrder() {
        val source = """
            See the note[^note].

            [^note]: A checklist

                - [ ] in the note

            ```
            - [ ] example
            ```

            - [x] in the body
        """.trimIndent().replace("\n", "\r\n")
        val document = MarkdownParser.parse(source)
        assertEquals(listOf(source.indexOf("[x]") + 1, source.indexOf("[ ]") + 1), document.taskMarkerOffsets)
        assertEquals(listOf(true, false), document.elements().mapNotNull { it.semantic.task?.checked })
    }

    @Test
    fun mixedHtmlCheckboxesCannotShiftMarkdownEditsOntoAnotherTask() {
        val source = "<input type=\"checkbox\" class=\"task-list-item-checkbox\">\n\n- [ ] first"
        val document = MarkdownParser.parse(source)
        assertEquals(2, document.taskCount)
        assertTrue(document.taskMarkerOffsets.isEmpty())
    }

    @Test
    fun resolvesRenderedHeadingAnchorsAndReferenceLinks() {
        val document = MarkdownParser.parse(
            """
                # Café [Guide][docs]
                # Café *Guide*
                Café `Guide`
                ============

                [Go](#caf%C3%A9-guide-1) · [Read][docs]

                [docs]: ./guide.md
            """.trimIndent(),
            HtmlParseOptions(pageUrl = "https://example.org/project/README.md"),
        )
        val elements = document.elements()
        val headings = elements.filter { it.tag == "h1" }
        assertEquals(listOf("café-guide", "café-guide-1", "café-guide-2"), headings.map { it.attr("id") })
        assertEquals(headings[1].key, document.resolveAnchor("#caf%C3%A9-guide-1")?.nodeKey)
        assertEquals(
            listOf("https://example.org/project/guide.md", "#caf%C3%A9-guide-1", "https://example.org/project/guide.md"),
            elements.filter { it.tag == "a" }.map { it.attr("href") },
        )
    }

    @Test
    fun readmeFileLinksAndImagesUseTheSameGitRevision() {
        val repo = "https://github.com/acme/atlas"
        val options = HtmlParseOptions(repositoryRootUrl = repo, ref = "release/v2", readme = true)
        val source = """
            [Guide][guide] · [License](/LICENSE) · [Here](#title) · [External](https://example.org/)

            [guide]: ./docs/guide.md?plain=1#setup

            ![Logo](/media/logo.svg)
        """.trimIndent()
        val nodes = MarkdownParser.parse(source, options).elements()
        assertEquals(
            listOf("$repo/blob/release/v2/docs/guide.md?plain=1#setup", "$repo/blob/release/v2/LICENSE",
                "#title", "https://example.org/"),
            nodes.filter { it.tag == "a" }.map { it.attr("href") },
        )
        assertEquals("https://raw.githubusercontent.com/acme/atlas/release/v2/media/logo.svg",
            nodes.single { it.tag == "img" }.attr("src"))
        val nested = options.copy(pageUrl = "$repo/blob/release/v2/docs/en/README.md")
        val links = MarkdownParser.parse(
            "[Start](../intro.md) [Root](/LICENSE) [Sibling](./local.md) [Outside](../../../other)",
            nested,
        ).elements().filter { it.tag == "a" }
        assertEquals(
            listOf("$repo/blob/release/v2/docs/intro.md", "$repo/blob/release/v2/LICENSE",
                "$repo/blob/release/v2/docs/en/local.md", null),
            links.map { it.attr("href") },
        )
    }

    @Test
    fun onlyLocalGithubReadmesRewritePathsAndDefaultToHead() {
        val repo = "https://github.com/acme/atlas"
        val options = HtmlParseOptions(repositoryRootUrl = repo, readme = true)
        val markdown = "[Read](guide.md)"
        fun Document.href() = elements().single { it.tag == "a" }.attr("href")
        assertEquals("$repo/blob/HEAD/guide.md", MarkdownParser.parse(markdown, options).href())
        assertEquals("$repo/guide.md", MarkdownParser.parse(markdown, options, MarkdownFlavor.COMMONMARK).href())
        assertEquals("$repo/guide.md", GithubHtmlParser.parse("<a href='guide.md'>Read</a>", options).href())
        assertEquals("https://example.org/acme/atlas/guide.md",
            MarkdownParser.parse(markdown, options.copy(repositoryRootUrl = "https://example.org/acme/atlas")).href())
        assertNull(MarkdownParser.parse("[Escape](/%2e%2e/wrong)", options).href())
    }

    @Test
    fun angleBracketEmailAutolinksDoNotBecomeRawHtml() {
        for (flavor in MarkdownFlavor.entries) {
            val document = MarkdownParser.parse("Contact <local@example.org>.", flavor = flavor)
            assertEquals("mailto:local@example.org", document.elements().single { it.tag == "a" }.attr("href"))
            assertEquals("Contact local@example.org.", document.plainText)
        }
    }

    @Test
    fun preservesCodeAndSemanticMathAndMermaidWithoutParsingTheirSourceAsHtml() {
        val dollar = '$'
        val document = MarkdownParser.parse(
            """
                Inline ${dollar}x<y${dollar}, ${dollar}x<img src=https://example.org/test>${dollar} and \${dollar}literal\${dollar}.

                ${dollar}${dollar}
                z^2
                ${dollar}${dollar}

                ```math
                a+b
                ```

                ```mermaid
                graph TD; A-->B
                ```

                ~~~kotlin title
                <b>not a tag</b>
                ~~~
            """.trimIndent(),
        )
        val elements = document.elements()
        assertEquals(
            listOf(
                HtmlMath("x<y", display = false),
                HtmlMath("x<img src=https://example.org/test>", display = false),
                HtmlMath("z^2", display = true),
                HtmlMath("a+b", display = true),
            ),
            elements.mapNotNull { it.semantic.math },
        )
        assertEquals("graph TD; A-->B", elements.single { it.semantic.mermaid != null }.semantic.mermaid?.source?.trim())
        val code = elements.single { it.tag == "code" && it.attr("class") == "language-kotlin" }
        assertEquals("<b>not a tag</b>\n", code.children.filterIsInstance<HtmlText>().joinToString("") { it.text })
        assertTrue(elements.none { it.tag == "b" || it.tag == "img" })
        assertTrue(document.plainText.contains("${dollar}literal${dollar}"))

        val commonMark = MarkdownParser.parse("${dollar}x${dollar}", flavor = MarkdownFlavor.COMMONMARK)
        assertEquals("${dollar}x${dollar}", commonMark.plainText)
        assertTrue(commonMark.elements().none { it.semantic.math != null })
    }

    @Test
    fun routesEmbeddedHtmlSvgAndUnsafeLinksThroughTheHtmlPolicy() {
        val document = MarkdownParser.parse(
            """
                [Unsafe](javascript:alert%281%29)

                <div id="embedded" onclick="bad()"><strong>safe</strong></div>

                <svg viewBox="0 0 10 10"><rect width="10" height="10" onload="bad()"/><script>bad()</script></svg>

                <script>bad()</script>

                After
            """.trimIndent(),
        )
        val elements = document.elements()
        assertNull(elements.single { it.tag == "a" }.attr("href"))
        assertNotNull(document.resolveAnchor("#embedded"))
        assertTrue(elements.any { it.tag == "svg" && it.attr("viewBox") == "0 0 10 10" })
        assertEquals("10", elements.single { it.tag == "rect" }.attr("width"))
        assertTrue(elements.none { it.tag == "script" || it.attr("onclick") != null || it.attr("onload") != null })
        assertTrue(document.diagnostics.any { it.kind == HtmlDiagnosticKind.BLOCKED_URL })
        // GFM displays disallowed raw HTML literally. The SVG sanitizer still drops scripts.
        assertEquals(1, document.plainText.split("<script>bad()</script>").size - 1)
        assertFalse("bad()" in elements.single { it.tag == "svg" }.textContent())
        assertTrue(document.plainText.endsWith("After"))
    }

    @Test
    fun aTableContinuesThroughSingleCellRowsUntilABlockOrBlankLine() {
        val doc = MarkdownParser.parse("| a | b |\n|---|---|\n| x | y |\n**lone**\nlast\n> quote\n\nend")
        val rows = doc.elements().filter { it.tag == "tr" }
        assertEquals(4, rows.size)
        val cells = rows[2].children.filterIsInstance<HtmlElement>()
        assertEquals(listOf("lone", ""), cells.map { it.textContent() })
        assertEquals("strong", (cells.first().children.single() as HtmlElement).tag)
        assertEquals("quote", doc.elements().single { it.tag == "blockquote" }.textContent().trim())
        assertTrue(doc.plainText.endsWith("end"))
    }

    @Test
    fun malformedMarkupRemainsInertAndDoesNotDropFollowingText() {
        val malformed = MarkdownParser.parse("[unclosed\r\n\r\nAfter\r\n\r\n```text\r\n<img src=\"https://example.org/test\">")
        assertTrue(malformed.plainText.contains("[unclosed\nAfter"))
        assertTrue(malformed.plainText.contains("<img src=\"https://example.org/test\">"))
        assertFalse(malformed.hasRemoteImages)
        assertTrue(malformed.elements().none { it.tag == "img" })
    }

    @Test
    fun enforcesSourceSizeDepthAndExpandedTableBudgets() {
        assertFailsWith<HtmlParseException> {
            MarkdownParser.parse(
                "[ref]: https://example.org \"${"🙂".repeat(10)}\"",
                HtmlParseOptions(maxHtmlBytes = 60),
            )
        }
        assertFailsWith<HtmlParseException> {
            MarkdownParser.parse("> ".repeat(20) + "nested", HtmlParseOptions(maxDepth = 5))
        }
        val sparseTable = (
            listOf("|" + " h |".repeat(12), "|" + " --- |".repeat(12)) + List(12) { "| one |" }
        ).joinToString("\n")
        assertFailsWith<HtmlParseException> { MarkdownParser.parse(sparseTable, HtmlParseOptions(maxNodes = 100)) }
        assertEquals("one", MarkdownParser.parse("one", HtmlParseOptions(maxNodes = 3, maxDepth = 2)).plainText)
    }

    private fun Document.elements(): List<HtmlElement> = buildList {
        fun addElements(nodes: List<HtmlNode>) {
            for (node in nodes) {
                if (node is HtmlElement) {
                    add(node)
                    addElements(node.children)
                }
            }
        }
        addElements(children)
    }
}
