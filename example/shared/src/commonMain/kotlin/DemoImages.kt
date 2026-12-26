/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.ContentScale
import moe.yumeyuka.markdown.compose.NativeHtmlSlots
import moe.yumeyuka.markdown.compose.NativeInlineSvg
import moe.yumeyuka.markdown.sample.resources.Res
import moe.yumeyuka.markdown.sample.resources.dark
import moe.yumeyuka.markdown.sample.resources.light
import moe.yumeyuka.markdown.sample.resources.profile
import org.jetbrains.compose.resources.imageResource

private const val assets = "https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/"

internal fun bundledImage(url: String) = when (url) {
    "${assets}dark.png" -> Res.drawable.dark
    "${assets}light.png" -> Res.drawable.light
    "${assets}profile.png" -> Res.drawable.profile
    else -> null
}

internal val demoSlots = NativeHtmlSlots(
    image = { request, modifier ->
        if (request.svg != null) {
            NativeInlineSvg(request, modifier)
        } else {
            val resource = bundledImage(request.url)
            if (resource == null) {
                Text(request.alt.orEmpty().ifBlank { "Image unavailable offline" }, modifier)
            } else {
                val bitmap = imageResource(resource)
                LaunchedEffect(request.url, bitmap) {
                    request.onIntrinsicSize?.invoke(bitmap.width, bitmap.height)
                }
                Image(
                    bitmap,
                    contentDescription = null,
                    modifier = modifier,
                    contentScale = if (request.width != null && request.height != null) ContentScale.FillBounds else ContentScale.Fit,
                )
            }
        }
    },
)
