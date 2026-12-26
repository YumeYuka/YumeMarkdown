/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.yumeyuka.markdown.compose.LazyMarkdown
import moe.yumeyuka.markdown.compose.MarkdownDefaults
import moe.yumeyuka.markdown.core.DocumentParser
import moe.yumeyuka.markdown.material3.material3HtmlStyles

private val example = """
    # YumeMarkdown

    [Jump to diagrams](#diagrams) · **bold**, *italic*, ~~removed~~, `code` and <kbd>Ctrl</kbd>[^keys]

    > [!TIP]
    > Switch to **HTML** to compare the same alert.

    - [x] No server required
    - [ ] Edit this document

    | Input | Layout |
    | :--- | ---: |
    | Markdown | Shared |
    | HTML | Shared |

    ```kotlin
    fun greet(name: String) = "Hello, ${'$'}name!"
    ```

    ## Diagrams

    ```math
    \frac{a^2+b^2}{2}
    ```

    ```mermaid
    flowchart LR
    A[Parse] --> B[Layout]
    B --> C[Draw]
    ```

    <svg width="212" height="44" viewBox="0 0 212 44" aria-label="Animated circle">
      <rect width="212" height="44" rx="12" fill="#233449"/>
      <circle cx="22" cy="22" r="13" fill="#77dbbe">
        <animate attributeName="cx" values="22;190;22" dur="3s" repeatCount="indefinite"/>
      </circle>
    </svg>

    <details><summary>More</summary><p>Rendered by Compose, without a WebView.</p></details>

    [^keys]: Keyboard labels are preserved on every platform.
""".trimIndent()

@Composable
fun Sample() {
    var dark by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var material by remember { mutableStateOf(false) }
    var markdown by remember { mutableStateOf(example) }
    var html by remember {
        mutableStateOf(
            """
            <h1>HTML</h1>
            <div class="markdown-alert markdown-alert-tip">
              <p class="markdown-alert-title">Tip</p>
              <p>Switch to <strong>HTML</strong> to compare the same alert.</p>
            </div>
            <pre><code><span class="pl-k">fun</span> <span class="pl-en">greet</span>() = <span class="pl-s">"Hello!"</span></code></pre>
            <details><summary>More</summary>Native content</details>
            """.trimIndent(),
        )
    }
    var parser by remember { mutableStateOf(DocumentParser.Gfm) }
    val source = if (parser == DocumentParser.Html) html else markdown
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        val style = if (material) material3HtmlStyles() else MarkdownDefaults.style(dark)
        Surface(Modifier.fillMaxSize(), color = style.palette.background) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { edit = !edit }) { Text(if (edit) "Preview" else "Edit") }
                    TextButton(onClick = { parser = DocumentParser.Gfm }) { Text("GFM") }
                    TextButton(onClick = { parser = DocumentParser.CommonMark }) { Text("CommonMark") }
                    TextButton(onClick = { parser = DocumentParser.Html }) { Text("HTML") }
                    TextButton(onClick = { dark = !dark }) { Text(if (dark) "Light" else "Dark") }
                    TextButton(onClick = { material = !material }) { Text(if (material) "GitHub" else "Material 3") }
                }
                if (edit) {
                    OutlinedTextField(
                        value = source,
                        onValueChange = { if (parser == DocumentParser.Html) html = it else markdown = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    LazyMarkdown(source, style = style, parser = parser, contentPadding = PaddingValues(16.dp))
                }
            }
        }
    }
}
