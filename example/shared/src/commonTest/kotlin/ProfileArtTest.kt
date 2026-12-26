/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import moe.yumeyuka.markdown.core.DocumentParser
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.HtmlNode
import moe.yumeyuka.markdown.core.HtmlParseOptions

class ProfileArtTest {
    @Test
    fun calendarTilesCoverTheSampleYearAndMatchTheTextSummary() {
        val document = DocumentParser.Gfm.parse(profileSource(), HtmlParseOptions())
        val calendar = assertNotNull(document.children.findCalendar())
        val tracks = calendar.children.filterIsInstance<HtmlElement>().filter {
            it.tag == "path" && it.attr("stroke-linecap") == "square"
        }
        assertEquals(5, tracks.size)
        val tileCommand = Regex("M(\\d+) (\\d+)v1")
        val tiles = tracks.flatMapIndexed { level, path ->
            tileCommand.findAll(assertNotNull(path.attr("d"))).map {
                val (x, y) = it.destructured
                Triple(x.toInt(), y.toInt(), level)
            }.toList()
        }.sortedWith(compareBy({ it.first }, { it.second }))
        assertEquals(365, tiles.size)

        val weeks = tiles.groupBy { it.first }
        assertEquals(53, weeks.size)
        for ((week, days) in weeks.values.withIndex()) {
            val rows = when (week) {
                0 -> 3..6 // January 1 fell on a Thursday.
                52 -> 0..3 // December 31 fell on a Thursday.
                else -> 0..6
            }
            assertEquals(rows.map { 112 + it * 14 }, days.map { it.second }, "week ${week + 1}")
        }
        val monthGaps = weeks.keys.zipWithNext().mapIndexedNotNull { index, (before, after) ->
            (index + 1).takeIf { after - before > 10 }
        }
        assertEquals(listOf(4, 8, 13, 17, 22, 26, 30, 35, 39, 43, 48), monthGaps)

        val active = tiles.count { it.third > 0 }
        var streak = 0
        var longest = 0
        for ((_, _, level) in tiles) {
            streak = if (level == 0) 0 else streak + 1
            longest = maxOf(longest, streak)
        }
        assertTrue("$active active days" in document.plainText)
        assertTrue("$longest-day longest streak" in document.plainText)
    }

    private fun List<HtmlNode>.findCalendar(): HtmlElement? {
        for (child in filterIsInstance<HtmlElement>()) {
            if (child.tag == "svg" && child.attr("id") == "profile-calendar") return child
            child.children.findCalendar()?.let { return it }
        }
        return null
    }
}
