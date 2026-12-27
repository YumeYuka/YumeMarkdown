/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import moe.yumeyuka.markdown.compose.resources.Res
import moe.yumeyuka.markdown.compose.resources.inter_variable
import moe.yumeyuka.markdown.compose.resources.jetbrains_mono_regular
import org.jetbrains.compose.resources.Font

@Composable
internal actual fun platformTypography(typography: HtmlTypography): HtmlTypography {
    val body = if (typography.bodyFontFamily == FontFamily.Default) interFamily() else typography.bodyFontFamily
    val code = if (typography.codeFontFamily == FontFamily.Monospace) {
        val mono = Font(Res.font.jetbrains_mono_regular)
        remember(mono) { FontFamily(mono) }
    } else typography.codeFontFamily
    return remember(typography, body, code) {
        if (body == typography.bodyFontFamily && code == typography.codeFontFamily) typography
        else typography.copy(bodyFontFamily = body, codeFontFamily = code)
    }
}

@Composable
private fun interFamily(): FontFamily {
    // Keep CSS normal at 400 while giving small text a little more ink at low pixel densities.
    val regular = inter(FontWeight.Normal, 450)
    val medium = inter(FontWeight.Medium)
    val semiBold = inter(FontWeight.SemiBold)
    val bold = inter(FontWeight.Bold)
    return remember(regular, medium, semiBold, bold) { FontFamily(regular, medium, semiBold, bold) }
}

@Composable
private fun inter(weight: FontWeight, axis: Int = weight.weight) =
    Font(
        Res.font.inter_variable,
        weight = weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(axis)),
    )
