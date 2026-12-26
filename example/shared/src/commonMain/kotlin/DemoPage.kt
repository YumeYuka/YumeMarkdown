/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import moe.yumeyuka.markdown.core.Document
import moe.yumeyuka.markdown.core.DocumentParser
import moe.yumeyuka.markdown.core.GithubReferenceSnapshot
import moe.yumeyuka.markdown.core.GithubReferenceState
import moe.yumeyuka.markdown.core.HtmlParseOptions

private val readmeOptions = HtmlParseOptions(
    repositoryRootUrl = "https://github.com/YumeYuka/YumeMarkdown",
    ref = "main",
    readme = true,
)

internal enum class DemoPage(
    val title: String,
    sourceContent: () -> String,
    val options: HtmlParseOptions = HtmlParseOptions(),
    val parser: DocumentParser = DocumentParser.Gfm,
    val canEditTasks: Boolean = false,
) {
    Overview("Overview", ::overviewSource),
    Syntax("Syntax", ::syntaxSource, readmeOptions),
    Images(
        "Images",
        ::imagesSource,
        readmeOptions.copy(pageUrl = "https://github.com/YumeYuka/YumeMarkdown/blob/main/docs/guide.md"),
    ),
    Discussion(
        "Discussion",
        ::discussionSource,
        options = HtmlParseOptions(
            pageUrl = "https://github.com/harbor-labs/tide-log/issues/42",
            viewerLogin = "mira-field",
        ),
        canEditTasks = true,
    ),
    References(
        "References",
        ::referencesSource,
        HtmlParseOptions(
            pageUrl = "https://github.com/octo-org/octo-repo/pull/16",
            viewerLogin = "YumeYuka",
            references = mapOf(
                "octo-org/octo-repo#739" to GithubReferenceSnapshot("Convert text into issues", GithubReferenceState.ISSUE_CLOSED),
                "octo-org/octo-repo#740" to GithubReferenceSnapshot("Keep issue state and checkboxes in sync", GithubReferenceState.ISSUE_OPEN),
                "octo-org/octo-repo#741" to GithubReferenceSnapshot("Prototype the editor", GithubReferenceState.PR_DRAFT),
                "octo-org/octo-repo#742" to GithubReferenceSnapshot("Add keyboard shortcuts", GithubReferenceState.PR_OPEN),
                "octo-org/octo-repo#743" to GithubReferenceSnapshot("Ship the new checklist", GithubReferenceState.PR_MERGED),
                "octo-org/tools#44" to GithubReferenceSnapshot("Replace the old exporter", GithubReferenceState.PR_CLOSED),
                "octo-org/octo-repo#745" to GithubReferenceSnapshot("Which shortcuts should we use?", GithubReferenceState.DISCUSSION_OPEN),
                "octo-org/octo-repo#746" to GithubReferenceSnapshot("How do I export a list?", GithubReferenceState.DISCUSSION_ANSWERED),
                "octo-org/octo-repo#747" to GithubReferenceSnapshot("Preview feedback", GithubReferenceState.DISCUSSION_CLOSED),
            ),
        ),
        canEditTasks = true,
    ),
    Code("Code", ::codeSource),
    Languages("Languages", ::languagesSource),
    Math("Math", ::mathSource),
    Diagrams("Diagrams", ::diagramsSource),
    Profile("Profile", ::profileSource),
    Svg("SVG", ::svgSource),
    Html("HTML", ::htmlSource, parser = DocumentParser.Html),
    LongRead("Long read", ::longReadSource),
    ;

    val source: String by lazy(sourceContent)

    fun taskHandler(document: Document, source: String, editSource: (String) -> Unit): ((Int, Boolean) -> Unit)? {
        // A source position identifies a task; only the host can grant permission to change it.
        if (!canEditTasks || document.taskMarkerOffsets.isEmpty()) return null
        return { position, checked ->
            val offset = document.taskMarkerOffsets[position]
            editSource(source.replaceRange(offset, offset + 1, if (checked) "x" else " "))
        }
    }
}

private fun overviewSource() = """
    # Writing on GitHub

    Edit the source to change a document. Each tab keeps its own draft.[^draft]

    > [!TIP]
    > Document checkboxes are read-only. Try **Discussion** (issue) or **References** (pull request) to check tasks in the preview.

    ## Read-only checklist

    - [x] Compare **bold**, *italic* and ~~deleted~~ text.
    - [ ] Switch to dark mode and back.
    - [ ] [Jump to the examples](#example-guide) and open the folded note.

    ## Example guide

    | Open | What to try |
    | :--- | :--- |
    | **Syntax** | Jump to a heading, a folded note or a footnote |
    | **Images** | Switch themes to change the picture |
    | **Discussion** | Edit a task and a color value |
    | **References** | Compare PR, issue and discussion states |
    | **Code** and **Languages** | Copy a block or change its language |
    | **Math** and **Diagrams** | Edit a formula or a Mermaid chart |
    | **Profile** and **SVG** | Explore a contribution calendar and animate a boat below Mount Fuji |
    | **HTML** and **Long read** | Expand a section or follow a table of contents |

    <details open>
    <summary>How to compare formats</summary>

    Choose **CommonMark** to see which features depend on GFM. Choose **HTML** for a raw fragment. Changing the parser leaves the source intact.

    </details>

    <details>
    <summary>Example: copy or wrap this Kotlin block</summary>

    ```kotlin
    import kotlin.math.roundToInt

    fun centimeters(meters: Double): Int = (meters * 100).roundToInt()
    ```

    </details>

    [Writing on GitHub](https://docs.github.com/en/get-started/writing-on-github) · [Back to the top](#writing-on-github)

    [^draft]: Reset restores the current example. Nothing you type is posted to GitHub.
""".trimIndent()

private fun syntaxSource() = """
    # GitHub Markdown

    [Text](#text) · [Headings](#headings) · [Breaks](#breaks) · [Lists](#lists) · [Tables](#tables) · [Alerts](#alerts) · [Links](#links) · [Notes](#notes)

    ## Text

    **Bold** or __bold__, *italic* or _italic_, ~deleted~ or ~~deleted~~, and <ins>underlined</ins>.

    **Bold with _nested emphasis_**, ***both at once*** and ~~**a bold correction**~~.

    Press <kbd>Ctrl</kbd> + <kbd>K</kbd> to link `inline code`.

    H<sub>2</sub>O · x<sup>2</sup> · ${'$'}\sqrt{a^2 + b^2}${'$'}

    Use \*literal stars\* or double backticks for `` `code` ``.

    ## Headings

    The page title is level one. This section uses level two.

    ### Level three
    #### Level four
    ##### Level five
    ###### Level six

    Setext heading
    --------------

    ## Breaks

    These source lines
    form a single paragraph in a README.

    Two trailing spaces${"  "}
    start a new line. A backslash works too:\
    this line ends with HTML.<br/>
    This is still the same paragraph.

    A blank line starts another paragraph. Compare a single newline in **Discussion**.

    > A quoted observation can include **Markdown**.
    >
    > > A reply can include another quote.

    ## Lists

    - Hyphen
    * Asterisk
    + Plus sign

    3. Review the change
       - [x] Check the preview
       - [ ] Verify the output
         - Light and dark themes
         - Narrow screens
    4. Publish the notes

    The next list starts at a three-digit number.

    100. A wider number needs more indentation.
         - A nested item
           - A second level

    ## Tables

    | Field | Unit | Value |
    | :---- | :---: | ----: |
    | **Level** | cm | 84 |
    | High \| low | cm | 93 |
    | `delta` | cm | ~~5~~ 4 |

    Outer pipes are optional:

    Destination | Format
    --- | ---
    [Jump to the notes](#notes) | *Link*
    Save | `Ctrl+S`

    ---

    ## Alerts

    > [!NOTE]
    > Context for the reader.

    > [!TIP]
    > Switch to CommonMark to compare the same document.

    > [!IMPORTANT]
    > Keep the original **units** with each sample.

    > [!WARNING]
    > A missing measurement is not zero.

    > [!CAUTION]
    > Overwriting the original file discards its history.

    ## Links

    [Jump to the second example](#example-1) · [Open a folded note](#field-note)

    [Usage guide][guide] · [License](/LICENSE) · <https://github.com/YumeYuka/YumeMarkdown>
    [Writing on GitHub](https://docs.github.com/en/get-started/writing-on-github "Official guide") · [README][] · [License file]

    [guide]: ./docs/guide.md "YumeMarkdown usage guide"
    [README]: ./README.md
    [License file]: /LICENSE

    ### Example

    Headings automatically become anchors. This one is `#example`.

    ### Example

    Duplicate headings get a suffix: `#example-1`.

    ## Notes

    A reading needs a reference point.[^station] The same note can be cited again.[^station]

    <details>
    <summary>Open the station notebook</summary>

    <a name="field-note"></a>
    **Station A** — readings start at the marked zero.

    - Confirm the reference point.
    - Record the time.

    </details>

    Shortcodes: `:copyright:` becomes :copyright:, `:wave:` becomes :wave: and `:+1:` becomes :+1:. Compare \:wave: with the unescaped version.

    <!-- This comment should not appear in the preview. -->

    [Back to the top](#github-markdown)

    [^station]: Use the same reference for every measurement.${"  "}
        Record the station identifier on the next line.

        A second paragraph can contain *emphasis* and `code`.
""".trimIndent()

private fun discussionSource() = """
    # Issue 42: distinguish stale readings

    Thanks, @mira-field. The ferry crew confirmed that a delayed reading looks too much like a fresh one.
    The label change from #38 is ready to test at North Pier.

    ## Acceptance checklist

    - [x] Confirm the delay with the ferry crew.
    - [ ] Test the new labels at North Pier.
    - [ ] Check the offline state on the handheld display.

    | State | Proposed token | Companion label |
    | :--- | :--- | :--- |
    | Current | `#087F5B` | Current |
    | Delayed | `rgb(180, 83, 9)` | Waiting for a new reading |
    | Offline | `hsl(218, 18%, 48%)` | No signal |

    > [!NOTE]
    > Delayed means the last reading is still useful, but outside its expected reporting window.

    > [!IMPORTANT]
    > Keep the label next to the swatch. Color alone must not carry the status.

    > [!WARNING]
    > Do not show a missing value as zero: zero is a valid water level.

    Related: harbor-labs/station-kit#12 tracks the same wording on the handheld display. Leave `#38` as literal text when quoting a log entry.
""".trimIndent()

private fun codeSource() = """
    # Prevent a false low-water reading

    A field export may contain a water level of zero. It may also contain no reading at all. Preserve the difference all the way to the report.

    ## Format the latest sample

    ```kotlin
    data class Reading(val levelCm: Int?)

    fun displayLevel(reading: Reading): String =
        reading.levelCm?.let { "${'$'}it cm" } ?: "No reading"
    ```

    ## Review the export change

    ```diff
    diff --git a/Export.kt b/Export.kt
    --- a/Export.kt
    +++ b/Export.kt
    @@ -1,3 +1,3 @@
     fun exportLevel(reading: Reading): String {
    -    return (reading.levelCm ?: 0).toString()
    +    return reading.levelCm?.toString().orEmpty()
     }
    ```

    The report uses a human-readable label; the CSV uses an empty cell so downstream tools can still identify missing data.

    ## Document the behavior

    ````markdown
    ### Before publishing

    - [x] Keep **zero** and *missing* distinct.
    - [ ] Replace ~~unknown~~ with `No reading`.

    > See the [field guide](./docs/guide.md).

    ```json
    { "levelCm": null }
    ```
    ````

    ## Plain and indented code

    ```
    tide-log export --station north
    ```

    1. Keep the command inside a list item:

            tide-log check --station north

    ## Tilde fence

    ~~~shell
    printf '%s\n' "North Pier"
    ~~~
""".trimIndent()

private fun diagramsSource() = """
    # From gauge to shift report

    Two agreeing measurements are averaged. If they disagree by more than the station's tolerance, let the gauge settle and repeat the pair before publishing a height.

    ```math
    h = \frac{h_1 + h_2}{2}
    ```

    ## Check a pair of readings

    ```mermaid
    flowchart TD
      A[/Read twice/] --> B{Agree?}
      B -->|Yes| C[[Average]]
      B -->|No| D(Wait)
      D -. retry .-> A
      C == save ==> E[(Field log)]
    ```

    ## Station and archive

    ```mermaid
    flowchart LR
      subgraph pier [North Pier]
        S([Start]) --> G{{Gauge}} --> L[(Log)]
      end
      subgraph office [Archive]
        UI[Viewer] <--> API[[API]] -. sync .-> DB[(Store)]
      end
    ```

    Try changing `LR` to `RL`. The double arrow connects the viewer and the API in both directions.

    ## Parallel checks

    ```mermaid
    graph TD;
      A-->B;
      A-->C;
      B-->D;
      C-->D;
    ```

    ## Hand off the result

    ```mermaid
    sequenceDiagram
      participant A as Gauge
      participant B as Field log
      participant C as Shift lead
      A->>B: Record height
      B->>C: Share shift report
      C-->>B: Confirm receipt
    ```

    Until the handoff is confirmed, leave the entry marked as unreviewed.

    ## Compact graph syntax

    ```mermaid
    graph LR; A((Read)) --> B[Check]; B --> C(((Save)))
    ```

    ## Other GitHub diagram formats

    GitHub can display maps and 3D models. This renderer shows the following blocks as source, not interactive maps or models.

    ```geojson
    {"type":"Point","coordinates":[-122.4,37.8]}
    ```

    ```topojson
    {"type":"Topology","objects":{"pier":{"type":"Point","coordinates":[1,2]}},"arcs":[]}
    ```

    ```stl
    solid marker
      facet normal 0 0 1
        outer loop
          vertex 0 0 0
          vertex 1 0 0
          vertex 0 1 0
        endloop
      endfacet
    endsolid marker
    ```
""".trimIndent()

private fun svgSource() = """
    # Moonrise over Mount Fuji

    <svg xmlns="http://www.w3.org/2000/svg" width="800" height="460" viewBox="0 0 800 460" role="img" aria-label="A lantern-lit sailboat crossing the lake below Mount Fuji at moonrise">
      <defs>
        <linearGradient id="sky" x2="0%" y2="100%">
          <stop stop-color="#142449"/><stop offset=".47" stop-color="#526491"/>
          <stop offset=".78" stop-color="#ed9181"/><stop offset="1" stop-color="#ffdc9b"/>
        </linearGradient>
        <linearGradient id="lake" x2="0%" y2="100%">
          <stop stop-color="#fcb78e"/><stop offset=".24" stop-color="#9b8998"/>
          <stop offset=".6" stop-color="#38678a"/><stop offset="1" stop-color="#102e50"/>
        </linearGradient>
        <radialGradient id="glow">
          <stop stop-color="#ffd69d" stop-opacity=".8"/><stop offset="1" stop-color="#ff9676" stop-opacity="0"/>
        </radialGradient>
      </defs>
      <rect width="800" height="280" fill="url(#sky)"/>
      <path fill="#fff6d2" d="M192 41h2v2h-2zM353 67h2v2h-2zM495 33h2v2h-2zM730 78h2v2h-2zM421 90h2v2h-2zM663 44h2v2h-2zM255 74l1-5 1 5 5 1-5 1-1 5-1-5-5-1z"/>
      <circle cx="599" cy="113" r="138" fill="url(#glow)"/>
      <circle cx="599" cy="113" r="54" fill="#fff1bf"/>
      <g fill="#ffd5b0" opacity=".62">
        <animateTransform attributeName="transform" type="translate" values="-14 0;14 0;-14 0" dur="24s" repeatCount="indefinite"/>
        <path d="M434 134h78q11-10 24-5 16-16 37 1l88 4-105 3zM539 146l72-3q28-11 49-2l94 5zM41 164l111-5q16-12 31-5l62 10z"/>
      </g>
      <path fill="#414d79" d="M0 245Q169 222 259 136l21-23 12 2 9-4 15 4 13-1Q414 207 619 256H0Z"/>
      <path fill="#b67583" d="M311 115l18-1Q414 207 619 256H507l-77-28 24 3-52-32 14 3-48-39 6 13-26-28 6 19z"/>
      <path fill="#ffdfc1" d="M213 175l46-39 21-23 12 2 9-4 15 4 13-1 30 30 31 24-33-17 6 11-33-26 6 17-22-23 3 11-14-14-16 24 3-16-34 32 13-22-30 24 10-15z"/>
      <path fill="#8a95b8" d="M213 175l46-39 21-23 12 2 9-4-10 13-20 15 7-10-10 8zM295 123l-6 12-33 32 16-23z"/>
      <path fill="#e7a193" opacity=".64" d="M0 211l174-6 50 5 103 4-198 3zM308 194l97-3 120 4-92 3z"/>
      <path fill="#56557b" d="M0 198l47 8 51 24 34-3 78 16 67-7 68 12 66-6 59 10 94-22 25 3 78-22 46 2 87-29v87H0Z"/>
      <path fill="#283e62" d="M0 212q75 8 137 37l62 2 45 9 47 3H0ZM800 205l-83 26-34-2-73 23-114 13h304z"/>
      <path fill="#112d49" d="M453 126q12-1 18 6 4-11 19-13-12 5-18 19-8-9-19-12M499 103q8 0 12 4 5-7 13-7l-13 12zM429 105q8 1 12 5 4-7 13-8l-13 12z"/>
      <path fill="url(#lake)" d="M0 263H800V460H0Z"/>
      <path fill="#37587c" opacity=".55" d="M29 266h502l-88 12 39 3-135 21 50 3-76 20-20 21-29-22-53-11 35-3-105-24 48-3z"/>
      <path fill="#ffe2aa" d="M524 268h153l-83 3zM555 278h109l-48 4zM502 290l144-4 48 4-96 2zM529 302l105-5 37 4-83 5zM551 315h119l-75 5zM515 326l124-4 59 5-85 3zM550 340l95-5 30 3-97 6zM522 357l148-6-25 5zM558 372l99-4-47 8zM540 395l111-7-18 6zM587 418l57-7-7 5z">
        <animate attributeName="opacity" values=".9;.48;.9" dur="5s" repeatCount="indefinite"/>
      </path>
      <path fill="none" stroke="#ffceb0" stroke-width="2" opacity=".65" d="M59 275h290m20 0h48m-323 22h74m28 0h70m69-9h131m234-7h82M37 319h144m91-8h83m-61 25h112m219-17h139m-95 44h77M90 374h185m37 25h104"/>
      <path fill="#132e48" d="M800 268H631l41-5 17-12 15 4 22-12 26 6 48-21Z"/>
      <path fill="#132e48" d="M693 248h37l-4 4h-3v11h-3v-11h-18v11h-3v-11h-3zM690 239q21 5 42 0l-3 5h-6v5h-3v-5h-18v5h-3v-5h-6z"/>
      <path fill="#14304b" opacity=".7" d="M370 360l209-1-43 9-115-2zM442 377l80-5 13 6-56 1zM467 388l52-4-12 8zM486 403h25l-4 6z"/>
      <g>
        <animateTransform attributeName="transform" type="rotate" values="-2 473 351;2 473 351;-2 473 351" dur="6s" repeatCount="indefinite"/>
        <path d="M486 346V184M387 341l98-147 77 143" stroke="#192d47" stroke-width="3" fill="none"/>
        <path fill="#ee674b" d="M486 186q-14-7-39 2l11 3-8 5 36-3z"/>
        <path fill="#ffdfac" d="M479 202q-70 52-67 120l67-11Z"/>
        <path fill="#f6a56e" d="M479 202q-32 61-25 113l25-4ZM493 220q52 50 55 102l-55-10Z"/>
        <path d="M477 225l-24 7m25 12-41 11m41 9-52 12m52 10-61 13m77-51 21 4m-21 18 35 7m-35 13 46 9" stroke="#ac5d50" stroke-width="2" fill="none"/>
        <path fill="#122942" d="M368 332q97 20 212-3l-36 26H402zM421 341l11-14h33l15 14z"/>
        <path d="M385 341q77 15 176-2" stroke="#da805d" fill="none" stroke-width="3"/>
        <circle cx="405" cy="327" r="23" fill="url(#glow)">
          <animate attributeName="r" values="23;32;23" dur="3s" repeatCount="indefinite"/>
        </circle>
        <rect x="401" y="321" width="8" height="12" rx="3" fill="#fff3b5"/>
      </g>
      <path d="M323 355h112m84 0h104m-273 11h48m109 11h72m-287 43h81m233 8h76" fill="none" stroke="#ffc497" stroke-width="3"/>
      <g fill="#0c2138">
        <path d="M0 460V393l40-9Q90 325 59 214L0 158V92l47 64-8-86 12 3 18 101q31-17 46-64l8-1q-7 42-42 82l14 52 67-43 46-6-3 10-43 6-64 48q10 73-30 133l59 9 42 26 71 11 38 23Z"/>
        <path d="M0 44q29-22 64 1 23-4 28 12 33-3 49 17l-52 3 9 6-80-4 10 6H0ZM65 118q19-21 40-19 14-20 49-6 28-6 49 11l-22 3 36 9-62 4 8 6zM113 197q13-17 45-15 18-21 43-13 20-1 29 11 21-3 44 16l-51-1 16 8-75 1zM0 271q21-16 49-9l-10 5 20 4-59 9zM800 391l-52 11-21 18-54 15-41 25h168z"/>
      </g>
    </svg>

    **Try it:** change `dur="6s"` to `dur="2s"` to make the boat rock faster. The clouds, moonlight and lantern each have their own rhythm.
""".trimIndent()

private fun htmlSource() = """
    <h1 id="shift-handoff">North Pier shift handoff</h1>
    <p>Evening crew: the gauge was checked at 18:10. <a href="#event-log">Jump to the event log</a> for the two outstanding observations.</p>

    <div class="markdown-alert markdown-alert-important">
      <p class="markdown-alert-title">Important</p>
      <p>Keep the pier and slip records separate. Their gauges use <strong>different zero marks</strong>.</p>
    </div>

    <details>
      <summary>Inspect the export command</summary>
      <pre><code><span class="pl-en">tide-log</span> export --station <span class="pl-s">"north-pier"</span> --format csv</code></pre>
      <p>In the terminal, use <kbd>Ctrl</kbd> + <kbd>C</kbd> to cancel an export that targets the wrong station.</p>
    </details>

    <h2 id="event-log">Event log</h2>
    <table>
      <thead><tr><th scope="col">Time</th><th scope="col">Observation</th></tr></thead>
      <tbody>
        <tr><td>18:20</td><td>Boat wake disturbed the gauge; reading discarded.</td></tr>
        <tr><td>18:25</td><td>Gauge settled. The depot still needs to confirm receipt.</td></tr>
      </tbody>
    </table>
    <p><a href="#shift-handoff">Back to the handoff</a></p>
""".trimIndent()

private fun longReadSource() = """
    # Harbor observer's field guide

    A station notebook is only useful if a second observer can work from it. This guide follows a reading from the first walk down the pier to the end-of-shift handoff. Use it with the local station card; the card controls the cadence and operating limits.

    ## Contents

    - [Choose a reference](#choose-a-reference)
    - [Open the station](#open-the-station)
    - [Read the gauge](#read-the-gauge)
    - [Handle an interrupted run](#handle-an-interrupted-run)
    - [Reconcile the notebook](#reconcile-the-notebook)
    - [Hand off the shift](#hand-off-the-shift)
    - [Pocket checklist](#pocket-checklist)

    ## Choose a reference

    Write the station name exactly as it appears on its card. A familiar nickname is fine in conversation, but a reading labeled “the old pier” cannot be matched reliably to a station once the notebooks leave the harbor.

    Find the mark that establishes the local zero. It is not necessarily the lowest visible number on the gauge. The published station card includes a description of the mark and how to recognize it from the usual observation point. Record the edition of the card so a later reader can retrieve the same description.

    > One height, one station, one reference. If any of the three is unknown, leave the reading provisional.

    A reading above one station's zero is not directly comparable with the same number above another station's zero. Keep the station name with copied values, even when a summary table looks redundant.

    ## Open the station

    Observe the site before opening the notebook. A maintenance crew may have moved the temporary marker, or a moored boat may hide the lower half of the scale. The opening entry should describe anything that changes how a later reading is interpreted, not just whether the gauge is visible.

    1. Verify the station and reference against the card.
    2. Record the observer, local date, time zone, and start time.
    3. Compare the device clock with the station clock and note any difference.
    4. Record the planned cadence and the observation position.

    | Entry | Example | Why it matters |
    | :--- | :--- | :--- |
    | Station | North Pier | Identifies the gauge and reference |
    | Time | 08:10, UTC+01:00 | Lines up records from different clocks |
    | Position | Upper landing | Explains how the scale was viewed |
    | Condition | Ferry wake on arrival | Explains a delayed first reading |

    Starting late is not the same as finding missing data. Record when you arrived and when the first usable observation was made. An empty slot before you arrived should not suggest there was an equipment failure.

    ## Read the gauge

    Look at the scale from the observation position on the card. Do not move toward the edge to improve your view; if a number cannot be read from the designated position, note the obstruction instead. When wind or a wake disturbs the surface, use the station's settling interval before trying again.

    ### Record without rounding twice

    Keep the observed value at the precision the gauge supports. Convert units once for the final report and keep the original in the notebook. A value copied from a rounded report should not silently replace the original measurement.

    ### Make uncertainty visible

    Distinguish what you saw from what you inferred. “Surface crossed the 84 cm mark twice within the interval” is an observation. “A ferry wake probably caused it” is an interpretation. Both can be helpful, but only the first can be checked against another observer's record without sharing the same assumption.

    [Back to contents](#contents)

    ## Handle an interrupted run

    When the scale is obscured for a scheduled reading, log a gap at the scheduled time and describe what prevented the reading. Resume at the next usable observation; do not infer the missing measurement from adjacent heights. If a report includes an estimate, label it distinctly and keep the gap in the original record.

    > [!CAUTION]
    > Zero means the water was at the reference mark. It never means that the gauge could not be read.

    A long interruption deserves a start and end time, rather than a row of identical comments. Link each affected slot to the same incident note. Give the next shift a concrete way to check whether the obstruction is still present, such as “look for the work barge between the marker and the landing.”

    ## Reconcile the notebook

    Compare the report with the original in chronological order. Check the edges first: the opening observation, each missing interval, and the last confirmed reading. Small transcription errors tend to hide where a date, unit, or recording mode changes.

    If a correction is necessary, record the original value, the corrected value, and why it was changed. If two observers disagree and neither record can be ruled out, retain both observations and flag the discrepancy for review. Do not average conflicting entries merely to make the report look complete.

    <details><summary>Example correction</summary><p>09:30: the report showed 48 cm. The notebook and the second observer both record 84 cm. Corrected the report to 84 cm; the copied digits had been transposed.</p></details>

    ## Hand off the shift

    A shift handoff is a short brief, not a retelling of the notebook. Start with the last confirmed reading and its time. Follow with the state of the gauge, unresolved gaps, and the next planned check. Tell the incoming observer what would change the plan.

    > North Pier last confirmed 84 cm at 09:30. The 09:35 entry is missing because the scale was obscured. The view is clear again. Check the gauge at 09:40 before resuming the normal cadence.

    Ask the incoming observer to confirm receipt and read back the next action. Keep the notebook with the original observer until that acknowledgment is recorded. If no one is available, record who was notified and when; never mark a handoff complete on the strength of a message sent but not read.

    ## Pocket checklist

    - [ ] Station, reference, and clock noted.
    - [ ] Last confirmed observation identifiable in the original notebook.
    - [ ] Gaps explained without inventing values.
    - [ ] Next check named and acknowledged.

    To review the procedure, [return to the contents](#contents). To start a new log, [go back to the field guide heading](#harbor-observers-field-guide).
""".trimIndent()
