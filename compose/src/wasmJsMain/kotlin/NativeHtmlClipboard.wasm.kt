/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.platform.ClipEntry

internal actual fun nativeHtmlCodeClipEntry(label: String, text: String): ClipEntry =
    ClipEntry.withPlainText(text)
