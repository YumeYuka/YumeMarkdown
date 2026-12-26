/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.text.font.FontFamily
import moe.yumeyuka.markdown.compose.resources.Res
import moe.yumeyuka.markdown.compose.resources.jetbrains_mono_regular
import org.jetbrains.compose.resources.Font

internal actual fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry =
    ClipEntry.withPlainText(text)

// Skia on the web has no system font collection for FontFamily.Monospace.
@Composable
internal actual fun platformMonospace(): FontFamily {
    val font = Font(Res.font.jetbrains_mono_regular)
    return remember(font) { FontFamily(font) }
}
