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
    fun offlineImageSlotStillDrawsInlineSvg() {
        ImageComposeScene(160, 100) {
            Markdown(
                """<svg width="80" height="60" viewBox="0 0 80 60" aria-label="Marker"><rect width="80" height="60" fill="#fc3207"/></svg>""",
                slots = demoSlots,
            )
        }.use { scene ->
            val painted = runBlocking {
                withTimeoutOrNull(5000) {
                    do {
                        val drawn = scene.render().use { image ->
                            Bitmap.makeFromImage(image).use { it.getColor(32, 32) == 0xfffc3207.toInt() }
                        }
                        if (drawn) return@withTimeoutOrNull true
                        delay(16)
                    } while (true)
                }
            }
            assertTrue(painted == true, "The SVG should render as a colored rectangle, not its alt text")
        }
    }
}
