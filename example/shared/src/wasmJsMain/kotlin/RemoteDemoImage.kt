/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.HtmlElementView
import kotlinx.browser.document
import moe.yumeyuka.markdown.compose.NativeHtmlImageRequest
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLImageElement

// Cross-origin <img> can display an SVG even when the server disallows reading it via fetch.
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun RemoteDemoImage(request: NativeHtmlImageRequest, modifier: Modifier) {
    var source by remember { mutableStateOf<String?>(request.url) }
    val latest by rememberUpdatedState(request)
    val url = source
    if (url == null) {
        ImageAlt(request, modifier)
        return
    }
    key(url) {
        HtmlElementView(
            factory = {
                (document.createElement("img") as HTMLImageElement).apply {
                    setAttribute("referrerpolicy", "no-referrer")
                    onload = {
                        latest.onIntrinsicSize?.invoke(naturalWidth, naturalHeight)
                    }
                    addEventListener("error", {
                        source = latest.fallbackUrl?.takeIf { it != url && it.startsWith("https://", ignoreCase = true) }
                    })
                    src = url
                }
            },
            modifier = modifier,
            update = { image ->
                image.alt = request.alt.orEmpty()
                image.style.setProperty("object-fit", if (request.width != null && request.height != null) "fill" else "contain")
                // The Compose container owns link taps and scrolling, including over the image.
                (image.parentElement as? HTMLElement)?.style?.setProperty("pointer-events", "none")
            },
            onRelease = { it.onload = null },
        )
    }
}
