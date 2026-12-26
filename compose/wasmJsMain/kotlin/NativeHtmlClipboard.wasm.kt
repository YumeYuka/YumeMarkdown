package moe.yumeyuka.markdown.compose

import androidx.compose.ui.platform.ClipEntry

internal actual fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry =
    ClipEntry.withPlainText(text)

internal actual fun nativeHtmlKeyLabel(text: String): String = text
