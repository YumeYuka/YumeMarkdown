package moe.yumeyuka.markdown.compose

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry =
    ClipEntry(StringSelection(text))

private val appleKeyboard = System.getProperty("os.name").startsWith("Mac")

internal actual fun nativeHtmlKeyLabel(text: String): String =
    if (appleKeyboard) macKeyLabel(text) else text
