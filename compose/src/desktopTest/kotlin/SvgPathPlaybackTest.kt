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
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class SvgPathPlaybackTest {
    @Test
    fun nativeMorphReusesAContourWhileMotionFollowsItsOwnTransform() {
        val svg = """<svg viewBox="0 0 80 32">
            <path fill="#00f" d="M0 0h10v10H0Z">
              <animate attributeName="d" values="M0 0h10v10H0Z;M0 0h70v10H0Z" dur="1s" fill="freeze"/>
            </path>
            <rect width="8" height="8" fill="#f00">
              <animateMotion path="M0 16L60 16" dur="1s" fill="freeze"/>
            </rect>
        </svg>"""
        val scene = assertNotNull(sanitizeSvgDocument(svg)?.timeline?.scene)
        val player = assertNotNull(NativeSvgScene.prepare(scene))
        fun pixels(time: Long) = ImageBitmap(80, 32).also { player.draw(Canvas(it), time) }.toPixelMap()
        val half = pixels(500)
        assertEquals(Color.Blue, half[38, 4])
        assertEquals(0f, half[42, 4].alpha)
        assertEquals(Color.Red, half[34, 20])
        val end = pixels(1000)
        assertEquals(Color.Blue, end[68, 4])
        assertEquals(Color.Red, end[64, 20])
        val start = pixels(0)
        assertEquals(0f, start[68, 4].alpha)
        assertEquals(Color.Red, start[4, 20])
    }
}
