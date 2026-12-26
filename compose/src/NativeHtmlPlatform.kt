/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit

internal expect val defaultHtmlPlatformTextStyle: PlatformTextStyle?

internal expect fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry

@Composable
internal expect fun platformMonospace(): FontFamily

/** The ascent used by the platform when applying a script's baseline shift. */
@Composable
internal expect fun rememberNativeHtmlScriptAscent():
    (SpanStyle, TextUnit, TextUnit) -> Float

internal expect fun nativeHtmlRenderedTabWidth(width: Float): Float

@Composable
internal expect fun nativeHtmlViewportWidthCssPx(): Float
