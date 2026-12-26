/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.text.font.FontFamily
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry =
    ClipEntry(StringSelection(text))

@Composable
internal actual fun platformMonospace(): FontFamily = FontFamily.Monospace
