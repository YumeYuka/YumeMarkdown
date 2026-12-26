/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser

/** Charge the same expanded UTF-8 representation even when no HTML string is materialized. */
internal class MarkdownOutputBudget(options: HtmlParseOptions) {
    private var bytes = options.maxHtmlBytes
    private var elements = options.maxNodes

    fun element() {
        if (--elements < 0) throw HtmlParseException("Markdown 节点数超过允许范围")
    }

    fun consume(value: CharSequence) {
        bytes = value.remainingUtf8Bytes(bytes)
        checkBudget()
    }

    fun charge(asciiBytes: Int) {
        bytes -= asciiBytes
        checkBudget()
    }

    private fun checkBudget() {
        if (bytes < 0) throw HtmlParseException("Markdown 生成的 HTML 超过允许的字节数")
    }

    fun append(parent: Element, name: String, vararg attributes: String): Element {
        element()
        charge(2 * name.length + 5) // <name></name>
        val child = parent.appendElement(name)
        for (attr in attributes) attribute(child, attr)
        return child
    }

    // Providers supply one encoded name="value" or boolean name per argument, never raw tags.
    fun attribute(child: Element, encoded: CharSequence) {
        charge(1)
        consume(encoded)
        val equals = encoded.indexOf('=')
        if (equals < 0) {
            child.attr(encoded.toString(), "")
        } else {
            val value = encoded.substring(equals + 1).removeSurrounding("\"")
            child.attr(encoded.substring(0, equals), decode(value, attribute = true))
        }
    }
}

/** Receives the structured events of JetBrains' providers, only for ASTs without author HTML. */
internal class MarkdownDom(private val budget: MarkdownOutputBudget) {
    private lateinit var parent: Element
    private val text = StringBuilder()

    fun start(root: Element) {
        parent = root
    }

    fun flush() {
        if (text.isEmpty()) return
        parent.appendText(decode(text.toString(), attribute = false))
        text.clear()
    }

    fun open(
        name: String,
        attributes: Array<out CharSequence?>,
        extra: String?,
        language: String?,
        autoClose: Boolean,
    ) {
        flush()
        budget.charge(name.length + if (autoClose) 4 else 2)
        val child = parent.appendElement(name)
        if (language != null) {
            budget.attribute(child, language)
        } else {
            for (attr in attributes) if (attr != null) budget.attribute(child, attr)
            if (extra != null) budget.attribute(child, extra)
        }
        if (!autoClose) parent = child
    }

    fun close(name: CharSequence) {
        flush()
        budget.charge(name.length + 3)
        parent = checkNotNull(parent.parent())
    }

    fun content(value: CharSequence) {
        budget.consume(value)
        // Some providers use consumeHtml instead of tag events for fixed structural tokens.
        // Escaped literals and code stay text; never interpret decoded user text as markup.
        if (value.firstOrNull() != '<') {
            text.append(value)
            return
        }
        flush()
        when (value.toString()) {
            "<pre>", "<thead>", "<tbody>" -> parent = append(value.substring(1, value.length - 1))
            "</pre>", "</thead>", "</tbody>" -> parent = checkNotNull(parent.parent())
            "</code></pre>" -> parent = checkNotNull(parent.parent()?.parent())
            "<td></td>" -> append("td")
            "<hr />" -> append("hr")
            "<br />" -> append("br")
            else -> if (value.startsWith("<input type=\"checkbox\" class=\"task-list-item-checkbox\"")) {
                val input = append("input")
                input.attr("type", "checkbox").attr("class", "task-list-item-checkbox").attr("disabled", "")
                if (" checked" in value) input.attr("checked", "")
                budget.charge(1)
                text.append(' ')
            } else text.append(value)
        }
    }

    private fun append(name: String): Element {
        budget.element()
        return parent.appendElement(name)
    }
}

private fun decode(value: String, attribute: Boolean): String =
    if ('&' in value) Parser.unescapeEntities(value, attribute) else value
