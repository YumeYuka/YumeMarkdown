/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.MonotonicFrameClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class NativeRenderingResourcesTest {
    private class Frames : MonotonicFrameClock {
        val times = Channel<Long>(Channel.UNLIMITED)
        var requests = 0

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            requests++
            return onFrame(times.receive() * 1_000_000L)
        }
    }

    @Test
    fun sharedClockStopsWithLastSubscriberAndExcludesIdleTime(): TestResult {
        val frames = Frames()
        return runTest(frames) {
            val clock = NativeSvgAnimationClock(this)
            yield()
            assertEquals(0, frames.requests)
            val first = clock.subscribe()
            val second = clock.subscribe()
            yield()
            assertEquals(1, frames.requests)
            frames.times.send(10)
            frames.times.send(26)
            yield()
            assertEquals(16L, clock.timeMillis)
            first.close()
            first.close()
            frames.times.send(42)
            yield()
            assertEquals(32L, clock.timeMillis)
            second.close()
            yield()
            assertFalse(coroutineContext[kotlinx.coroutines.Job]!!.children.any())
            val last = clock.subscribe()
            frames.times.send(3000)
            frames.times.send(3016)
            yield()
            assertEquals(48L, clock.timeMillis)
            last.close()
        }
    }

    @Test
    fun gridColorsStayCorrectThroughHoldsBoundariesSeeksAndWrap() {
        val svg = """
            <svg viewBox="0 0 20 10"><style>
            .cell{fill:black;animation:none 100ms linear infinite}
            .cell.pulse{animation-name:pulse}
            .cell.once{animation-name:once}
            @keyframes pulse{20%,80%{fill:black}30%,70%{fill:white}}
            @keyframes once{55%{fill:black}56%,100%{fill:white}}
            </style><rect class="cell pulse" width="10" height="10"/>
            <rect class="cell once" x="10" width="10" height="10"/></svg>
        """.trimIndent()
        val rects = assertNotNull(assertNotNull(sanitizeSvgDocument(svg)).rectAnimation).rects
        val timeline = GridColorTimeline(rects, recordedTrackCount = 1)
        val black = 0xff000000.toInt()
        val white = -1

        assertFalse(timeline.sample(.9f))
        assertEquals(black, timeline[0])
        assertEquals(white, timeline[1])
        assertFalse(timeline.sample(.1f))
        assertEquals(black, timeline[1])
        assertFalse(timeline.sample(.9f)) // Crossing the entire pulse leaves its recorded color intact.
        assertTrue(timeline.sample(.25f))
        assertTrue(timeline[0] != black && timeline[0] != white)
        assertFalse(timeline.sample(.25f))
        assertTrue(timeline.sample(.3f))
        assertEquals(white, timeline[0])
        assertFalse(timeline.sample(.55f))
        assertEquals(black, timeline[1])
        assertFalse(timeline.sample(.56f))
        assertEquals(white, timeline[1])
        assertTrue(timeline.sample(.75f))
        assertTrue(timeline[0] != black && timeline[0] != white)
        assertTrue(timeline.sample(.8f))
        assertEquals(black, timeline[0])
        assertTrue(timeline.sample(.7f))
        assertEquals(white, timeline[0])
        assertTrue(timeline.sample(0f))
        assertEquals(black, timeline[0])
        assertEquals(black, timeline[1])
    }

    @Test
    fun layoutCacheEvictsLeastRecentlyUsedFirst() {
        val cache = LayoutLru<Int>(3)
        repeat(3) { cache[it.toString()] = it }
        assertEquals(0, cache["0"])
        cache["3"] = 3
        assertNull(cache["1"])
        cache.trim(false)
        assertNull(cache["0"])
        assertNull(cache["2"])
        assertEquals(3, cache["3"])
        cache.trim(true)
        assertNull(cache["3"])
    }
}
