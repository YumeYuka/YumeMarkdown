/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import kotlin.random.Random

private const val profileYear = 2026
private const val daysInYear = 365
private const val firstWeekday = 3 // January 1, 2026 was a Thursday in the Monday-first grid.
private const val cardWidth = 640
private const val cardBackground = "#101B2B"
private const val brightInk = "#E4FFF5"
private const val softInk = "#A0BECC"
private const val accentInk = "#8AFFCA"

private val months = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
private val monthStarts = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
private val activityColors = listOf("#2B3C52", "#1B6265", "#259B82", "#54DCA8", "#AEFFCB")

internal fun profileSource(): String {
    val random = Random(profileYear)
    // Baseline shifts plus release bursts give the fictional year texture instead of uniform noise.
    val intensity = intArrayOf(3, 4, 6, 3, 4, 2, 6, 8, 4, 2, 7, 4)
    val daily = IntArray(daysInYear)
    val weekly = IntArray(weekOf(daysInYear - 1) + 1)
    var month = 0
    var runningStreak = 0
    var recordStreak = 0
    for (day in daily.indices) {
        if (month < monthStarts.lastIndex && day == monthStarts[month + 1]) month++
        val weekend = (day + firstWeekday) % 7 >= 5
        val release = day in 94..102 || day in 234..244 || day in 315..323
        val count = (intensity[month] + random.nextInt(-6, 4) - (if (weekend) 3 else 0) +
            (if (release) 4 else 0)).coerceAtLeast(0)
        daily[day] = count
        weekly[weekOf(day)] += count
        runningStreak = if (count == 0) 0 else runningStreak + 1
        recordStreak = maxOf(recordStreak, runningStreak)
    }
    val peak = weekly.indices.maxBy { weekly[it] }
    val peakStart = (peak * 7 - firstWeekday).coerceAtLeast(0)
    val peakMonth = monthStarts.indexOfLast { it <= peakStart }
    val peakDate = "${months[peakMonth].lowercase().replaceFirstChar { it.uppercaseChar() }} ${peakStart - monthStarts[peakMonth] + 1}"

    return buildString {
        appendLine("# Hi, I'm Mira Field")
        appendLine()
        appendLine("I turn Markdown into native pages and sketch coastal landscapes in SVG.")
        appendLine()
        appendLine("[GitHub Community](https://github.com/orgs/community/discussions) · " +
            "[Kotlin Community](https://kotlinlang.org/community/) · [Featured projects](#featured-projects)")
        appendLine()
        appendLine("![Mira Field's GitHub stats and language mix]($profileCardUrl)")
        appendLine()
        appendLine("*Fictional profile · Offline sample data · [GitHub Card](https://github.com/ShiinaSaku/Github-Card)*")
        appendLine()
        appendStack()
        appendLine()
        appendLine("## A year in code")
        appendLine()
        appendCalendar(daily)
        appendLine()
        appendLine("**${daily.sum()} contributions** · **${daily.count { it > 0 }} active days** · **$recordStreak-day longest streak**")
        appendLine()
        appendLine("## Weekly pulse")
        appendLine()
        appendPulse(weekly, peak)
        appendLine()
        appendLine("Peak week: **${weekly[peak]} contributions** starting **$peakDate**. Weeks run Monday to Sunday.")
        appendLine()
        appendLine("## Featured projects")
        appendLine()
        appendProject("YumeYuka/YumeMarkdown", "YUMEMARKDOWN", "KOTLIN", "#BB9EFF", "Native Markdown for Compose Multiplatform")
        appendLine()
        appendProject("ShiinaSaku/Github-Card", "GITHUB CARD", "TYPESCRIPT", "#6AC4FF", "The SVG generator behind my profile card")
    }
}

private fun StringBuilder.appendStack() {
    appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="640" height="48" viewBox="0 0 640 48" aria-label="Tools: Kotlin, Compose, Swift and Git">""")
    fun badge(x: Int, name: String, color: String, icon: String) {
        appendLine("""<g transform="translate($x 0)"><rect width="151" height="48" rx="12" fill="$cardBackground"/>""")
        appendLine("""<g transform="translate(15 12)" fill="$color">$icon</g>""")
        appendLabel(name, 52, 18, 2.05, brightInk)
        appendLine("</g>")
    }
    badge(0, "KOTLIN", "#BB9EFF", """<path d="M0 0H24L12 12 24 24H0Z"/>""")
    badge(163, "COMPOSE", accentInk, """<path d="M12 0L23 6V18L12 24 1 18V6Z M12 5L6 9V15L12 19 18 15V9Z" fill-rule="evenodd"/>""")
    badge(326, "SWIFT", "#FF967B", """<path d="M1 4Q7 10 14 13L4 1 17 11Q19 7 16 1 25 8 22 17L24 23Q20 19 16 21 7 24 0 15 7 19 13 16Z"/>""")
    badge(489, "GIT", "#FF8569", """<path d="M12 0L24 12 12 24 0 12Z"/><path d="M7 5L18 16M12 10V18" stroke="$cardBackground" stroke-width="2.5"/>""")
    appendLine("</svg>")
}

private fun StringBuilder.appendProject(repo: String, title: String, language: String, accent: String, description: String) {
    append("""<a href="https://github.com/$repo">""")
    appendCard(language.lowercase(), 86, "$repo: $description ($language)")
    appendLine("""<path d="M25 28h24v30H25q-5 0-5-5V33q0-5 5-5M20 53q0-5 5-5h24" fill="none" stroke="$accent" stroke-width="2.5"/>""")
    appendLine("""<path d="M32 28v12l4-3 4 3V28Z" fill="$accent"/>""")
    appendLabel(title, 70, 22, 3.15, brightInk)
    appendLabel(language, 71, 55, 1.85, accent)
    appendLine("""<path d="M431 85l57-47 30 26 42-44 69 65Z" fill="$accent" opacity=".13"/>""")
    appendLine("""<circle cx="520" cy="30" r="11" fill="$accent" opacity=".65"/>""")
    appendLine("""<path d="M592 42l19-19m-17 0h17v17" stroke="$brightInk" stroke-width="3" fill="none"/>""")
    appendLine("</svg></a>")
    appendLine()
    appendLine("[$repo](https://github.com/$repo) · $description.")
}

private fun weekOf(day: Int) = (day + firstWeekday) / 7

private fun StringBuilder.appendCalendar(daily: IntArray) {
    // Month markers sit at the column containing the first of each month.
    val monthWeeks = IntArray(monthStarts.size) { weekOf(monthStarts[it]) }
    fun columnX(week: Int) = 61 + 10 * week + 3 * monthWeeks.indexOfLast { it <= week }

    appendCard("calendar", 255, "Year-long contribution heatmap for $profileYear. Brighter green tiles represent more daily activity.")
    appendLine("""<path d="M22 71H618M22 213H618" fill="none" stroke="#385064"/>""")
    appendLine("""<path d="M453 54h28l19-19h25m-142 17h38l14-14h35m-12-11h38l10-10h19" fill="none" stroke="#316657" stroke-width="1.5"/>""")
    appendLine("""<path d="M384 52h1m72-25h1m67 8h1m-1-18h1" stroke="#63CDA9" stroke-width="4" stroke-linecap="round"/>""")
    appendLine("""<circle cx="28" cy="24" r="4" fill="$accentInk"/>""")
    appendLabel("OFFLINE SAMPLE", 39, 19, 1.7, accentInk)
    appendLabel("CONTRIBUTIONS", 24, 38, 3.7, brightInk)
    appendLabel(profileYear.toString(), 536, 23, 3.5, brightInk)
    for (month in months.indices) {
        appendLabel(months[month], columnX(monthWeeks[month]) - 3, 86, 1.95, softInk)
    }
    for ((index, label) in listOf("MON", "WED", "FRI", "SUN").withIndex()) {
        appendLabel(label, 18, 107 + index * 28, 2.05, softInk)
    }

    val paths = Array(activityColors.size) { StringBuilder() }
    for ((day, count) in daily.withIndex()) {
        val level = when (count) {
            0 -> 0
            in 1..2 -> 1
            in 3..4 -> 2
            in 5..7 -> 3
            else -> 4
        }
        val x = columnX(weekOf(day))
        val y = 112 + ((day + firstWeekday) % 7) * 14
        paths[level].append("M").append(x).append(' ').append(y).append("v1")
    }
    activityColors.forEachIndexed { level, color ->
        // A short line with square caps forms one tile. Wrap long paths for the source editor.
        append("""<path fill="none" stroke="$color" stroke-width="8" stroke-linecap="square" d=""").append('"')
        val path = paths[level]
        var start = 0
        for (index in 1 until path.length) {
            if (path[index] == 'M' && index - start >= 96) {
                append(path, start, index)
                appendLine()
                start = index
            }
        }
        append(path, start, path.length)
        appendLine("\"/>")
        appendLine("""<rect x="${492 + level * 15}" y="225" width="12" height="12" rx="2" fill="$color"/>""")
    }
    appendLabel("DAILY ACTIVITY", 23, 225, 2.0, softInk)
    appendLabel("LESS", 441, 225, 2.0, softInk)
    appendLabel("MORE", 572, 225, 2.0, softInk)
    appendLine("</svg>")
}

private fun StringBuilder.appendPulse(weekly: IntArray, peak: Int) {
    val peakCount = weekly[peak]
    val baseline = 168
    fun x(week: Int) = 26 + 588 * week / weekly.lastIndex
    fun y(week: Int) = baseline - 87 * weekly[week] / peakCount
    val line = buildString {
        append('M')
        for (week in weekly.indices) {
            if (week != 0) append('L')
            append(x(week)).append(' ').append(y(week))
        }
    }
    val peakX = x(peak)
    val peakY = y(peak)
    appendCard("pulse", 207, "Weekly activity sparkline for $profileYear with the busiest week highlighted at $peakCount contributions.")
    appendLine("""<defs><linearGradient id="profile-pulse" x1="0%" y1="0%" x2="0%" y2="100%">""")
    appendLine("""<stop offset="0" stop-color="#53E6AF" stop-opacity=".55"/><stop offset="1" stop-color="#53E6AF" stop-opacity=".04"/>""")
    appendLine("</linearGradient></defs>")
    appendLine("""<path d="M26 80H614M26 109H614M26 139H614M26 168H614" fill="none" stroke="#385064"/>""")
    appendLine("""<path d="${line}V${baseline}H${x(0)}Z" fill="url(#profile-pulse)"/>""")
    appendLine("""<path d="M$peakX $peakY V$baseline" fill="none" stroke="#6DC6AC" stroke-dasharray="3 4"/>""")
    appendLine("""<path d="$line" fill="none" stroke="#76F2C1" stroke-width="2.8" stroke-linejoin="round"/>""")
    appendLine("""<circle cx="$peakX" cy="$peakY" r="11" fill="#86FFC7" opacity=".22"/>""")
    appendLine("""<circle cx="$peakX" cy="$peakY" r="5" fill="#D3FFDE" stroke="#163D3C" stroke-width="2"/>""")
    appendLine("""<rect x="503" y="22" width="111" height="38" rx="19" fill="#193E42" stroke="#397066"/>""")
    appendLine("""<path d="M516 41l4-4 4 4-4 4z" fill="$accentInk"/>""")
    appendLabel("WEEKLY PULSE", 26, 29, 3.6, brightInk)
    appendLabel("PEAK $peakCount", 532, 35, 1.85, accentInk)
    appendLabel("JAN", 26, 180, 1.9, softInk)
    appendLabel("DEC", 582, 180, 1.9, softInk)
    appendLine("</svg>")
}

private fun StringBuilder.appendCard(card: String, height: Int, label: String) {
    val panel = "profile-$card-panel"
    appendLine("""<svg xmlns="http://www.w3.org/2000/svg" id="profile-$card" width="$cardWidth" height="$height" viewBox="0 0 $cardWidth $height" role="img" aria-label="$label">""")
    appendLine("""<defs><linearGradient id="$panel" x1="0%" y1="0%" x2="100%" y2="100%">""")
    appendLine("""<stop offset="0" stop-color="#122C39"/><stop offset=".66" stop-color="$cardBackground"/><stop offset="1" stop-color="#18233A"/>""")
    appendLine("</linearGradient></defs>")
    appendLine("""<rect x="1" y="1" width="${cardWidth - 2}" height="${height - 2}" rx="18" fill="url(#$panel)" stroke="#405867" stroke-width="2"/>""")
}

// Draw compact instrument labels as geometry so the cards need no SVG font on any backend.
// Each pair is one point on a 4-by-6 grid; spaces lift the pen.
private val labelGlyphs = mapOf(
    'A' to "06 02 20 42 46  04 44", 'B' to "06 00 30 41 42 33 03  33 44 45 36 06",
    'C' to "40 10 01 05 16 46", 'D' to "00 30 42 44 36 06 00", 'E' to "40 00 06 46  03 33",
    'F' to "06 00 40  03 33", 'G' to "40 10 01 05 16 46 43 23", 'I' to "00 40  20 26  06 46",
    'H' to "00 06  03 43  40 46",
    'J' to "40 45 36 16 05 04", 'K' to "00 06  40 03 46", 'L' to "00 06 46",
    'M' to "06 00 23 40 46", 'N' to "06 00 46 40", 'O' to "10 30 41 45 36 16 05 01 10",
    'P' to "06 00 30 41 42 33 03", 'R' to "06 00 30 41 42 33 03  23 46", 'S' to "40 10 01 02 13 33 44 45 36 06",
    'T' to "00 40  20 26", 'U' to "00 05 16 36 45 40", 'V' to "00 04 26 44 40",
    'W' to "00 06 23 46 40", 'Y' to "00 23 40  23 26",
    '0' to "10 30 41 45 36 16 05 01 10", '1' to "01 20 26  06 46", '2' to "01 10 30 41 42 05 06 46",
    '3' to "00 40 23 43 45 36 06", '4' to "30 04 44  30 36", '5' to "40 00 03 33 44 45 36 06",
    '6' to "40 10 01 05 16 36 45 44 33 03", '7' to "00 40 42 16",
    '8' to "10 30 41 42 33 13 02 01 10  13 04 05 16 36 45 44 33", '9' to "06 36 45 41 30 10 01 02 13 43",
)

private fun StringBuilder.appendLabel(text: String, x: Int, y: Int, scale: Double, color: String) {
    append("""<path transform="translate($x $y) scale($scale)" fill="none" stroke="$color" stroke-width=".9" stroke-linecap="round" stroke-linejoin="round" d=""").append('"')
    for ((index, letter) in text.withIndex()) {
        if (letter == ' ') continue
        val glyph = labelGlyphs.getValue(letter)
        var point = 0
        var command = 'M'
        while (point < glyph.length) {
            append(command).append(index * 6 + glyph[point].digitToInt()).append(' ').append(glyph[point + 1])
            point += 3
            command = 'L'
            if (point < glyph.length && glyph[point] == ' ') {
                point++
                command = 'M'
            }
        }
    }
    appendLine("\"/>")
}
