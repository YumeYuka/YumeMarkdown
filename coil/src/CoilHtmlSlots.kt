/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.coil

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import moe.yumeyuka.markdown.compose.NativeHtmlImageRequest
import moe.yumeyuka.markdown.compose.NativeHtmlSlots
import moe.yumeyuka.markdown.compose.NativeInlineSvg

/** Replaces [base]'s image slot with Coil's singleton loader and preserves its other slots. */
fun coilHtmlSlots(
    base: NativeHtmlSlots = NativeHtmlSlots(),
    failureText: String = "Image unavailable",
): NativeHtmlSlots = NativeHtmlSlots(
    image = { request, modifier -> CoilHtmlImage(request, modifier, failureText) },
    media = base.media,
    icon = base.icon,
    actionButton = base.actionButton,
    peekImageIntrinsicSize = base.peekImageIntrinsicSize,
    onBlockVisibility = base.onBlockVisibility,
    handlesImageGestures = true,
)

@Composable
private fun CoilHtmlImage(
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
        var failed by remember { mutableStateOf(false) }
        if (failed) {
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
            val context = LocalPlatformContext.current
            val model = remember(context, url) {
                // Coil exposes decoded dimensions, not the dimensions of the encoded image.
                ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).build()
            }
            val attemptedUrl = url
            val contentScale = if (request.width != null && request.height != null) {
                ContentScale.FillBounds
            } else ContentScale.Fit
            key(attemptedUrl) {
                AsyncImage(
                    model = model,
                    contentDescription = request.alt,
                    modifier = target,
                    contentScale = contentScale,
                    onSuccess = { state ->
                        val image = state.result.image
                        if (image.width > 0 && image.height > 0) {
                            latestRequest.onIntrinsicSize?.invoke(image.width, image.height)
                        }
                    },
                    onError = {
                        if (attemptedUrl == request.url && fallback != null) {
                            url = fallback
                        } else {
                            failed = true
                            latestRequest.onError?.invoke(failureText)
                        }
                    },
                )
            }
        }
    }
}
