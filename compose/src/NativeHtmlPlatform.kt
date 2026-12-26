package moe.yumeyuka.markdown.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.TextUnit

internal expect val defaultHtmlPlatformTextStyle: PlatformTextStyle?

internal expect fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry

internal expect fun nativeHtmlKeyLabel(text: String): String

/** The ascent used by the platform when applying a script's baseline shift. */
@Composable
internal expect fun rememberNativeHtmlScriptAscent():
    (SpanStyle, TextUnit, TextUnit) -> Float

internal expect fun nativeHtmlRenderedTabWidth(width: Float): Float

@Composable
internal expect fun nativeHtmlViewportWidthCssPx(): Float
