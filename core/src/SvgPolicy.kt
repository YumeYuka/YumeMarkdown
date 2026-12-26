/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

/** Pure response routing seam shared by the Markdown image slot and deterministic tests. */
enum class SvgResponseKind {
    SVG,
    BITMAP,
    FAILURE,
}

fun classifySvgResponse(
    successful: Boolean,
    contentType: String?,
    prefix: String,
    bodyBytes: Long,
): SvgResponseKind {
    if (!successful) return SvgResponseKind.FAILURE
    val svgMime =
        contentType?.substringBefore(';')?.trim().equals("image/svg+xml", ignoreCase = true)
    val root = SvgRootPattern.containsMatchIn(prefix.take(8192))
    return when {
        !svgMime && !root -> SvgResponseKind.BITMAP
        bodyBytes > 1_000_000L -> SvgResponseKind.FAILURE
        else -> SvgResponseKind.SVG
    }
}

private val SvgRootPattern = Regex("<\\s*svg(?:\\s|/?>)", RegexOption.IGNORE_CASE)

/** Resolves valid explicit dimensions and otherwise preserves the viewBox aspect ratio. */
fun resolveSvgIntrinsicDimensions(document: SanitizedSvgDocument): Pair<Float, Float>? =
    svgDimensions(
        document.width?.takeIf { it > 0f && it <= Float.MAX_VALUE },
        document.height?.takeIf { it > 0f && it <= Float.MAX_VALUE },
        document.viewBox,
    )

/** Size an already-sanitized inline element without compiling its animations during layout. */
fun resolveSvgIntrinsicDimensions(element: HtmlElement): Pair<Float, Float>? {
    if (element.tag != "svg") return null
    val style = element.attr("style").orEmpty().properties()
    return svgDimensions(
        svgLength(style["width"] ?: element.attr("width").orEmpty()),
        svgLength(style["height"] ?: element.attr("height").orEmpty()),
        parseSvgViewBox(element.attr("viewBox").orEmpty()),
    )
}

private fun svgDimensions(
    width: Float?,
    height: Float?,
    viewBox: SvgViewBox?,
): Pair<Float, Float>? {
    if (width != null && height != null) return width to height
    val box =
        viewBox?.takeIf {
            it.width > 0f && it.width <= Float.MAX_VALUE && it.height > 0f && it.height <= Float.MAX_VALUE
        } ?: return null
    val resolvedWidth =
        width
            ?: if (height != null) (height.toDouble() * box.width / box.height).toFloat()
            else box.width
    val resolvedHeight =
        height
            ?: if (width != null) (width.toDouble() * box.height / box.width).toFloat()
            else box.height
    // JS represents Kotlin Float as a double; isFinite alone accepts values too large for Skia.
    return if (
        resolvedWidth > 0f && resolvedWidth <= Float.MAX_VALUE &&
            resolvedHeight > 0f && resolvedHeight <= Float.MAX_VALUE
    )
        resolvedWidth to resolvedHeight
    else null
}
