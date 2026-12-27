/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.yumeyuka.markdown.compose.HtmlStyles
import moe.yumeyuka.markdown.compose.LazyMarkdown
import moe.yumeyuka.markdown.compose.MarkdownDefaults
import moe.yumeyuka.markdown.compose.MarkdownState
import moe.yumeyuka.markdown.compose.rememberMarkdownDocument
import moe.yumeyuka.markdown.core.DocumentParser

private val formats = linkedMapOf(
    "GFM" to DocumentParser.Gfm,
    "CommonMark" to DocumentParser.CommonMark,
    "HTML" to DocumentParser.Html,
)
private val formatNames = formats.keys.toList()
private val pageTitles = DemoPage.entries.map { it.title }

@Composable
fun Sample() {
    val systemDark = isSystemInDarkTheme()
    var dark by rememberSaveable { mutableStateOf(systemDark) }
    var underlineLinks by rememberSaveable { mutableStateOf(false) }
    var pageName by rememberSaveable { mutableStateOf(DemoPage.Overview.name) }
    val page = DemoPage.valueOf(pageName)
    val documents = rememberSaveableStateHolder()
    val defaults = MarkdownDefaults.style(dark)
    val style = remember(defaults, underlineLinks) {
        if (underlineLinks) defaults else defaults.copy(underlineLinks = false)
    }
    val colors = style.palette
    val scheme = remember(colors) {
        (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = colors.link,
            surface = colors.background,
            surfaceContainer = colors.codeBackground,
            onSurface = colors.textPrimary,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.border,
        )
    }
    val typography = sampleTypography(style.typography.bodyFontFamily)
    MaterialTheme(colorScheme = scheme, typography = typography) {
        Surface(color = colors.background, contentColor = colors.textPrimary) {
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                val wide = maxWidth >= 880.dp
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().background(style.palette.codeBackground).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "YumeMarkdown",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconToggleButton(
                            checked = underlineLinks,
                            onCheckedChange = { underlineLinks = it },
                            modifier = Modifier.semantics { contentDescription = "Underline links" },
                        ) {
                            Text("U", fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
                        }
                        DarkModeToggle(dark) { dark = it }
                    }
                    if (wide) {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            DemoPage.entries.forEach { item ->
                                val selected = item == page
                                TextButton(
                                    onClick = { pageName = item.name },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) {
                                    Text(
                                        item.title,
                                        color = if (selected) style.palette.link else style.palette.textSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = style.palette.border)
                    }
                    documents.SaveableStateProvider(pageName) {
                        Playground(page, style, wide, onPage = { pageName = it.name })
                    }
                }
            }
        }
    }
}

@Composable
private fun sampleTypography(body: FontFamily): Typography {
    val theme = MaterialTheme.typography
    if (body == FontFamily.Default) return theme
    return remember(theme, body) {
        theme.copy(
            titleMedium = theme.titleMedium.copy(fontFamily = body),
            labelLarge = theme.labelLarge.copy(fontFamily = body),
            labelMedium = theme.labelMedium.copy(fontFamily = body),
            bodyLarge = theme.bodyLarge.copy(fontFamily = body),
            bodySmall = theme.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        )
    }
}

@Composable
private fun Playground(page: DemoPage, style: HtmlStyles, wide: Boolean, onPage: (DemoPage) -> Unit) {
    val initialFormat = formats.entries.first { it.value == page.parser }.key
    var format by rememberSaveable { mutableStateOf(initialFormat) }
    // Only persist edits. In particular, don't put the generated long document in saved state.
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var split by rememberSaveable { mutableStateOf(page != DemoPage.LongRead) }
    val showSource = if (wide) split else showEditor
    val source = draft ?: page.source
    val listState = rememberLazyListState()
    val editSource: (String) -> Unit = { draft = it.takeUnless { value -> value == page.source } }
    val colors = style.palette
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!wide) {
                Picker("Example", page.title, pageTitles) { title ->
                    onPage(DemoPage.entries.first { it.title == title })
                }
            }
            Picker("Parser", format, formatNames) { format = it }
            TextButton(onClick = { if (wide) split = !split else showEditor = !showEditor }) {
                Text(when {
                    !showSource -> "Source"
                    wide -> "Hide source"
                    else -> "Preview"
                })
            }
        }
        HorizontalDivider(color = colors.border)
        Row(Modifier.fillMaxSize()) {
            if (showSource) {
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Source · ${source.length} chars",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                        )
                        TextButton(
                            enabled = draft != null || format != initialFormat,
                            onClick = { draft = null; format = initialFormat },
                        ) { Text("Reset") }
                    }
                    OutlinedTextField(
                        value = source,
                        onValueChange = editSource,
                        modifier = Modifier.fillMaxSize().padding(bottom = 12.dp)
                            .semantics { contentDescription = "Document source" },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = style.typography.codeFontFamily),
                    )
                }
                if (wide) VerticalDivider(color = colors.border)
            }
            if (!showSource || wide) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    if (source.isBlank()) {
                        Text("The document is empty. Edit the source to add content.", Modifier.padding(24.dp))
                    } else {
                        when (val state = rememberMarkdownDocument(source, formats.getValue(format), page.options)) {
                            MarkdownState.Loading -> Unit
                            is MarkdownState.Failed -> Text(style.strings.renderingFailed, Modifier.padding(24.dp))
                            is MarkdownState.Ready -> {
                                val document = state.document
                                val actions = MarkdownDefaults.actions()
                                val onTaskChanged = page.taskHandler(document, source, editSource)
                                LazyMarkdown(
                                    document = document,
                                    style = style,
                                    slots = demoSlots,
                                    actions = if (onTaskChanged == null) actions else actions.copy(onTaskChanged = onTaskChanged),
                                    modifier = Modifier.widthIn(max = 920.dp),
                                    listState = listState,
                                    contentPadding = PaddingValues(if (wide) 24.dp else 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Picker(label: String, current: String, choices: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = "$label: $current" },
            contentPadding = PaddingValues(horizontal = 6.dp),
        ) {
            Text(current, maxLines = 1)
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.padding(start = 5.dp).size(10.dp)) {
                val bottom = Offset(center.x, size.height * 0.7f)
                drawLine(color, Offset(0f, size.height * 0.3f), bottom, 1.5.dp.toPx(), StrokeCap.Round)
                drawLine(color, bottom, Offset(size.width, size.height * 0.3f), 1.5.dp.toPx(), StrokeCap.Round)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice, fontWeight = if (current == choice) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { expanded = false; onSelect(choice) },
                )
            }
        }
    }
}

@Composable
private fun DarkModeToggle(dark: Boolean, onChange: (Boolean) -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    IconToggleButton(
        checked = dark,
        onCheckedChange = onChange,
        modifier = Modifier.semantics { contentDescription = "Dark mode" },
    ) {
        Canvas(Modifier.size(18.dp)) {
            drawCircle(color, style = Stroke(1.5.dp.toPx()))
            drawArc(color, if (dark) 90f else -90f, 180f, useCenter = true)
        }
    }
}
