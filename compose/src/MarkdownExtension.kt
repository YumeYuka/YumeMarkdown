package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import moe.yumeyuka.markdown.core.HtmlElement

/** Ordered overrides. Return false/null to delegate to the next extension and then the renderer. */
interface MarkdownExtension {
    @Composable
    fun renderBlock(element: HtmlElement, style: HtmlStyles, modifier: Modifier): Boolean = false

    /** UTF-16 offsets in the displayed source. Spans never replace text, links or tab placeholders. */
    fun highlight(
        source: String,
        language: String,
        style: HtmlStyles,
    ): List<AnnotatedString.Range<SpanStyle>>? = null
}

internal val LocalMarkdownExtensions = staticCompositionLocalOf<List<MarkdownExtension>> { emptyList() }

internal fun highlightCode(
    original: AnnotatedString,
    language: String,
    style: HtmlStyles,
    extensions: List<MarkdownExtension>,
): AnnotatedString {
    val spans = extensions.firstNotNullOfOrNull { it.highlight(original.text, language, style) }
    if (spans.isNullOrEmpty()) return original
    val builder = AnnotatedString.Builder(original)
    for (span in spans) builder.addStyle(span.item, span.start, span.end)
    return builder.toAnnotatedString()
}

/** Small linear lexer for local fences. GitHub's existing token markup takes precedence. */
object SyntaxHighlighting : MarkdownExtension {
    private val cFamily = setOf("kt", "kotlin", "kts", "java", "c", "cpp", "c++", "cs", "c#", "swift", "go", "rust", "rs", "js", "jsx", "javascript", "ts", "tsx", "typescript")
    private val hashComments = setOf("py", "python", "sh", "bash", "zsh", "ruby", "rb", "yaml", "yml", "toml")
    private val keywords = ("abstract actual as async await break case catch class const continue data def default do " +
        "else enum expect export extends extern final finally fn for from fun func function if implements import " +
        "in inline interface internal is let match new object open override package private protected public " +
        "return sealed static struct suspend switch throw throws try type typealias typeof val var void when while yield").split(' ').toSet()
    private val literals = setOf("true", "false", "null", "True", "False", "None", "nil", "undefined")

    override fun highlight(
        source: String,
        language: String,
        style: HtmlStyles,
    ): List<AnnotatedString.Range<SpanStyle>>? {
        val lang = language.lowercase()
        val slash = lang in cFamily
        val hash = lang in hashComments
        val diff = lang == "diff" || lang == "patch"
        if (!slash && !hash && !diff && lang != "json") return null
        // Compose measures each style run separately. Never amplify a large paste into millions of runs.
        if (source.length > 64 * 1024) return emptyList()
        val spans = mutableListOf<AnnotatedString.Range<SpanStyle>>()
        val styles = mutableMapOf<String, SpanStyle>()
        var index = 0
        fun lineEnd() = source.indexOf('\n', index).let { if (it < 0) source.length else it }
        while (index < source.length) {
            val start = index
            val c = source[index++]
            val next = source.getOrNull(index)
            val token = when {
                c == '\n' -> continue
                diff -> {
                    index = lineEnd()
                    when (c) {
                        '+' -> "pl-mi1"
                        '-' -> "pl-md"
                        '@' -> "pl-mc"
                        else -> continue
                    }
                }
                (hash && c == '#') || (slash && c == '/' && next == '/') -> {
                    index = lineEnd()
                    "pl-c"
                }
                slash && c == '/' && next == '*' -> {
                    val end = source.indexOf("*/", index + 1)
                    index = if (end < 0) source.length else end + 2
                    "pl-c"
                }
                c == '"' || c == '\'' || c == '`' -> {
                    while (index < source.length) {
                        val inside = source[index++]
                        if (inside == c || inside == '\n') break
                        if (inside == '\\' && index < source.length) index++
                    }
                    "pl-s"
                }
                c.isDigit() -> {
                    while (index < source.length && (source[index].isLetterOrDigit() || source[index] in "._")) index++
                    "pl-c1"
                }
                c.isLetter() || c == '_' -> {
                    while (index < source.length && (source[index].isLetterOrDigit() || source[index] == '_')) index++
                    val word = source.substring(start, index)
                    when {
                        word in keywords -> "pl-k"
                        word in literals -> "pl-c1"
                        source.getOrNull(index) == '(' -> "pl-en"
                        else -> continue
                    }
                }
                else -> continue
            }
            if (spans.size == 4096) return emptyList()
            val span = styles.getOrPut(token) { style.inlineStyleForClasses(setOf(token)) }
            spans += AnnotatedString.Range(span, start, index)
        }
        return spans
    }
}
