package moe.yumeyuka.markdown.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler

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
        wrapCode = "Wrap lines",
        unwrapCode = "Unwrap lines",
    )

    @Composable
    fun actions(): NativeHtmlActions {
        val handler = LocalUriHandler.current
        return remember(handler) { NativeHtmlActions(onOpenLink = handler::openUri) }
    }

    @Composable
    fun style(dark: Boolean = isSystemInDarkTheme()): HtmlStyles = remember(dark) {
        HtmlStyles(githubPalette(dark), strings = strings)
    }

    fun githubPalette(dark: Boolean): HtmlPalette {
        fun color(light: Long, night: Long) = Color(if (dark) night else light)
        val primary = color(0xff1f2328, 0xfff0f6fc)
        val muted = color(0xff59636e, 0xff9198a1)
        val blue = color(0xff0969da, 0xff4493f8)
        val green = color(0xff1a7f37, 0xff3fb950)
        val purple = color(0xff8250df, 0xffab7df8)
        val red = color(0xffcf222e, 0xfff85149)
        val ochre = color(0xff9a6700, 0xffd29922)
        val string = color(0xff0a3069, 0xffa5d6ff)
        val literal = color(0xff0550ae, 0xff79c0ff)
        return HtmlPalette(
            textPrimary = primary,
            textSecondary = muted,
            background = color(0xffffffff, 0xff0d1117),
            link = blue,
            border = color(0xffd1d9e0, 0xff3d444d),
            codeBackground = color(0xfff6f8fa, 0xff151b23),
            isDark = dark,
            mentionBackground = color(0xfffff8c5, 0xff4b4007),
            deletionBackground = color(0xffffebe9, 0xff490202),
            deletionText = color(0xff82071e, 0xffffdcd7),
            additionBackground = color(0xffdafbe1, 0xff04260f),
            additionText = color(0xff116329, 0xffaff5b4),
            changedBackground = color(0xfffff8c5, 0xff4b4007),
            alertColors = mapOf("note" to blue, "tip" to green, "important" to purple, "warning" to ochre, "caution" to red),
            syntaxColors = mapOf(
                "pl-c" to muted, "pl-k" to red, "pl-s" to string, "pl-pds" to string,
                "pl-c1" to literal, "pl-smi" to primary, "pl-en" to purple, "pl-e" to purple,
                "pl-ent" to green, "pl-v" to ochre, "pl-s1" to primary, "pl-bu" to red,
            ),
        )
    }
}
