/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import moe.yumeyuka.markdown.compose.NativeHtmlImageRequest
import moe.yumeyuka.markdown.compose.NativeSvgImage
import moe.yumeyuka.markdown.compose.NativeSvgSource
import moe.yumeyuka.markdown.core.SvgResponseKind
import moe.yumeyuka.markdown.core.classifySvgResponse
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

internal val LocalDemoImageClient = staticCompositionLocalOf {
    HttpClient { install(HttpTimeout) { requestTimeoutMillis = 15_000 } }
}

private sealed interface RemoteImage {
    data object Loading : RemoteImage
    class Svg(val source: NativeSvgSource) : RemoteImage
    class Bitmap(val bytes: ByteArray) : RemoteImage
}

@Composable
internal actual fun RemoteDemoImage(request: NativeHtmlImageRequest, modifier: Modifier) {
    val client = LocalDemoImageClient.current
    val image by produceState<RemoteImage?>(RemoteImage.Loading, client, request.url, request.fallbackUrl) {
        value = withContext(Dispatchers.Default) {
            loadImage(client, request.url) ?: request.fallbackUrl
                ?.takeIf { it != request.url && it.startsWith("https://", ignoreCase = true) }
                ?.let { loadImage(client, it) }
        }
    }
    when (val loaded = image) {
        RemoteImage.Loading -> Box(modifier)
        is RemoteImage.Svg -> NativeSvgImage(loaded.source, request, modifier)
        is RemoteImage.Bitmap -> RemoteBitmap(loaded.bytes, request, modifier)
        null -> ImageAlt(request, modifier)
    }
}

@Composable
private fun RemoteBitmap(bytes: ByteArray, request: NativeHtmlImageRequest, modifier: Modifier) {
    val context = LocalPlatformContext.current
    var failed by remember(bytes) { mutableStateOf(false) }
    if (failed) {
        ImageAlt(request, modifier)
        return
    }
    // Decode the bytes we already fetched, not the URL or the tiny pre-layout placeholder.
    val model = remember(context, bytes) {
        ImageRequest.Builder(context).data(bytes).size(Size.ORIGINAL).build()
    }
    AsyncImage(
        model = model,
        modifier = modifier,
        contentDescription = null,
        contentScale = if (request.width != null && request.height != null) ContentScale.FillBounds else ContentScale.Fit,
        onSuccess = {
            val image = it.result.image
            request.onIntrinsicSize?.invoke(image.width, image.height)
        },
        onError = { failed = true },
    )
}

private suspend fun loadImage(client: HttpClient, url: String): RemoteImage? = try {
    // Stream once: stats endpoints have no file extension, and Content-Length is optional.
    client.prepareGet(url).execute { response ->
        if (!response.status.isSuccess()) return@execute null
        val type = response.headers[HttpHeaders.ContentType]?.substringBefore(';')?.trim()?.lowercase()
        val limit = if (type == "image/svg+xml") 1_000_000L else 8_000_000L
        if ((response.contentLength() ?: 0) > limit) return@execute null
        val bytes = response.bodyAsChannel().readRemaining(limit + 1).readByteArray()
        if (bytes.isEmpty() || bytes.size > limit) return@execute null
        val prefix = bytes.decodeToString(endIndex = minOf(8192, bytes.size))
        when (classifySvgResponse(true, type, prefix, bytes.size.toLong())) {
            SvgResponseKind.SVG -> {
                val svg = if (bytes.size <= 8192) prefix else bytes.decodeToString()
                sanitizeSvgDocument(svg)?.let { RemoteImage.Svg(NativeSvgSource(it)) }
            }
            SvgResponseKind.BITMAP -> if (type?.startsWith("image/") == true) {
                RemoteImage.Bitmap(bytes)
            } else null
            SvgResponseKind.FAILURE -> null
        }
    }
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
}
