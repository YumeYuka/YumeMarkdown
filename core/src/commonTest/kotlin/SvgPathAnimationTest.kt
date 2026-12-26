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

class SvgPathAnimationTest {
    private fun svg(body: String) =
        assertNotNull(sanitizeSvgDocument("""<svg viewBox="0 0 400 400">$body</svg>"""))

    private fun motion(path: String, attrs: String = "") =
        svg("""<circle r="2"><animateMotion path="$path" dur="1s" fill="freeze" $attrs/></circle>""")

    private fun morph(from: String, to: String) =
        svg("""<path d="M 0 0 L 10 10"><animate attributeName="d" values="$from;$to" dur="1s" fill="freeze"/></path>""")

    private fun assertMotion(timeline: SvgTimeline, time: Long, x: Float, y: Float, angle: Float) {
        val markup = timeline.markupAt(time)
        val values = assertNotNull(motionTransform.find(markup), markup).groupValues.drop(1).map(String::toFloat)
        assertEquals(x, values[0], .05f, markup)
        assertEquals(y, values[1], .05f, markup)
        assertEquals(angle, values[2], .25f, markup)
    }

    @Test
    fun motionPacesRelativeLinesAndKeepsTheTangentAlongEachEdge() {
        val doc = motion("m10 20\nh80\tv20", """rotate="auto"""")
        val timeline = assertNotNull(doc.timeline)
        assertFalse("<animate" in doc.rasterMarkup)
        assertMotion(timeline, 0, 10f, 20f, 0f)
        assertMotion(timeline, 500, 60f, 20f, 0f)
        assertMotion(timeline, 900, 90f, 30f, 90f)
        assertMotion(timeline, 1000, 90f, 40f, 90f)
    }

    @Test
    fun motionFollowsQuadraticAndCubicGeometryWithFixedOrAutomaticRotation() {
        val quadratic = assertNotNull(motion("M0 0q0 100 100 100", """rotate="-3.25e1"""").timeline)
        assertMotion(quadratic, 0, 0f, 0f, -32.5f)
        assertMotion(quadratic, 500, 25f, 75f, -32.5f)
        assertMotion(quadratic, 1000, 100f, 100f, -32.5f)

        val cubic = assertNotNull(motion("M0 0c0 100 100 100 100 0", """rotate="auto"""").timeline)
        assertMotion(cubic, 0, 0f, 0f, 90f)
        assertMotion(cubic, 500, 50f, 75f, 0f)
        assertMotion(cubic, 1000, 100f, 0f, -90f)
    }

    @Test
    fun automaticRotationDoesNotSpinWhenTheTangentCrossesWest() {
        val timeline =
            assertNotNull(motion("M100 0 L50 1 L0 0", """rotate="auto"""").timeline)
        assertMotion(timeline, 250, 75f, .5f, 178.85f)
        assertMotion(timeline, 750, 25f, .5f, 181.15f)
    }

    @Test
    fun motionResolvesALocalPathAndReversesItsTangent() {
        val timeline =
            assertNotNull(
                svg(
                    """<defs><path id="route" d="M8 10L8 50"/></defs>
                    <circle r="2"><animateMotion path="M1 2L20 20" rotate="auto-reverse" dur="1s" fill="freeze">
                    <mpath href="#route"/></animateMotion></circle>""",
                ).timeline,
            )
        assertMotion(timeline, 500, 8f, 30f, 270f)
        assertMotion(timeline, 1000, 8f, 50f, 270f)
    }

    @Test
    fun arcMotionMatchesChromeAtTheStartMidpointAndFrozenEnd() {
        val timeline = assertNotNull(motion("M10 50 A40 40 0 0 1 90 50", """rotate="auto"""").timeline)
        assertMotion(timeline, 0, 10f, 50f, -90f)
        assertMotion(timeline, 250, 21.716f, 21.716f, -45f)
        assertMotion(timeline, 500, 50f, 10f, 0f)
        assertMotion(timeline, 1000, 90f, 50f, 90f)

        val reverse = assertNotNull(motion("M10 50 A40 40 0 0 0 90 50", """rotate="auto-reverse"""").timeline)
        assertMotion(reverse, 500, 50f, 90f, 180f)
    }

    @Test
    fun relativeRotatedEllipseIsPacedByLengthRatherThanSweepAngle() {
        val timeline = assertNotNull(motion("m60 10 a40 20 90 010 80", """rotate="auto"""").timeline)
        assertMotion(timeline, 0, 60f, 10f, 0f)
        assertMotion(timeline, 250, 76.084f, 26.225f, 69.72f)
        assertMotion(timeline, 500, 80f, 50f, 90f)
        assertMotion(timeline, 1000, 60f, 90f, 180f)
    }

    @Test
    fun largeArcAndRadiiCorrectionSelectTheExpectedGeometry() {
        val large = assertNotNull(motion("M10 50 A40 40 0 1 0 50 10", """rotate="auto"""").timeline)
        assertMotion(large, 500, 78.284f, 78.284f, -45f)
        val small = assertNotNull(motion("M10 50 A40 40 0 0 1 50 10", """rotate="auto"""").timeline)
        assertMotion(small, 500, 21.716f, 21.716f, -45f)
        val corrected = assertNotNull(motion("M10 50 A-1 1 0 0 1 90 50", """calcMode="linear"""").timeline)
        assertMotion(corrected, 500, 50f, 10f, 0f)
    }

    @Test
    fun motionJumpsBetweenContoursWithoutPacingAcrossTheGap() {
        val path = "M10 20 H20 Z m60 20 v20 M90 90"
        val fixed = assertNotNull(motion(path).timeline)
        assertMotion(fixed, 250, 20f, 20f, 0f)
        assertMotion(fixed, 499, 10.04f, 20f, 0f)
        assertMotion(fixed, 500, 10f, 20f, 0f)
        assertMotion(fixed, 501, 70f, 40.04f, 0f)
        assertMotion(fixed, 1000, 70f, 60f, 0f)

        val auto = assertNotNull(motion(path, """rotate="auto"""").timeline)
        assertMotion(auto, 500, 10f, 20f, 180f)
        assertMotion(auto, 501, 70f, 40.04f, 90f)
    }

    @Test
    fun zeroRadiusIsALineAndCoincidentArcEndpointsAddNoLength() {
        val timeline = assertNotNull(motion("M8 10 A40 40 0 1 1 8 10 a0 40 30 0 0 0 40", """rotate="auto"""").timeline)
        assertMotion(timeline, 0, 8f, 10f, 90f)
        assertMotion(timeline, 500, 8f, 30f, 90f)
        val still = assertNotNull(motion("M8 10 A40 40 0 1 1 8 10", """rotate="auto-reverse"""").timeline)
        assertMotion(still, 500, 8f, 10f, 180f)
    }

    @Test
    fun motionReflectsSmoothControlsAndResetsThemAtAMove() {
        val cubic = assertNotNull(motion("M0 0 c0 10 10 10 10 0 s10 -10 10 0", """rotate="auto"""").timeline)
        assertMotion(cubic, 750, 15f, -7.5f, 0f)
        val quadratic = assertNotNull(motion("M0 0 q10 10 20 0 t20 0").timeline)
        assertMotion(quadratic, 750, 30f, -5f, 0f)
        val moved = assertNotNull(motion("M0 0 Q10 10 20 0 M50 50 t20 0", """rotate="auto"""").timeline)
        assertMotion(moved, 1000, 70f, 50f, 0f)
    }

    @Test
    fun morphInterpolatesEquivalentRelativeTopologyAndKeepsArcFlagsIntegral() {
        val lines = assertNotNull(morph("M0,0 H10V10z", "m10 20 l20 0 0 20Z").timeline)
        val lineTokens = pathTokens(lines.markupAt(500))
        assertEquals(listOf("M", "L", "L", "Z"), lineTokens.filter { it.length == 1 && it[0].isLetter() })
        assertEquals(listOf(5f, 10f, 20f, 10f, 20f, 25f), lineTokens.mapNotNull(String::toFloatOrNull))

        val arcs = assertNotNull(morph("M0 0 A10 10 0 01 20 0", "m0 0 a20 20 0 0 1 40 0").timeline)
        val arcTokens = pathTokens(arcs.markupAt(500))
        assertEquals(listOf("0", "1"), arcTokens.subList(7, 9))
        assertEquals(listOf(0f, 0f, 15f, 15f, 0f, 0f, 1f, 30f, 0f), arcTokens.mapNotNull(String::toFloatOrNull))
    }

    @Test
    fun morphSwitchesEachArcFlagWhenItsInterpolatedValueIsPositive() {
        val timeline = assertNotNull(morph("M0 0 A10 10 0 0 1 20 0", "M0 0 A20 20 0 1 0 40 0").timeline)
        assertEquals(listOf("0", "1"), pathTokens(timeline.markupAt(0)).subList(7, 9))
        assertEquals(listOf("1", "1"), pathTokens(timeline.markupAt(1)).subList(7, 9))
        assertEquals(listOf("1", "1"), pathTokens(timeline.markupAt(999)).subList(7, 9))
        assertEquals(listOf("1", "0"), pathTokens(timeline.markupAt(1000)).subList(7, 9))
    }

    @Test
    fun motionKeepsItsEndpointWithinTheFrameBudgetAndRejectsExcessCurves() {
        val arcs = "M1 2" + "a1 1 0 0 1 2 0".repeat(42)
        val timeline = assertNotNull(motion(arcs).timeline)
        assertMotion(timeline, 1000, 85f, 2f, 0f)
        assertNull(motion(arcs + "a1 1 0 0 1 2 0").timeline)
    }

    @Test
    fun unsupportedOrMalformedPathsDoNotBecomeAnimatedMarkup() {
        for (path in
            listOf(
                "M0 0L2",
                "M0 0L5,,6",
                "M0 0L5 6,",
                "M0 0Q1e999 2 3 4",
                "M9999999 0l2 4",
                "M0 0A5 5 0 2 0 10 0",
                "M0 0A0.01 10000000 0 0 1 10 0",
                "M0 0" + "h1".repeat(64),
                "M0 0L10 0" + " L1 1".repeat(205),
            )
        ) assertNull(motion(path).timeline, path)
        assertNull(motion("M0 0 L10 0", """calcMode="spline"""").timeline)
        assertNull(motion("M0 0 L10 0", """rotate="10px"""").timeline)
        assertNull(
            svg(
                """<circle r="2"><animateMotion dur="1s"><mpath href="https://example.org/route.svg#path"/></animateMotion></circle>""",
            ).timeline,
        )
        assertNull(morph("M0 0L20 0", "M0 0Q10 0 20 0").timeline)
        assertNull(morph("M0 0 A10 10 0 0 1 20 0", "M0 0 A20 20 0 2 1 40 0").timeline)
        assertNull(morph("M0 0L20 0", "M0 0L25 0 &quot; onclick=&quot;bad()").timeline)
        val overBudget = "M0 0" + "L1 1".repeat(32)
        assertNull(morph(overBudget, overBudget).timeline)
    }

    private fun pathTokens(markup: String): List<String> =
        assertNotNull(pathAttribute.find(markup), markup).groupValues[1].split(Regex("\\s+"))

    private companion object {
        val motionTransform = Regex("""\btransform="translate\((\S+) ([^)]+)\)\s*rotate\(([^)]+)\)"""")
        val pathAttribute = Regex("""<path\b[^>]*?\sd="([^"]+)"""")
    }
}
