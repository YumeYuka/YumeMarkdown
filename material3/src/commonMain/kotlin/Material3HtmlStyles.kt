/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.material3

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import moe.yumeyuka.markdown.compose.HtmlPalette
import moe.yumeyuka.markdown.compose.HtmlSpacing
import moe.yumeyuka.markdown.compose.HtmlStrings
import moe.yumeyuka.markdown.compose.HtmlStyles
import moe.yumeyuka.markdown.compose.HtmlTypography
import moe.yumeyuka.markdown.compose.MarkdownDefaults

/** Maps the current Material theme to HTML colors and type metrics, retaining HTML heading scales. */
@Composable
fun material3HtmlStyles(
    spacing: HtmlSpacing = HtmlSpacing(),
    strings: HtmlStrings = MarkdownDefaults.strings,
    codeFontFamily: FontFamily = FontFamily.Monospace,
    isDark: Boolean? = null,
): HtmlStyles {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    return remember(colors, type, spacing, strings, codeFontFamily, isDark) {
        val body = type.bodyLarge
        val suggestion = type.bodySmall
        val defaults = HtmlTypography()
        val bodySize = body.fontSize.positiveSpOr(defaults.bodyFontSize)
        val suggestionSize = suggestion.fontSize.positiveSpOr(defaults.suggestionFontSize)
        val heading = type.headlineSmall
        val headingRatio = heading.lineHeightRatio(
            heading.fontSize.positiveSpOr(bodySize),
            defaults.headingLineHeightMultiplier,
        )
        val dark = isDark ?: (colors.surface.luminance() < colors.onSurface.luminance())
        HtmlStyles(
            palette = HtmlPalette(
                textPrimary = colors.onSurface,
                textSecondary = colors.onSurfaceVariant,
                background = colors.surface,
                link = colors.primary,
                border = colors.outlineVariant,
                codeBackground = colors.surfaceContainer,
                isDark = dark,
                syntaxColors = MarkdownDefaults.githubPalette(dark).syntaxColors,
                syntaxBackgrounds = MarkdownDefaults.githubPalette(dark).syntaxBackgrounds,
                quoteBorder = colors.outline,
                mention = colors.primary,
                mentionViewerForeground = colors.onPrimaryContainer,
                mentionBackground = colors.primaryContainer,
                markBackground = colors.tertiaryContainer,
                markText = colors.onTertiaryContainer,
                tableHeaderBackground = colors.surfaceContainerHigh,
                tableAlternateBackground = colors.surfaceContainerLow,
                kbdBackground = colors.surfaceContainerHigh,
                deletionBackground = colors.errorContainer,
                deletionText = colors.onErrorContainer,
                deletionEmphasisBackground = colors.error,
                deletionEmphasisText = colors.onError,
                additionBackground = colors.primaryContainer,
                additionText = colors.onPrimaryContainer,
                additionEmphasisBackground = colors.primary,
                additionEmphasisText = colors.onPrimary,
                changedBackground = colors.secondaryContainer,
                changedText = colors.onSecondaryContainer,
                alertColors = mapOf(
                    "note" to colors.primary,
                    "tip" to colors.secondary,
                    "important" to colors.tertiary,
                    "warning" to colors.tertiary,
                    "caution" to colors.error,
                ),
            ),
            typography = HtmlTypography(
                bodyFontFamily = body.fontFamily ?: FontFamily.Default,
                codeFontFamily = codeFontFamily,
                bodyFontSize = bodySize,
                bodyLineHeightMultiplier = body.lineHeightRatio(bodySize, defaults.bodyLineHeightMultiplier),
                headingLineHeightMultiplier = headingRatio,
                suggestionFontSize = suggestionSize,
                suggestionLineHeight = when {
                    suggestion.lineHeight.isEm && suggestion.lineHeight.value.isFinite() &&
                        suggestion.lineHeight.value > 0f ->
                        (suggestionSize.value * suggestion.lineHeight.value).sp
                    else -> suggestion.lineHeight.positiveSpOr(defaults.suggestionLineHeight)
                },
            ),
            spacing = spacing,
            strings = strings,
        )
    }
}

private fun TextUnit.positiveSpOr(fallback: TextUnit): TextUnit =
    if (isSp && value.isFinite() && value > 0f) this else fallback

private fun TextStyle.lineHeightRatio(size: TextUnit, fallback: Float): Float = when {
    lineHeight.isEm && lineHeight.value.isFinite() && lineHeight.value > 0f -> lineHeight.value
    lineHeight.isSp && lineHeight.value.isFinite() && lineHeight.value > 0f -> lineHeight.value / size.value
    else -> fallback
}
