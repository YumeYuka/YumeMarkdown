/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class GithubStyleTest {
    @Test
    fun primerTypographySeparatesFixedLabelsFromProportionalText() {
        for (base in listOf(14f, 16f)) {
            val style = HtmlStyles(MarkdownDefaults.githubPalette(false), HtmlTypography(bodyFontSize = base.sp))
            val css = HtmlCssTypography(style, Density(2f))
            assertEquals(11.sp, css.kbdStyle().fontSize)
            assertEquals(12.sp, css.footnoteStyle().fontSize)
            assertEquals(base * .85f, css.codeStyle().fontSize.value, .001f)
            for ((index, factor) in listOf(2f, 1.5f, 1.25f, 1f, .875f, .85f).withIndex()) {
                assertEquals(base * factor, css.headingStyle(index + 1).fontSize.value, .001f)
            }
            val title = css.headingStyle(1).fontSize
            assertEquals(base.sp, css.inlineFontSize("50%", title))
            assertEquals(base.sp, css.inlineFontSize(".5em", title))
            assertEquals(16.sp, css.inlineFontSize("1rem", title))
            assertEquals(16.sp, css.inlineFontSize("12pt", title))
            assertNull(css.inlineFontSize("1e38rem", title))
            // Android may apply non-linear SP scaling. Compare the rendered pixels, not the SP value.
            with(Density(2f, 1.5f)) {
                val zoom = HtmlCssTypography(style, this)
                assertEquals(base * 6f, zoom.headingStyle(1).fontSize.toPx(), .01f)
                assertEquals(33f, zoom.kbdStyle().fontSize.toPx(), .01f)
            }
        }
    }

    @Test
    fun nestedSyntaxUsesTheMostSpecificPrimerSelectorInBothThemes() {
        for (dark in listOf(false, true)) {
            val styles = HtmlStyles(MarkdownDefaults.githubPalette(dark))
            fun span(leaf: String, vararg parents: String) =
                styles.inlineStyleForClasses(setOf(leaf), parents.map { setOf(it) })
            assertNotEquals(span("pl-v").color, span("pl-v", "pl-s").color)
            assertEquals(span("pl-c1").color, span("pl-v", "pl-s").color)
            assertEquals(span("pl-s").color, span("pl-s1", "pl-s", "pl-pse").color)
            assertEquals(styles.palette.textPrimary, span("pl-s1", "pl-s").color)
            assertEquals(FontWeight.Bold, span("pl-en", "pl-mh").fontWeight)
            assertNotEquals(span("pl-md").background, span("pl-mi1").background)
            assertNotEquals(span("pl-md").color, span("pl-mi1").color)
        }
    }

    @Test
    fun colorPreviewsUseGithubModelsWithoutAcceptingSurroundingWhitespace() {
        assertEquals(Color(0xff0969da), githubColorPreview("#0969DA"))
        assertEquals(Color(0xff0969da), githubColorPreview("rgb(9, 105, 218)"))
        assertEquals(Color.Red, githubColorPreview("hsl(0, 100%, 50%)"))
        for (value in listOf(" #0969DA", "#0969da ", "#fff", "red", "rgb(0, 256, 0)", "hsl(4, 1, 1)", "hsl(0, 101%, 0%)")) {
            assertNull(githubColorPreview(value), value)
        }
    }
}
