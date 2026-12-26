/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class SvgBadgeImageTest {
    @Test
    fun nestedTextSizesUseTheCascadedParentAndRoot() {
        val source = """<svg viewBox="0 0 120 40" font-size="15pt">
            <style>.label { font: italic 600 150% serif }</style>
            <g class="label"><g><text font-size=".5em" y="20">A<tspan font-size="1.2rem">B</tspan></text></g></g>
        </svg>"""
        val doc = assertNotNull(sanitizeSvgDocument(source))
        val xml = prepareSkiaSvg(doc.rasterMarkup, false, 1f).markup
        for (size in listOf(20, 30, 15, 24)) assertTrue("font-size=\"$size.0\"" in xml, xml)
        assertNotNull(renderNativeSvg(doc.rasterMarkup, SvgPixelSize(120, 40), 120f to 40f, false))
    }

    @Test
    fun badgeLogosKeepTheirOwnViewportAndDrawBehindTheLabel() {
        val logo = """<svg viewBox="0 0 24 24"><path fill="#00f" d="M0 0H24V24H0Z"/></svg>"""
        val encoded = Base64.encode(logo.encodeToByteArray())
        val source = """<svg width="46" height="20">
            <rect width="46" height="20" fill="black"/>
            <image x="5" y="3" width="14" height="14" href="data:image/svg+xml;base64,$encoded"/>
            <image x="26" y="3" width="14" height="14" xlink:href="data:image/svg+xml;utf8,&lt;svg width='340' height='340' viewBox='0 0 340 340'&gt;&lt;circle cx='170' cy='170' r='165' fill='white'/&gt;&lt;/svg&gt;"/>
            <rect x="12" y="6" width="2" height="10" fill="red"/>
        </svg>"""
        val doc = assertNotNull(sanitizeSvgDocument(source))
        val image = assertNotNull(renderNativeSvg(doc.rasterMarkup, SvgPixelSize(92, 40), 46f to 20f, false))
        val pixels = image.toPixelMap()
        assertEquals(Color.Blue, pixels[16, 18])
        assertEquals(Color.Red, pixels[25, 18])
        assertEquals(Color.Black, pixels[42, 18])
        assertEquals(Color.White, pixels[66, 18])
        assertEquals(Color.Black, pixels[53, 7])
    }
}
