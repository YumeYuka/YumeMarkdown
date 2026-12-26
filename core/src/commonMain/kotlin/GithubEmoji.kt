/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode

private val aliases by lazy {
    GithubEmojiAliases.lineSequence().associate { it.substringBefore('=') to it.substringAfter('=') }
}

private val shortcode = Regex(":([a-z0-9_+-]{1,64}):")

/** Unicode is local; GitHub's image-only aliases follow the normal sanitized image/alt path. */
internal fun expandGithubEmoji(body: Element, remainingNodes: Int): Int {
    var available = remainingNodes
    val pending = ArrayDeque<Element>()
    pending.addLast(body)
    while (pending.isNotEmpty()) {
        val parent = pending.removeLast()
        var children: MutableList<Node>? = null
        for (index in 0 until parent.childNodeSize()) {
            val node = parent.childNode(index)
            if (node is Element && node.normalName() !in NonProseTags &&
                !node.hasAttr("data-yume-no-autolink") && !node.hasAttr("data-yume-autolink") &&
                node.normalName() != "g-emoji"
            ) pending.addLast(node)
            if (node !is TextNode || ':' !in node.getWholeText()) {
                children?.add(node)
                continue
            }
            val text = node.getWholeText()
            var from = 0
            var image = false
            var buffer: StringBuilder? = null
            for (match in shortcode.findAll(text)) {
                val name = match.groupValues[1]
                val unicode = aliases[name] ?: continue
                val end = match.range.last + 1
                if (unicode.isEmpty()) {
                    // One image replaces the original text node. Splitting off text costs one each.
                    val before = match.range.first > from || !buffer.isNullOrEmpty()
                    val cost = (if (before) 1 else 0) + (if (end < text.length) 1 else 0)
                    if (cost > available) continue
                    available -= cost
                    val out = children ?: ArrayList<Node>().also { list ->
                        for (prior in 0 until index) list.add(parent.childNode(prior))
                        children = list
                    }
                    if (before) {
                        val prefix = (buffer ?: StringBuilder()).append(text, from, match.range.first)
                        out.add(TextNode(prefix.toString()))
                        buffer = null
                    }
                    out.add(Element("img").addClass("emoji").attr("alt", match.value)
                        .attr("width", "20").attr("height", "20")
                        .attr("src", "https://github.githubassets.com/images/icons/emoji/$name.png?v8"))
                    image = true
                } else {
                    val out = buffer ?: StringBuilder().also { buffer = it }
                    out.append(text, from, match.range.first).append(unicode)
                }
                from = end
            }
            if (buffer != null) node.text(buffer.append(text, from, text.length).toString())
            else if (image && from < text.length) node.text(text.substring(from))
            if (!image || from < text.length || buffer != null) children?.add(node)
        }
        children?.let { replacement ->
            parent.empty()
            for (child in replacement) parent.appendChild(child)
        }
    }
    return available
}
