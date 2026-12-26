/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MarkdownExtensionTest {
    private val style = HtmlStyles(MarkdownDefaults.githubPalette(false))

    @Test
    fun highlightsWithoutChangingWhitespaceOrExistingAnnotations() {
        val source = "val a = \"// not a comment\"\n\t// end"
        val input = AnnotatedString.Builder(source).apply { addStringAnnotation("key", "a", 4, 5) }.toAnnotatedString()
        val result = highlightCode(input, "Kotlin", style, MarkdownDefaults.extensions)
        assertEquals(source, result.text)
        assertEquals("a", result.getStringAnnotations("key", 0, source.length).single().item)
        assertEquals(listOf("val", "\"// not a comment\"", "// end"), result.spanStyles.map { source.substring(it.start, it.end) })
        assertTrue(result.spanStyles.first().item.color != result.spanStyles.last().item.color)
        assertSame(input, highlightCode(input, "unknown", style, MarkdownDefaults.extensions))
    }

    @Test
    fun firstMatchingHighlighterWinsAndLargeSourcesRemainReadable() {
        val input = AnnotatedString("val x = 1")
        val custom = object : MarkdownExtension {
            override fun highlight(source: String, language: String, style: HtmlStyles) =
                listOf(AnnotatedString.Range(SpanStyle(color = Color.Magenta), 4, 5))
        }
        assertEquals(Color.Magenta, highlightCode(input, "kt", style, listOf(custom, SyntaxHighlighting)).spanStyles.single().item.color)
        val large = AnnotatedString("true ".repeat(5000))
        assertSame(large, highlightCode(large, "json", style, MarkdownDefaults.extensions))
        val maxSize = AnnotatedString(" ".repeat(64 * 1024 - 4) + "true")
        assertEquals(maxSize.length - 4, highlightCode(maxSize, "json", style, MarkdownDefaults.extensions).spanStyles.single().start)
        val oversized = AnnotatedString(maxSize.text + " ")
        assertSame(oversized, highlightCode(oversized, "json", style, MarkdownDefaults.extensions))
        assertSame(input, highlightCode(input, "kt", style, emptyList()))
    }

    @Test
    fun programmingLanguagesKeepTheirOwnKeywordsAndIdentifiers() {
        assertTokens("Kt", "data class Item(val funName: Int); val open = 1.25e-3F + 0xFFuL + 1..2 + 3.toString()",
            "data" to "pl-k", "class" to "pl-k", "Item" to "pl-en", "val" to "pl-k", "val" to "pl-k",
            "1.25e-3F" to "pl-c1", "0xFFuL" to "pl-c1", "1" to "pl-c1", "2" to "pl-c1", "3" to "pl-c1",
            "toString" to "pl-en")
        assertTokens("C", "int class = 3; int val = 0x2Au;", "int" to "pl-k", "3" to "pl-c1",
            "int" to "pl-k", "0x2Au" to "pl-c1")
        assertTokens("c++", "namespace rust { int fn = 1'000; }",
            "namespace" to "pl-k", "rust" to "pl-en", "int" to "pl-k", "1'000" to "pl-c1")
        assertTokens("java", "boolean val = true; long fn = 1_000L;",
            "boolean" to "pl-k", "true" to "pl-c1", "long" to "pl-k", "1_000L" to "pl-c1")
        assertTokens("golang", "func f() { defer close(); val := nil }",
            "func" to "pl-k", "f" to "pl-en", "defer" to "pl-k", "close" to "pl-en", "nil" to "pl-c1")
        assertTokens("swift", "let fun = nil", "let" to "pl-k", "nil" to "pl-c1")
    }

    @Test
    fun commentsAndQuotedFormsDoNotHighlightTheirContentsAsCode() {
        val triple = "\"\"\"class /* raw */\r\nval\"\"\""
        assertTokens("kts", "val s = $triple /* outer /* nested */ still outer */ val f = `when`",
            "val" to "pl-k", triple to "pl-s", "/* outer /* nested */ still outer */" to "pl-c", "val" to "pl-k")
        assertTokens("python3", "def f():\n  return r'''# text\nclass''' # note",
            "def" to "pl-k", "f" to "pl-en", "return" to "pl-k", "r'''# text\nclass'''" to "pl-s", "# note" to "pl-c")
        assertTokens("rs", "let r#type: &'static str = r##\"\\\\\" # // text\"##; let x = 0xff_u8;",
            "let" to "pl-k", "'static" to "pl-smi", "r##\"\\\\\" # // text\"##" to "pl-s",
            "let" to "pl-k", "0xff_u8" to "pl-c1")
        assertTokens("c#", "var @class = @\"a\"\"//b\"; // tail",
            "var" to "pl-k", "@\"a\"\"//b\"" to "pl-s", "// tail" to "pl-c")
        val cppRaw = "u8R\"raw(quote \" // still data)raw\""
        assertTokens("cxx", "$cppRaw /* tail */", cppRaw to "pl-s", "/* tail */" to "pl-c")
        assertTokens("rb", "\"# not a comment\" # note", "\"# not a comment\"" to "pl-s", "# note" to "pl-c")
        assertTokens("php", "echo \$name, '/* value */'; # tail",
            "echo" to "pl-k", "\$name" to "pl-smi", "'/* value */'" to "pl-s", "# tail" to "pl-c")
    }

    @Test
    fun javascriptKeepsPropertyNamesRegexAndDivisionDistinct() {
        assertTokens("mjs", "const \$return = /[#/]/g; const x = { return: 1 }; x.return / 2; `// text`",
            "const" to "pl-k", "/[#/]/g" to "pl-sr", "const" to "pl-k", "return" to "pl-e",
            "1" to "pl-c1", "2" to "pl-c1", "`// text`" to "pl-s")
        assertTokens("tsx", "interface Box {}", "interface" to "pl-k", "Box" to "pl-en")
        assertTokens("js", "interface Box {}")
    }

    @Test
    fun shellRecognizesCommentsOnlyAtTheStartOfWords() {
        val source = "if echo foo#bar \"\$if\" \\#literal; then X='x#y' printf %s \$_name # real\r\nfi"
        assertTokens("bash", source, "if" to "pl-k", "echo" to "pl-c1", "\"\$if\"" to "pl-s",
            "then" to "pl-k", "X" to "pl-smi", "'x#y'" to "pl-s", "printf" to "pl-c1",
            "\$_name" to "pl-smi", "# real" to "pl-c", "fi" to "pl-k")
    }

    @Test
    fun shellHereDocumentBodyIsNotParsedAsShellCode() {
        val source = "cat <<-'EOF' # header\r\n\t# literal\r\n\tEOF\r\necho ready # tail"
        assertTokens("sh", source, "'EOF'" to "pl-s", "# header" to "pl-c", "\t# literal\r\n" to "pl-s",
            "EOF" to "pl-k", "echo" to "pl-c1", "# tail" to "pl-c")
    }

    @Test
    fun jsonSeparatesPropertyStringsLiteralStringsAndNumbers() {
        assertTokens("json", "{\"😀\": \"// null\", \"n\": -1.2e+3, \"flag\": true, \"missing\": null}",
            "\"😀\"" to "pl-ent", "\"// null\"" to "pl-s", "\"n\"" to "pl-ent", "-1.2e+3" to "pl-c1",
            "\"flag\"" to "pl-ent", "true" to "pl-c1", "\"missing\"" to "pl-ent", "null" to "pl-c1")
        assertTokens("json", "// ignored\ntrue", "true" to "pl-c1")
        assertTokens("jsonc", "// allowed\ntrue", "// allowed" to "pl-c", "true" to "pl-c1")
    }

    @Test
    fun yamlDistinguishesPlainValuesAndIndentedBlockScalarsFromComments() {
        val source = "---\nurl: https://example.test/#key # url\n'body': |- # header\n  # literal\n  true\nvalues: [true, 42, 42ms]"
        assertTokens("yml", source, "---" to "pl-k", "url" to "pl-ent", "https://example.test/#key" to "pl-s",
            "# url" to "pl-c", "'body'" to "pl-ent", "|-" to "pl-s", "# header" to "pl-c",
            "  # literal\n  true" to "pl-s", "values" to "pl-ent", "true" to "pl-c1", "42" to "pl-c1",
            "42ms" to "pl-s")
    }

    @Test
    fun markupKeepsQuotedAttributesAndCdataSeparateFromTagsAndComments() {
        assertTokens("xml", "<?xml version=\"1.0\"?><a:x plain=\"<!--\">😀&amp;<![CDATA[<ignore>]]></a:x><!-- note -->",
            "xml" to "pl-ent", "version" to "pl-e", "\"1.0\"" to "pl-s", "a:x" to "pl-ent", "plain" to "pl-e",
            "\"<!--\"" to "pl-s", "&amp;" to "pl-c1", "<![CDATA[<ignore>]]>" to "pl-s",
            "a:x" to "pl-ent", "<!-- note -->" to "pl-c")
        assertTokens("html", "<title>fake <tag> text</title><p id=hello>text</p>",
            "title" to "pl-ent", "title" to "pl-ent", "p" to "pl-ent", "id" to "pl-e", "hello" to "pl-s",
            "p" to "pl-ent")
    }

    @Test
    fun cssSeparatesSelectorsDeclarationsDimensionsAndColorLiterals() {
        val source = ".card[data-kind=\"primary\"] #top { color: #abc; margin: -.5rem; content: \"/* x */\"; background: url(/a/*b); }"
        assertTokens("css", source, ".card" to "pl-en", "data-kind" to "pl-e", "\"primary\"" to "pl-s",
            "#top" to "pl-en", "color" to "pl-e", "#abc" to "pl-c1", "margin" to "pl-e", "-.5rem" to "pl-c1",
            "content" to "pl-e", "\"/* x */\"" to "pl-s", "background" to "pl-e", "url" to "pl-c1", "/a/*b" to "pl-s")
    }

    @Test
    fun sqlHonorsCaseInsensitiveKeywordsAndQuotedCommentMarkers() {
        val source = "SeLeCt 'it''s -- text', \"from\", \$\$-- SQL text\$\$, 1e+3 FROM things -- end"
        assertTokens("postgresql", source, "SeLeCt" to "pl-k", "'it''s -- text'" to "pl-s",
            "\"from\"" to "pl-smi", "\$\$-- SQL text\$\$" to "pl-s", "1e+3" to "pl-c1",
            "FROM" to "pl-k", "-- end" to "pl-c")
    }

    @Test
    fun diffTreatsFileAndHunkHeadersDifferentlyFromChangedLines() {
        assertTokens("patch", "diff --git a/a b/a\r\n--- a/a\r\n+++ b/a\r\n@@ -1 +1 @@\r\n--- old\r\n+++ new\r\n context",
            "diff --git a/a b/a" to "pl-mdr", "--- a/a" to "pl-mdr", "+++ b/a" to "pl-mdr",
            "@@ -1 +1 @@" to "pl-mdr", "--- old" to "pl-md", "+++ new" to "pl-mi1")
    }

    @Test
    fun markdownRecognizesBlockMarkersAndTasksAcrossAliases() {
        val source = "# Heading\r\nA setext heading\r\n===\r\n\r\n> Quote\r\n> - [ ] Open\r\n> + [X] Done\r\n\r\n1. First\r\n2. Second\r\n\r\n4) Fourth"
        for (alias in listOf("markdown", " MD ", "GFM", "mdown", "mkd", "mkdn", "mkdown", "mdwn")) {
            assertTokens(alias, source,
                "# Heading" to "pl-mh", "A setext heading\r\n===" to "pl-mh", ">" to "pl-c",
                ">" to "pl-c", "-" to "pl-ml", "[ ]" to "pl-c1",
                ">" to "pl-c", "+" to "pl-ml", "[X]" to "pl-c1",
                "1." to "pl-ml", "2." to "pl-ml", "4)" to "pl-ml")
        }
    }

    @Test
    fun markdownSeparatesLinksAndImagesFromEscapesAndInlineCode() {
        assertTokens("md", "\\[raw](x) [broken](a(b) `[*raw*](x)` " +
            "[name](<https://host/a b> \"~~title~~\") ![alt](img(a).svg) [escaped](a\\)b)",
            "`[*raw*](x)`" to "pl-s",
            "[name]" to "pl-ent", "<https://host/a b>" to "pl-corl",
            "![alt]" to "pl-ent", "img(a).svg" to "pl-corl",
            "[escaped]" to "pl-ent", "a\\)b" to "pl-corl")
    }

    @Test
    fun markdownCodeKeepsItsLiteralSourceAndSuppressesInnerMarkup() {
        val fence = "````md\r\n> # *inside*\r\n```\r\n- [x] [no](no)\r\n````"
        val source = "\\# plain \\*escaped\\* snake_case `# *code* [x](url)`\r\n" +
            "``outer ` remains\r\n**within** `` then ~~out~~\r\n\r\n" +
            "$fence\r\n\r\n\t# *indent*\r\n\r\n# After"
        assertTokens("md", source, "`# *code* [x](url)`" to "pl-s", "``outer ` remains\r\n**within** ``" to "pl-s",
            "~~out~~" to "pl-mi", fence to "pl-s", "# *indent*" to "pl-s", "# After" to "pl-mh")

        val input = AnnotatedString.Builder(source).apply { addStringAnnotation("source", "keep", 0, 8) }.toAnnotatedString()
        val result = highlightCode(input, "md", style, MarkdownDefaults.extensions)
        assertEquals(source, result.text)
        assertEquals(input.getStringAnnotations(0, input.length), result.getStringAnnotations(0, result.length))
    }

    @Test
    fun markdownNestedStylesAndQuotedFencesUseBothGitHubPalettes() {
        val source = "**bold and *italic*** ~~strike~~\n\n> ~~~md\n> > *raw*\n> ~~~~\n> # Back"
        val headings = listOf(false, true).map { dark ->
            val theme = HtmlStyles(MarkdownDefaults.githubPalette(dark))
            val spans = assertNotNull(SyntaxHighlighting.highlight(source, "gfm", theme))
            assertEquals(listOf("**bold and *italic***", "*italic*", "~~strike~~", ">",
                "~~~md\n> > *raw*\n> ~~~~", ">", ">", ">", "# Back"),
                spans.map { source.substring(it.start, it.end) })
            assertEquals(FontWeight.Bold, spans[0].item.fontWeight)
            assertEquals(FontStyle.Italic, spans[1].item.fontStyle)
            assertEquals(TextDecoration.LineThrough, spans[2].item.textDecoration)
            assertEquals(theme.inlineStyleForClasses(setOf("pl-s")).color, spans[4].item.color)
            assertEquals(theme.inlineStyleForClasses(setOf("pl-mh")).color, spans.last().item.color)
            spans.last().item.color
        }
        assertTrue(headings[0] != headings[1])
    }

    @Test
    fun markdownUnclosedCodeFollowsItsBlockContainer() {
        val source = "- ```md\n  # literal\n  > *literal*\n# Heading\n` unmatched **bold**\n\n~~~md\n- [x] literal"
        assertTokens("markdown", source, "-" to "pl-ml", "```md\n  # literal\n  > *literal*\n" to "pl-s",
            "# Heading" to "pl-mh", "**bold**" to "pl-mb", "~~~md\n- [x] literal" to "pl-s")
    }

    @Test
    fun markdownHighlightingDoesNotCreateThousandsOfStyleRuns() {
        val input = AnnotatedString("# Heading\n".repeat(4500))
        assertSame(input, highlightCode(input, "md", style, MarkdownDefaults.extensions))
    }

    private fun assertTokens(language: String, source: String, vararg expected: Pair<String, String>) {
        val colors = listOf("pl-c", "pl-k", "pl-s", "pl-sr", "pl-c1", "pl-en", "pl-ent",
            "pl-e", "pl-smi", "pl-mdr", "pl-md", "pl-mi1", "pl-mh", "pl-ml", "pl-corl", "pl-mi", "pl-mb").mapIndexed { index, token ->
            token to Color(0xff000000L or index.toLong())
        }.toMap()
        val style = HtmlStyles(MarkdownDefaults.githubPalette(false).copy(syntaxColors = colors))
        val spans = assertNotNull(SyntaxHighlighting.highlight(source, language, style), language)
        var current = 0
        val ranges = expected.map { (text, token) ->
            val start = source.indexOf(text, current)
            assertTrue(start >= 0, "Expected $language token not in source: $text")
            current = start + text.length
            Triple(start, current, colors.getValue(token))
        }
        assertEquals(ranges, spans.map { Triple(it.start, it.end, it.item.color) }, language)
    }
}
