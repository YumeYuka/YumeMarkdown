package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import kotlin.test.Test
import kotlin.test.assertEquals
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
    }
}
