/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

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

internal val LocalMarkdownExtensions = staticCompositionLocalOf { MarkdownDefaults.extensions }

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

/** Bounded lexer for local fences. GitHub's existing token markup takes precedence. */
object SyntaxHighlighting : MarkdownExtension {
    override fun highlight(
        source: String,
        language: String,
        style: HtmlStyles,
    ): List<AnnotatedString.Range<SpanStyle>>? {
        val alias = language.trim().lowercase()
        val profile = profiles[alias]
        if (profile == null && alias !in markdownAliases) return null
        // Compose measures each style run separately. Never amplify a large paste into millions of runs.
        if (source.length > 64 * 1024) return emptyList()
        return if (profile == null) MarkdownFenceLexer(source, style, MAX_SPANS).highlight()
        else FenceLexer(source, profile, style).highlight()
    }
}

private val markdownAliases = setOf("markdown", "md", "gfm", "mdown", "mkd", "mkdn", "mkdown", "mdwn")

private const val COMMENT = "pl-c"
private const val KEYWORD = "pl-k"
private const val STRING = "pl-s"
private const val CONSTANT = "pl-c1"
private const val NAME = "pl-en"
private const val TAG = "pl-ent"
private const val ATTRIBUTE = "pl-e"
private const val VARIABLE = "pl-smi"
private const val MAX_SPANS = 4096

private enum class Dialect {
    KOTLIN, JAVA, C, CPP, CSHARP, SWIFT, GO, RUST, JS, TS, PYTHON, RUBY, PHP,
    SHELL, JSON, JSONC, YAML, TOML, HTML, XML, CSS, SQL, DIFF,
}

private class Numbers(
    val radices: String = "xbo",
    val separator: Char? = '_',
    val leadingDot: Boolean = true,
    val signed: Boolean = false,
    val hexFloat: Boolean = false,
    val suffixes: Set<String> = emptySet(),
) {
    val suffixLength = suffixes.maxOfOrNull { it.length } ?: 0
}

private class Profile(
    val dialect: Dialect,
    val keywords: Set<String>,
    val literals: Set<String>,
    val numbers: Numbers,
)

private fun words(source: String) = source.split(' ').toSet()

private val decimal = Numbers(radices = "", separator = null)
private val cSuffixes = words("u U l L ul uL Ul UL lu lU Lu LU ll LL ull uLL Ull ULL llu llU LLu LLU f F")
private const val jsKeywords = "async await break case catch class const continue debugger default delete do else export extends finally for function if import in instanceof let new of return super switch this throw try typeof var void while with yield"
private const val jsLiterals = "false null true undefined NaN Infinity"
private val declarationKeywords = words("class enum interface struct trait type typealias namespace module")
private val shellBuiltins = words("alias bg bind break builtin cd command continue declare echo eval exec exit export false fg hash help jobs local printf pwd read readonly return set shift source test trap true type ulimit umask unalias unset wait")
private val pythonPrefixes = words("r u b f br rb fr rf")
private val kotlinModifiers = words("abstract actual annotation companion const crossinline data enum expect external final infix inline inner internal lateinit noinline open operator out override private protected public reified sealed suspend tailrec value vararg")
private val kotlinDeclarations = words("class constructor fun interface object typealias val var")
private val cssGroupingRules = words("container document keyframes layer media scope starting-style supports -webkit-keyframes")
private val cStringPrefixes = words("L u U u8")
private val cppRawPrefixes = words("R LR uR UR u8R")
private val jsExpressionKeywords = words("return throw yield case typeof delete void")

private val profiles = buildMap<String, Profile> {
    fun add(
        dialect: Dialect,
        aliases: String,
        keywords: String = "",
        literals: String = "",
        numbers: Numbers = decimal,
    ) {
        val profile = Profile(
            dialect,
            if (keywords.isEmpty()) emptySet() else words(keywords),
            if (literals.isEmpty()) emptySet() else words(literals),
            numbers,
        )
        for (alias in aliases.split(' ')) put(alias, profile)
    }

    add(Dialect.KOTLIN, "kotlin kt kts",
        "as break class continue do else for fun if in interface is object package return super this throw try typealias typeof val var when while import",
        "true false null",
        Numbers(radices = "xb", leadingDot = false, suffixes = words("L u U uL UL f F")))
    add(Dialect.JAVA, "java",
        "abstract assert boolean break byte case catch char class const continue default do double else enum extends final finally float for goto if implements import instanceof int interface long native new package private protected public return short static strictfp super switch synchronized this throw throws transient try void volatile while",
        "true false null", Numbers(radices = "xb", hexFloat = true, suffixes = words("l L f F d D")))
    val cKeywords = "auto break case char const continue default do double else enum extern float for goto if inline int long register restrict return short signed sizeof static struct switch typedef union unsigned void volatile while"
    add(Dialect.C, "c h",
        "$cKeywords _Alignas _Alignof _Atomic _Bool _Complex _Generic _Imaginary _Noreturn _Static_assert _Thread_local alignas alignof bool constexpr nullptr static_assert thread_local typeof typeof_unqual",
        "true false NULL nullptr", Numbers(separator = '\'', hexFloat = true, suffixes = cSuffixes))
    add(Dialect.CPP, "cpp c++ cxx cc cplusplus hpp hxx",
        "alignas alignof asm auto bool break case catch char char8_t char16_t char32_t class concept const consteval constexpr constinit const_cast continue co_await co_return co_yield decltype default delete do double dynamic_cast else enum explicit export extern float for friend goto if inline int long mutable namespace new noexcept operator private protected public register reinterpret_cast requires return short signed sizeof static static_assert static_cast struct switch template this thread_local throw try typedef typeid typename union unsigned using virtual void volatile wchar_t while and and_eq bitand bitor compl not not_eq or or_eq xor xor_eq",
        "true false NULL nullptr", Numbers(separator = '\'', hexFloat = true, suffixes = cSuffixes))
    add(Dialect.CSHARP, "csharp c# cs c-sharp",
        "abstract as async await base bool break byte case catch char checked class const continue decimal default delegate do double else enum event explicit extern finally fixed float for foreach goto if implicit in int interface internal is lock long namespace new object operator out override params private protected public readonly ref return sbyte sealed short sizeof stackalloc static string struct switch this throw try typeof uint ulong unchecked unsafe ushort using virtual void volatile while",
        "true false null", Numbers(radices = "xb", suffixes = words("u U l L ul uL Ul UL lu lU Lu LU f F d D m M")))
    add(Dialect.SWIFT, "swift",
        "actor as associatedtype async await break case catch class continue default defer deinit do else enum extension fallthrough fileprivate for func guard if import in init inout internal is let mutating nonmutating open operator private protocol public repeat rethrows return self Self some static struct subscript super switch throw throws try typealias var where while",
        "true false nil", Numbers(leadingDot = false, hexFloat = true))
    add(Dialect.GO, "go golang",
        "break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var",
        "true false nil iota", Numbers(hexFloat = true, suffixes = words("i")))
    add(Dialect.RUST, "rust rs",
        "as async await break const continue crate dyn else enum extern fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait type unsafe use where while",
        "true false", Numbers(leadingDot = false,
            suffixes = words("i8 i16 i32 i64 i128 isize u8 u16 u32 u64 u128 usize f32 f64")))
    add(Dialect.JS, "javascript js node jsx mjs cjs", jsKeywords, jsLiterals,
        Numbers(suffixes = words("n")))
    add(Dialect.TS, "typescript ts tsx mts cts",
        "$jsKeywords abstract any as asserts boolean declare enum implements infer interface is keyof module namespace never number object private protected public readonly satisfies string symbol type unique unknown",
        jsLiterals, Numbers(suffixes = words("n")))
    add(Dialect.PYTHON, "python py python3 py3",
        "and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield",
        "True False None", Numbers(suffixes = words("j J")))
    add(Dialect.RUBY, "ruby rb",
        "alias and begin break case class def defined do else elsif end ensure for if in module next not or redo rescue retry return self super then undef unless until when while yield",
        "true false nil", Numbers(leadingDot = false, suffixes = words("r i ri")))
    add(Dialect.PHP, "php php3 php4 php5 phps",
        "abstract and array as break callable case catch class clone const continue declare default do echo else elseif empty enddeclare endfor endforeach endif endswitch endwhile enum extends final finally fn for foreach function global goto if implements include include_once instanceof interface isset list match namespace new or print private protected public readonly require require_once return static switch throw trait try unset use var while xor yield",
        "true false null", Numbers())
    add(Dialect.SHELL, "shell sh bash zsh ksh shell-script shellsession console",
        "case coproc do done elif else esac fi for function if in select then time until while")
    val jsonNumbers = Numbers(radices = "", separator = null, leadingDot = false, signed = true)
    add(Dialect.JSON, "json geojson jsonl ndjson topojson", literals = "true false null", numbers = jsonNumbers)
    add(Dialect.JSONC, "jsonc json-with-comments", literals = "true false null", numbers = jsonNumbers)
    add(Dialect.YAML, "yaml yml", literals = "true True TRUE false False FALSE null Null NULL ~ .inf .Inf .INF .nan .NaN .NAN",
        numbers = Numbers(radices = "xo", separator = null, signed = true))
    add(Dialect.TOML, "toml", literals = "true false inf nan", numbers = Numbers(signed = true))
    add(Dialect.HTML, "html htm xhtml")
    add(Dialect.XML, "xml svg rss atom xsd xsl xslt")
    add(Dialect.CSS, "css")
    add(Dialect.SQL, "sql mysql postgresql postgres plpgsql plsql sqlite tsql t-sql",
        "add all alter and any as asc begin between by case cast check collate column commit constraint create cross database default delete desc distinct drop else end except exists fetch filter for foreign from full grant group having if in index inner insert intersect into is join lateral left like limit not offset on or order outer over partition primary references returning revoke right rollback row rows select set table then truncate union unique update using values view when where window with",
        "true false null")
    add(Dialect.DIFF, "diff patch")
}

private class FenceLexer(private val source: String, private val profile: Profile, private val style: HtmlStyles) {
    private val dialect get() = profile.dialect
    private val spans = mutableListOf<AnnotatedString.Range<SpanStyle>>()
    private val styles = mutableMapOf<String, SpanStyle>()
    private var index = 0
    private var declaration = false
    private var beforeRegex = true
    private var regexFailedAt = -1
    private var inTag = false
    private var tagValue = false
    private var rawHtmlTag: String? = null
    private var flowDepth = 0
    private var cssBlocks: MutableList<Boolean>? = null
    private var cssGrouping = false
    private var cssAttribute = false
    private var cssValue = false
    private var shellWordStart = true
    private var shellCommand = true
    private var shellIn = false
    private var shellAssignment = false
    private var shellArithmetic = false
    private var shellHereDocs: ArrayDeque<HereDocument>? = null
    private var diffHunk = false

    fun highlight(): List<AnnotatedString.Range<SpanStyle>> {
        while (index < source.length && spans.size <= MAX_SPANS) {
            val start = index
            val token = when (dialect) {
                Dialect.DIFF -> diff()
                Dialect.HTML, Dialect.XML -> markup()
                Dialect.CSS -> css()
                Dialect.YAML -> yaml()
                Dialect.SHELL -> shell()
                else -> code()
            }
            if (token != null) emit(start, index, token)
        }
        return if (spans.size > MAX_SPANS) emptyList() else spans
    }

    private fun emit(start: Int, end: Int, token: String) {
        if (start == end || spans.size > MAX_SPANS) return
        val span = styles.getOrPut(token) { style.inlineStyleForClasses(setOf(token)) }
        spans += AnnotatedString.Range(span, start, end)
    }

    private fun has(text: String, at: Int) = source.startsWith(text, at)

    private fun lineEnd(at: Int): Int {
        var end = at
        while (end < source.length && !source[end].isLineBreak()) end++
        return end
    }

    private fun spaceEnd(at: Int): Int {
        var end = at
        while (source.getOrNull(end)?.isHorizontalSpace() == true) end++
        return end
    }

    private fun whitespaceEnd(at: Int): Int {
        var end = at
        while (source.getOrNull(end)?.isWhitespace() == true) end++
        return end
    }

    private fun until(close: String, from: Int): Int {
        val end = source.indexOf(close, from)
        return if (end < 0) source.length else end + close.length
    }

    private fun quoteEnd(
        at: Int,
        width: Int = 1,
        multiline: Boolean = false,
        escape: Boolean = true,
        doubled: Boolean = false,
    ): Int {
        val quote = source[at]
        var end = at + width
        while (end < source.length) {
            val c = source[end]
            when {
                !multiline && c.isLineBreak() -> return end
                escape && c == '\\' && end + 1 < source.length ->
                    end += if (has("\r\n", end + 1)) 3 else 2
                c == quote -> {
                    if (width == 1) {
                        if (!doubled || source.getOrNull(end + 1) != quote) return end + 1
                        end += 2
                    } else {
                        var count = 1
                        while (count < width && source.getOrNull(end + count) == quote) count++
                        if (count == width) return end + width
                        end += count
                    }
                }
                else -> end++
            }
        }
        return end
    }

    private fun blockComment(nested: Boolean): Int {
        if (!nested) return until("*/", index)
        var depth = 1
        var end = index
        while (end < source.length) {
            when {
                has("*/", end) -> {
                    end += 2
                    if (--depth == 0) break
                }
                has("/*", end) -> {
                    depth++
                    end += 2
                }
                else -> end++
            }
        }
        return end
    }

    private fun digits(at: Int, radix: Int): Int {
        var end = at
        while (source.getOrNull(end)?.isDigitIn(radix) == true) {
            end++
            if (source.getOrNull(end) == profile.numbers.separator && source.getOrNull(end + 1)?.isDigitIn(radix) == true) end++
        }
        return end
    }

    private fun numberEnd(at: Int): Int {
        val rules = profile.numbers
        var start = at
        if (rules.signed && (source.getOrNull(start) == '-' ||
                dialect != Dialect.JSON && dialect != Dialect.JSONC && source.getOrNull(start) == '+')) start++
        val first = source.getOrNull(start) ?: return at
        if (first != '.' && !first.isDigitIn(10)) return at
        val previous = source.getOrNull(at - 1)
        if (first == '.' && (!rules.leadingDot || previous == '.' || previous?.isIdentifierPart() == true ||
                source.getOrNull(start + 1)?.isDigitIn(10) != true)) return at

        var radix = 10
        var end = start
        if (first == '0') {
            val prefix = source.getOrNull(start + 1)?.lowercaseChar()
            val base = when (prefix) {
                'b' -> 2
                'o' -> 8
                'x' -> 16
                else -> 10
            }
            var firstDigit = start + 2
            if (source.getOrNull(firstDigit) == '_' &&
                (dialect == Dialect.PYTHON || dialect == Dialect.RUST || dialect == Dialect.GO)
            ) firstDigit++
            val hexFraction = base == 16 && rules.hexFloat && source.getOrNull(firstDigit) == '.' &&
                source.getOrNull(firstDigit + 1)?.isDigitIn(16) == true
            if (prefix != null && prefix in rules.radices &&
                (source.getOrNull(firstDigit)?.isDigitIn(base) == true || hexFraction)
            ) {
                radix = base
                end = firstDigit
            }
        }
        end = if (first == '0' && (dialect == Dialect.JSON || dialect == Dialect.JSONC)) start + 1 else digits(end, radix)
        val integerEnd = end
        val following = source.getOrNull(end + 1)
        val afterDotExponent = if (radix == 16) following == 'p' || following == 'P' else following == 'e' || following == 'E'
        val exponentSign = source.getOrNull(end + 2)
        val afterDot = source.getOrNull(end + if (exponentSign == '+' || exponentSign == '-') 3 else 2)
        if ((radix == 10 || radix == 16 && rules.hexFloat) && source.getOrNull(end) == '.' &&
            (following?.isDigitIn(radix) == true || dialect != Dialect.JSON && dialect != Dialect.JSONC &&
                (afterDotExponent && afterDot?.isDigitIn(10) == true || following != '.' && following?.isIdentifierPart() != true))
        ) {
            end = digits(end + 1, radix)
        }
        val exponent = source.getOrNull(end)?.lowercaseChar()
        var validExponent = false
        if (radix == 10 && exponent == 'e' || radix == 16 && rules.hexFloat && exponent == 'p') {
            val sign = source.getOrNull(end + 1)
            val exponentStart = end + if (sign == '+' || sign == '-') 2 else 1
            val exponentEnd = digits(exponentStart, 10)
            validExponent = exponentEnd > exponentStart
            if (validExponent) end = exponentEnd
        }
        if (radix == 16 && !validExponent) end = integerEnd
        val suffix = if (dialect == Dialect.RUST && source.getOrNull(end) == '_') end + 1 else end
        if (rules.suffixLength != 0 && source.getOrNull(suffix)?.isIdentifierStart() == true) {
            var suffixEnd = suffix + 1
            while (suffixEnd - suffix < rules.suffixLength && source.getOrNull(suffixEnd)?.isIdentifierPart() == true) suffixEnd++
            if (source.getOrNull(suffixEnd)?.isIdentifierPart() != true &&
                source.substring(suffix, suffixEnd) in rules.suffixes
            ) end = suffixEnd
        }
        return end
    }

    private fun code(): String? {
        val start = index++
        val c = source[start]
        val next = source.getOrNull(index)
        val quotesOnly = dialect == Dialect.JSON || dialect == Dialect.JSONC
        val slashComments = !quotesOnly && dialect != Dialect.PYTHON && dialect != Dialect.RUBY &&
            dialect != Dialect.TOML && dialect != Dialect.SQL || dialect == Dialect.JSONC
        val hashComments = dialect == Dialect.PYTHON || dialect == Dialect.RUBY ||
            dialect == Dialect.TOML || dialect == Dialect.PHP
        if ((c == '/' && next == '/' && slashComments) || (c == '#' && hashComments) ||
            c == '-' && next == '-' && dialect == Dialect.SQL
        ) {
            index = lineEnd(index)
            return COMMENT
        }
        if (c == '/' && next == '*' && (slashComments || dialect == Dialect.SQL)) {
            index++
            index = blockComment(dialect == Dialect.KOTLIN || dialect == Dialect.RUST || dialect == Dialect.SWIFT)
            return COMMENT
        }
        if (c.isWhitespace()) return null
        if (c == '#' && (dialect == Dialect.C || dialect == Dialect.CPP || dialect == Dialect.CSHARP || dialect == Dialect.SWIFT)) {
            val name = spaceEnd(index)
            if (source.getOrNull(name)?.isIdentifierStart() == true) {
                index = identifierEnd(name)
                if (source.substring(name, index) == "include") {
                    val header = spaceEnd(index)
                    if (source.getOrNull(header) == '<') {
                        emit(start, index, KEYWORD)
                        index = header + 1
                        while (index < source.length && source[index] != '>' && !source[index].isLineBreak()) index++
                        if (source.getOrNull(index) == '>') index++
                        emit(header, index, STRING)
                        return null
                    }
                }
                return KEYWORD
            }
        }
        if (dialect == Dialect.SQL && c == '$') {
            val nameEnd = if (next?.isIdentifierStart() == true) identifierEnd(index) else index
            if (source.getOrNull(nameEnd) == '$') {
                index = until(source.substring(start, nameEnd + 1), nameEnd + 1)
                return STRING
            }
        }
        if (c == '#' && dialect == Dialect.KOTLIN && start == 0 && next == '!') {
            index = lineEnd(index)
            return COMMENT
        }
        if (dialect == Dialect.RUST) {
            if (c == 'r' || c == 'b' && (next == 'r' || next == '"' || next == '\'')) {
                val raw = if (c == 'b') index + 1 else index
                var quote = raw
                while (source.getOrNull(quote) == '#') quote++
                if (source.getOrNull(quote) == '"' && (c == 'r' || next == 'r')) {
                    index = rustRawEnd(quote, quote - raw)
                    return STRING
                }
                if (c == 'r' && next == '#' && source.getOrNull(index + 1)?.isIdentifierStart() == true) {
                    index = identifierEnd(index + 1)
                    return declaredOrInvoked()
                }
                if (c == 'b' && (next == '"' || next == '\'')) {
                    index = quoteEnd(index)
                    return STRING
                }
            }
            if (c == '\'' && next?.isIdentifierStart() == true) {
                val end = identifierEnd(index)
                if (source.getOrNull(end) != '\'') {
                    index = end
                    return VARIABLE
                }
            }
        }
        if (dialect == Dialect.CSHARP && (c == '@' || c == '$')) {
            val quote = if (next == '@' || next == '$') index + 1 else index
            if (source.getOrNull(quote) == '"') {
                val verbatim = c == '@' || next == '@'
                index = quoteEnd(quote, multiline = verbatim, escape = !verbatim, doubled = verbatim)
                return STRING
            }
            if (c == '@' && next?.isIdentifierStart() == true) {
                index = identifierEnd(index)
                return declaredOrInvoked()
            }
        }
        if (c == '`' && dialect == Dialect.KOTLIN) {
            index = quoteEnd(start, escape = false)
            return declaredOrInvoked()
        }
        if (c == '"' || c == '\'' && !quotesOnly && dialect != Dialect.SWIFT ||
            c == '`' && (dialect == Dialect.GO || dialect == Dialect.JS || dialect == Dialect.TS || dialect == Dialect.SQL || dialect == Dialect.PHP)
        ) {
            val backtick = c == '`'
            val sql = dialect == Dialect.SQL
            val toml = dialect == Dialect.TOML
            val triple = next == c && source.getOrNull(index + 1) == c &&
                (toml || dialect == Dialect.PYTHON || c == '"' &&
                    (dialect == Dialect.KOTLIN || dialect == Dialect.JAVA || dialect == Dialect.SWIFT || dialect == Dialect.CSHARP))
            index = quoteEnd(start, width = if (triple) 3 else 1,
                multiline = triple || backtick || sql || dialect == Dialect.RUBY || dialect == Dialect.PHP,
                escape = !sql && !(toml && c == '\'') && !(backtick && dialect == Dialect.GO) &&
                    !(triple && (dialect == Dialect.KOTLIN || dialect == Dialect.CSHARP)),
                doubled = sql)
            beforeRegex = false
            if (quotesOnly && source.getOrNull(whitespaceEnd(index)) == ':') return TAG
            return if (sql && c != '\'') VARIABLE else STRING
        }
        val javascript = dialect == Dialect.JS || dialect == Dialect.TS
        if (javascript && c == '/' && beforeRegex && next != '=' && start >= regexFailedAt) {
            val end = regexEnd(index)
            if (end != index) {
                index = end
                beforeRegex = false
                return "pl-sr"
            }
        }
        val number = numberEnd(start)
        if (number > start) {
            index = number
            beforeRegex = false
            return CONSTANT
        }
        if (c.isIdentifierStart() || javascript && c == '$' || dialect == Dialect.PHP && c == '$') {
            index = identifierEnd(start, dollar = javascript || dialect == Dialect.PHP)
            val word = source.substring(start, index)
            if ((dialect == Dialect.C || dialect == Dialect.CPP) && source.getOrNull(index).isQuote()) {
                if (word in cStringPrefixes) {
                    index = quoteEnd(index)
                    return STRING
                }
                if (dialect == Dialect.CPP && source[index] == '"' && word in cppRawPrefixes) {
                    val end = cppRawEnd(index)
                    if (end > index) {
                        index = end
                        return STRING
                    }
                }
            }
            if (dialect == Dialect.PYTHON && source.getOrNull(index).isQuote() && word.lowercase() in pythonPrefixes) {
                val quote = source[index]
                val triple = source.getOrNull(index + 1) == quote && source.getOrNull(index + 2) == quote
                index = quoteEnd(index, width = if (triple) 3 else 1, multiline = triple)
                return STRING
            }
            val normalized = if (dialect == Dialect.SQL || dialect == Dialect.PHP) word.lowercase() else word
            beforeRegex = javascript && normalized in jsExpressionKeywords
            if (javascript) {
                val previous = previousNonSpace(start)
                if (source.getOrNull(previous) == '.' && !has("...", previous - 2)) {
                    beforeRegex = false
                    return declaredOrInvoked()
                }
                val previousChar = source.getOrNull(previous)
                if ((previousChar == '{' || previousChar == ',') && source.getOrNull(spaceEnd(index)) == ':') {
                    return ATTRIBUTE
                }
            }
            val contextual = when (dialect) {
                Dialect.KOTLIN -> normalized in kotlinModifiers && kotlinModifierAt(index)
                Dialect.CSHARP -> normalized == "var" && whitespaceEnd(index).let { start ->
                    val name = if (source.getOrNull(start) == '@') start + 1 else start
                    source.getOrNull(name)?.isIdentifierStart() == true
                }
                else -> false
            }
            return when {
                normalized in profile.literals -> CONSTANT
                normalized in profile.keywords || contextual -> {
                    declaration = normalized in declarationKeywords
                    KEYWORD
                }
                quotesOnly || dialect == Dialect.TOML -> null
                c == '$' && dialect == Dialect.PHP -> VARIABLE
                else -> declaredOrInvoked()
            }
        }
        declaration = false
        beforeRegex = c in "=(:,[!&|?;{}"
        return null
    }

    private fun identifierEnd(at: Int, dollar: Boolean = false): Int {
        var end = at
        while (end < source.length && (source[end].isIdentifierPart() || dollar && source[end] == '$')) end++
        return end
    }

    private fun previousNonSpace(at: Int): Int {
        var end = at
        while (end > 0 && source[end - 1].isWhitespace()) end--
        return end - 1
    }

    private fun kotlinModifierAt(at: Int): Boolean {
        val next = whitespaceEnd(at)
        val end = identifierEnd(next)
        if (end == next) return false
        val word = source.substring(next, end)
        return word in kotlinDeclarations || word in kotlinModifiers
    }

    private fun declaredOrInvoked(): String? {
        val name = declaration || source.getOrNull(spaceEnd(index)) == '('
        declaration = false
        return if (name) NAME else null
    }

    private fun rustRawEnd(quote: Int, hashes: Int): Int {
        var end = quote + 1
        // Only compare the closing hashes immediately after a quote.
        while (end < source.length) {
            if (source[end++] == '"') {
                var count = 0
                while (count < hashes && source.getOrNull(end + count) == '#') count++
                end += count
                if (count == hashes) break
            }
        }
        return end
    }

    private fun cppRawEnd(quote: Int): Int {
        val delimiter = quote + 1
        var end = delimiter
        while (end < source.length && end - delimiter <= 16) {
            val c = source[end]
            if (c == '(') return until(")${source.substring(delimiter, end)}\"", end + 1)
            if (c.isWhitespace() || c == ')' || c == '\\') break
            end++
        }
        return quote
    }

    private fun regexEnd(at: Int): Int {
        var inClass = false
        var end = at
        while (end < source.length && !source[end].isLineBreak()) {
            when (source[end++]) {
                '\\' -> if (end < source.length && !source[end].isLineBreak()) end++
                '[' -> inClass = true
                ']' -> inClass = false
                '/' -> if (!inClass) return identifierEnd(end)
            }
        }
        regexFailedAt = end
        return at
    }

    private fun shell(): String? {
        val start = index++
        val c = source[start]
        if (c == '(' && source.getOrNull(index) == '(' || shellArithmetic && c == ')' && source.getOrNull(index) == ')') {
            shellArithmetic = c == '('
            index++
            return null
        }
        if (!shellArithmetic && c == '<' && source.getOrNull(index) == '<') {
            index++
            if (source.getOrNull(index) == '<') index++ else shellHereDelimiter()
            return null
        }
        if (c.isWhitespace() || c in ";|&()<>") {
            shellWordStart = true
            shellAssignment = false
            if (c.isLineBreak() || c in ";|&()") shellCommand = true
            if (c.isLineBreak()) shellHereDocs?.let {
                if (c == '\r' && source.getOrNull(index) == '\n') index++
                shellHereBodies(it)
                shellHereDocs = null
            }
            return null
        }
        if (c == '#' && shellWordStart) {
            index = lineEnd(index)
            return COMMENT
        }
        if (c.isQuote() || c == '`') {
            index = quoteEnd(start, multiline = true, escape = c != '\'')
            shellWordStart = false
            if (!shellAssignment) shellCommand = false
            return STRING
        }
        if (c == '$') {
            val next = source.getOrNull(index)
            when {
                next == '\'' || next == '"' -> {
                    index = quoteEnd(index, multiline = true)
                    shellWordStart = false
                    if (!shellAssignment) shellCommand = false
                    return STRING
                }
                next == '{' -> {
                    index++
                    while (index < source.length && !source[index].isWhitespace() && source[index] != '}' &&
                        !source[index].isQuote() && source[index] != '$'
                    ) index++
                    if (source.getOrNull(index) == '}') index++
                }
                next != null && (next in '0'..'9' || next in "@*#?$!-") -> index++
                else -> index = identifierEnd(index)
            }
            shellWordStart = false
            if (!shellAssignment) shellCommand = false
            return if (index > start + 1) VARIABLE else null
        }
        if (shellCommand && shellWordStart && c.isIdentifierStart()) {
            val equal = identifierEnd(start)
            if (source.getOrNull(equal) == '=') {
                emit(start, equal, VARIABLE)
                index = equal + 1
                shellWordStart = false
                shellAssignment = true
                return null
            }
        }
        index = start
        while (index < source.length) {
            val char = source[index]
            if (char.isWhitespace() || char in ";|&()<>\"'`$") break
            index += when {
                char != '\\' || index + 1 == source.length -> 1
                has("\r\n", index + 1) -> 3
                else -> 2
            }
        }
        val word = source.substring(start, index)
        val wholeWord = source.getOrNull(index)?.let { it.isWhitespace() || it in ";|&()<>" } != false
        val keyword = shellWordStart && wholeWord && word in profile.keywords &&
            (shellCommand || word == "in" && shellIn)
        if (keyword && (word == "for" || word == "select" || word == "case")) shellIn = true
        if (keyword && (word == "in" || word == "do" || word == "esac")) shellIn = false
        val builtin = shellCommand && shellWordStart && wholeWord && word in shellBuiltins
        shellWordStart = false
        if (!shellAssignment) shellCommand = keyword && (word == "if" || word == "then" || word == "elif" ||
            word == "else" || word == "while" || word == "until" || word == "do" || word == "time")
        return when {
            keyword -> KEYWORD
            builtin -> CONSTANT
            else -> null
        }
    }

    private class HereDocument(val delimiter: String, val stripTabs: Boolean)

    private fun shellHereDelimiter() {
        val stripTabs = source.getOrNull(index) == '-'
        val start = spaceEnd(index + if (stripTabs) 1 else 0)
        val first = source.getOrNull(start) ?: return
        val delimiterStart: Int
        val delimiterEnd: Int
        if (first.isQuote()) {
            delimiterStart = start + 1
            delimiterEnd = quoteEnd(start, escape = false)
            if (delimiterEnd <= delimiterStart || source[delimiterEnd - 1] != first) return
            index = delimiterEnd
        } else {
            delimiterStart = if (first == '\\') start + 1 else start
            if (source.getOrNull(delimiterStart)?.isIdentifierStart() != true) return
            var end = delimiterStart + 1
            while (end < source.length && (source[end].isIdentifierPart() || source[end] in "-.")) end++
            delimiterEnd = end
            index = end
        }
        val after = source.getOrNull(index)
        if (after != null && !after.isWhitespace() && after !in ";|&()<>") {
            index = start
            return
        }
        val name = source.substring(delimiterStart, if (first.isQuote()) delimiterEnd - 1 else delimiterEnd)
        val pending = shellHereDocs ?: ArrayDeque<HereDocument>().also { shellHereDocs = it }
        pending.addLast(HereDocument(name, stripTabs))
        emit(start, index, STRING)
        shellWordStart = false
    }

    private fun shellHereBodies(pending: ArrayDeque<HereDocument>) {
        for (document in pending) {
            val body = index
            while (index < source.length) {
                val line = index
                val end = lineEnd(line)
                var text = line
                if (document.stripTabs) while (text < end && source[text] == '\t') text++
                index = end + when {
                    has("\r\n", end) -> 2
                    end < source.length -> 1
                    else -> 0
                }
                if (end - text == document.delimiter.length && has(document.delimiter, text)) {
                    emit(body, line, STRING)
                    emit(text, end, KEYWORD)
                    break
                }
                if (index == source.length) emit(body, index, STRING)
            }
        }
    }

    private fun yaml(): String? {
        val start = index++
        val c = source[start]
        if (c.isWhitespace()) return null
        when (c) {
            '#' -> {
                index = lineEnd(index)
                return COMMENT
            }
            '[', '{' -> {
                flowDepth++
                return null
            }
            ']', '}' -> {
                if (flowDepth > 0) flowDepth--
                return null
            }
            ',', '?', ':', '-' -> if (yamlSeparator(start) || c == ',' && flowDepth > 0) return null
            '|', '>' -> if (flowDepth == 0 && yamlBlock(start)) return null
            '&', '*', '!' -> {
                while (index < source.length && !source[index].isWhitespace() && source[index] !in "[]{},") index++
                return if (c == '!') TAG else VARIABLE
            }
        }
        if ((has("---", start) || has("...", start)) && yamlSeparator(start + 2)) {
            index = start + 3
            return KEYWORD
        }
        if (c.isQuote()) {
            index = quoteEnd(start, multiline = true, escape = c == '"', doubled = c == '\'')
            return if (source.getOrNull(spaceEnd(index)) == ':') TAG else STRING
        }
        index = start
        var end = start
        while (index < source.length) {
            val char = source[index]
            if (char.isLineBreak() || char == ':' && yamlSeparator(index) ||
                flowDepth > 0 && char in "[]{},"
            ) break
            if (char == '#' && index > start && source[index - 1].isWhitespace()) break
            if (!char.isWhitespace()) end = index + 1
            index++
        }
        if (end == start) {
            index = start + 1
            return null
        }
        index = end
        val after = spaceEnd(end)
        return when {
            source.getOrNull(after) == ':' && yamlSeparator(after) -> TAG
            source.substring(start, end) in profile.literals || numberEnd(start) == end -> CONSTANT
            else -> STRING
        }
    }

    private fun yamlSeparator(at: Int): Boolean {
        val next = source.getOrNull(at + 1) ?: return true
        return next.isWhitespace() || flowDepth > 0 && next in "[]{},"
    }

    private fun yamlBlock(start: Int): Boolean {
        var header = index
        var explicitIndent = 0
        var hasChomp = false
        while (header < source.length) {
            val flag = source[header]
            when {
                explicitIndent == 0 && flag in '1'..'9' -> explicitIndent = flag - '0'
                !hasChomp && (flag == '+' || flag == '-') -> hasChomp = true
                else -> break
            }
            header++
        }
        val tail = source.getOrNull(spaceEnd(header))
        if (tail != null && !tail.isLineBreak() && (tail != '#' || spaceEnd(header) == header)) return false
        var startOfLine = start
        while (startOfLine > 0 && !source[startOfLine - 1].isLineBreak()) startOfLine--
        val indent = spaceEnd(startOfLine) - startOfLine
        var cursor = lineEnd(header)
        var blockIndent = if (explicitIndent == 0) 0 else indent + explicitIndent
        var end = header
        // A header comment is separate from the scalar; emit the header before scanning its body.
        emit(start, header, STRING)
        if (tail == '#') emit(spaceEnd(header), cursor, COMMENT)
        val body = cursor + when {
            has("\r\n", cursor) -> 2
            cursor < source.length -> 1
            else -> 0
        }
        while (cursor < source.length) {
            cursor += if (has("\r\n", cursor)) 2 else 1
            val content = spaceEnd(cursor)
            if (content == source.length || source[content].isLineBreak()) {
                end = content
                cursor = content
                continue
            }
            val currentIndent = content - cursor
            if (currentIndent <= indent || blockIndent != 0 && currentIndent < blockIndent) break
            if (blockIndent == 0) blockIndent = currentIndent
            end = lineEnd(content)
            cursor = end
        }
        if (end > body) emit(body, end, STRING)
        index = maxOf(body, end)
        return true
    }

    private fun markup(): String? {
        val start = index++
        val c = source[start]
        if (!inTag) {
            when {
                has("<!--", start) -> {
                    index = until("-->", start + 4)
                    return COMMENT
                }
                has("<![CDATA[", start) -> {
                    index = until("]]>", start + 9)
                    return STRING
                }
                source.startsWith("<!DOCTYPE", start, ignoreCase = true) -> {
                    index = start + 9
                    var subset = false
                    while (index < source.length) {
                        val char = source[index]
                        if (char.isQuote()) index = quoteEnd(index, multiline = true, escape = false)
                        else {
                            index++
                            if (char == '[') subset = true
                            if (char == ']') subset = false
                            if (char == '>' && !subset) break
                        }
                    }
                    return KEYWORD
                }
                c == '&' -> {
                    val value = if (source.getOrNull(index) == '#') index + 1 else index
                    val end = identifierEnd(value)
                    if (end > value && source.getOrNull(end) == ';') {
                        index = end + 1
                        return CONSTANT
                    }
                }
                c == '<' -> {
                    val next = source.getOrNull(index)
                    val nameStart = if (next == '/' || next == '?') index + 1 else index
                    if (source.getOrNull(nameStart)?.isIdentifierStart() == true) {
                        index = markupNameEnd(nameStart)
                        emit(nameStart, index, TAG)
                        inTag = true
                        if (dialect == Dialect.HTML && next != '/' && next != '?') {
                            val name = source.substring(nameStart, index).lowercase()
                            if (name == "script" || name == "style" || name == "textarea" || name == "title") rawHtmlTag = name
                        }
                    }
                }
            }
            return null
        }
        when {
            c == '>' || (c == '/' || c == '?') && source.getOrNull(index) == '>' -> {
                inTag = false
                tagValue = false
                if (c == '>') rawHtmlTag?.let { tag ->
                    var close = source.indexOf("</$tag", index, ignoreCase = true)
                    while (close >= 0) {
                        val following = source.getOrNull(close + tag.length + 2)
                        if (following == null || following == '>' || following.isWhitespace()) break
                        close = source.indexOf("</$tag", close + tag.length + 2, ignoreCase = true)
                    }
                    index = if (close < 0) source.length else close
                } else index++
                rawHtmlTag = null
            }
            c == '=' -> tagValue = true
            tagValue && !c.isWhitespace() -> {
                tagValue = false
                if (c.isQuote()) index = quoteEnd(start, multiline = true, escape = false)
                else while (index < source.length && !source[index].isWhitespace() && source[index] != '>') index++
                return STRING
            }
            c.isIdentifierStart() || c == ':' -> {
                index = markupNameEnd(start)
                return ATTRIBUTE
            }
        }
        return null
    }

    private fun markupNameEnd(at: Int): Int {
        var end = at
        while (end < source.length && (source[end].isIdentifierPart() || source[end] in "-:.")) end++
        return end
    }

    private fun css(): String? {
        val start = index++
        val c = source[start]
        val next = source.getOrNull(index)
        when {
            c == '/' && next == '*' -> {
                index = until("*/", index + 1)
                return COMMENT
            }
            c.isQuote() -> {
                index = quoteEnd(start)
                return STRING
            }
            c == '{' -> {
                val blocks = cssBlocks ?: mutableListOf<Boolean>().also { cssBlocks = it }
                blocks += !cssGrouping
                cssGrouping = false
            }
            c == '}' -> cssBlocks?.removeLastOrNull()
            c == ';' -> cssGrouping = false
            c == '[' -> {
                cssAttribute = true
                return null
            }
            c == ']' -> {
                cssAttribute = false
                return null
            }
            c == '@' || c == '!' && next?.isIdentifierStart() == true -> {
                index = cssNameEnd(index)
                if (c == '@') cssGrouping = source.substring(start + 1, index).lowercase() in cssGroupingRules
                return KEYWORD
            }
            !cssValue && (c == '.' || c == '#') && next.isCssNameStart() -> {
                index = cssNameEnd(index)
                return NAME
            }
            cssValue && c == '#' -> {
                index = cssNameEnd(index)
                val length = index - start - 1
                if (length == 3 || length == 4 || length == 6 || length == 8) {
                    var digit = start + 1
                    while (digit < index && source[digit].isDigitIn(16)) digit++
                    if (digit == index) return CONSTANT
                }
                return null
            }
            else -> {
                val valueStart = if (c == '+' || c == '-') index else start
                val number = numberEnd(valueStart)
                if (number > valueStart) {
                    index = if (source.getOrNull(number) == '%') number + 1 else cssNameEnd(number)
                    return CONSTANT
                }
                if (!c.isCssNameStart()) return null
                index = cssNameEnd(index)
                val after = spaceEnd(index)
                if (source.getOrNull(after) == '(') {
                    if (index - start == 3 && source.startsWith("url", start, ignoreCase = true)) {
                        emit(start, index, CONSTANT)
                        val value = spaceEnd(after + 1)
                        index = value
                        if (source.getOrNull(value).isQuote()) index = quoteEnd(value)
                        else while (index < source.length && source[index] != ')' && !source[index].isLineBreak()) {
                            index += if (source[index] == '\\' && index + 1 < source.length) 2 else 1
                        }
                        if (index > value) emit(value, index, STRING)
                        return null
                    }
                    return CONSTANT
                }
                return when {
                    cssValue && has("--", start) -> VARIABLE
                    cssValue -> null
                    cssAttribute -> ATTRIBUTE
                    cssBlocks?.lastOrNull() == true && source.getOrNull(after) == ':' -> {
                        cssValue = true
                        ATTRIBUTE
                    }
                    else -> TAG
                }
            }
        }
        cssValue = false
        return null
    }

    private fun cssNameEnd(at: Int): Int {
        var end = at
        while (end < source.length && (source[end].isIdentifierPart() || source[end] == '-')) end++
        return end
    }

    private fun diff(): String? {
        val start = index
        if (source[index].isLineBreak()) {
            index++
            return null
        }
        index = lineEnd(start)
        return when {
            has("diff ", start) || has("Index: ", start) -> {
                diffHunk = false
                "pl-mdr"
            }
            has("@@", start) -> {
                diffHunk = true
                "pl-mdr"
            }
            !diffHunk && (has("+++ ", start) || has("--- ", start)) -> "pl-mdr"
            source[start] == '+' -> "pl-mi1"
            source[start] == '-' -> "pl-md"
            has("index ", start) || has("\\ No newline at end of file", start) -> COMMENT
            else -> null
        }
    }
}

private fun Char.isLineBreak() = this == '\n' || this == '\r'
private fun Char.isHorizontalSpace() = this == ' ' || this == '\t'
private fun Char.isIdentifierStart() = this == '_' || isLetter()
private fun Char.isIdentifierPart() = this == '_' || isLetterOrDigit()
private fun Char?.isCssNameStart() = this != null && (this == '-' || isIdentifierStart())
private fun Char?.isQuote() = this == '\'' || this == '"'
private fun Char.isDigitIn(radix: Int) =
    this in '0'..'9' && this - '0' < radix || radix == 16 && (this in 'a'..'f' || this in 'A'..'F')
