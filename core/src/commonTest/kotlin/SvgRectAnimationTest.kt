/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SvgRectAnimationTest {
    private val grid =
        """<svg viewBox="-16 -32 880 192"><style>
        :root{--fg:purple;--bg:#ebedf0;--border:#1b1f230a}
        .cell{fill:var(--fg);stroke:var(--border);width:12px;height:12px;animation:none 44700ms linear infinite}
        .cell.active{animation-name:clear}
        @keyframes clear{20%{fill:var(--fg)}21%,100%{fill:var(--bg)}}
        .bar{fill:var(--fg);transform:scale(0,1);animation:none linear 44700ms infinite}
        .bar.progress{transform-origin:12px 0;animation-name:grow}
        @keyframes grow{10%{transform:scale(0,1)}20%,100%{transform:scale(1,1)}}
        .head{fill:var(--fg);animation:none linear 44700ms infinite}
        .head.move{animation-name:slide;transform:translate(0px,-16px)}
        @keyframes slide{0%,90%{transform:translate(0px,-16px)}25%{transform:translate(32px,16px)}}
        </style><rect class="cell active" x="4" y="4"/><rect class="bar progress" x="12" width="60" height="12"/>
        <rect class="head move" width="12" height="12"/></svg>"""

    @Test
    fun sharedClockUsesOrderedKeyframesAndViewBoxCoordinates() {
        val doc = assertNotNull(sanitizeSvgDocument(grid))
        assertFalse(doc.usesStaticSnapshot)
        val scene = assertNotNull(doc.rectAnimation)
        assertEquals(-16f, scene.viewport.x)
        assertEquals(44700L, scene.durationMillis)
        val (cell, bar, head) = scene.rects
        assertEquals(0x0a1b1f23, cell.stroke)
        assertEquals(0xffebedf0.toInt(), cell.frames[cell.frameIndex(.3f)].argb)
        assertEquals(1f, bar.frames[bar.frameIndex(.5f)].scaleX)
        assertEquals(listOf(0f, .25f, .9f, 1f), head.frames.map { it.time })
        assertEquals(32f, head.frames[head.frameIndex(.25f)].dx)
        assertEquals(-16f, head.frames.last().dy)
    }

    @Test
    fun sharedKeysRetainEachCellsBaseValuesAndImplicitEndpoints() {
        val svg = """
            <svg viewBox="0 0 32 12"><style>
            .one{fill:black;animation:none 100ms linear infinite}
            .two{fill:purple;transform:translate(2px,0px);animation:none 100ms linear infinite}
            .one.change{animation-name:flash}
            .two.change{animation-name:flash}
            @keyframes flash{0%,25%{fill:white}25%{fill:#ff0000}}
            </style><rect class="one change" width="8" height="8"/>
            <rect class="two change" x="12" width="8" height="8"/></svg>
        """.trimIndent()
        val (first, second) = assertNotNull(assertNotNull(sanitizeSvgDocument(svg)).rectAnimation).rects
        assertEquals(listOf(0f, .25f, 1f), first.frames.map { it.time })
        assertEquals(listOf(-1, 0xffff0000.toInt(), 0xff000000.toInt()), first.frames.map { it.argb })
        assertEquals(listOf(-1, 0xffff0000.toInt(), 0xff800080.toInt()), second.frames.map { it.argb })
        assertEquals(0xff000000.toInt(), first.baseFrame.argb)
        assertEquals(0xff800080.toInt(), second.baseFrame.argb)
        assertEquals(2f, second.baseFrame.dx)
        assertTrue(second.frames.all { it.dx == 2f })
    }

    @Test
    fun sharedScaleTrackStillRequiresAValidOriginForEveryRect() {
        val extra = """<rect class="bar progress" x="13" width="60" height="12"/>"""
        val scene = assertNotNull(sanitizeSvgDocument(grid.replace("</svg>", "$extra</svg>")))
        assertTrue(scene.usesStaticSnapshot)
    }

    @Test
    fun sharedTracksStillCountTowardTheExpandedKeyframeBudget() {
        val keys = (1..32).joinToString(",") { "$it%" }
        val cell = "<rect class='cell change' width='8' height='8'/>"
        val svg = """
            <svg viewBox="0 0 32 12"><style>
            .cell{fill:black;animation:none 100ms linear infinite}
            .cell.change{animation-name:flash}
            @keyframes flash{$keys{fill:white}}
            </style>${cell.repeat(256)}</svg>
        """.trimIndent()
        assertNotNull(assertNotNull(sanitizeSvgDocument(svg)).rectAnimation)
        val overBudget = svg.replace("</svg>", "$cell</svg>")
        assertTrue(assertNotNull(sanitizeSvgDocument(overBudget)).usesStaticSnapshot)
    }

    @Test
    fun unsupportedFeaturesKeepTheEntireAnimationAsANativeSnapshot() {
        for (svg in
            listOf(
                grid.replace("linear", "ease"),
                grid.replace("</svg>", "<path d='M0 0H5'/></svg>"),
                grid.replace("32px", "50%"),
                grid.replace("12px 0;", "8px 0;"),
                grid.replaceFirst("44700ms", "44000ms"),
            )) {
            assertTrue(assertNotNull(sanitizeSvgDocument(svg)).usesStaticSnapshot)
        }
    }
}
