/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class NativeSvgSceneCanvasTest {
    @Test
    fun singleChildOpacityAndAnimatedStrokeEndpointsAreComposedTogether() {
        val source = """<svg viewBox="0 0 100 20">
            <g opacity=".5"><line x1="2" y1="10" x2="10" y2="10" stroke="#00f" stroke-width="6" opacity=".5">
              <animate attributeName="x2" values="10;90" dur="1s" fill="freeze"/>
            </line></g>
        </svg>"""
        val scene = assertNotNull(sanitizeSvgDocument(source)?.timeline?.scene)
        val player = assertNotNull(NativeSvgScene.prepare(scene))
        val bitmap = ImageBitmap(100, 20)
        player.draw(Canvas(bitmap), 500)
        val pixels = bitmap.toPixelMap()
        assertTrue(pixels[47, 10].alpha in 0.24f..0.26f)
        assertEquals(0f, pixels[53, 10].alpha)
    }

    @Test
    fun opacityIsAppliedAfterChildrenOverlapAndLaterSiblingsCoverThem() {
        val document = assertNotNull(sanitizeSvgDocument(
            """<svg viewBox="0 0 16 12">
              <g fill="#f00" opacity=".5">
                <animateTransform attributeName="transform" type="translate" values="0 0;4 0" dur="1s"/>
                <rect x="2" y="1" width="6" height="8"/>
                <rect x="5" y="1" width="6" height="8"/>
              </g>
              <rect x="11" y="1" width="3" height="8" fill="#00f"/>
            </svg>""",
        ))
        val scene = assertNotNull(document.timeline?.scene)
        val renderer = assertNotNull(NativeSvgScene.prepare(scene))
        val bitmap = ImageBitmap(16, 12)
        renderer.draw(Canvas(bitmap), 500L)
        val pixels = bitmap.toPixelMap()
        val single = pixels[5, 4]
        assertTrue(single.alpha in 0.49f..0.51f)
        assertEquals(1f, single.red)
        assertEquals(single, pixels[8, 4])
        assertEquals(Color.Blue, pixels[12, 4])
        assertEquals(0f, pixels[2, 4].alpha)
    }
}
