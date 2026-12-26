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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.yumeyuka.markdown.core.GithubReferenceSnapshot
import moe.yumeyuka.markdown.core.GithubReferenceState
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.HtmlParseOptions
import moe.yumeyuka.markdown.core.MarkdownParser
import moe.yumeyuka.markdown.core.NodeRole
import org.jetbrains.skia.Bitmap

@OptIn(ExperimentalComposeUiApi::class)
class MarkdownSceneTest {
    private val style = HtmlStyles(MarkdownDefaults.githubPalette(false), strings = MarkdownDefaults.strings)

    @Test
    fun rendersLocalMarkdownAndSanitizedSvgPixels() {
        val errors = mutableListOf<HtmlRenderIssue>()
        val actions = NativeHtmlActions(onError = errors::add)
        ImageComposeScene(360, 260) {
            Markdown(
                "# Title\n\n<svg width='80' height='40' viewBox='0 0 80 40'><rect width='80' height='40' fill='#ff0000'/></svg>",
                style = style,
                actions = actions,
            )
        }.use { scene ->
            runBlocking {
                withTimeout(10000) {
                    while (true) {
                        val pixels = scene.render().use { Bitmap.makeFromImage(it) }
                        val painted = pixels.use { bitmap ->
                            (0 until 170 step 2).count { y -> bitmap.getColor(32, y) == 0xffff0000.toInt() } >= 12 &&
                                (0 until 50).any { y -> (0 until 80).any { x -> bitmap.getColor(x, y) == 0xff1f2328.toInt() } }
                        }
                        assertTrue(errors.isEmpty(), errors.toString())
                        if (painted) break
                        delay(16)
                    }
                }
            }
        }
    }

    @Test
    fun codeBlockHeightFollowsSourceLinesNotViewportWidth() {
        fun height(code: String): Int {
            val document = MarkdownParser.parse("```kotlin\n$code\n```")
            var measured = 0
            ImageComposeScene(220, 320) {
                Box {
                    MarkdownDocument(document, modifier = Modifier.onSizeChanged { measured = it.height }, style = style)
                }
            }.use { scene -> scene.render().close() }
            return measured
        }
        val longLine = "val sample = " + "1234567890".repeat(8)
        val one = height("val x = 1")
        val two = height("val x = 1\nval y = 2")
        assertTrue(two > one)
        assertEquals(one, height(longLine))
        assertEquals(two, height("$longLine\n    $longLine"))
    }

    @Test
    fun trackedTitlesOpenTheirOwnTargetsButOnlyPlainTasksEmitEdits() {
        val repo = "https://github.com/owner/repo"
        val document = MarkdownParser.parse(
            "- [ ] #1\n- [x] $repo/issues/2\n- [ ] Publish\n- [ ] $repo/discussions/4",
            HtmlParseOptions(
                pageUrl = "$repo/issues/3",
                references = mapOf(
                    "owner/repo#1" to GithubReferenceSnapshot("Prepare release", GithubReferenceState.PR_MERGED),
                    "owner/repo#2" to GithubReferenceSnapshot("Review changes", GithubReferenceState.ISSUE_OPEN),
                    "owner/repo#4" to GithubReferenceSnapshot("User feedback", GithubReferenceState.DISCUSSION_OPEN),
                ),
            ),
        )
        val links = mutableListOf<String>()
        val edits = mutableListOf<Pair<Int, Boolean>>()
        val actions = NativeHtmlActions(
            onOpenLink = links::add,
            onTaskChanged = { position, checked -> edits.add(position to checked) },
        )
        ImageComposeScene(360, 120) {
            MarkdownDocument(document, style = style, actions = actions)
        }.use { scene ->
            scene.render().close()
            fun click(x: Float, y: Float) {
                scene.sendPointerEvent(PointerEventType.Press, Offset(x, y))
                scene.render().close()
                scene.sendPointerEvent(PointerEventType.Release, Offset(x, y))
                scene.render().close()
            }
            click(6f, 12f)
            click(6f, 40f)
            click(6f, 68f)
            click(70f, 12f)
            click(70f, 40f)
            click(6f, 96f)
            click(70f, 96f)
            assertEquals(listOf(2 to true), edits)
            assertEquals(listOf("$repo/pull/1", "$repo/issues/2", "$repo/discussions/4"), links)
        }
    }

    @Test
    fun customHeadingWorksInsideHostListAndReader() {
        val document = MarkdownParser.parse("# Demo\n\nBody")
        val custom = object : MarkdownExtension {
            @Composable
            override fun renderBlock(element: HtmlElement, style: HtmlStyles, modifier: Modifier): Boolean {
                if (element.role != NodeRole.Block.HEADING) return false
                Box(modifier.size(60.dp).background(Color.Magenta))
                return true
            }
        }
        for (hosted in listOf(false, true)) {
            ImageComposeScene(240, 180) {
                if (hosted) {
                    val blocks = rememberNativeHtmlBlocksState(document, style)
                    LazyColumn { markdown("reader", blocks, extensions = listOf(custom)) }
                } else {
                    LazyMarkdown(document, style = style, actions = NativeHtmlActions(), extensions = listOf(custom))
                }
            }.use { scene ->
                scene.render().use { image ->
                    Bitmap.makeFromImage(image).use { bitmap ->
                        assertEquals(0xffff00ff.toInt(), bitmap.getColor(20, 30))
                    }
                }
            }
        }
    }
}
