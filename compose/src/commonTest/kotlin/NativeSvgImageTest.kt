/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import moe.yumeyuka.markdown.core.sanitizeSvgDocument

class NativeSvgImageTest {
    @Test
    fun densityAndCapApplyToBothAxesWithoutReplacingCssDimensions() {
        assertEquals(SvgPixelSize(301, 100), svgPixelSize(100.25f, 33.25f, 3f))
        assertEquals(SvgPixelSize(2048, 512), svgPixelSize(800f, 200f, 4f))
        assertEquals(SvgPixelSize(1, 1), svgPixelSize(0.1f, 0.2f, 1f))
        assertEquals(SvgPixelSize(1080, 378), svgPixelSize(1200f, 420f, 3f, 1080))
        assertEquals(SvgPixelSize(1024, 512), svgPixelSize(2048f, 1024f, 1f, maxEdge = 1024))
        assertEquals(100, svgBoundarySize(100.25f))
        assertEquals(1, svgBoundarySize(0.2f))
    }

    @Test
    fun cacheSeparatesEqualLengthHashCollisionsAndActualPixelTargets() {
        val first = "<svg><text>Aa</text></svg>"
        val second = "<svg><text>BB</text></svg>"
        assertEquals(first.hashCode(), second.hashCode())
        val a = NativeSvgSource(assertNotNull(sanitizeSvgDocument(first)))
        val b = NativeSvgSource(assertNotNull(sanitizeSvgDocument(second)))
        val pixels = SvgPixelSize(200, 100)
        assertNotEquals(a.contentHash, b.contentHash)
        assertNotEquals(
            svgCacheKeyFromHash(a.contentHash, pixels, 200f to 100f),
            svgCacheKeyFromHash(a.contentHash, SvgPixelSize(201, 100), 200f to 100f),
        )
        assertNotEquals(
            svgCacheKeyFromHash(a.contentHash, pixels, 200f to 100f),
            svgCacheKeyFromHash(a.contentHash, pixels, 100f to 50f),
        )
        val dimensions = 2048f to 1024f
        assertEquals(
            svgCacheKeyFromHash(a.contentHash, svgPixelSize(2048f, 1024f, 2f), dimensions),
            svgCacheKeyFromHash(a.contentHash, svgPixelSize(2048f, 1024f, 4f), dimensions),
        )
    }
}
