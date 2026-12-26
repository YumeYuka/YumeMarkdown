/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import android.content.ClipData
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import kotlin.math.ceil

internal actual val defaultHtmlPlatformTextStyle: PlatformTextStyle? =
    PlatformTextStyle(includeFontPadding = false)

@Composable
internal actual fun platformMonospace(): FontFamily = FontFamily.Monospace

internal actual fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry =
    ClipEntry(ClipData.newPlainText(label, text))

internal actual fun nativeHtmlRenderedTabWidth(width: Float): Float = ceil(width)

@Composable
internal actual fun nativeHtmlViewportWidthCssPx(): Float =
    LocalConfiguration.current.screenWidthDp.toFloat().coerceAtLeast(1f)

@Composable
internal actual fun rememberNativeHtmlScriptAscent(): (SpanStyle, TextUnit, TextUnit) -> Float {
    val density = LocalDensity.current
    val resolver = LocalFontFamilyResolver.current
    return remember(density, resolver) {
        var cachedPaint: Paint? = null
        // Android applies the shift while the Paint still has the parent's text size.
        val measure: (SpanStyle, TextUnit, TextUnit) -> Float = { style, parentSize, _ ->
            val paint = cachedPaint ?: Paint(Paint.ANTI_ALIAS_FLAG).also { cachedPaint = it }
            paint.typeface =
                resolver.resolve(
                    style.fontFamily,
                    style.fontWeight ?: FontWeight.Normal,
                    style.fontStyle ?: FontStyle.Normal,
                    style.fontSynthesis ?: FontSynthesis.All,
                ).value as Typeface
            paint.textSize = with(density) { parentSize.toPx() }
            -paint.ascent()
        }
        measure
    }
}
