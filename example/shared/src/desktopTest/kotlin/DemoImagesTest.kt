/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import moe.yumeyuka.markdown.compose.Markdown
import moe.yumeyuka.markdown.core.sanitizeSvgDocument
import moe.yumeyuka.markdown.sample.resources.Res
import org.jetbrains.skia.Bitmap

@OptIn(ExperimentalComposeUiApi::class)
class DemoImagesTest {
    @Test
    fun linkedAndStandaloneImagesUseAvailableWidthAndKeepTheirAspectRatio() {
        val image = "![Wave](https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/hokusai/wave.jpg)"
        for (source in listOf(image, "[$image](#top)")) {
            // A 3:2 print should fit into 240 × 160, not stay at the 16 dp loading width.
            assertRendered(source, 240, 200) { bitmap ->
                bitmap.getColor(230, 150) ushr 24 == 255 && bitmap.getColor(230, 180) == 0
            }
        }
    }

    @Test
    fun githubCardRevealsLanguagesAndStaggeredStatsWithoutLosingTheAvatar() {
        val svg = runBlocking { Res.readBytes("files/profile-card.svg").decodeToString() }
        val timeline = assertNotNull(assertNotNull(sanitizeSvgDocument(svg)).timeline)
        // The language clip opens first; the stat icons fade in after a delay.
        assertTrue(timeline.durationMillis > 600)
        fun hasColor(bitmap: Bitmap, xs: IntRange, ys: IntRange, color: Int) =
            ys.any { y -> xs.any { x -> bitmap.getColor(x, y) == color } }
        fun avatarVisible(bitmap: Bitmap) =
            (42..102).any { x -> (45..95).any { y -> (bitmap.getColor(x, y) and 0xff0000) > 0xb00000 } }
        assertRendered(timeline.markupAt(0), 640, 358) { bitmap ->
            avatarVisible(bitmap) && !hasColor(bitmap, 40..210, 222..260, 0xffb197ff.toInt()) &&
                !hasColor(bitmap, 76..104, 129..166, 0xff5cdbdc.toInt())
        }
        assertRendered("![Profile]($profileCardUrl)", 640, 358) { bitmap ->
            avatarVisible(bitmap) && hasColor(bitmap, 40..210, 222..260, 0xffb197ff.toInt()) &&
                hasColor(bitmap, 76..104, 129..166, 0xff5cdbdc.toInt())
        }
    }

    @Test
    fun missingImageAltTextIsNotWrappedIntoAPlaceholderColumn() {
        assertRendered("![Contribution calendar](https://example.org/missing.png)", 260, 180) { bitmap ->
            (0 until 50).any { y -> (80 until 250).any { x -> bitmap.getColor(x, y) != 0 } }
        }
    }

    @Test
    fun offlineImageSlotStillDrawsInlineSvg() {
        val source = """<svg width="80" height="60" viewBox="0 0 80 60" aria-label="Marker"><rect width="80" height="60" fill="#fc3207"/></svg>"""
        assertRendered(source, 160, 100) { it.getColor(32, 32) == 0xfffc3207.toInt() }
    }

    private fun assertRendered(source: String, width: Int, height: Int, matches: (Bitmap) -> Boolean) {
        ImageComposeScene(width, height) {
            Markdown(source, slots = demoSlots)
        }.use { scene ->
            val painted = runBlocking {
                withTimeoutOrNull(5000) {
                    do {
                        val drawn = scene.render().use { image ->
                            Bitmap.makeFromImage(image).use(matches)
                        }
                        if (drawn) return@withTimeoutOrNull true
                        delay(16)
                    } while (true)
                }
            }
            assertTrue(painted == true, "Unexpected image layout for $source")
        }
    }
}
