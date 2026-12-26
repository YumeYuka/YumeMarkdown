/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.InternalComposeApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.UnresolvedSymbolsRegistry
import androidx.compose.ui.text.font.platformTypefacesLoader
import androidx.compose.ui.text.platform.WebUnresolvedSymbolsRegistry
import androidx.compose.ui.window.ComposeViewport
import org.jetbrains.skia.paragraph.FontCollection

@OptIn(InternalComposeApi::class, InternalComposeUiApi::class)
fun main() = ComposeViewport {
    val resolver = LocalFontFamilyResolver.current
    DisposableEffect(resolver) {
        val fonts = resolver.platformTypefacesLoader()?.fontCollection as? FontCollection
        // Compose 1.14.0-alpha01 resets only the paragraph cache. Skiko 0.158 also caches
        // missing fallback glyphs, so a freshly downloaded font otherwise stays invisible.
        val listener = object : UnresolvedSymbolsRegistry.Listener {
            override fun onNewFontInstalled() {
                fonts?.clearCaches()
            }
        }
        WebUnresolvedSymbolsRegistry.addListener(listener)
        onDispose { WebUnresolvedSymbolsRegistry.removeListener(listener) }
    }
    Sample()
}
