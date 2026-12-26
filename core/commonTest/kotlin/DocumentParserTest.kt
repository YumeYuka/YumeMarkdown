/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DocumentParserTest {
    @Test
    fun sameRolesForEquivalentSourcesWithoutLosingLayoutAttributes() {
        val options = HtmlParseOptions()
        val local = DocumentParser.Gfm.parse("# Demo\n\n**Hi** [link](https://example.org)", options)
        val html = DocumentParser.Html.parse(
            "<h1 id='demo' align='center'>Demo</h1><p><b>Hi</b> <a href='https://example.org'>link</a></p>",
            options,
        )
        fun roles(document: Document): List<NodeRole> = buildList {
            fun visit(node: HtmlNode) {
                if (node is HtmlText && node.text.isBlank()) return
                add(node.role)
                if (node is HtmlElement) node.children.forEach(::visit)
            }
            document.children.forEach(::visit)
        }
        assertEquals(roles(html), roles(local))
        assertTrue(NodeRole.Inline.STRONG in roles(local))
        assertNotNull(local.resolveAnchor("#demo"))
        assertEquals("center", (html.children.first() as HtmlElement).attr("align"))
    }

    @Test
    fun disabledRenderersPreserveTextAndNeverExposeSvgMarkup() {
        val options = HtmlParseOptions(features = DocumentFeatures(math = false, mermaid = false, svg = false))
        val document = DocumentParser.Html.parse(
            "<p>\$x\$</p><pre><code class='language-mermaid'>graph TD; A--&gt;B</code></pre>" +
                "<svg aria-label='logo'><script>bad()</script><path d='M0 0'/></svg>",
            options,
        )
        assertEquals(listOf(NodeRole.Block.PARAGRAPH, NodeRole.Block.CODE, NodeRole.Inline.TEXT), document.children.map { it.role })
        assertEquals("\$x\$", (document.children.first() as HtmlElement).textContent())
        assertEquals("logo", (document.children.last() as HtmlText).text)
        assertTrue("bad()" !in document.plainText)
    }
}
