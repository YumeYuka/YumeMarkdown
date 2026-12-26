/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import moe.yumeyuka.markdown.compose.NativeHtmlImageRequest
import moe.yumeyuka.markdown.compose.NativeHtmlSlots
import moe.yumeyuka.markdown.compose.NativeInlineSvg
import moe.yumeyuka.markdown.sample.resources.Res
import moe.yumeyuka.markdown.sample.resources.ejiri
import moe.yumeyuka.markdown.sample.resources.kajikazawa
import moe.yumeyuka.markdown.sample.resources.red_fuji
import moe.yumeyuka.markdown.sample.resources.storm
import moe.yumeyuka.markdown.sample.resources.wave
import org.jetbrains.compose.resources.imageResource

private const val assets = "https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/hokusai/"

internal fun bundledImage(url: String) = when (url) {
    "${assets}red_fuji.jpg" -> Res.drawable.red_fuji
    "${assets}storm.jpg" -> Res.drawable.storm
    "${assets}wave.jpg" -> Res.drawable.wave
    "${assets}ejiri.jpg" -> Res.drawable.ejiri
    "${assets}kajikazawa.jpg" -> Res.drawable.kajikazawa
    else -> null
}

@Composable
internal expect fun RemoteDemoImage(request: NativeHtmlImageRequest, modifier: Modifier)

@Composable
internal fun ImageAlt(request: NativeHtmlImageRequest, modifier: Modifier) {
    Text(request.alt.orEmpty().ifBlank { "Image unavailable" }, modifier)
}

@Composable
private fun DemoBitmap(bitmap: ImageBitmap, request: NativeHtmlImageRequest, modifier: Modifier) {
    val latest = rememberUpdatedState(request)
    LaunchedEffect(request.url, bitmap) {
        latest.value.onIntrinsicSize?.invoke(bitmap.width, bitmap.height)
    }
    Image(
        bitmap,
        contentDescription = null,
        modifier = modifier,
        contentScale = if (request.width != null && request.height != null) ContentScale.FillBounds else ContentScale.Fit,
    )
}

internal val demoSlots = NativeHtmlSlots(
    image = { request, modifier ->
        if (request.svg != null) {
            NativeInlineSvg(request, modifier)
        } else {
            val resource = bundledImage(request.url)
            if (resource == null) {
                if (request.url.startsWith("https://", ignoreCase = true)) {
                    key(request.url, request.fallbackUrl) { RemoteDemoImage(request, modifier) }
                } else {
                    ImageAlt(request, modifier)
                }
            } else {
                DemoBitmap(imageResource(resource), request, modifier)
            }
        }
    },
)
