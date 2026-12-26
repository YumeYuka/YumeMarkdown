/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.resolveSvgIntrinsicDimensions
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

/** Render a slot's inline SVG locally. A URL is never fetched by this function. */
@Composable
fun NativeInlineSvg(
    request: NativeHtmlImageRequest,
    modifier: Modifier = Modifier,
    failureText: String = "SVG",
    failureStyle: TextStyle = TextStyle.Default,
) {
    val markup = requireNotNull(request.svg)
    key(markup) {
        var source by remember { mutableStateOf<NativeSvgSource?>(null) }
        var failed by remember { mutableStateOf(false) }
        val latestRequest by rememberUpdatedState(request)
        LaunchedEffect(markup) {
            source = withContext(Dispatchers.Default) {
                sanitizeSvgDocument(markup)?.let(::NativeSvgSource)
            }
            if (source == null) {
                failed = true
                latestRequest.onError?.invoke("Invalid inline SVG")
            }
        }
        val loaded = source
        when {
            loaded != null ->
                NativeSvgImage(
                    loaded,
                    request,
                    modifier,
                    failureText = failureText,
                    failureStyle = failureStyle,
                )
            failed -> BasicText(request.alt?.takeIf { it.isNotBlank() } ?: failureText, modifier, style = failureStyle)
            else -> Box(modifier)
        }
    }
}

/**
 * 自定义图片槽优先；未提供时使用库内的原生 SVG 解码和动画实现。
 *
 * 尺寸优先取 `width`/`height`，其次按 `viewBox` 比例推导，没有固有尺寸时由调用方的占位约束决定。
 */
@Composable
internal fun NativeHtmlSvg(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier = Modifier,
    inline: Boolean = true,
    onIntrinsicSize: ((width: Int, height: Int) -> Unit)? = null,
    onOpenLink: (() -> Unit)? = null,
) {
    val markup = remember(element) { element.svgMarkup() }
    val intrinsic = remember(element) { resolveSvgIntrinsicDimensions(element) }
    if (markup == null) {
        NativeHtmlFailure(
            element.key,
            "SVG_MARKUP_UNSUPPORTED",
            "Cannot serialize inline SVG",
            context,
            modifier,
        )
        return
    }
    val slot: @Composable (NativeHtmlImageRequest, Modifier) -> Unit =
        context.slots.image ?: { image, target ->
            NativeInlineSvg(
                image,
                target,
                context.style.strings.renderingFailed.ifBlank { "SVG" },
                context.textStyle,
            )
        }
    val request =
        NativeHtmlImageRequest(
            url = "",
            alt = element.attr("aria-label") ?: element.attr("title"),
            title = element.attr("title"),
            width = intrinsic?.first,
            height = intrinsic?.second,
            inline = inline,
            svg = markup,
            onOpenLink = onOpenLink,
            onIntrinsicSize = onIntrinsicSize,
            onError = { message ->
                context.actions.onError?.invoke(
                    HtmlRenderIssue(element.key, "SVG_LOAD_FAILED", message),
                )
            },
            nodeKey = element.key,
        )
    if (inline) {
        Box(modifier, propagateMinConstraints = true) { slot(request, Modifier.fillMaxSize()) }
    } else if (intrinsic == null) {
        Box(modifier, propagateMinConstraints = true) { slot(request, Modifier) }
    } else {
        val cssWidth = intrinsic.first
        val cssHeight = intrinsic.second
        val renderSvg:
            @Composable
            (androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit =
            { minWidth, maxWidth ->
                val density = LocalDensity.current
                val maxWidthLimit =
                    element
                        .nativeHtmlCssLength(
                            "max-width",
                            maxWidth,
                            context.textStyle.fontSize,
                            density,
                        )
                        ?.let { minOf(it, maxWidth) } ?: maxWidth
                val requestedWidth =
                    element.nativeHtmlCssLength(
                        "width",
                        maxWidth,
                        context.textStyle.fontSize,
                        density,
                    )
                        ?: element
                            .nativeHtmlCssLength(
                                "height",
                                maxWidth,
                                context.textStyle.fontSize,
                                density,
                            )
                            ?.times(cssWidth / cssHeight)
                        ?: cssWidth.dp
                val width = requestedWidth.coerceIn(minWidth, maxOf(minWidth, maxWidthLimit))
                slot(request, Modifier.size(width, width * (cssHeight / cssWidth)))
            }
        if (context.allowSubcompose) {
            BoxWithConstraints(modifier, propagateMinConstraints = true) {
                renderSvg(minWidth, maxWidth)
            }
        } else {
            val fallbackWidth =
                context.viewportWidthCssPx.takeIf { it.isFinite() && it > 0f }?.dp ?: 320.dp
            Box(modifier, propagateMinConstraints = true) { renderSvg(0.dp, fallbackWidth) }
        }
    }
}

@Composable
internal fun NativeHtmlFailure(
    nodeKey: String,
    code: String,
    message: String,
    context: NativeHtmlRenderContext,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(nodeKey, code, message) {
        context.actions.onError?.invoke(HtmlRenderIssue(nodeKey, code, message))
    }
    DisableSelection {
        BasicText(
            context.style.strings.renderingFailed.ifBlank {
                context.style.strings.unsupportedContent
            },
            modifier
                .heightIn(min = 1.dp)
                .background(context.style.palette.codeBackground)
                .testTag("html-engine:$nodeKey:failed"),
            style = context.textStyle.copy(color = context.style.palette.textSecondary),
        )
    }
}
