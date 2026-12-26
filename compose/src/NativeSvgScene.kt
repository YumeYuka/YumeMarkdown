/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import androidx.compose.ui.graphics.Canvas
import moe.yumeyuka.markdown.core.SvgScene

/** Prepared foreground drawing commands for an SVG timeline, in SVG user coordinates. */
expect class NativeSvgScene {
    fun draw(canvas: Canvas, time: Long)

    companion object {
        fun prepare(scene: SvgScene): NativeSvgScene?
    }
}
