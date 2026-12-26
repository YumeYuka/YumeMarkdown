/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class HtmlPortTest {
    @Test
    fun resolvesNetworkPathAndQueryWithoutLosingTheAuthorityOrFile() {
        val urls = HtmlUrlResolver(HtmlParseOptions(pageUrl = "https://github.com/o/r/blob/main/docs/readme.md#top"))

        assertEquals("https://example.org?view=1", urls.link("//example.org?view=1"))
        assertEquals("https://github.com/o/r/blob/main/docs/readme.md?view=1#section", urls.link("?view=1#section"))
        assertEquals("https://github.com/o/r/blob/main/%E7%8C%AB%20photos/a%2Fb.png", urls.link("../猫 photos/a%2Fb.png"))
        assertEquals("https://[2001:db8::1]:443/image.png", urls.media("//[2001:db8::1]:443/image.png"))
    }

    @Test
    fun rejectsAmbiguousAuthoritiesAndMalformedEscapes() {
        val urls = HtmlUrlResolver(HtmlParseOptions(pageUrl = "https://github.com/o/r/"))
        listOf(
            "//appassets.androidplatform.net.?view=1",
            "https://APPASSETS.androidplatform.net/private",
            "//user@example.org/image.png",
            "//appassets%2eandroidplatform.net/private",
            "https://example.org\\@other.org/image.png",
            "https://example.org/image%2G.png",
            "data:image/png;base64,AAAA",
        ).forEach { assertNull(urls.media(it), it) }
    }

    @Test
    fun deeplyNestedInputFailsRatherThanBeingFlattened() {
        assertFailsWith<HtmlParseException> {
            GithubHtmlParser.parse("<div>".repeat(514) + "content", HtmlParseOptions(maxDepth = 512))
        }
    }
}
