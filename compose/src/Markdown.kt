/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.yumeyuka.markdown.core.Document
import moe.yumeyuka.markdown.core.DocumentParser
import moe.yumeyuka.markdown.core.HtmlParseException
import moe.yumeyuka.markdown.core.HtmlParseOptions

sealed interface MarkdownState {
    data object Loading : MarkdownState
    data class Ready(val document: Document) : MarkdownState
    data class Failed(val issue: HtmlRenderIssue) : MarkdownState
}

/** A new source invalidates the previous result immediately, even if the old parse is still running. */
@Composable
fun rememberMarkdownDocument(
    content: String,
    parser: DocumentParser = DocumentParser.Gfm,
    options: HtmlParseOptions = HtmlParseOptions(),
): MarkdownState = key(content, parser, options) {
    val result by produceState<MarkdownState>(MarkdownState.Loading) {
        value = withContext(Dispatchers.Default) {
            try {
                MarkdownState.Ready(parser.parse(content, options))
            } catch (error: HtmlParseException) {
                MarkdownState.Failed(
                    HtmlRenderIssue(
                        nodeKey = "document",
                        code = "PARSE_FAILED",
                        message = error.message.orEmpty(),
                        severity = HtmlIssueSeverity.FATAL,
                        scope = HtmlIssueScope.DOCUMENT,
                    ),
                )
            }
        }
    }
    result
}

@Composable
private fun ParsedDocument(
    content: String,
    parser: DocumentParser,
    options: HtmlParseOptions,
    modifier: Modifier,
    style: HtmlStyles,
    actions: NativeHtmlActions,
    render: @Composable (Document) -> Unit,
) {
    when (val state = rememberMarkdownDocument(content, parser, options)) {
        MarkdownState.Loading -> Unit
        is MarkdownState.Ready -> render(state.document)
        is MarkdownState.Failed -> {
            val latestActions by rememberUpdatedState(actions)
            LaunchedEffect(state, content) { latestActions.onError?.invoke(state.issue) }
            BasicText(
                style.strings.renderingFailed.ifBlank { state.issue.message },
                modifier,
                style = style.bodyStyle(),
            )
        }
    }
}

/** Non-scrolling body. Use [LazyMarkdown] for an independently scrolling reader. */
@Composable
fun Markdown(
    content: String,
    modifier: Modifier = Modifier,
    style: HtmlStyles = MarkdownDefaults.style(),
    parser: DocumentParser = DocumentParser.Gfm,
    options: HtmlParseOptions = HtmlParseOptions(),
    actions: NativeHtmlActions = MarkdownDefaults.actions(),
    slots: NativeHtmlSlots = MarkdownDefaults.slots,
    extensions: List<MarkdownExtension> = MarkdownDefaults.extensions,
    scrollToAnchor: String? = null,
) {
    ParsedDocument(content, parser, options, modifier, style, actions) { document ->
        MarkdownDocument(document, modifier, style, actions, slots, extensions, scrollToAnchor)
    }
}

@Composable
fun Html(
    content: String,
    modifier: Modifier = Modifier,
    style: HtmlStyles = MarkdownDefaults.style(),
    options: HtmlParseOptions = HtmlParseOptions(),
    actions: NativeHtmlActions = MarkdownDefaults.actions(),
    slots: NativeHtmlSlots = MarkdownDefaults.slots,
    extensions: List<MarkdownExtension> = MarkdownDefaults.extensions,
    scrollToAnchor: String? = null,
) {
    Markdown(content, modifier, style, DocumentParser.Html, options, actions, slots, extensions, scrollToAnchor)
}

@Composable
fun MarkdownDocument(
    document: Document,
    modifier: Modifier = Modifier,
    style: HtmlStyles = MarkdownDefaults.style(),
    actions: NativeHtmlActions = MarkdownDefaults.actions(),
    slots: NativeHtmlSlots = MarkdownDefaults.slots,
    extensions: List<MarkdownExtension> = MarkdownDefaults.extensions,
    scrollToAnchor: String? = null,
    hostedSelection: Boolean = false,
) {
    CompositionLocalProvider(LocalMarkdownExtensions provides extensions) {
        NativeHtmlDocument(document, style, modifier, actions, slots, scrollToAnchor, hostedSelection = hostedSelection)
    }
}

@Composable
fun LazyMarkdown(
    content: String,
    modifier: Modifier = Modifier,
    style: HtmlStyles = MarkdownDefaults.style(),
    parser: DocumentParser = DocumentParser.Gfm,
    options: HtmlParseOptions = HtmlParseOptions(),
    actions: NativeHtmlActions = MarkdownDefaults.actions(),
    slots: NativeHtmlSlots = MarkdownDefaults.slots,
    extensions: List<MarkdownExtension> = MarkdownDefaults.extensions,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    scrollToAnchor: String? = null,
    tools: (@Composable (NativeHtmlBlocksState) -> Unit)? = null,
) {
    ParsedDocument(content, parser, options, modifier, style, actions) { document ->
        LazyMarkdown(document, modifier, style, actions, slots, extensions, listState, contentPadding, scrollToAnchor, tools)
    }
}

@Composable
fun LazyMarkdown(
    document: Document,
    modifier: Modifier = Modifier,
    style: HtmlStyles = MarkdownDefaults.style(),
    actions: NativeHtmlActions = MarkdownDefaults.actions(),
    slots: NativeHtmlSlots = MarkdownDefaults.slots,
    extensions: List<MarkdownExtension> = MarkdownDefaults.extensions,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    scrollToAnchor: String? = null,
    tools: (@Composable (NativeHtmlBlocksState) -> Unit)? = null,
) {
    CompositionLocalProvider(LocalMarkdownExtensions provides extensions) {
        NativeHtmlViewport(
            document, style, modifier, actions, slots, contentPadding, scrollToAnchor,
            listState = listState, tools = tools,
        )
    }
}

/** Insert slices directly into a host list. Each document needs a distinct stable [key]. */
fun LazyListScope.markdown(
    key: String,
    state: NativeHtmlBlocksState,
    hostedSelection: Boolean = false,
    extensions: List<MarkdownExtension> = MarkdownDefaults.extensions,
) {
    items(
        count = state.slices.size,
        key = { "${key.length}:$key:${state.slices[it].key}" },
        contentType = state::contentType,
    ) { index ->
        CompositionLocalProvider(LocalMarkdownExtensions provides extensions) {
            NativeHtmlBlockItem(state, index, hostedSelection = hostedSelection)
        }
    }
}
