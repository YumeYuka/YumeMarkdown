/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

/** URI-reference parser for sanitized HTML; leaves percent escapes intact until explicitly decoded. */
internal actual class HtmlUri actual constructor(private val value: String) {
    actual val scheme: String?
    actual val host: String?
    actual val port: Int
    actual val rawAuthority: String?
    actual val rawPath: String?
    actual val rawQuery: String?
    actual val rawFragment: String?
    actual val rawUserInfo: String?
    actual val rawSchemeSpecificPart: String?
    actual val path: String? get() = rawPath?.let(::decodeHtmlAnchor)
    actual val isAbsolute: Boolean get() = scheme != null
    actual val isOpaque: Boolean get() = rawPath == null

    init {
        val fragmentStart = value.indexOf('#')
        val end = if (fragmentStart == -1) value.length else fragmentStart
        rawFragment = if (fragmentStart == -1) null else value.substring(fragmentStart + 1).also {
            require(it.isUriComponent(brackets = true))
        }
        val firstDelimiter = value.indexOfAny(UriLeadingDelimiters)
        scheme = if (firstDelimiter >= 0 && value[firstDelimiter] == ':') {
            value.substring(0, firstDelimiter).also { require(it.isUriScheme()) }
        } else null
        val start = scheme?.let { firstDelimiter + 1 } ?: 0
        rawSchemeSpecificPart = scheme?.let {
            require(start < end)
            value.substring(start, end)
        }
        if (scheme != null && value[start] != '/') {
            require(rawSchemeSpecificPart!!.isUriComponent(brackets = true))
            rawAuthority = null
            rawPath = null
            rawQuery = null
            rawUserInfo = null
            host = null
            port = -1
        } else {
            val queryStart = value.indexOf('?', start).takeIf { it in start until end } ?: end
            rawQuery = if (queryStart == end) null else value.substring(queryStart + 1, end).also {
                require(it.isUriComponent(brackets = true))
            }
            val pathStart = if (value.startsWith("//", start)) {
                value.indexOf('/', start + 2).takeIf { it in start + 2 until queryStart } ?: queryStart
            } else start
            rawAuthority = if (pathStart <= start + 2) null else value.substring(start + 2, pathStart)
            require(rawAuthority != null || pathStart <= start || pathStart < value.length)
            rawPath = value.substring(pathStart, queryStart)
            require(rawPath.isUriComponent())
            val userEnd = rawAuthority?.lastIndexOf('@') ?: -1
            rawUserInfo = rawAuthority?.takeIf { userEnd >= 0 }?.substring(0, userEnd)
            require(rawUserInfo?.isUriComponent() != false)
            val server = rawAuthority?.substring(userEnd + 1).orEmpty()
            val hostEnd = if (server.startsWith('[')) {
                val bracket = server.indexOf(']')
                require(bracket > 0 && (bracket + 1 == server.length || server[bracket + 1] == ':'))
                bracket + 1
            } else server.indexOf(':').takeUnless { it == -1 } ?: server.length
            val name = server.substring(0, hostEnd)
            host = name.takeIf {
                if (it.startsWith('[')) validIpv6(it.substring(1, it.lastIndex)) else validDnsHost(it)
            }
            val portValue = if (hostEnd < server.length) server.substring(hostEnd + 1) else ""
            val portNumber = portValue.takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
                ?.toIntOrNull()
            require(portValue.isEmpty() || portNumber != null)
            port = portNumber ?: -1
        }
    }

    actual fun resolve(relative: HtmlUri): HtmlUri {
        if (relative.isAbsolute || isOpaque) return relative
        val relativePath = relative.rawPath.orEmpty()
        val relativeAuthority = relative.rawAuthority
        val basePath = rawPath.orEmpty()
        val path = when {
            relativeAuthority != null || relativePath.startsWith('/') -> relativePath
            relativePath.isEmpty() -> basePath
            else -> {
                val directory = if (basePath.isEmpty() && rawAuthority != null) "/"
                    else basePath.substring(0, basePath.lastIndexOf('/') + 1)
                normalizeUriPath(directory + relativePath)
            }
        }
        val query = relative.rawQuery ?: rawQuery.takeIf {
            relativeAuthority == null && relativePath.isEmpty()
        }
        val authority = relativeAuthority ?: rawAuthority
        return HtmlUri(buildString {
            scheme?.let { append(it).append(':') }
            authority?.let { append("//").append(it) }
            append(path)
            query?.let { append('?').append(it) }
            relative.rawFragment?.let { append('#').append(it) }
        })
    }

    actual fun toASCIIString(): String = if (value.all { it.code < 0x80 }) value else buildString(value.length) {
        appendUriEncoded(value) { true }
    }

    actual override fun toString(): String = value
}

private fun String.isUriScheme(): Boolean =
    firstOrNull()?.isAsciiLetter() == true && all { it.isAsciiLetter() || it in '0'..'9' || it in "+-." }

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

private fun String.isUriComponent(brackets: Boolean = false): Boolean {
    var index = 0
    while (index < length) {
        val char = this[index++]
        when {
            char == '%' -> {
                if (index >= length - 1 || this[index].uriHexValue() < 0 || this[index + 1].uriHexValue() < 0) {
                    return false
                }
                index += 2
            }
            char.isAsciiLetter() || char in '0'..'9' || char in "-_.!~*'();/?:@&=+$," -> Unit
            brackets && (char == '[' || char == ']') -> Unit
            char.isHighSurrogate() && index < length && this[index].isLowSurrogate() -> index++
            char.code >= 0xa0 && !char.isWhitespace() && !char.isSurrogate() -> Unit
            else -> return false
        }
    }
    return true
}

private val UriLeadingDelimiters = charArrayOf(':', '/', '?', '#')

private fun validDnsHost(host: String): Boolean {
    if (host.isEmpty()) return false
    var atLabelStart = true
    var endsWithDash = false
    for (char in host) {
        when {
            char == '.' -> {
                if (atLabelStart || endsWithDash) return false
                atLabelStart = true
            }
            char == '-' -> {
                if (atLabelStart) return false
                endsWithDash = true
            }
            char.isAsciiLetter() || char in '0'..'9' -> {
                atLabelStart = false
                endsWithDash = false
            }
            else -> return false
        }
    }
    return !endsWithDash
}

private fun validIpv6(address: String): Boolean {
    val split = address.indexOf("::")
    val parts = if (split < 0) address.split(':') else {
        val before = address.substring(0, split)
        val after = address.substring(split + 2)
        (if (before.isEmpty()) emptyList() else before.split(':')) +
            (if (after.isEmpty()) emptyList() else after.split(':'))
    }
    var groups = 0
    for ((index, part) in parts.withIndex()) {
        if ('.' in part) {
            if (index != parts.lastIndex || !address.endsWith(part) || !validIpv4(part)) return false
            groups += 2
        } else {
            if (part.length !in 1..4 || part.any { it.uriHexValue() < 0 }) return false
            groups++
        }
    }
    return if (split < 0) groups == 8 else groups < 8
}

private fun validIpv4(address: String): Boolean {
    val parts = address.split('.')
    return parts.size == 4 && parts.all { part ->
        part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() <= 255
    }
}

private fun normalizeUriPath(path: String): String {
    if (!path.startsWith('.') && "/." !in path && "//" !in path) return path
    val parts = path.split('/')
    val normalized = ArrayList<String>(parts.size)
    var trailingSlash = path.endsWith('/')
    for ((index, part) in parts.withIndex()) {
        when (part) {
            "" -> Unit
            "." -> if (index == parts.lastIndex) trailingSlash = true
            ".." -> if (normalized.isNotEmpty() && normalized.last() != "..") {
                normalized.removeAt(normalized.lastIndex)
                if (index == parts.lastIndex) trailingSlash = true
            } else normalized += part
            else -> normalized += part
        }
    }
    return normalized.joinToString(
        separator = "/",
        prefix = if (path.startsWith('/')) "/" else "",
        postfix = if (trailingSlash && normalized.isNotEmpty()) "/" else "",
    )
}
