/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

internal fun decodeHtmlAnchor(raw: String): String {
    var start = raw.indexOf('%')
    if (start < 0) return raw
    return buildString(raw.length) {
        var copied = 0
        while (start >= 0) {
            append(raw, copied, start)
            var end = start
            do {
                if (end > raw.length - 3) return raw
                end += 3
            } while (end < raw.length && raw[end] == '%')
            val bytes = ByteArray((end - start) / 3)
            for (i in bytes.indices) {
                val offset = start + 3 * i
                val high = raw[offset + 1].uriHexValue()
                val low = raw[offset + 2].uriHexValue()
                if (high < 0 || low < 0) return raw
                bytes[i] = ((high shl 4) or low).toByte()
            }
            append(bytes.decodeToString())
            copied = end
            start = raw.indexOf('%', end)
        }
        append(raw, copied, raw.length)
    }
}

internal class HtmlUrlResolver(options: HtmlParseOptions, gfm: Boolean = false) {
    private val repository = parseHttps(options.repositoryRootUrl)
    private val page = parseHttps(options.pageUrl)
    private val linkBase = page?.let(::directoryAwareBase) ?: repository?.let(::directoryBase)
    private val readmeRoot = repository?.takeIf {
        options.readme && it.host.equals("github.com", true) && (it.port == -1 || it.port == 443)
    }?.rawPath?.trim('/')?.takeIf { it.matches(GithubRepositoryPath) }
    private val atRoot = readmeRoot != null &&
        (page == null || page.toString().trimEnd('/') == repository.toString().trimEnd('/'))
    private val ref = if (readmeRoot != null) encodedRefPath(options.ref?.takeIf(String::isNotBlank) ?: "HEAD") else null
    private val mediaBase = if (readmeRoot != null && atRoot) {
        HtmlUri("https://raw.githubusercontent.com/$readmeRoot/$ref/")
    } else linkBase
    // GitHub rewrites file paths in Markdown, but links in server HTML already target the site.
    private val files = if (gfm && readmeRoot != null) {
        val root = HtmlUri("https://github.com/$readmeRoot/blob/$ref/")
        when {
            atRoot -> ReadmeFiles(root, root)
            page != null && page.host.equals("github.com", true) && (page.port == -1 || page.port == 443) &&
                page.rawPath.orEmpty().startsWith(root.rawPath.orEmpty()) -> ReadmeFiles(root, page)
            else -> null
        }
    } else null

    fun link(raw: String, allowMailto: Boolean = false): String? =
        raw.trim().takeIf { allowMailto && isSafeHtmlMailto(it) }
            ?: resolve(raw, linkBase, allowAnchor = true, files = files)

    fun media(
        raw: String,
        image: Boolean = false,
        trimBoundaryWhitespace: Boolean = true,
    ): String? {
        // GitHub can return either a repository-root path or an already expanded site URL.
        val rootRelative = (mediaBase != linkBase || files != null) && raw.startsWith('/') && !raw.startsWith("//")
        val siteRelative = rootRelative && GithubSiteImagePath.containsMatchIn(raw)
        val resolved =
            resolve(
                if (rootRelative && !siteRelative && files == null) raw.drop(1) else raw,
                if (siteRelative) linkBase else mediaBase,
                allowAnchor = false,
                trimBoundaryWhitespace = trimBoundaryWhitespace,
                files = if (siteRelative) null else files,
            ) ?: return null
        if (files != null && resolved.startsWith(files.root.toString())) {
            val rawFile = resolved.replaceRange(0, files.root.toString().length, "https://raw.githubusercontent.com/$readmeRoot/$ref/")
            return if (image) unescapeRawImage(rawFile) else rawFile
        }
        val uri = HtmlUri(resolved)
        val rawUrl =
            if (uri.host.equals("github.com", true) && "/blob/" in uri.rawPath.orEmpty()) {
                resolved.replaceFirst("/blob/", "/raw/")
            } else resolved
        return if (image) unescapeRawImage(rawUrl) else rawUrl
    }

    fun imageFallback(url: String): String? {
        val uri = parseHttps(url) ?: return null
        if (!uri.host.equals("raw.githubusercontent.com", true)) return null
        return "https://media.githubusercontent.com/media${uri.rawPath}" +
            uri.rawQuery?.let { "?$it" }.orEmpty() +
            uri.rawFragment?.let { "#$it" }.orEmpty()
    }

    fun srcset(raw: String): List<HtmlMediaCandidate> {
        val candidates = mutableListOf<HtmlMediaCandidate>()
        var position = 0
        while (position < raw.length) {
            while (
                position < raw.length && (raw[position].isSrcsetSpace() || raw[position] == ',')
            ) {
                position++
            }
            val start = position
            // URL 可以含逗号，只有 URL 尾部或描述符之后的逗号才分隔候选。
            while (position < raw.length && !raw[position].isSrcsetSpace()) position++
            var url = raw.substring(start, position)
            val descriptors = mutableListOf<String>()
            if (url.endsWith(',')) {
                url = url.trimEnd(',')
            } else {
                val descriptor = StringBuilder()
                var inParens = false
                while (position < raw.length) {
                    val character = raw[position++]
                    when {
                        character == ',' && !inParens -> break
                        character.isSrcsetSpace() && !inParens -> {
                            if (descriptor.isNotEmpty()) {
                                descriptors += descriptor.toString()
                                descriptor.clear()
                            }
                        }
                        else -> {
                            descriptor.append(character)
                            if (character == '(') inParens = true
                            if (character == ')') inParens = false
                        }
                    }
                }
                if (descriptor.isNotEmpty()) descriptors += descriptor.toString()
            }
            val descriptor = parseImageDescriptor(descriptors) ?: continue
            // URL 已按 ASCII 空白分词，尾部 NBSP 等字符仍是地址的一部分。
            val normalized = media(url, image = true, trimBoundaryWhitespace = false) ?: continue
            candidates += HtmlMediaCandidate(normalized, imageFallback(normalized), descriptor)
        }
        return freeze(candidates)
    }

    private fun directoryAwareBase(uri: HtmlUri): HtmlUri {
        val parts = uri.path.orEmpty().trim('/').split('/').filter(String::isNotEmpty)
        return if (
            uri.toString().trimEnd('/') == repository?.toString()?.trimEnd('/') ||
                (uri.host.equals("github.com", true) &&
                    (parts.size == 2 || parts.getOrNull(2) == "tree"))
        ) {
            directoryBase(uri)
        } else uri
    }

    private fun unescapeRawImage(value: String): String {
        // 仅修复被转义进路径的查询串，保留 ref 和文件名中有意义的转义斜杠。
        if (!value.contains("%3f", ignoreCase = true)) return value
        val original = parseHttps(value) ?: return value
        if (!original.host.equals("raw.githubusercontent.com", true)) return value
        val rawPath = original.rawPath ?: return value
        if (!rawPath.contains("%3f", ignoreCase = true)) return value
        val path = decodeHtmlAnchor(rawPath)
        if (path.startsWith("//") || '\\' in path) return value
        val decoded =
            runCatching { HtmlUri("https://raw.githubusercontent.com").resolve(HtmlUri(escapedSpaces(path))) }
                .getOrNull() ?: return value
        if (!decoded.host.equals("raw.githubusercontent.com", true)) return value
        val queries = listOfNotNull(decoded.rawQuery, original.rawQuery).filter(String::isNotEmpty)
        return "https://raw.githubusercontent.com${decoded.rawPath}" +
            queries.takeIf(List<String>::isNotEmpty)?.joinToString("&", "?").orEmpty() +
            (original.rawFragment ?: decoded.rawFragment)?.let { "#$it" }.orEmpty()
    }
}

/** 邮箱仅作为用户点击的链接保留，不允许作为图片、媒体或自动请求地址。 */
fun isSafeHtmlMailto(value: String): Boolean = runCatching {
    if (value.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7f || it == '\\' }) {
        return@runCatching false
    }
    val uri = HtmlUri(value)
    val address = uri.rawSchemeSpecificPart?.substringBefore('?').orEmpty()
    uri.scheme.equals("mailto", true) &&
        uri.isOpaque &&
        uri.rawFragment == null &&
        address.contains('@') &&
        !address.startsWith("//") &&
        !MailtoControlEscapePattern.containsMatchIn(value)
}
    .getOrDefault(false)

private val GithubRepositoryPath = Regex("[A-Za-z0-9-]+/[A-Za-z0-9_.-]+")

private class ReadmeFiles(val root: HtmlUri, val page: HtmlUri) {
    fun resolve(input: HtmlUri): HtmlUri? {
        val target = if (input.rawPath.orEmpty().startsWith('/')) {
            root.resolve(HtmlUri(".$input"))
        } else page.resolve(input)
        // Do not let relative references climb out of the current repository revision.
        if (!target.rawPath.orEmpty().startsWith(root.rawPath.orEmpty())) return null
        if ("/../" in target.path.orEmpty() || target.path.orEmpty().endsWith("/..")) return null
        return target
    }
}

private fun resolve(
    raw: String,
    base: HtmlUri?,
    allowAnchor: Boolean,
    trimBoundaryWhitespace: Boolean = true,
    files: ReadmeFiles? = null,
): String? = runCatching {
    val value = if (trimBoundaryWhitespace) raw.trim() else escapedSrcsetWhitespace(raw)
    if (value.isEmpty() || value.any { it.code < 0x20 || it.code == 0x7f } || '\\' in value) {
        return@runCatching null
    }
    if (allowAnchor && value.startsWith('#')) return@runCatching value
    val input = HtmlUri(escapedSpaces(value))
    val target =
        when {
            input.isAbsolute -> input
            files != null && input.rawAuthority == null && !input.rawPath.isNullOrEmpty() ->
                files.resolve(input) ?: return@runCatching null
            base == null -> return@runCatching null
            input.rawAuthority == null && input.rawPath.isNullOrEmpty() && input.rawQuery != null ->
                HtmlUri(
                    base.toString().substringBefore('#').substringBefore('?') +
                        "?${input.rawQuery}" +
                        input.rawFragment?.let { "#$it" }.orEmpty(),
                )
            else -> base.resolve(input)
        }
    target.takeIf(::isAllowedHttps)?.toASCIIString()
}
    .getOrNull()

/** GitHub wraps unlinked images in anchors. Host or extension alone does not identify a file. */
fun HtmlElement.isImageSelfLink(href: String, selectedUrl: String? = null): Boolean {
    val target = parseHttps(href) ?: return false
    if (target.rawFragment != null || (target.port != -1 && target.port != 443)) return false
    val source = attr("src")
    if (href == source || href == selectedUrl || href == semantic.media?.sourceLink) return true
    val sourceUri = parseHttps(source)
    if (
        sourceUri?.host.equals("camo.githubusercontent.com", true) &&
            href == attr("data-canonical-src")
    )
        return true
    val file = target.githubImageFile() ?: return false
    return file == sourceUri?.githubImageFile() ||
        (selectedUrl != source && file == parseHttps(selectedUrl)?.githubImageFile())
}

private fun HtmlUri.githubImageFile(): String? {
    if (port != -1 && port != 443) return null
    if (
        rawQuery?.split('&')?.any {
            it != "raw=1" && it != "raw=true" && !it.startsWith("token=")
        } == true
    )
        return null
    val path = path ?: return null
    val resource =
        when (host?.lowercase()) {
            "github.com",
            "raw.githubusercontent.com" -> path.removePrefix("/")
            "media.githubusercontent.com" ->
                if (path.startsWith("/media/")) path.removePrefix("/media/") else return null
            else -> return null
        }
    val parts = resource.split('/', limit = 3)
    if (parts.size != 3) return null
    val (owner, repo, tail) = parts
    val file =
        when {
            !host.equals("github.com", true) -> tail
            tail.startsWith("blob/") || tail.startsWith("raw/") -> tail.substringAfter('/')
            else -> return null
        }.removePrefix("refs/heads/")
    if (owner.isEmpty() || repo.isEmpty() || '/' !in file || file.endsWith('/')) return null
    return "${owner.lowercase()}/${repo.lowercase()}/$file"
}

internal fun parseHtmlUri(value: String): HtmlUri? =
    runCatching { HtmlUri(value) }.getOrNull()

private fun parseHttps(value: String?): HtmlUri? =
    value?.let { parseHtmlUri(escapedSpaces(it)) }?.takeIf(::isAllowedHttps)

private fun isAllowedHttps(uri: HtmlUri): Boolean {
    val host = uri.host ?: return false
    return uri.scheme.equals("https", true) &&
        host.isNotBlank() &&
        uri.rawUserInfo == null &&
        !host.trimEnd('.').equals("appassets.androidplatform.net", true)
}

private fun directoryBase(uri: HtmlUri): HtmlUri =
    HtmlUri(
        uri.toString().substringBefore('#').substringBefore('?').trimEnd('/') +
            "/" +
            uri.rawQuery?.let { "?$it" }.orEmpty(),
    )

private fun segment(value: String): String =
    if (value.all(::isUnescapedSegmentChar)) value
    else buildString(value.length) { appendUriEncoded(value, ::isUnescapedSegmentChar) }

private fun isUnescapedSegmentChar(character: Char): Boolean =
    character in 'A'..'Z' || character in 'a'..'z' || character in '0'..'9' || character in "-._*"

private fun encodedRefPath(ref: String): String =
    ref.split('/').filter(String::isNotEmpty).joinToString("/") { segment(it) }.ifEmpty { "HEAD" }

private fun escapedSpaces(value: String): String = value.replace(" ", "%20")

/** srcset 只把 ASCII 空白当分隔符；URI 构造器拒绝的其他空白必须作为 URL 内容编码。 */
private fun escapedSrcsetWhitespace(value: String): String {
    if (value.none { it.code > 0x7f && it.isWhitespace() }) return value
    return buildString(value.length + 8) {
        value.forEach { character ->
            if (character.code > 0x7f && character.isWhitespace()) {
                appendUriEncoded(character.toString()) { false }
            } else append(character)
        }
    }
}

private fun Char.isSrcsetSpace(): Boolean =
    this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '\u000c'

private fun parseImageDescriptor(descriptors: List<String>): HtmlMediaDescriptor? {
    if (descriptors.isEmpty()) return HtmlMediaDescriptor.Density(1.0)
    if (descriptors.size != 1) return null
    val descriptor = descriptors.single()
    val value = descriptor.dropLast(1)
    return when {
        descriptor.endsWith('w') && value.matches(SrcsetWidth) ->
            value.toIntOrNull()?.takeIf { it > 0 }?.let { HtmlMediaDescriptor.Width(it) }
        descriptor.endsWith('x') && value.matches(SrcsetDensity) ->
            value
                .toDoubleOrNull()
                ?.takeIf { it.isFinite() && it > 0 }
                ?.let { HtmlMediaDescriptor.Density(it) }
        else -> null
    }
}

private val GithubSiteImagePath = Regex("^/(?:user-attachments/assets/|[^/]+/[^/]+/(?:blob|raw)/)")
private val MailtoControlEscapePattern =
    Regex("%(?:0[0-9a-f]|1[0-9a-f]|7f)", RegexOption.IGNORE_CASE)
private val SrcsetWidth = Regex("[0-9]+")
private val SrcsetDensity = Regex("-?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?")
