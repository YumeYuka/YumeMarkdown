/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

internal actual fun isWellFormedSvgXml(source: String): Boolean =
    try {
        SvgXmlValidator(source).validate()
        true
    } catch (_: MalformedSvgXml) {
        false
    }

private class MalformedSvgXml : RuntimeException()

/** Strict, namespace-aware XML preflight. No DTD grammar or external resource resolver exists here. */
private class SvgXmlValidator(private val source: String) {
    private var pos = 0
    private var elements = 0
    private var xml11 = false
    private val namespaces = mutableMapOf("xml" to XmlNamespace)

    fun validate() {
        if (source.startsWith("<?xml") && source.getOrNull(5)?.let(::isSpace) == true) {
            declaration()
        }
        misc()
        expect("<")
        element(0)
        misc()
        if (pos != source.length) invalid()
    }

    private fun declaration() {
        expect("<?xml")
        skipSpace()
        xml11 = when (pseudoAttribute("version")) {
            "1.0" -> false
            "1.1" -> true
            else -> invalid()
        }
        var separated = skipSpace()
        if (separated && starts("encoding")) {
            val encoding = pseudoAttribute("encoding")
            if (encoding.firstOrNull()?.let(::isAsciiLetter) != true ||
                encoding.any { !isAsciiLetter(it) && it !in '0'..'9' && it !in "._-" }
            ) invalid()
            separated = skipSpace()
        }
        if (separated && starts("standalone")) {
            val standalone = pseudoAttribute("standalone")
            if (standalone != "yes" && standalone != "no") invalid()
            skipSpace()
        }
        expect("?>")
    }

    private fun pseudoAttribute(name: String): String {
        expect(name)
        val quote = attributeQuote()
        val start = pos
        while (peek() != quote) readCharacter()
        return source.substring(start, pos++)
    }

    private fun misc() {
        while (true) {
            skipSpace()
            when {
                take("<!--") -> comment()
                take("<?") -> processingInstruction()
                else -> return
            }
        }
    }

    private fun element(depth: Int) {
        if (++elements > MaxSvgNodes || depth > MaxSvgDepth) invalid()
        val name = qualifiedName()
        var attributes: MutableSet<String>? = null
        var previousNamespaces: MutableMap<String, String?>? = null
        var empty: Boolean
        while (true) {
            val separated = skipSpace()
            empty = take("/>")
            if (empty || take(">")) break
            if (!separated) invalid()
            val attribute = qualifiedName()
            val names = attributes ?: mutableSetOf<String>().also { attributes = it }
            if (!names.add(attribute)) invalid()
            val namespacePrefix = when {
                attribute == "xmlns" -> ""
                attribute.startsWith("xmlns:") -> attribute.substring(6)
                else -> null
            }
            val namespace = attributeValue(namespacePrefix != null)
            if (namespacePrefix != null) {
                val uri = namespace ?: invalid()
                if (namespacePrefix == "xmlns" || uri == XmlnsNamespace ||
                    (namespacePrefix == "xml") != (uri == XmlNamespace) ||
                    (!xml11 && namespacePrefix.isNotEmpty() && uri.isEmpty())
                ) invalid()
                val previous = previousNamespaces
                    ?: mutableMapOf<String, String?>().also { previousNamespaces = it }
                previous[namespacePrefix] = namespaces.put(namespacePrefix, uri)
            }
        }
        val colon = name.indexOf(':')
        if (colon >= 0) namespaceUri(name.substring(0, colon))
        // Unqualified attributes never inherit the default namespace, so only prefixed names
        // can collide here (lexical duplicates were already rejected).
        var expandedNames: MutableSet<Pair<String, String>>? = null
        attributes?.forEach { attribute ->
            val split = attribute.indexOf(':')
            if (split >= 0 && !attribute.startsWith("xmlns:")) {
                val uri = namespaceUri(attribute.substring(0, split))
                val expanded = expandedNames
                    ?: mutableSetOf<Pair<String, String>>().also { expandedNames = it }
                if (!expanded.add(uri to attribute.substring(split + 1))) invalid()
            }
        }
        if (!empty) content(name, depth)
        previousNamespaces?.forEach { (prefix, uri) ->
            if (uri == null) namespaces.remove(prefix) else namespaces[prefix] = uri
        }
    }

    private fun namespaceUri(prefix: String): String =
        namespaces[prefix]?.takeIf { it.isNotEmpty() } ?: invalid()

    private fun content(name: String, depth: Int) {
        while (true) {
            when (peek()) {
                '<' -> when {
                    take("</") -> {
                        if (qualifiedName() != name) invalid()
                        skipSpace()
                        expect(">")
                        return
                    }
                    take("<!--") -> comment()
                    take("<![CDATA[") -> until("]]>")
                    take("<?") -> processingInstruction()
                    else -> {
                        pos++
                        element(depth + 1)
                    }
                }
                '&' -> reference()
                ']' -> {
                    if (starts("]]>")) invalid()
                    pos++
                }
                else -> readCharacter()
            }
        }
    }

    private fun comment() {
        while (!starts("--")) readCharacter()
        expect("-->")
    }

    private fun processingInstruction() {
        val start = pos
        readName(allowColon = true)
        if (pos - start == 3 && source.regionMatches(start, "xml", 0, 3, ignoreCase = true)) {
            invalid()
        }
        if (take("?>")) return
        if (!skipSpace()) invalid()
        until("?>")
    }

    private fun until(end: String) {
        while (!take(end)) readCharacter()
    }

    private fun attributeQuote(): Char {
        skipSpace()
        expect("=")
        skipSpace()
        val quote = peek()
        if (quote != '"' && quote != '\'') invalid()
        pos++
        return quote
    }

    private fun attributeValue(capture: Boolean): String? {
        val quote = attributeQuote()
        val value = if (capture) StringBuilder() else null
        while (peek() != quote) {
            when (peek()) {
                '<' -> invalid()
                '&' -> {
                    val code = reference()
                    value?.appendCodePoint(code)
                }
                else -> {
                    val code = readCharacter()
                    // XML line-end and attribute whitespace normalization applies to literals,
                    // but not to characters inserted by references.
                    when {
                        code == '\r'.code -> {
                            if (peek() == '\n' || (xml11 && peek() == '\u0085')) pos++
                            value?.append(' ')
                        }
                        code in 0..0xFFFF && isSpace(code.toChar()) -> value?.append(' ')
                        else -> value?.appendCodePoint(code)
                    }
                }
            }
        }
        pos++
        return value?.toString()
    }

    private fun reference(): Int {
        pos++ // &
        return when {
            take("#") -> {
                val radix = if (take("x")) 16 else 10
                var code = 0
                val start = pos
                while (peek() != ';') {
                    val digit = when (val c = peek()) {
                        in '0'..'9' -> c - '0'
                        in 'a'..'f' -> c - 'a' + 10
                        in 'A'..'F' -> c - 'A' + 10
                        else -> invalid()
                    }
                    if (digit >= radix) invalid()
                    code = code * radix + digit
                    if (code > 0x10FFFF) invalid()
                    pos++
                }
                if (pos++ == start || !isXmlCharacter(code)) invalid()
                code
            }
            take("amp;") -> '&'.code
            take("lt;") -> '<'.code
            take("gt;") -> '>'.code
            take("apos;") -> '\''.code
            take("quot;") -> '"'.code
            else -> invalid()
        }
    }

    private fun qualifiedName(): String {
        val start = pos
        readName()
        if (take(":")) readName()
        return source.substring(start, pos)
    }

    private fun readName(allowColon: Boolean = false) {
        var code = codePoint()
        if (!isNameStart(code) && !(allowColon && code == ':'.code)) invalid()
        do {
            advance(code)
            code = codePoint()
        } while (isNameStart(code) || code in '0'.code..'9'.code ||
            code == '-'.code || code == '.'.code || code == 0xB7 ||
            code in 0x300..0x36F || code in 0x203F..0x2040 || (allowColon && code == ':'.code))
    }

    private fun isNameStart(code: Int): Boolean =
        code in 'a'.code..'z'.code || code in 'A'.code..'Z'.code || code == '_'.code ||
            code in 0xC0..0xD6 || code in 0xD8..0xF6 || code in 0xF8..0x2FF ||
            code in 0x370..0x37D || code in 0x37F..0x1FFF || code in 0x200C..0x200D ||
            code in 0x2070..0x218F || code in 0x2C00..0x2FEF || code in 0x3001..0xD7FF ||
            code in 0xF900..0xFDCF || code in 0xFDF0..0xFFFD || code in 0x10000..0xEFFFF

    private fun readCharacter(): Int {
        val code = codePoint()
        if (!isXmlCharacter(code) || (xml11 && (code in 1..8 || code in 0xB..0xC ||
                code in 0xE..0x1F || code in 0x7F..0x84 || code in 0x86..0x9F))
        ) invalid()
        advance(code)
        return code
    }

    private fun isXmlCharacter(code: Int): Boolean =
        code in 0x20..0xD7FF || code in 0xE000..0xFFFD || code in 0x10000..0x10FFFF ||
            code == 9 || code == 10 || code == 13 || (xml11 && code in 1..0x1F)

    private fun codePoint(): Int {
        val first = source.getOrNull(pos) ?: return -1
        if (first.isHighSurrogate()) {
            val second = source.getOrNull(pos + 1)
            if (second != null && second.isLowSurrogate()) {
                return 0x10000 + ((first.code - 0xD800) shl 10) + (second.code - 0xDC00)
            }
        }
        return first.code
    }

    private fun StringBuilder.appendCodePoint(code: Int) {
        if (code <= 0xFFFF) append(code.toChar())
        else {
            val supplementary = code - 0x10000
            append((0xD800 + (supplementary shr 10)).toChar())
            append((0xDC00 + (supplementary and 0x3FF)).toChar())
        }
    }

    private fun advance(code: Int) {
        pos += if (code <= 0xFFFF) 1 else 2
    }

    private fun isAsciiLetter(char: Char): Boolean = char in 'A'..'Z' || char in 'a'..'z'

    private fun isSpace(char: Char): Boolean =
        char == ' ' || char == '\t' || char == '\n' || char == '\r' ||
            (xml11 && (char == '\u0085' || char == '\u2028'))

    private fun skipSpace(): Boolean {
        val start = pos
        while (isSpace(peek())) pos++
        return pos != start
    }

    private fun peek(): Char = source.getOrElse(pos) { '\u0000' }

    private fun starts(token: String): Boolean = source.startsWith(token, pos)

    private fun take(token: String): Boolean {
        if (!starts(token)) return false
        pos += token.length
        return true
    }

    private fun expect(token: String) {
        if (!take(token)) invalid()
    }

    private fun invalid(): Nothing = throw MalformedSvgXml()

    private companion object {
        const val XmlNamespace = "http://www.w3.org/XML/1998/namespace"
        const val XmlnsNamespace = "http://www.w3.org/2000/xmlns/"
    }
}
