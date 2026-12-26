/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.yumeyuka.markdown.core.HtmlElement
import moe.yumeyuka.markdown.core.HtmlSemanticKind
import moe.yumeyuka.markdown.core.HtmlText

/** Read the scroll position only during drawing. Long lines never force recomposition. */
internal fun Modifier.markdownScrollIndicator(state: ScrollState, color: Color) = drawWithContent {
    drawContent()
    val max = state.maxValue
    if (max <= 0 || max == Int.MAX_VALUE || size.width <= 0f) return@drawWithContent
    val width =
        (size.width * size.width / (size.width + max))
            .coerceAtLeast(20.dp.toPx())
            .coerceAtMost(size.width)
    val fraction = state.value.toFloat() / max
    val start =
        (size.width - width) *
            if (layoutDirection == LayoutDirection.Rtl) 1 - fraction else fraction
    drawRoundRect(
        color.copy(alpha = .48f),
        Offset(start, size.height - 3.dp.toPx()),
        Size(width, 2.dp.toPx()),
        CornerRadius(1.dp.toPx()),
    )
}

private val languageClass =
    Regex("(?:highlight-source-|highlight-text-|language-|lang-)([a-zA-Z0-9_+#.-]{1,32})")

internal fun codeLanguage(element: HtmlElement, ancestors: List<Set<String>>): String? {
    when (element.semantic.kind) {
        HtmlSemanticKind.MERMAID -> return "Mermaid"
        HtmlSemanticKind.MATH -> return "LaTeX"
        else -> Unit
    }
    val code = element.children.filterIsInstance<HtmlElement>().firstOrNull { it.tag == "code" }
    val classes =
        sequenceOf(code?.classes().orEmpty(), element.classes()) +
            ancestors.asReversed().asSequence()
    return classes.flatten().firstNotNullOfOrNull {
        languageClass.matchEntire(it)?.groupValues?.get(1)
    }
}

@Composable
internal fun NativeHtmlCode(
    element: HtmlElement,
    context: NativeHtmlRenderContext,
    modifier: Modifier,
    source: String? = null,
) {
    val style = context.style
    val palette = style.palette
    val strings = style.strings
    val scroll =
        remember(context.layoutCache, element.key) {
            context.layoutCache.scrollState("code:${element.key}")
        }
    var wrapped by
        remember(context.layoutCache, element.key) { context.layoutCache.wrapCode(element.key) }
    val code =
        context.copy(
            textStyle = context.cssTypography.codeStyle(),
            inCode = true,
            wrapCode = wrapped,
        )
    val children =
        remember(element, source) {
            if (source == null) element.children else listOf(HtmlText("${element.key}.src", source))
        }
    val raw = remember(element, source) { (source ?: element.textContent()).trimEnd('\n') }
    val language =
        remember(element, context.ancestorClasses) {
            codeLanguage(element, context.ancestorClasses)
        }
    var copied by remember(element.key) { mutableIntStateOf(0) }
    LaunchedEffect(copied) {
        if (copied > 0) {
            delay(1600)
            copied = 0
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(style.spacing.codeRadius))
            .background(palette.codeBackground),
    ) {
        val scrolling =
            if (wrapped) Modifier
            else Modifier.markdownScrollIndicator(scroll, palette.textSecondary).horizontalScroll(scroll)
        Box(Modifier.weight(1f).then(scrolling)) {
            NativeHtmlText(
                children,
                code,
                Modifier.padding(style.spacing.codePadding),
                preserveWhitespace = true,
                codeLanguage = language,
            )
        }
        if (strings.copyCode.isNotBlank() && raw.isNotBlank()) {
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            DisableSelection {
                Row(
                    Modifier.padding(top = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (strings.wrapCode.isNotBlank())
                        CodeAction(
                            context,
                            "text-wrap",
                            if (wrapped) strings.unwrapCode else strings.wrapCode,
                            wrapped,
                        ) {
                            wrapped = !wrapped
                        }
                    CodeAction(
                        context,
                        if (copied > 0) "check" else "copy",
                        if (copied > 0) strings.copiedCode.ifBlank { strings.copyCode }
                        else strings.copyCode,
                        copied > 0,
                    ) {
                        scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            clipboard.setClipEntry(nativeHtmlCodeClipEntry(strings.copyCode, raw))
                            copied++
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeAction(
    context: NativeHtmlRenderContext,
    icon: String,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = context.style.palette
    val tint = if (active) palette.link else palette.textSecondary
    Box(
        Modifier.size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .semantics { contentDescription = label }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val slot = context.slots.icon
        if (slot != null)
            slot(
                NativeHtmlIconRequest(name = icon, tint = tint, size = 17.dp),
                Modifier.size(17.dp),
            )
        else NativeActionIcon(icon, tint, Modifier.size(17.dp))
    }
}

/** Do not depend on symbol fonts: Web's default typeface lacks most UI glyphs. */
@Composable
internal fun NativeActionIcon(name: String, tint: Color, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 16f
        fun line(x: Int, y: Int, x2: Int, y2: Int) {
            drawLine(tint, Offset(x * unit, y * unit), Offset(x2 * unit, y2 * unit), 1.5f * unit, StrokeCap.Round)
        }
        when (name) {
            "alert-note" -> {
                drawCircle(tint, 7 * unit, style = Stroke(1.5f * unit))
                drawCircle(tint, unit, Offset(8 * unit, 5 * unit))
                line(7, 8, 8, 8)
                line(8, 8, 8, 11)
                line(7, 11, 9, 11)
            }
            "alert-tip" -> {
                drawCircle(tint, 5 * unit, Offset(8 * unit, 6 * unit), style = Stroke(1.5f * unit))
                line(6, 11, 6, 12)
                line(10, 11, 10, 12)
                line(6, 14, 10, 14)
            }
            "alert-important" -> {
                drawRoundRect(tint, Offset(unit, unit), Size(14 * unit, 11 * unit),
                    CornerRadius(2 * unit), style = Stroke(1.5f * unit))
                line(4, 12, 4, 15)
                line(4, 15, 7, 12)
                line(8, 4, 8, 6)
                drawCircle(tint, unit, Offset(8 * unit, 9 * unit))
            }
            "alert-warning", "alert-caution" -> {
                if (name == "alert-warning") {
                    line(8, 1, 1, 14)
                    line(1, 14, 15, 14)
                    line(15, 14, 8, 1)
                    line(8, 6, 8, 9)
                } else {
                    line(5, 1, 11, 1)
                    line(11, 1, 15, 5)
                    line(15, 5, 15, 11)
                    line(15, 11, 11, 15)
                    line(11, 15, 5, 15)
                    line(5, 15, 1, 11)
                    line(1, 11, 1, 5)
                    line(1, 5, 5, 1)
                    line(8, 4, 8, 8)
                }
                drawCircle(tint, unit, Offset(8 * unit, 11.5f * unit))
            }
            "copy" -> {
                drawRoundRect(
                    tint, Offset(5 * unit, 5 * unit), Size(9 * unit, 10 * unit),
                    CornerRadius(unit), style = Stroke(unit * 1.4f),
                )
                line(2, 11, 2, 1)
                line(2, 1, 10, 1)
            }
            "check" -> {
                line(2, 8, 6, 12)
                line(6, 12, 14, 4)
            }
            "text-wrap" -> {
                line(2, 3, 14, 3)
                line(2, 7, 14, 7)
                line(14, 7, 14, 12)
                line(14, 12, 7, 12)
                line(7, 12, 9, 10)
                line(7, 12, 9, 14)
            }
            "disclosure-expanded" -> {
                line(4, 6, 8, 10)
                line(8, 10, 12, 6)
            }
            "disclosure-collapsed" -> {
                val rtl = layoutDirection == LayoutDirection.Rtl
                line(if (rtl) 10 else 6, 4, if (rtl) 6 else 10, 8)
                line(if (rtl) 10 else 6, 12, if (rtl) 6 else 10, 8)
            }
        }
    }
}
