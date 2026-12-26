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

class SvgBrowserTimingTest {
    private fun parse(content: String) = assertNotNull(
        sanitizeSvgDocument("""<svg viewBox="0 0 100 100">$content</svg>"""),
    )

    private fun timeline(content: String) = assertNotNull(parse(content).timeline)

    @Test
    fun motionKeyPointsCanReverseAndHoldWhileAnotherTransformRuns() {
        val frames = timeline("""<rect width="6" height="6">
            <animateTransform attributeName="transform" type="scale" from="1" to="3" dur="1s" fill="freeze"/>
            <animateMotion path="M0 0H80" keyPoints="0;1;1;0" keyTimes="0;.25;.5;1" calcMode="linear" dur="1s" fill="freeze"/>
            </rect>""")
        for ((time, x, scale) in listOf(Triple(125L, 40, 1.25f), Triple(375L, 80, 1.75f), Triple(750L, 40, 2.5f))) {
            val xml = frames.markupAt(time)
            assertTrue("translate($x.0 0.0) rotate(0.0) scale($scale)" in xml, xml)
        }
        val values = timeline("""<circle r="2"><animateMotion values="10 10;30 10;90 10" dur="1s"/></circle>""")
        assertTrue("translate(50.0 10.0)" in values.markupAt(500))
    }

    @Test
    fun setUsesAnExclusiveEndAndDoesNotKeepThePlayerAwakeAfterItsLastChange() {
        val frames = timeline("""<rect width="2" height="4">
            <set attributeName="width" to="80" begin=".25s" dur=".5s"/>
            <set attributeName="visibility" to="hidden" begin="00:01.5"/>
            <set attributeName="display" to="none" begin="2s" dur="1s" fill="freeze"/>
            </rect>""")
        for ((time, expected) in listOf(249L to 2, 250L to 80, 500L to 80, 749L to 80, 750L to 2)) {
            val markup = frames.markupAt(time)
            assertTrue("width=\"$expected.0\"" in markup, markup)
        }
        assertFalse("hidden" in frames.markupAt(1499))
        assertTrue("visibility=\"hidden\"" in frames.markupAt(1500))
        assertTrue("display=\"none\"" in frames.markupAt(5000))
        assertEquals(2000L, frames.durationMillis)
    }

    @Test
    fun chainedStartsResolveForwardReferencesAndFractionalRepeatCutoffs() {
        val frames = timeline("""<rect id="bar" width="4" height="4" x="2"/>
            <animate href="#bar" attributeName="y" begin="move.end+250ms" by="20" dur="1s" fill="freeze"/>
            <animate id="move" xlink:href="#bar" attributeName="x" from="0" by="80" dur="1s" repeatDur="2.5s" fill="freeze"/>
            <animate href="#bar" attributeName="height" begin="move.begin+0.25s" dur="2s" to="44" end="00:00:01.25" fill="freeze"/>""")
        assertEquals(3750L, frames.durationMillis)
        val middle = frames.markupAt(3250)
        assertTrue("x=\"40.0\"" in middle, middle)
        assertTrue("y=\"10.0\"" in middle, middle)
        assertTrue("height=\"24.0\"" in middle, middle)
        assertTrue("y=\"0.0\"" in frames.markupAt(2749))
    }

    @Test
    fun unrelatedAndUnresolvedAnimationsCannotRetargetTheirParentOrPoster() {
        val doc = parse("""<rect width="7" height="4">
            <set href="other.svg#bar" attributeName="width" to="99" fill="freeze"/>
            <set href="#missing" attributeName="width" to="99" fill="freeze"/>
            <animate id="a" begin="b.end" attributeName="width" to="99" dur="1s" fill="freeze"/>
            <animate id="b" begin="a.end" attributeName="width" to="99" dur="1s" fill="freeze"/>
            <set attributeName="display" to="url(#paint)"/>
            </rect>""")
        assertNull(doc.timeline)
        assertFalse("other.svg" in doc.markup)
        assertTrue("width=\"7\"" in doc.rasterMarkup, doc.rasterMarkup)
        assertFalse("99" in doc.rasterMarkup)
    }

    @Test
    fun absoluteBeginsRestartInTimeOrderNotMarkupOrder() {
        val frames = timeline("""<circle r="2"><animate attributeName="cx" begin="1s; 2s" dur="2s" values="50;90"/>
            <animate attributeName="cx" begin="0s" dur="5s" values="0;100"/></circle>""")
        for ((time, x) in listOf(500L to 10, 1500L to 60, 2000L to 50, 4000L to 80)) {
            val markup = frames.markupAt(time)
            assertTrue("cx=\"$x.0\"" in markup, markup)
        }
    }

    @Test
    fun keyframeEasingAndSpecificitySurviveSanitizationAndInlineLonghands() {
        val frames = timeline("""<style>
            #dot { animation: pulse 2s linear both }
            .dot { animation-duration: 4s }
            @keyframes pulse { from { opacity:0; animation-timing-function:steps(2,end) }
                50% { opacity:100% } to {opacity:0} }
            </style><circle id="dot" class="dot" style="animation-delay:250ms"/>""")
        assertEquals(2250L, frames.durationMillis)
        for ((time, alpha) in listOf(500L to 0f, 1000L to .5f, 1250L to 1f, 1500L to .75f)) {
            val markup = frames.markupAt(time)
            assertTrue("opacity:$alpha" in markup, markup)
        }
    }

    @Test
    fun pausedAnimationsSampleTheInitialPlayheadIncludingNegativeDelays() {
        val doc = parse("""<style>@keyframes fade {from{opacity:0}to{opacity:1}}</style>
            <circle style="animation:fade 2s linear -500ms infinite paused"/>""")
        val frames = assertNotNull(doc.timeline)
        assertEquals(0L, frames.durationMillis)
        assertTrue("opacity:0.25" in frames.markupAt(2000))
        assertTrue("opacity:0.25" in doc.rasterMarkup, doc.rasterMarkup)
    }

    @Test
    fun inlinePaintCanBeAnimatedWithoutOverwritingTheOriginalStyleOutsideTheInterval() {
        val frames = timeline("""<circle style="fill:blue;opacity:.8" r="8">
            <animate attributeName="fill" values="red;rgb(0%, 0%, 100%)" dur="1s"/>
            <set attributeName="opacity" to="0.2" begin="250ms" dur=".5s"/>
            </circle>""")
        val middle = frames.markupAt(500)
        assertTrue("fill:rgb(128,0,128)" in middle && "opacity:0.2" in middle, middle)
        val after = frames.markupAt(1000)
        assertTrue("fill:rgb(0,0,255)" in after && "opacity:0.8" in after, after)
    }
}
