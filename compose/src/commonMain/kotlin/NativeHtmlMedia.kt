/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import moe.yumeyuka.markdown.core.GithubReferenceState
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.isImageSelfLink

@Composable
internal fun NativeHtmlImage(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    onIntrinsicSize: ((width: Int, height: Int) -> Unit)? = null,
    picture: HtmlElement? = null,
    link: String? = null,
) {
    val handlesGestures = context.slots.handlesImageGestures
    val openLink: (() -> Unit)? = link?.let { target ->
        {
            if (target.startsWith('#')) context.onOpenAnchor(target)
            else context.actions.onOpenLink(target)
        }
    }
    val container =
        if (!handlesGestures && openLink != null) modifier.clickable(onClick = openLink)
        else modifier
    if (element.tag == "svg") {
        NativeHtmlSvg(
            element,
            context,
            container,
            onOpenLink = openLink.takeIf { handlesGestures },
            inline = inline,
            onIntrinsicSize = onIntrinsicSize,
        )
        return
    }
    val image = context.slots.image
    val density = LocalDensity.current.density
    val media =
        remember(
            element,
            picture,
            context.style.palette.isDark,
            density,
            context.viewportWidthCssPx,
        ) {
            selectNativeHtmlImageSource(
                element,
                picture,
                context.style.palette.isDark,
                density,
                context.viewportWidthCssPx,
            )
        }
    val url = media?.url ?: element.attr("src")
    if (image == null || url.isNullOrBlank()) {
        NativeHtmlFailure(
            element.key,
            if (image == null) "IMAGE_SLOT_REQUIRED" else "IMAGE_URL_MISSING",
            "The host must provide a native image loader and a resolved image URL",
            context,
            modifier,
        )
        return
    }
    val selfLink =
        remember(element, url, link, handlesGestures) {
            handlesGestures && link != null && element.isImageSelfLink(link, url)
        }
    val peek = context.slots.peekImageIntrinsicSize
    val prefetched =
        remember(peek, url, media?.fallbackUrl) {
            peek
                ?.let { lookup -> lookup(url) ?: media?.fallbackUrl?.let(lookup) }
                ?.takeIf { it.width > 0 && it.height > 0 }
        }
    val decodedSizeState =
        remember(context.layoutCache, element.key, url) {
            context.layoutCache.imageSizeState("img:${element.key}|$url", prefetched)
        }
    val decodedSize = decodedSizeState.value ?: prefetched
    val imageDensity = media?.density ?: 1.0
    val naturalSize = decodedSize?.let {
        IntSize(
            (it.width / imageDensity).roundToInt().coerceAtLeast(1),
            (it.height / imageDensity).roundToInt().coerceAtLeast(1),
        )
    }
    val latestOnIntrinsicSize by rememberUpdatedState(onIntrinsicSize)
    var lastReportedNatural by remember(element.key, url) { mutableStateOf<IntSize?>(null) }
    LaunchedEffect(naturalSize) {
        if (naturalSize != null && naturalSize != lastReportedNatural) {
            lastReportedNatural = naturalSize
            latestOnIntrinsicSize?.invoke(naturalSize.width, naturalSize.height)
        }
    }
    val requestedWidth = element.cssDimension("width")?.takeIf { it > 0f }
    val requestedHeight = element.cssDimension("height")?.takeIf { it > 0f }
    val request =
        NativeHtmlImageRequest(
            url = url,
            onOpenLink = openLink.takeIf { handlesGestures && !selfLink },
            fallbackUrl = media?.fallbackUrl,
            alt = element.attr("alt"),
            title = element.attr("title"),
            width = requestedWidth,
            height = requestedHeight,
            inline = inline,
            nodeKey = element.key,
            onIntrinsicSize = { width, height ->
                if (width > 0 && height > 0) {
                    decodedSizeState.value = IntSize(width, height)
                    val natural =
                        IntSize(
                            (width / imageDensity).roundToInt().coerceAtLeast(1),
                            (height / imageDensity).roundToInt().coerceAtLeast(1),
                        )
                    if (lastReportedNatural != natural) {
                        lastReportedNatural = natural
                        latestOnIntrinsicSize?.invoke(natural.width, natural.height)
                    }
                }
            },
            onError = { message ->
                context.actions.onError?.invoke(
                    HtmlRenderIssue(element.key, "IMAGE_LOAD_FAILED", message),
                )
            },
        )
    val accessibility = Modifier.semantics {
        request.alt?.takeIf(String::isNotBlank)?.let { contentDescription = it }
    }
    if (inline) {
        // 异步加载尚未产生 Image 时也保留同一个占位布局节点。
        Box(container.then(accessibility), propagateMinConstraints = true) {
            image(request, Modifier.fillMaxSize())
        }
    } else {
        val alignment =
            when ((element.attr("align") ?: element.cssProperty("text-align"))?.lowercase()) {
                "center" -> Alignment.Center
                "right",
                "end" -> Alignment.CenterEnd
                else ->
                    when (context.textStyle.textAlign) {
                        TextAlign.Center -> Alignment.Center
                        TextAlign.Right,
                        TextAlign.End -> Alignment.CenterEnd
                        else -> Alignment.CenterStart
                    }
            }
        val renderBlockImage: @Composable (Dp) -> Unit = { maxWidth ->
            val density = LocalDensity.current
            val natural = naturalSize
            val naturalRatio =
                natural
                    ?.takeIf { it.height > 0 }
                    ?.let { it.width.toFloat() / it.height }
                    ?.takeIf { it.isFinite() && it > 0f }
            val maxWidthLimit =
                element
                    .nativeHtmlCssLength("max-width", maxWidth, context.textStyle.fontSize, density)
                    ?.let { minOf(it, maxWidth) } ?: maxWidth
            val widthAttribute =
                element.nativeHtmlCssLength("width", maxWidth, context.textStyle.fontSize, density)
            val heightAttribute =
                element.nativeHtmlCssLength("height", maxWidth, context.textStyle.fontSize, density)
            val unconstrainedWidth =
                widthAttribute
                    ?: heightAttribute?.let { height -> naturalRatio?.let { height * it } }
                    ?: natural?.width?.dp
            val width = unconstrainedWidth?.let { minOf(it, maxWidthLimit) }
            val height =
                constrainedImageHeight(unconstrainedWidth, heightAttribute, maxWidthLimit)
                    ?: naturalRatio?.let { ratio -> width?.div(ratio) }
                    ?: natural?.height?.dp
            var imageModifier = accessibility.widthIn(max = maxWidthLimit)
            if (width != null) {
                imageModifier = imageModifier.width(width)
            }
            if (height != null) {
                imageModifier = imageModifier.height(height)
            } else if (naturalRatio != null) {
                imageModifier = imageModifier.aspectRatio(naturalRatio)
            } else {
                // 尺寸未就绪时保留非零占位高度，防止 LazyColumn 将加载中图片折叠成 0px 并提前回收。
                imageModifier =
                    imageModifier.defaultMinSize(minWidth = width ?: 16.dp, minHeight = 16.dp)
            }
            image(
                request.copy(
                    width = widthAttribute?.value ?: requestedWidth,
                    height = heightAttribute?.value ?: requestedHeight,
                ),
                imageModifier,
            )
        }
        if (context.allowSubcompose) {
            BoxWithConstraints(container.fillMaxWidth(), contentAlignment = alignment) {
                renderBlockImage(maxWidth)
            }
        } else {
            val fallbackWidth =
                context.viewportWidthCssPx.takeIf { it.isFinite() && it > 0f }?.dp ?: 320.dp
            Box(container.fillMaxWidth(), contentAlignment = alignment) {
                renderBlockImage(fallbackWidth)
            }
        }
    }
}

@Composable
internal fun NativeHtmlIcon(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier = Modifier,
) {
    val slot = context.slots.icon
    if (slot == null) {
        NativeHtmlSvg(element, context, modifier)
        return
    }
    val classes = element.classes()
    val name =
        classes.firstOrNull { it.startsWith("octicon-") }?.removePrefix("octicon-")
            ?: element.attr("data-icon")
            ?: "unknown"
    val size = context.cssTypography.emSpacing(context.textStyle.fontSize, 1f)
    slot(
        NativeHtmlIconRequest(
            name,
            classes,
            element.attr("aria-label"),
            context.textStyle.color,
            size,
        ),
        modifier
            .padding(
                start = if (element.hasClass("ml-1")) 4.dp else 0.dp,
                end = nativeHtmlIconEndMargin(element),
            )
            .size(size),
    )
}

internal fun nativeHtmlIconEndMargin(element: HtmlElement) =
    when {
        element.hasClass("mr-2") -> 8.dp
        element.hasClass("mr-1") -> 4.dp
        else -> 0.dp
    }

private val imageLength = Regex("""([+]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:e[+-]?[0-9]+)?)(%|rem|em|px|pt)?""")

/** A Markdown block provides a definite width but has content-dependent height. */
internal fun HtmlElement.nativeHtmlCssLength(
    name: String,
    availableWidth: Dp,
    fontSize: TextUnit,
    density: Density,
): Dp? {
    val css = cssProperty(name)?.trim()?.lowercase()
    // GitHub rewrites <img height="20"> to height:auto; max-height:20px.
    val raw =
        if (name == "height" && css == "auto" && attr(name) != null) {
            cssProperty("max-height")?.trim()?.lowercase() ?: return null
        } else css ?: attr(name)?.trim()?.lowercase() ?: return null
    val (amount, unit) = imageLength.matchEntire(raw)?.destructured ?: return null
    val number = amount.toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
    val length = when (unit) {
        "%" -> if (name.endsWith("width")) availableWidth * (number / 100f) else return null
        "rem" -> with(density) { 16.sp.toDp() } * number
        "em" -> with(density) { fontSize.toDp() } * number
        "pt" -> (number * (96f / 72f)).dp
        else -> number.dp
    }
    return length.takeIf { it.value.isFinite() }
}

@Composable
internal fun NativeReferenceIcon(state: GithubReferenceState, palette: HtmlPalette, modifier: Modifier) {
    val color = when (state) {
        GithubReferenceState.ISSUE_OPEN -> palette.alertColor("tip")
        GithubReferenceState.ISSUE_CLOSED -> palette.alertColor("caution")
        GithubReferenceState.ISSUE_NOT_PLANNED, GithubReferenceState.DISCUSSION_CLOSED -> palette.textSecondary
        GithubReferenceState.PR_DRAFT -> palette.referenceIconColors["octicon-git-pull-request-draft"]
        GithubReferenceState.PR_OPEN -> palette.referenceIconColors["octicon-git-pull-request"]
        GithubReferenceState.PR_CLOSED -> palette.referenceIconColors["octicon-git-pull-request-closed"]
        GithubReferenceState.PR_MERGED -> palette.referenceIconColors["octicon-git-merge"]
        GithubReferenceState.DISCUSSION_OPEN -> palette.link
        GithubReferenceState.DISCUSSION_ANSWERED -> palette.alertColor("tip")
    } ?: palette.textSecondary
    Canvas(modifier) {
        val unit = size.minDimension / 16f
        val stroke = 1.5f * unit
        fun line(x: Float, y: Float, toX: Float, toY: Float) =
            drawLine(color, Offset(x, y) * unit, Offset(toX, toY) * unit, stroke, StrokeCap.Round)
        fun node(x: Float, y: Float) =
            drawCircle(color, 1.6f * unit, Offset(x, y) * unit, style = Stroke(stroke))
        fun check() {
            line(4.5f, 7.5f, 7f, 10f)
            line(7f, 10f, 11.5f, 5.5f)
        }
        when (state) {
            GithubReferenceState.ISSUE_OPEN, GithubReferenceState.ISSUE_CLOSED, GithubReferenceState.ISSUE_NOT_PLANNED -> {
                drawCircle(color, 7.25f * unit, style = Stroke(stroke))
                if (state == GithubReferenceState.ISSUE_CLOSED) check()
                else if (state == GithubReferenceState.ISSUE_NOT_PLANNED) line(3f, 13f, 13f, 3f)
                else drawCircle(color, 1.5f * unit)
            }
            GithubReferenceState.PR_MERGED -> {
                node(3f, 3f)
                node(3f, 13f)
                node(13f, 9f)
                line(3f, 4.6f, 3f, 11.4f)
                line(3f, 5f, 7f, 9f)
                line(7f, 9f, 11.4f, 9f)
            }
            GithubReferenceState.PR_DRAFT, GithubReferenceState.PR_OPEN, GithubReferenceState.PR_CLOSED -> {
                node(3f, 3f)
                node(3f, 13f)
                node(13f, 13f)
                line(3f, 4.6f, 3f, 11.4f)
                if (state == GithubReferenceState.PR_CLOSED) {
                    line(9f, 2f, 14f, 7f)
                    line(9f, 7f, 14f, 2f)
                } else if (state == GithubReferenceState.PR_DRAFT) {
                    for (y in 2..10 step 4) drawCircle(color, unit, Offset(13f, y.toFloat()) * unit)
                } else {
                    line(13f, 11.4f, 13f, 3f)
                    line(13f, 3f, 8f, 3f)
                    line(8f, 3f, 10f, 1f)
                    line(8f, 3f, 10f, 5f)
                }
            }
            GithubReferenceState.DISCUSSION_OPEN, GithubReferenceState.DISCUSSION_ANSWERED,
            GithubReferenceState.DISCUSSION_CLOSED -> {
                drawRoundRect(color, Offset(unit, 2f * unit), Size(14f * unit, 10f * unit),
                    CornerRadius(2f * unit), style = Stroke(stroke))
                line(4f, 12f, 4f, 15f)
                line(4f, 15f, 7f, 12f)
                if (state == GithubReferenceState.DISCUSSION_ANSWERED) check()
                else if (state == GithubReferenceState.DISCUSSION_CLOSED) line(5f, 7f, 11f, 7f)
                else for (x in 5..11 step 3) drawCircle(color, unit, Offset(x.toFloat(), 7f) * unit)
            }
        }
    }
}

@Composable
internal fun NativeHtmlTask(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier = Modifier,
) {
    val task = element.semantic.task ?: return
    val tracked = element.semantic.listReference != null
    val callback = context.actions.onTaskChanged.takeUnless { tracked }
    val enabled = callback != null
    val palette = context.style.palette
    val fill = if (enabled || tracked) palette.link else palette.textSecondary
    val background = if (enabled || tracked) palette.background else palette.codeBackground
    val border = if (enabled || tracked) palette.textSecondary else palette.border
    var canvasSize by remember(element.key) { mutableStateOf(IntSize.Zero) }
    val checkboxSize = context.cssTypography.emSpacing(context.textStyle.fontSize, 0.8125f)
    Canvas(
        modifier
            .size(checkboxSize)
            .onSizeChanged { canvasSize = it }
            .toggleable(
                value = task.checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { checked -> callback?.invoke(task.position, checked) },
            )
            .semantics {
                element.attr("aria-label")?.let { contentDescription = it }
                if (canvasSize.width > 0 && canvasSize.height > 0) {
                    this[NativeHtmlPaintMetricsKey] =
                        NativeHtmlPaintMetrics(
                            element.key,
                            Rect(0f, 0f, canvasSize.width.toFloat(), canvasSize.height.toFloat()),
                        )
                }
            },
    ) {
        val stroke = 1.dp.toPx()
        val corner = CornerRadius(2.dp.toPx())
        drawRoundRect(if (task.checked) fill else background, cornerRadius = corner)
        if (!task.checked)
            drawRoundRect(
                border,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = size.copy(width = size.width - stroke, height = size.height - stroke),
                cornerRadius = corner,
                style = Stroke(stroke),
            )
        else {
            val ink = if (background.alpha == 0f) Color.White else background
            drawLine(
                ink,
                Offset(size.width * .22f, size.height * .5f),
                Offset(size.width * .43f, size.height * .72f),
                stroke * 1.8f,
                StrokeCap.Round,
            )
            drawLine(
                ink,
                Offset(size.width * .43f, size.height * .72f),
                Offset(size.width * .8f, size.height * .26f),
                stroke * 1.8f,
                StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun NativeHtmlMedia(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier = Modifier,
) {
    val source =
        element.children.filterIsInstance<HtmlElement>().firstOrNull {
            it.tag == "source" && !it.attr("src").isNullOrBlank()
        }
    val url = element.semantic.media?.url ?: element.attr("src") ?: source?.attr("src")
    val slot = context.slots.media
    if (url.isNullOrBlank() || slot == null) {
        NativeHtmlFailure(
            element.key,
            if (slot == null) "MEDIA_SLOT_REQUIRED" else "MEDIA_URL_MISSING",
            "The host must provide a native media player and a resolved source URL",
            context,
            modifier,
        )
        return
    }
    slot(
        NativeHtmlMediaRequest(
            url = url,
            posterUrl = element.attr("poster"),
            mimeType = source?.attr("type") ?: element.attr("type"),
            audio = element.tag == "audio",
            controls = element.attr("controls") != null,
            loop = element.attr("loop") != null,
            muted = element.attr("muted") != null,
            autoplay = element.attr("autoplay") != null,
            nodeKey = element.key,
            onError = { message ->
                context.actions.onError?.invoke(
                    HtmlRenderIssue(element.key, "MEDIA_PLAYBACK_FAILED", message),
                )
            },
        ),
        modifier,
    )
}
