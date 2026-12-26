/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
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
        val image = "![Wave](https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/hokusai/wave.jpg)"
        for (source in listOf(image, "[$image](#top)")) {
            // A 3:2 print should fit into 240 × 160, not stay at the 16 dp loading width.
            assertRendered(source, 240, 200) { bitmap ->
                bitmap.getColor(230, 150) ushr 24 == 255 && bitmap.getColor(230, 180) == 0
            }
        }
    }

    @Test
    fun linkedStatsCardsLoadWithoutFileExtensionsAndKeepQueryParameters() {
        val source = """
            [![D_Sketon's GitHub stats](https://github-stats-extended.vercel.app/api?username=D-Sketon)](https://github.com/stats-organization/github-stats-extended)

            [![D_Sketon's WakaTime stats](https://github-stats-extended.vercel.app/api/wakatime?username=D_Sketon&langs_count=6)](https://wakatime.com/@D_Sketon)
        """.trimIndent()
        assertRendered(source, 240, 300) { pixels ->
            pixels.getColor(232, 90) == 0xff2478df.toInt() &&
                pixels.getColor(232, 200) == 0xff26aa64.toInt() && pixels.getColor(232, 270) == 0
        }
    }

    @Test
    fun extensionlessBitmapKeepsItsIntrinsicBounds() {
        assertRendered("![Picture](https://example.org/photo)", 180, 120) { pixels ->
            pixels.getColor(95, 47) == 0xff08a246.toInt() && pixels.getColor(96, 48) == 0
        }
    }

    @Test
    fun missingImageAltTextIsNotWrappedIntoAPlaceholderColumn() {
        assertRendered("![Markdown preview](https://example.org/missing.png)", 260, 180) { bitmap ->
            (0 until 50).any { y -> (80 until 250).any { x -> bitmap.getColor(x, y) != 0 } }
        }
    }

    @Test
    fun offlineImageSlotStillDrawsInlineSvg() {
        val source = """<svg width="80" height="60" viewBox="0 0 80 60" aria-label="Marker"><rect width="80" height="60" fill="#fc3207"/></svg>"""
        assertRendered(source, 160, 100) { it.getColor(32, 32) == 0xfffc3207.toInt() }
    }

    private fun assertRendered(source: String, width: Int, height: Int, matches: (Bitmap) -> Boolean) {
        val client = HttpClient(MockEngine { request ->
            val (box, color) = when (request.url.toString()) {
                "https://github-stats-extended.vercel.app/api?username=D-Sketon" -> "450 195" to "#2478df"
                "https://github-stats-extended.vercel.app/api/wakatime?username=D_Sketon&langs_count=6" -> "495 220" to "#26aa64"
                "https://example.org/photo" -> {
                    val image = BufferedImage(96, 48, BufferedImage.TYPE_INT_RGB)
                    image.setRGB(95, 47, 0x08a246)
                    val stream = ByteArrayOutputStream()
                    ImageIO.write(image, "png", stream)
                    return@MockEngine respond(stream.toByteArray(), headers = headersOf(HttpHeaders.ContentType, "image/png"))
                }
                else -> return@MockEngine respondError(HttpStatusCode.NotFound)
            }
            respond(
                """<svg viewBox="0 0 $box"><rect width="100%" height="100%" fill="$color"/></svg>""",
                headers = headersOf(HttpHeaders.ContentType, "image/svg+xml; charset=utf-8"),
            )
        })
        try {
            renderUntil(client, source, width, height, matches)
        } finally {
            client.close()
        }
    }

    private fun renderUntil(
        client: HttpClient,
        source: String,
        width: Int,
        height: Int,
        matches: (Bitmap) -> Boolean,
    ) {
        ImageComposeScene(width, height) {
            CompositionLocalProvider(LocalDemoImageClient provides client) {
                Markdown(source, slots = demoSlots)
            }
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
