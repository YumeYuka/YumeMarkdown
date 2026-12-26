/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

internal expect class HtmlUri(value: String) {
    val scheme: String?
    val host: String?
    val port: Int
    val rawAuthority: String?
    val path: String?
    val rawPath: String?
    val rawQuery: String?
    val rawFragment: String?
    val rawUserInfo: String?
    val rawSchemeSpecificPart: String?
    val isAbsolute: Boolean
    val isOpaque: Boolean

    fun resolve(relative: HtmlUri): HtmlUri
    fun toASCIIString(): String
    override fun toString(): String
}

internal fun Char.uriHexValue(): Int = when (this) {
    in '0'..'9' -> this - '0'
    in 'a'..'f' -> this - 'a' + 10
    in 'A'..'F' -> this - 'A' + 10
    else -> -1
}

internal inline fun StringBuilder.appendUriEncoded(value: String, keep: (Char) -> Boolean) {
    for (byte in value.encodeToByteArray()) {
        val code = byte.toInt() and 0xff
        val character = code.toChar()
        if (code < 0x80 && keep(character)) append(character)
        else {
            append('%')
            append(UriHex[code ushr 4])
            append(UriHex[code and 0xf])
        }
    }
}

@PublishedApi
internal const val UriHex = "0123456789ABCDEF"
