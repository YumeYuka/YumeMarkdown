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
    fun unsupportedOrMalformedPathsDoNotBecomeAnimatedMarkup() {
        for (path in
            listOf(
                "M0 0L2",
                "M0 0L5,,6",
                "M0 0L5 6,",
                "M0 0Q1e999 2 3 4",
                "M9999999 0l2 4",
                "M0 0A5 5 0 0 0 10 0",
                "M0 0L10 0 M50 0L60 0",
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
        assertNull(morph("M0 0 A10 10 0 0 1 20 0", "M0 0 A20 20 0 1 1 40 0").timeline)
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
