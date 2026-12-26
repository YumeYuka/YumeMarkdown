/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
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
}
