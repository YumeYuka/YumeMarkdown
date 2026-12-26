/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sketch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.rememberAsyncImageState
import com.github.panpf.sketch.request.ImageRequest
import com.github.panpf.sketch.request.ImageResult
import moe.yumeyuka.markdown.compose.NativeHtmlImageRequest
import moe.yumeyuka.markdown.compose.NativeHtmlSlots
import moe.yumeyuka.markdown.compose.NativeInlineSvg

/** Replaces [base]'s image slot with Sketch's singleton loader and preserves its other slots. */
fun sketchHtmlSlots(
    base: NativeHtmlSlots = NativeHtmlSlots(),
    failureText: String = "Image unavailable",
): NativeHtmlSlots = NativeHtmlSlots(
    image = { request, modifier -> SketchHtmlImage(request, modifier, failureText) },
    media = base.media,
    icon = base.icon,
    actionButton = base.actionButton,
    peekImageIntrinsicSize = base.peekImageIntrinsicSize,
    onBlockVisibility = base.onBlockVisibility,
    handlesImageGestures = true,
)

@Composable
private fun SketchHtmlImage(
    request: NativeHtmlImageRequest,
    modifier: Modifier,
    failureText: String,
) {
    val target = request.onOpenLink?.let { modifier.clickable(onClick = it) } ?: modifier
    if (request.svg != null) {
        NativeInlineSvg(request, target)
        return
    }

    val fallback = request.fallbackUrl?.takeIf { it.isNotBlank() && it != request.url }
    key(request.nodeKey, request.url, fallback) {
        val latestRequest by rememberUpdatedState(request)
        var url by remember { mutableStateOf(request.url) }
        key(url) {
            val state = rememberAsyncImageState()
            val result = state.result
            val nextUrl = fallback.takeIf { url == request.url }
            LaunchedEffect(result) {
                when (result) {
                    is ImageResult.Success -> {
                        val info = result.imageInfo
                        if (info.width > 0 && info.height > 0) {
                            latestRequest.onIntrinsicSize?.invoke(info.width, info.height)
                        }
                    }
                    is ImageResult.Error -> {
                        if (nextUrl != null) url = nextUrl
                        else latestRequest.onError?.invoke(failureText)
                    }
                    else -> Unit
                }
            }

            if (result is ImageResult.Error && nextUrl == null) {
                val alt = request.alt ?: failureText
                if (alt.isBlank()) {
                    Box(target)
                } else {
                    BasicText(
                        text = alt,
                        modifier = target,
                        maxLines = if (request.inline) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                val context = state.context
                val windowSize = state.windowContainerSize
                val model = remember(context, url, windowSize) {
                    ImageRequest.Builder(context, url).apply {
                        // Decode for the viewport rather than the tiny pre-load HTML placeholder.
                        if (windowSize != null) size(windowSize.width, windowSize.height)
                    }.build()
                }
                val contentScale = if (request.width != null && request.height != null) {
                    ContentScale.FillBounds
                } else ContentScale.Fit
                AsyncImage(
                    request = model,
                    contentDescription = request.alt,
                    modifier = target,
                    state = state,
                    contentScale = contentScale,
                )
            }
        }
    }
}
