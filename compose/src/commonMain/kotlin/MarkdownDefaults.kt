/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import moe.yumeyuka.markdown.core.GithubReferenceState

object MarkdownDefaults {
    val slots = NativeHtmlSlots()
    val extensions: List<MarkdownExtension> = listOf(SyntaxHighlighting)
    val strings = HtmlStrings(
        applySuggestion = "Apply suggestion",
        applyingSuggestion = "Applying suggestion",
        detailsExpand = "Show details",
        detailsCollapse = "Hide details",
        renderingFailed = "Could not display content",
        unsupportedContent = "Unsupported content",
        retry = "Retry",
        copyCode = "Copy",
        copiedCode = "Copied",
        referenceStates = mapOf(
            GithubReferenceState.ISSUE_OPEN to "Open issue",
            GithubReferenceState.ISSUE_CLOSED to "Closed issue",
            GithubReferenceState.ISSUE_NOT_PLANNED to "Issue closed as not planned",
            GithubReferenceState.PR_DRAFT to "Draft pull request",
            GithubReferenceState.PR_OPEN to "Open pull request",
            GithubReferenceState.PR_MERGED to "Merged pull request",
            GithubReferenceState.PR_CLOSED to "Pull request closed without merging",
            GithubReferenceState.DISCUSSION_OPEN to "Open discussion",
            GithubReferenceState.DISCUSSION_ANSWERED to "Answered discussion",
            GithubReferenceState.DISCUSSION_CLOSED to "Closed discussion",
        ),
    )

    @Composable
    fun actions(): NativeHtmlActions {
        val handler = LocalUriHandler.current
        return remember(handler) { NativeHtmlActions(onOpenLink = handler::openUri) }
    }

    @Composable
    fun style(dark: Boolean = isSystemInDarkTheme()): HtmlStyles {
        val typography = platformTypography(remember { HtmlTypography() })
        return remember(dark, typography) {
            HtmlStyles(githubPalette(dark), typography = typography, strings = strings)
        }
    }

    fun githubPalette(dark: Boolean): HtmlPalette = if (dark) darkPalette else lightPalette

    private val darkPalette by lazy { primerPalette(true) }
    private val lightPalette by lazy { primerPalette(false) }

    // GitHub Primer default light/dark and the prettylights selectors used in rendered HTML.
    private fun primerPalette(dark: Boolean): HtmlPalette {
        fun color(light: Long, night: Long) = Color(if (dark) night else light)
        val primary = color(0xff1f2328, 0xfff0f6fc)
        val muted = color(0xff59636e, 0xff9198a1)
        val blue = color(0xff0969da, 0xff4493f8)
        val green = color(0xff1a7f37, 0xff3fb950)
        val purple = color(0xff8250df, 0xffab7df8)
        val red = color(0xffd1242f, 0xfff85149)
        val ochre = color(0xff9a6700, 0xffd29922)
        val string = color(0xff0a3069, 0xffa5d6ff)
        val literal = color(0xff0550ae, 0xff79c0ff)
        val entity = color(0xff6639ba, 0xffd2a8ff)
        val variable = color(0xff953800, 0xffffa657)
        val heading = color(0xff0550ae, 0xff1f6feb)
        val subtleBorder = color(0xb3d1d9e0, 0xb33d444d)
        val attention = color(0xfffff8c5, 0x26bb8009)
        val deleted = color(0xffffebe9, 0x1af85149)
        val inserted = color(0xffdafbe1, 0x262ea043)
        return HtmlPalette(
            textPrimary = primary,
            textSecondary = muted,
            background = color(0xffffffff, 0xff0d1117),
            link = blue,
            border = color(0xffd1d9e0, 0xff3d444d),
            codeBackground = color(0xfff6f8fa, 0xff151b23),
            isDark = dark,
            inlineCodeBackground = color(0x1f818b98, 0x33656c76),
            headingBorder = subtleBorder,
            kbd = primary,
            kbdBorder = subtleBorder,
            mentionBackground = attention,
            markBackground = color(0xfffff8c5, 0x66d29922),
            deletionBackground = deleted,
            deletionNumberBackground = color(0xffffcecb, 0x4df85149),
            deletionEmphasisBackground = color(0xffffcecb, 0x66f85149),
            additionBackground = inserted,
            additionNumberBackground = color(0xffaceebb, 0x4d3fb950),
            additionEmphasisBackground = color(0xffaceebb, 0x662ea043),
            changedBackground = attention,
            alertColors = mapOf(
                "note" to blue, "tip" to green, "important" to purple,
                "warning" to ochre, "caution" to red,
            ),
            alertBorders = mapOf(
                "note" to color(0xff0969da, 0xff1f6feb),
                "tip" to color(0xff1a7f37, 0xff238636),
                "important" to color(0xff8250df, 0xff8957e5),
                "warning" to color(0xff9a6700, 0xff9e6a03),
                "caution" to color(0xffcf222e, 0xffda3633),
            ),
            referenceIconColors = mapOf(
                "octicon-issue-opened" to green, "octicon-issue-closed" to purple,
                "octicon-issue-not-planned" to muted, "octicon-git-pull-request" to green,
                "octicon-git-pull-request-closed" to red, "octicon-git-merge" to purple,
                "octicon-git-pull-request-draft" to muted,
            ),
            syntaxColors = mapOf(
                "pl-c" to muted, "pl-c1" to literal, "pl-s pl-v" to literal,
                "pl-e" to entity, "pl-en" to entity, "pl-smi" to primary,
                "pl-s pl-s1" to primary, "pl-ent" to color(0xff0550ae, 0xff7ee787),
                "pl-k" to color(0xffcf222e, 0xffff7b72),
                "pl-s" to string, "pl-pds" to string, "pl-s pl-pse pl-s1" to string,
                "pl-sr" to string, "pl-sr pl-sre" to string, "pl-sr pl-sra" to string,
                "pl-sr pl-cce" to color(0xff116329, 0xff7ee787),
                "pl-v" to variable, "pl-smw" to variable, "pl-bu" to color(0xff82071e, 0xfff85149),
                "pl-ii" to red, "pl-c2" to color(0xfff6f8fa, 0xfff0f6fc),
                "pl-ml" to color(0xff3b2300, 0xfff2cc60),
                "pl-mh" to heading, "pl-mh pl-en" to heading, "pl-ms" to heading,
                "pl-mi" to primary, "pl-mb" to primary,
                "pl-md" to color(0xff82071e, 0xffffdcd7),
                "pl-mi1" to color(0xff116329, 0xffaff5b4),
                "pl-mc" to color(0xff953800, 0xffffdfb6),
                "pl-mi2" to color(0xffd1d9e0, 0xfff0f6fc),
                "pl-mdr" to color(0xff8250df, 0xffd2a8ff),
                "pl-ba" to muted, "pl-sg" to color(0xff818b98, 0xff3d444d), "pl-corl" to string,
            ),
            syntaxBackgrounds = mapOf(
                "pl-ii" to deleted, "pl-c2" to color(0xffcf222e, 0xffb62324),
                "pl-md" to color(0xffffebe9, 0xff67060c),
                "pl-mi1" to color(0xffdafbe1, 0xff033a16),
                "pl-mc" to color(0xffffd8b5, 0xff5a1e02),
                "pl-mi2" to color(0xff0550ae, 0xff1158c7),
            ),
        )
    }
}
