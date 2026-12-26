/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import java.net.URI

internal actual class HtmlUri private constructor(private val uri: URI) {
    actual constructor(value: String) : this(URI(value))

    actual val scheme: String? get() = uri.scheme
    actual val host: String? get() = uri.host
    actual val port: Int get() = uri.port
    actual val rawAuthority: String? get() = uri.rawAuthority
    actual val path: String? get() = uri.path
    actual val rawPath: String? get() = uri.rawPath
    actual val rawQuery: String? get() = uri.rawQuery
    actual val rawFragment: String? get() = uri.rawFragment
    actual val rawUserInfo: String? get() = uri.rawUserInfo
    actual val rawSchemeSpecificPart: String? get() = uri.rawSchemeSpecificPart
    actual val isAbsolute: Boolean get() = uri.isAbsolute
    actual val isOpaque: Boolean get() = uri.isOpaque

    actual fun resolve(relative: HtmlUri): HtmlUri = HtmlUri(uri.resolve(relative.uri))
    actual fun toASCIIString(): String = uri.toASCIIString()
    actual override fun toString(): String = uri.toString()
}
