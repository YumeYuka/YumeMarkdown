/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit

internal actual val defaultHtmlPlatformTextStyle: PlatformTextStyle? = null

internal actual fun nativeHtmlRenderedTabWidth(width: Float): Float = width

@Composable
internal actual fun nativeHtmlViewportWidthCssPx(): Float {
    val window = LocalWindowInfo.current
    val size = window.containerDpSize
    if (size != DpSize.Unspecified) {
        val width = size.width.value
        if (width.isFinite() && width > 0f) return width
    }
    return (window.containerSize.width / LocalDensity.current.density).coerceAtLeast(1f)
}

@Composable
internal actual fun rememberNativeHtmlScriptAscent(): (SpanStyle, TextUnit, TextUnit) -> Float {
    val density = LocalDensity.current
    val resolver = LocalFontFamilyResolver.current
    val layoutDirection = LocalLayoutDirection.current
    val locales = LocalLocaleList.current
    return remember(resolver, locales, density, layoutDirection) {
        var cachedMeasurer: TextMeasurer? = null
        // Skia applies the shift to the final styled run, after shrinking the script.
        val measure: (SpanStyle, TextUnit, TextUnit) -> Float = { style, _, scriptSize ->
            val measurer =
                cachedMeasurer
                    ?: TextMeasurer(resolver, locales, density, layoutDirection).also {
                        cachedMeasurer = it
                    }
            measurer.measure(
                text = "H",
                style =
                    TextStyle(
                        fontSize = scriptSize,
                        fontFamily = style.fontFamily,
                        fontWeight = style.fontWeight,
                        fontStyle = style.fontStyle,
                        fontSynthesis = style.fontSynthesis,
                    ),
                softWrap = false,
            ).firstBaseline
        }
        measure
    }
}
