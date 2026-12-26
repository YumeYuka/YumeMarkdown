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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SvgSceneTest {
    private fun timeline(body: String, attrs: String = "") =
        assertNotNull(sanitizeSvgDocument("""<svg viewBox="0 0 100 40" $attrs>$body</svg>""")?.timeline)

    private val moving = """<circle r="3"><animate attributeName="cx" values="0;100" dur="1s" fill="freeze"/></circle>"""
    private val ground = """<rect id="behind" width="100" height="40"/>"""

    @Test
    fun staticPrefixNeverSwallowsOccludingSiblingsOrSplitsAGroup() {
        val animation = timeline("""$ground<g opacity=".5"><path d="M1 1L2 2"/>$moving</g><rect id="front" width="8" height="40"/>""")
        val scene = assertNotNull(animation.scene)
        assertTrue(scene.hasBackground)
        assertTrue("behind" in scene.background)
        assertFalse("front" in scene.background || "<path" in scene.background)
        val (group, cover) = scene.layers.single().children
        assertEquals(listOf("path", "circle"), group.children.map { it.tag })
        assertEquals("front", cover.attrs["id"])
        assertTrue("front" in animation.markupAt(375))
        assertFalse(assertNotNull(timeline(moving).scene).hasBackground)
        assertNull(timeline(ground + moving, """opacity=".7"""").scene)
    }

    @Test
    fun objectBoundingBoxStopsKeepColorAndOpacityWhileOtherPaintServersStayOnRaster() {
        val source = """<defs><linearGradient id="wash" x2="0%" y2="100%">
            <stop stop-color="#abc" stop-opacity=".5"/><stop offset="100%" stop-color="#ffee88"/>
            </linearGradient></defs><g fill="url(#wash)">$moving</g>"""
        val gradient = assertNotNull(timeline(source).scene).gradients.getValue("wash")
        assertEquals(listOf(0f, 0f, 0f, 1f), gradient.coordinates)
        assertEquals(listOf(0x80aabbcc.toInt(), 0xffffee88.toInt()), gradient.colors)
        assertEquals(listOf(0f, 1f), gradient.stops)
        for (attr in listOf("gradientTransform=\"rotate(90)\"", "gradientUnits=\"userSpaceOnUse\"")) {
            val fallback = timeline(source.replace("<linearGradient", "<linearGradient $attr"))
            assertNull(fallback.scene)
            assertTrue(attr in fallback.markupAt(100))
        }
        assertNull(timeline(source.replace("100%\" stop-color", "0%\" stop-color")).scene)
    }

    @Test
    fun onlyWhiteOriginAlignedRevealMasksBecomeAnimatedClips() {
        val svg = """<defs><mask id="bar"><rect width="100" height="40" rx="4" fill="white">
            <animate attributeName="width" values="0;100" dur="1s" fill="freeze"/></rect></mask></defs>
            <rect width="100" height="40" mask="url(#bar)"/>"""
        val reveal = assertNotNull(timeline(svg).scene).layers.single().children.single()
        val width = FloatArray(1)
        reveal.animations.getValue("clipWidth").sample(250, width)
        assertEquals(25f, width[0])
        assertEquals(4f, reveal.attrs.getValue("clip-radius").toFloat())
        assertNull(timeline(svg.replace("white", "black")).scene)
        assertNull(timeline(svg.replace("rx=", "x=\"1\" rx=")).scene)
        assertNull(timeline(svg.replace("rx=", "opacity=\".5\" rx=")).scene)
    }
}
