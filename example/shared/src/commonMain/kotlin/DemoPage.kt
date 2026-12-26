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
    | **Profile** and **SVG** | Explore a contribution calendar and animated graphics |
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
    # Harbor scan

    The survey boat sweeps the basin before it docks. This schematic shows the sweep and three fixed returns; it is not a live feed.

    <svg xmlns="http://www.w3.org/2000/svg" width="352" height="184" viewBox="0 0 352 184" aria-label="Radar sweep across three harbor markers">
      <rect width="352" height="184" rx="16" fill="#101d2b"/>
      <path d="M32 46V26H52 M300 26H320V46 M32 138V158H52 M300 158H320V138" fill="none" stroke="#365266" stroke-width="2"/>
      <g fill="none" stroke="#365266">
        <circle cx="176" cy="92" r="22"/>
        <circle cx="176" cy="92" r="44"/>
        <circle cx="176" cy="92" r="66"/>
        <path d="M110 92H242 M176 26V158" stroke-dasharray="3 4"/>
      </g>
      <g transform="rotate(0 176 92)">
        <animateTransform attributeName="transform" type="rotate" values="0 176 92;360 176 92" dur="6s" repeatCount="indefinite"/>
        <path d="M176 92L143 35A66 66 0 0 1 176 26Z" fill="#47d9b0" fill-opacity="0.24"/>
        <path d="M176 92V26" stroke="#47d9b0" stroke-width="2" stroke-linecap="round"/>
      </g>
      <circle cx="176" cy="92" r="3" fill="#47d9b0"/>
      <g fill="#ffce78">
        <circle cx="153" cy="57" r="4"/>
        <circle cx="223" cy="75" r="4"/>
        <circle cx="192" cy="130" r="4"/>
      </g>
      <circle cx="153" cy="57" r="5" fill="none" stroke="#ffce78">
        <animate attributeName="r" values="5;12;5" dur="3s" repeatCount="indefinite"/>
        <animate attributeName="stroke-opacity" values="0.8;0.1;0.8" dur="3s" repeatCount="indefinite"/>
      </circle>
    </svg>

    **Reading the scan:** the center marks the boat, the rings show relative distance, and the amber dots mark fixed returns. The drawing is self-contained and uses declarative animation instead of scripts.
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
