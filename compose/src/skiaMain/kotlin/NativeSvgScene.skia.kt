/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.skiaPaint

internal actual fun saveSvgSceneLayer(canvas: Canvas, paint: Paint) {
    canvas.skiaCanvas.saveLayer(null, paint.skiaPaint)
}

// Font resolution and SVG text layout stay in the existing platform SVG fallback.
internal actual fun prepareSvgSceneText(input: SvgSceneInput): SvgSceneText? = null
