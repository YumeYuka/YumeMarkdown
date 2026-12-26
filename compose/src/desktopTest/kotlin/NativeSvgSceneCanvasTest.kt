/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class NativeSvgSceneCanvasTest {
    @Test
    fun singleChildOpacityAndAnimatedStrokeEndpointsAreComposedTogether() {
        val source = """<svg viewBox="0 0 100 20">
            <g opacity=".5"><line x1="2" y1="10" x2="10" y2="10" stroke="#00f" stroke-width="6" opacity=".5">
              <animate attributeName="x2" values="10;90" dur="1s" fill="freeze"/>
            </line></g>
        </svg>"""
        val scene = assertNotNull(sanitizeSvgDocument(source)?.timeline?.scene)
        val player = assertNotNull(NativeSvgScene.prepare(scene))
        val bitmap = ImageBitmap(100, 20)
        player.draw(Canvas(bitmap), 500)
        val pixels = bitmap.toPixelMap()
        assertTrue(pixels[47, 10].alpha in 0.24f..0.26f)
        assertEquals(0f, pixels[53, 10].alpha)
    }

    @Test
    fun opacityIsAppliedAfterChildrenOverlapAndLaterSiblingsCoverThem() {
        val document = assertNotNull(sanitizeSvgDocument(
            """<svg viewBox="0 0 16 12">
              <g fill="#f00" opacity=".5">
                <animateTransform attributeName="transform" type="translate" values="0 0;4 0" dur="1s"/>
                <rect x="2" y="1" width="6" height="8"/>
                <rect x="5" y="1" width="6" height="8"/>
              </g>
              <rect x="11" y="1" width="3" height="8" fill="#00f"/>
            </svg>""",
        ))
        val scene = assertNotNull(document.timeline?.scene)
        val renderer = assertNotNull(NativeSvgScene.prepare(scene))
        val bitmap = ImageBitmap(16, 12)
        renderer.draw(Canvas(bitmap), 500L)
        val pixels = bitmap.toPixelMap()
        val single = pixels[5, 4]
        assertTrue(single.alpha in 0.49f..0.51f)
        assertEquals(1f, single.red)
        assertEquals(single, pixels[8, 4])
        assertEquals(Color.Blue, pixels[12, 4])
        assertEquals(0f, pixels[2, 4].alpha)
    }

    @Test
    fun cssRotationUsesThePaintBoxAndPreservesAlphaAtTheMidpoint() {
        val doc = assertNotNull(sanitizeSvgDocument(
            """<svg viewBox="0 0 100 60">
            <style>.bar{transform-origin:center;transform-box:fill-box;animation:spin 1s linear both}
            @keyframes spin{from{transform:rotate(0deg);fill:rgba(255,0,0,0.25)}
              to{transform:rotate(180deg);fill:rgba(255,0,0,0.75)}}</style>
            <rect class="bar" x="10" y="27" width="30" height="6"/></svg>""",
        ))
        val renderer = assertNotNull(NativeSvgScene.prepare(assertNotNull(doc.timeline?.scene)))
        val image = ImageBitmap(100, 60)
        renderer.draw(Canvas(image), 500)
        val pixels = image.toPixelMap()
        assertTrue(pixels[25, 20].alpha in 0.49f..0.51f)
        assertEquals(1f, pixels[25, 20].red)
        assertEquals(0f, pixels[12, 30].alpha)
    }

    @Test
    fun motionPrecedesTheElementsOwnTransformAndDoesNotScaleTheDistance() {
        val doc = assertNotNull(sanitizeSvgDocument(
            """<svg viewBox="0 0 100 60"><circle id="dot" transform="scale(2)" cy="10" r="2"/>
            <animateMotion href="#dot" path="M0 0 L80 0" dur="1s" fill="freeze"/></svg>""",
        ))
        val renderer = assertNotNull(NativeSvgScene.prepare(assertNotNull(doc.timeline?.scene)))
        val image = ImageBitmap(100, 60)
        renderer.draw(Canvas(image), 500)
        assertEquals(Color.Black, image.toPixelMap()[40, 20])
        assertEquals(0f, image.toPixelMap()[80, 20].alpha)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun fullscreenContinuesTheInlinePlayheadButAnIdenticalSiblingStartsAtZero() {
        val source = NativeSvgSource(assertNotNull(sanitizeSvgDocument(
            """<svg width="100" height="20"><rect width="8" height="20" fill="red">
              <animate attributeName="x" values="0;90" dur="1s" fill="freeze"/>
            </rect></svg>""",
        )))
        val viewer = mutableStateOf("")
        val request = NativeHtmlImageRequest(url = "", nodeKey = "inline")
        ImageComposeScene(100, 20, coroutineContext = Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalNativeSvgAnimationClock provides rememberNativeSvgAnimationClock()) {
                Box {
                    NativeSvgImage(source, request, Modifier.size(100.dp, 20.dp), active = viewer.value.isEmpty())
                    if (viewer.value.isNotEmpty()) {
                        Box(Modifier.size(100.dp, 20.dp).background(Color.White)) {
                            NativeSvgImage(source, request.copy(nodeKey = viewer.value), Modifier.size(100.dp, 20.dp))
                        }
                    }
                }
            }
        }.use { scene ->
            fun left(ms: Long) = scene.render(ms * 1_000_000).use { image ->
                Bitmap.makeFromImage(image).use { pixels ->
                    (0 until 100).firstOrNull { pixels.getColor(it, 10) == 0xffff0000.toInt() } ?: -1
                }
            }
            fun await(ms: Long, x: Int) = runBlocking {
                withTimeout(5000) {
                    while (left(ms) != x) delay(5)
                    repeat(3) { assertEquals(x, left(ms)) }
                }
            }
            await(0, 0)
            await(300, 27)
            viewer.value = "inline"
            await(300, 27)
            await(500, 45)
            viewer.value = ""
            await(500, 45)
            viewer.value = "sibling"
            await(500, 0)
        }
    }
}
