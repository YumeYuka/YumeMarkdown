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

class SvgTimelineTest {
    private fun svg(body: String) =
        assertNotNull(sanitizeSvgDocument("""<svg viewBox="0 0 400 100">$body</svg>"""))

    @Test
    fun lineAndPointsHaveSeparateClocksAndExplicitBaseStyles() {
        val doc =
            svg(
                """<style>
            .line {stroke-dashoffset:400;animation:draw 4s linear forwards}
            .dot {animation:fade 1s linear forwards}
            @keyframes draw{to{stroke-dashoffset:0}}
            @keyframes fade{from{opacity:0;transform:translateX(-20px)}to{opacity:1;transform:translateX(0)}}
            </style><path class="line" d="M0 10H400"/><circle class="dot" style="animation-delay:250ms"/>""",
            )
        val timeline = assertNotNull(doc.timeline)
        val scene = assertNotNull(timeline.scene)
        assertFalse("<path" in scene.background)
        assertEquals(2, scene.layers.single().children.size)
        assertEquals(4000L, timeline.durationMillis)
        assertTrue("opacity:1.0" in timeline.markupAt(200))
        val mid = timeline.markupAt(750)
        assertTrue("stroke-dashoffset:325.0" in mid, mid)
        assertTrue("opacity:0.5;transform:translate(-10.0 0.0)" in mid, mid)
        assertTrue("opacity:1.0" in timeline.markupAt(2500))
        assertFalse("@keyframes" in mid)
        assertEquals(doc, sanitizeSvgDocument(doc.markup))
    }

    @Test
    fun smilGeometryAndRadarInterpolateTogether() {
        val doc =
            svg(
                """<g transform="translate(60 20)"><animateTransform attributeName="transform" type="translate" values="60 30;60 20" dur="3s" repeatCount="1"/>
            <rect height="12"><animate attributeName="height" values="2;12" dur="3s"/></rect></g>
            <polygon points="0,1 2,3 4,5"><animate attributeName="points" values="0,0 0,0 0,0;0,1 2,3 4,5" dur="3s"/></polygon>
            <path><animate attributeName="fill-opacity" values="0;0;1" keyTimes="0;0.25;1" dur="3s"/></path>""",
            )
        val timeline = assertNotNull(doc.timeline)
        val scene = assertNotNull(timeline.scene)
        assertFalse("<polygon" in scene.background)
        val mid = timeline.markupAt(1500)
        assertTrue("translate(60.0 25.0)" in mid, mid)
        assertTrue("height=\"7.0\"" in mid, mid)
        assertTrue("points=\"0.0,0.5 1.0,1.5 2.0,2.5\"" in mid, mid)
        assertTrue("fill-opacity=\"0.5\"" in timeline.markupAt(1875))
        assertFalse("<animate" in doc.rasterMarkup)
    }

    @Test
    fun cssMaskAndTextKeepTheirDimensionsAndFont() {
        val doc =
            svg(
                """<style>#bar rect{animation:grow 1s linear forwards}
            @keyframes grow {from{width:0}to{width:calc(100%-100px)}}
            @keyframes size {0%{font-size:3px}80%{font-size:34px}100%{font-size:28px}}
            .title{font:600 18px 'Segoe UI', Ubuntu, Sans-Serif;animation:size 1s linear forwards}</style>
            <mask id="bar"><rect width="300"/></mask><text class="title">中文</text>""",
            )
        val mid = assertNotNull(doc.timeline).markupAt(800)
        assertTrue("width=\"240.0\"" in mid, mid)
        assertTrue("font-size:34.0px" in mid, mid)
        assertTrue("font-family: sans-serif" in mid, mid)
        assertTrue("font-weight: 600" in mid, mid)
    }

    @Test
    fun delayedRectGrowthUsesTheNestedViewportForRasterFramesAndPoster() {
        val doc = svg(
            """<style>.progress{animation:grow 600ms linear forwards;fill:blue}
            @keyframes grow{from{width:0}to{width:100%}}</style>
            <svg width="220"><svg width="37.88%">
            <rect height="8" class="progress" style="animation-delay:750ms"/>
            </svg></svg>""",
        )
        val timeline = assertNotNull(doc.timeline)
        assertNull(timeline.scene)
        fun width(markup: String) = assertNotNull(Regex("""<rect\b[^>]*\bwidth="([0-9.]+)%"""").find(markup))
            .groupValues[1].toFloat()
        assertEquals(0f, width(timeline.markupAt(749)))
        assertEquals(50f, width(timeline.markupAt(1050)))
        assertEquals(100f, width(timeline.markupAt(1350)))
        assertEquals(100f, width(doc.rasterMarkup))
        assertTrue("width=\"37.88%\"" in doc.rasterMarkup)
    }

    @Test
    fun repeatDirectionColorAndUnsafeInputs() {
        val timeline =
            assertNotNull(
                svg(
                        """<style>@keyframes pulse{from{fill:#000}to{fill:#ffffff}}</style><circle style="animation:pulse 1s linear infinite alternate"/>""",
                    )
                    .timeline,
            )
        assertEquals(Long.MAX_VALUE, timeline.durationMillis)
        assertTrue("rgb(128,128,128)" in timeline.markupAt(500))
        assertEquals(timeline.markupAt(250), timeline.markupAt(1750))
        for (to in listOf("NaN", "Infinity", "&quot; onclick=&quot;bad()", "100%", "url(#paint)")) {
            assertNull(
                svg("""<rect><animate attributeName="height" from="1" to="$to" dur="1s"/></rect>""")
                    .timeline,
            )
        }
    }

    @Test
    fun cssShorthandSplitsOnlyTopLevelCommasAndLayersByActiveInterval() {
        val timeline = assertNotNull(svg(
            """<style>
            @keyframes fade { from { opacity:0 } to { opacity:1 } }
            @keyframes overlay { from { opacity:.25 } to { opacity:.75 } }
            @keyframes shift { from { transform:translateX(0) } to { transform:translateX(16px) } }
            </style><circle opacity=".125" style="animation:fade 2s linear both, overlay 1s 500ms steps(2, end), shift 2s cubic-bezier(.333333, 0, .666667, 0) both"/>""",
        ).timeline)
        assertEquals(2000L, timeline.durationMillis)
        assertTrue("opacity:0.125" in timeline.markupAt(250))
        assertTrue("opacity:0.25" in timeline.markupAt(750))
        val middle = timeline.markupAt(1000)
        assertTrue("opacity:0.5" in middle, middle)
        val x = assertNotNull(Regex("""transform:translate\(([^ ]+) """).find(middle)).groupValues[1].toFloat()
        assertEquals(2f, x, .002f)
        assertTrue("opacity:0.75" in timeline.markupAt(1500))
        assertTrue("opacity:1.0" in timeline.markupAt(2500))
    }

    @Test
    fun cssLonghandListsCycleAndKeepThePositionsOfMissingAnimations() {
        val timeline = assertNotNull(svg(
            """<style>
            @keyframes fade { from { opacity:0 } to { opacity:1 } }
            @keyframes shift { from { transform:translateX(0) } to { transform:translateX(8px) } }
            </style><circle opacity=".25" style="animation-name:fade,none,shift;animation-duration:1s,2s;animation-delay:250ms;animation-timing-function:linear;animation-fill-mode:forwards,both;animation-direction:reverse,normal"/>""",
        ).timeline)
        assertEquals(1250L, timeline.durationMillis)
        assertTrue("opacity:0.25" in timeline.markupAt(100))
        val middle = timeline.markupAt(500)
        assertTrue("opacity:0.75" in middle, middle)
        assertTrue("transform:translate(6.0 0.0)" in middle, middle)
        assertTrue("opacity:0.0" in timeline.markupAt(1250))
    }

    @Test
    fun cssBackwardsFillUsesBeforeSideOfStepsAndStopsAtTheActiveEnd() {
        val timeline = assertNotNull(svg(
            """<style>@keyframes reveal { from{opacity:0} to{opacity:1} }</style>
            <circle opacity=".75" style="animation:reveal 1s 200ms steps(2, start) backwards"/>""",
        ).timeline)
        assertTrue("opacity:0.0" in timeline.markupAt(199))
        assertTrue("opacity:0.5" in timeline.markupAt(200))
        assertTrue("opacity:1.0" in timeline.markupAt(700))
        assertTrue("opacity:0.75" in timeline.markupAt(1200))
    }

    @Test
    fun smilSplineDiscreteAndPacedUseDifferentSegmentClocks() {
        val timeline = assertNotNull(svg(
            """<circle cx="3" cy="7" r="4">
            <animate attributeName="cx" values="0;80" begin="200ms" dur="1s" calcMode="spline" keySplines=".333333 0 .666667 0" fill="remove"/>
            <animate attributeName="cy" values="10;20;30" begin="200ms" dur="1s" calcMode="discrete" keyTimes="0;.4;.8" fill="freeze"/>
            <animate attributeName="r" values="0;25;100" begin="200ms" dur="1s" calcMode="paced" keyTimes="0;.9;1" fill="freeze"/>
            </circle>""",
        ).timeline)
        val before = timeline.markupAt(199)
        assertTrue("cx=\"3.0\"" in before && "cy=\"7.0\"" in before && "r=\"4.0\"" in before, before)
        val middle = timeline.markupAt(700)
        val x = assertNotNull(Regex("""cx="([^"]+)"""").find(middle)).groupValues[1].toFloat()
        assertEquals(10f, x, .01f)
        assertTrue("cy=\"20.0\"" in middle, middle)
        assertTrue("r=\"62.5\"" in timeline.markupAt(825))
        assertTrue("cy=\"30.0\"" in timeline.markupAt(1000))
        val after = timeline.markupAt(1200)
        assertTrue("cx=\"3.0\"" in after && "cy=\"30.0\"" in after && "r=\"100.0\"" in after, after)
    }

    @Test
    fun unrepresentablePaintFallbackRetainsTheAuthoredValue() {
        val timeline = assertNotNull(svg(
            """<circle r="8" stroke="none"><animate attributeName="stroke" values="#000;#fff" begin="100ms" dur="1s"/></circle>""",
        ).timeline)
        assertNull(timeline.scene)
        assertTrue("stroke=\"none\"" in timeline.markupAt(50))
        assertTrue("stroke=\"rgb(128,128,128)\"" in timeline.markupAt(600))
        assertTrue("stroke=\"none\"" in timeline.markupAt(1100))
    }

    @Test
    fun smilMotionRepeatsAtItsOwnClockBoundary() {
        val timeline = assertNotNull(svg(
            """<circle r="8"><animateMotion path="M0 0 L40 0" dur="1s" repeatCount="indefinite"/></circle>""",
        ).timeline)
        assertEquals(Long.MAX_VALUE, timeline.durationMillis)
        assertTrue("translate(10.0 0.0)" in timeline.markupAt(250))
        assertEquals(timeline.markupAt(250), timeline.markupAt(1250))
    }

    @Test
    fun visibleTitleSurvivesAnUnpaintedParent() {
        val doc =
            assertNotNull(
                sanitizeSvgDocument(
                    """<svg viewBox="0 0 400 100" fill="none"><style>.header{color:#434D56;text-align:center}</style><foreignObject width="400" height="40"><h1 class="header">贡献记录</h1></foreignObject></svg>""",
                ),
            )
        assertTrue("fill=\"#434D56\"" in doc.rasterMarkup, doc.rasterMarkup)
        assertTrue("text-anchor=\"middle\"" in doc.rasterMarkup)
        assertTrue("贡献记录" in doc.rasterMarkup)
    }
}
