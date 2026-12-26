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
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import moe.yumeyuka.markdown.compose.Markdown
import org.jetbrains.skia.Bitmap

@OptIn(ExperimentalComposeUiApi::class)
class DemoImagesTest {
    @Test
    fun linkedAndStandaloneImagesUseAvailableWidthAndKeepTheirAspectRatio() {
        val image = "![Calendar](https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/profile.png)"
        for (source in listOf(image, "[$image](#top)")) {
            // The 672 × 844 image should fit into 240 × 301, not stay at the 16 dp loading width.
            assertRendered(source, 240, 340) { bitmap ->
                bitmap.getColor(230, 288) == 0xff0d1117.toInt() && bitmap.getColor(230, 330) == 0
            }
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
