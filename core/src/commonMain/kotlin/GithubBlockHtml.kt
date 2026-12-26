/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import com.fleeksoft.ksoup.nodes.Element
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.acceptChildren
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getParentOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.html.GeneratingProvider
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.html.entities.EntityConverter

internal object GithubAlertProvider : GeneratingProvider {
    override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
        val title = node.findChildOfType(GFMTokenTypes.ALERT_TITLE)
        if (title == null) {
            node.acceptChildren(visitor)
            return
        }
        val type = title.getTextInNode(text).let { it.substring(2, it.length - 1).lowercase() }
        visitor.consumeTagOpen(node, "div", "class=\"markdown-alert markdown-alert-$type\"")
        visitor.consumeTagOpen(title, "p", "class=\"markdown-alert-title\"")
        visitor.consumeHtml(type.replaceFirstChar { it.uppercaseChar() })
        visitor.consumeTagClose("p")
        for (child in node.children) if (child !== title) visitor.visitNode(child)
        visitor.consumeTagClose("div")
    }
}

internal class GithubFootnotes(private val source: String, root: ASTNode) : GeneratingProvider {
    private class Note(val node: ASTNode, label: String) {
        var index = 0
        var nextSuffix = 2
        val references = ArrayList<String>()
        val id = "user-content-fn-$label"
        val referenceId = "user-content-fnref-$label"
        val href by lazy { "#${fragment(id)}" }
    }

    private val notes = mutableMapOf<String, Note>()
    private val used = ArrayList<Note>()
    private val referenceIds = mutableSetOf<String>()
    private var rendering: ASTNode? = null

    init {
        fun collect(node: ASTNode) {
            if (node.type == FootnoteDefinition) {
                node.findChildOfType(FootnoteLabel)?.let { labelNode ->
                    val label = labelText(labelNode, source)
                    val key = label.lowercase()
                    if (key !in notes) notes[key] = Note(node, label)
                }
            }
            for (child in node.children) if (child.children.isNotEmpty()) collect(child)
        }
        collect(root)
    }

    override fun processNode(visitor: HtmlGenerator.HtmlGeneratingVisitor, text: String, node: ASTNode) {
        if (node.type == FootnoteDefinition) {
            if (node === rendering) {
                for (child in node.children) if (child.type != FootnoteLabel) visitor.visitNode(child)
            }
            return
        }
        val note = notes[labelText(node, text).lowercase()]
        if (note == null || node.getParentOfType(MarkdownElementTypes.LINK_TEXT, MarkdownElementTypes.LINK_LABEL) != null) {
            visitor.consumeHtml(HtmlGenerator.leafText(text, node))
            return
        }
        if (note.index == 0) {
            used.add(note)
            note.index = used.size
        }
        val base = note.referenceId
        var id = if (note.references.isEmpty()) base else "$base-${note.nextSuffix++}"
        // A label ending in a number can collide with another note's repeated reference.
        while (!referenceIds.add(id)) id = "$base-${note.nextSuffix++}"
        note.references.add(id)
        visitor.consumeTagOpen(node, "sup")
        visitor.consumeTagOpen(node, "a", "href=\"${note.href}\"", "id=\"${attribute(id)}\"", "data-footnote-ref")
        visitor.consumeHtml(note.index.toString())
        visitor.consumeTagClose("a")
        visitor.consumeTagClose("sup")
    }

    fun appendSection(
        body: Element,
        budget: MarkdownOutputBudget,
        render: (ASTNode, Element) -> Unit,
    ) {
        if (used.isEmpty()) return
        val section = budget.append(body, "section", "class=\"footnotes\"", "data-footnotes")
        val list = budget.append(section, "ol")
        // Rendering a note may discover another note or a reference back to an earlier one.
        val targets = ArrayList<Element>()
        while (targets.size < used.size) {
            val note = used[targets.size]
            val item = budget.append(list, "li", "id=\"${attribute(note.id)}\"")
            rendering = note.node
            render(note.node, item)
            val last = item.lastChild()
            targets.add(if (last is Element && last.normalName() == "p") last else item)
        }
        for ((index, note) in used.withIndex()) {
            val target = targets[index]
            for ((occurrence, id) in note.references.withIndex()) {
                if (target.normalName() == "p" || occurrence > 0) {
                    budget.consume(" ")
                    target.appendText(" ")
                }
                val ordinal = if (occurrence == 0) "${note.index}" else "${note.index}-${occurrence + 1}"
                val back = budget.append(
                    target, "a", "href=\"#${fragment(id)}\"", "class=\"data-footnote-backref\"",
                    "data-footnote-backref", "data-footnote-backref-idx=\"$ordinal\"",
                    "aria-label=\"Back to reference $ordinal\"",
                )
                budget.consume("↩")
                back.appendText("↩")
                if (occurrence > 0) {
                    val number = (occurrence + 1).toString()
                    budget.consume(number)
                    budget.append(back, "sup").appendText(number)
                }
            }
        }
    }

    private fun labelText(node: ASTNode, text: String): String = text.substring(node.startOffset + 2, node.endOffset - 1)

    private fun attribute(value: String): String =
        EntityConverter.replaceEntities(value, processEntities = false, processEscapes = false)
}

private fun fragment(value: String): String = buildString(value.length) {
    for (byte in value.encodeToByteArray()) {
        val code = byte.toInt() and 0xff
        val char = code.toChar()
        if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-._~") {
            append(char)
        } else {
            append('%')
            append("0123456789ABCDEF"[code shr 4])
            append("0123456789ABCDEF"[code and 15])
        }
    }
}
