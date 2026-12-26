/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.yumeyuka.markdown.compose.NativeHtmlImageRequest
import moe.yumeyuka.markdown.compose.NativeSvgImage
import moe.yumeyuka.markdown.compose.NativeSvgScene
import moe.yumeyuka.markdown.compose.NativeSvgSource
import moe.yumeyuka.markdown.core.sanitizeSvgDocument
import org.jetbrains.skia.Bitmap

@OptIn(ExperimentalComposeUiApi::class)
class SvgPlaybackTest {
    @Test
    fun rasterShowsFrameZeroBeforePlaybackAndKeepsIntermediateFramesUnquantized() {
        val source = rasterSlide()
        val active = mutableStateOf(false)
        ImageComposeScene(100, 20, coroutineContext = Dispatchers.Unconfined) {
            NativeSvgImage(source, NativeHtmlImageRequest(url = ""), Modifier.size(100.dp, 20.dp), active.value)
        }.use { scene ->
            awaitColor(scene, 0L, 25, RED)
            assertEquals(BLUE, colorAt(scene, 0L, 2)) // The unsampled poster has its rectangle at x=0.
            assertEquals(BLUE, colorAt(scene, 1000L, 98))

            active.value = true
            repeat(3) { colorAt(scene, 1000L, 2) }
            // At 16 ms the left edge is near x=30; the old 33 ms buckets stayed at x=20.
            awaitColor(scene, 1016L, 36, RED)
            assertEquals(BLUE, colorAt(scene, 1016L, 22))
        }
    }

    @Test
    fun vectorBackgroundAndForegroundShareTheIntrinsicViewport() {
        val source = NativeSvgSource(assertNotNull(sanitizeSvgDocument("""
            <svg width="100" height="100" viewBox="10 20 100 50">
              <rect x="10" y="20" width="100" height="50" fill="#00f"/>
              <rect x="10" y="20" width="25" height="50" fill="#f00">
                <animate attributeName="x" from="10" to="85" dur="1s"/>
              </rect>
            </svg>
        """.trimIndent())))
        assertTrue(assertNotNull(source.document.timeline?.scene).hasBackground)
        ImageComposeScene(160, 80, coroutineContext = Dispatchers.Unconfined) {
            NativeSvgImage(source, NativeHtmlImageRequest(url = ""), Modifier.size(160.dp, 80.dp), active = false)
        }.use { scene ->
            // The 80px fitted viewport starts at x=40. The first quarter covers [40, 60).
            awaitColor(scene, 0L, 50, RED, 40)
            assertEquals(RED, colorAt(scene, 0L, 59, 40))
            assertEquals(BLUE, colorAt(scene, 0L, 60, 40))
            assertEquals(BLUE, colorAt(scene, 0L, 106, 40))
            assertEquals(0, colorAt(scene, 0L, 35, 40))
            assertEquals(0, colorAt(scene, 0L, 60, 10))
        }
    }

    @Test
    fun vectorPausesWhileUnplacedAndKeepsItsPhaseAcrossDecodeSizes() {
        val markup = """
            <svg width="100" height="20">
              <rect width="100" height="20" fill="#00f"/>
              <rect width="10" height="20" fill="#f00">
                <animate attributeName="x" from="0" to="90" dur="1s" fill="freeze"/>
              </rect>
            </svg>
        """.trimIndent()
        val first = NativeSvgSource(assertNotNull(sanitizeSvgDocument(markup)))
        val replacement = NativeSvgSource(assertNotNull(sanitizeSvgDocument(markup.replace("#f00", "#0f0"))))
        val source = mutableStateOf(first)
        val placed = mutableStateOf(true)
        val density = mutableStateOf(1f)
        ImageComposeScene(100, 20, coroutineContext = Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalDensity provides Density(density.value)) {
                Layout(content = {
                    NativeSvgImage(
                        source.value, NativeHtmlImageRequest(url = ""),
                        Modifier.size((100f / density.value).dp, (20f / density.value).dp),
                    )
                }) { children, constraints ->
                    val child = children.single().measure(constraints)
                    layout(child.width, child.height) { if (placed.value) child.place(0, 0) }
                }
            }
        }.use { scene ->
            fun redLeft(ms: Long): Int = scene.render(ms * 1_000_000L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    (0 until 100).firstOrNull { bitmap.getColor(it, 10) == RED } ?: -1
                }
            }
            awaitColor(scene, 0L, 2, RED)
            repeat(3) { redLeft(0L) }
            val before = redLeft(120L)
            assertTrue(before in 9..12)
            placed.value = false
            repeat(3) { assertEquals(-1, redLeft(120L)) }
            assertEquals(-1, redLeft(2000L))
            placed.value = true
            repeat(3) { assertEquals(before, redLeft(2000L)) }
            val resumed = redLeft(2060L)
            assertTrue(resumed > before)

            density.value = .5f
            repeat(3) { assertEquals(resumed, redLeft(2060L)) }
            source.value = replacement
            awaitColor(scene, 2060L, 2, 0xff00ff00.toInt())
            assertEquals(BLUE, colorAt(scene, 2060L, resumed))
        }
    }

    @Test
    fun rectangleGridHonorsIntrinsicFitAndSwitchesToStaticPaintWhenMotionIsReduced() {
        val source = NativeSvgSource(assertNotNull(sanitizeSvgDocument("""
            <svg width="100" height="100" viewBox="0 0 100 50"><style>
              .cell{fill:#00f;animation:none 1000ms linear infinite;animation-name:blink}
              @keyframes blink{0%{fill:#f00}100%{fill:#0f0}}
            </style><rect class="cell" width="100" height="50"/></svg>
        """.trimIndent())))
        assertNotNull(source.document.rectAnimation)
        val scale = mutableStateOf(1f)
        val motion = object : MotionDurationScale { override val scaleFactor get() = scale.value }
        ImageComposeScene(160, 80, coroutineContext = Dispatchers.Unconfined + motion) {
            NativeSvgImage(source, NativeHtmlImageRequest(url = ""), Modifier.size(160.dp, 80.dp))
        }.use { scene ->
            assertEquals(RED, colorAt(scene, 0L, 80, 40))
            assertEquals(0, colorAt(scene, 0L, 35, 40))
            assertEquals(0, colorAt(scene, 0L, 80, 10))
            scale.value = 0f
            awaitColor(scene, 16L, 80, BLUE, 40)
            assertEquals(BLUE, colorAt(scene, 500L, 80, 40))
        }
    }

    @Test
    fun reducedMotionTypingShowsTheWholeFirstLineInsideItsIntrinsicViewport() {
        val source = NativeSvgSource(assertNotNull(sanitizeSvgDocument("""
            <svg width="100" height="100" viewBox="0 0 100 50">
              <path id="typing-line" d="M0,25 h0">
                <animate attributeName="d" dur="1000ms" values="M0,25 h0;M0,25 h100;M0,25 h100;M0,25 h0"
                         keyTimes="0;.3;.7;1" repeatCount="indefinite"/>
              </path>
              <text font-size="20" fill="#ff0000"><textPath href="#typing-line">MMMM</textPath></text>
            </svg>
        """.trimIndent())))
        assertNotNull(source.document.typing)
        val motion = object : MotionDurationScale { override val scaleFactor = 0f }
        ImageComposeScene(160, 80, coroutineContext = Dispatchers.Unconfined + motion) {
            NativeSvgImage(source, NativeHtmlImageRequest(url = ""), Modifier.size(160.dp, 80.dp))
        }.use { scene ->
            scene.render(100_000_000L).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    var minX = bitmap.width
                    var maxX = -1
                    for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                        if (bitmap.getColor(x, y) != 0) {
                            minX = minOf(minX, x)
                            maxX = maxOf(maxX, x)
                        }
                    }
                    assertTrue(minX in 40..45)
                    assertTrue(maxX >= 70)
                }
            }
        }
    }

    @Test
    fun unsupportedLayerCompositingUsesTheExactFinalRasterAndReducedMotionUsesThePoster() {
        val svg = """<svg width="100" height="20" opacity=".8">
            <rect width="100" height="20" fill="#00f"/>
            <rect width="10" height="20" fill="#f00">
              <animate attributeName="x" from="0" to="90" dur="115ms" fill="freeze"/>
            </rect>
        </svg>"""
        val source = NativeSvgSource(assertNotNull(sanitizeSvgDocument(svg)))
        assertNull(assertNotNull(source.document.timeline).scene)
        val request = NativeHtmlImageRequest(url = "")
        for (scale in listOf(1f, 0f)) {
            val motion = object : MotionDurationScale { override val scaleFactor = scale }
            ImageComposeScene(100, 20, coroutineContext = Dispatchers.Unconfined + motion) {
                NativeSvgImage(source, request, Modifier.size(100.dp, 20.dp))
            }.use { scene ->
                runBlocking {
                    withTimeout(5000) {
                        var time = 0L
                        do {
                            val red = scene.render(time * 1_000_000).use { image ->
                                Bitmap.makeFromImage(image).use { pixels ->
                                    (pixels.getColor(if (scale == 0f) 2 else 98, 10) ushr 16) and 255
                                }
                            }
                            if (time >= 500 && red > 240) break
                            time += 25
                            delay(5)
                        } while (true)
                    }
                }
            }
        }
    }

    @Test
    fun lanternBoatPreservesMoonAndForegroundAcrossPlaybackAndPause() {
        val demo = DemoPage.Svg.source
        val source = NativeSvgSource(assertNotNull(sanitizeSvgDocument(demo.substring(demo.indexOf("<svg"), demo.indexOf("</svg>") + 6))))
        val active = mutableStateOf(false)
        val request = NativeHtmlImageRequest(url = "", alt = "Moonrise")
        ImageComposeScene(400, 230) {
            NativeSvgImage(source, request, Modifier.size(400.dp, 230.dp), active = active.value)
        }.use { scene ->
            fun sample(ms: Long): Int = scene.render(ms * 1_000_000).use { image ->
                Bitmap.makeFromImage(image).use frame@{ pixels ->
                    if (pixels.getColor(299, 50) != 0xfffff1bf.toInt()) return@frame 0
                    assertEquals(0xff0c2138.toInt(), pixels.getColor(12, 216))
                    var hash = 1
                    for (y in 92..158 step 2) for (x in 206..275 step 2) {
                        hash = hash * 31 + pixels.getColor(x, y)
                    }
                    hash
                }
            }
            val start = runBlocking {
                withTimeout(5000) {
                    var hash: Int
                    do {
                        hash = sample(0)
                        if (hash == 0) delay(10)
                    } while (hash == 0)
                    hash
                }
            }
            assertNotNull(NativeSvgScene.prepare(assertNotNull(source.document.timeline?.scene)))
            assertEquals(start, sample(1000))
            active.value = true
            for (t in 1010L..1100L step 10) sample(t)
            val end = sample(4050)
            assertTrue(end != 0)
            assertNotEquals(start, end)
            active.value = false
            sample(4060)
            val paused = sample(4070)
            assertEquals(paused, sample(6000))
            assertNotEquals(start, paused)
        }
    }

    private fun rasterSlide(): NativeSvgSource {
        val markup = """<svg width="100" height="20" viewBox="0 0 100 20" preserveAspectRatio="xMinYMin meet">
            <rect width="100" height="20" fill="#00f"/>
            <rect width="10" height="20" fill="#f00">
              <animate attributeName="x" from="20" to="90" dur="115ms" fill="freeze"/>
            </rect>
        </svg>"""
        return NativeSvgSource(assertNotNull(sanitizeSvgDocument(markup))).also {
            assertNull(assertNotNull(it.document.timeline).scene)
        }
    }

    private fun colorAt(scene: ImageComposeScene, ms: Long, x: Int, y: Int = 10): Int =
        scene.render(ms * 1_000_000L).use { image ->
            Bitmap.makeFromImage(image).use { it.getColor(x, y) }
        }

    private fun awaitColor(scene: ImageComposeScene, ms: Long, x: Int, color: Int, y: Int = 10) {
        runBlocking {
            withTimeout(5000) {
                while (colorAt(scene, ms, x, y) != color) delay(5)
            }
        }
    }

    private companion object {
        val RED = 0xffff0000.toInt()
        val BLUE = 0xff0000ff.toInt()
    }
}
