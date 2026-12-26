/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import org.intellij.markdown.IElementType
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
        main: String,
        providers: Map<IElementType, GeneratingProvider>,
        renderer: HtmlGenerator.TagRenderer,
    ): String {
        if (used.isEmpty()) return main
        val bodies = ArrayList<String>()
        // Rendering a note may discover other notes (or add another reference to an earlier note).
        while (bodies.size < used.size) {
            val note = used[bodies.size]
            rendering = note.node
            bodies.add(HtmlGenerator(source, note.node, providers).generateHtml(renderer))
        }
        val section = used.first().node
        return buildString {
            append(main)
            append(renderer.openTag(section, "section", "class=\"footnotes\"", "data-footnotes", autoClose = false))
            append(renderer.openTag(section, "ol", autoClose = false))
            for ((index, note) in used.withIndex()) {
                append(renderer.openTag(note.node, "li", "id=\"${attribute(note.id)}\"", autoClose = false))
                val body = bodies[index]
                // Match GitHub's inline backrefs at the end of a final paragraph.
                val lastBlock = note.node.children.lastOrNull {
                    it.children.isNotEmpty() && it.type != FootnoteDefinition && it.type != MarkdownElementTypes.LINK_DEFINITION
                }
                val inParagraph = lastBlock?.type == MarkdownElementTypes.PARAGRAPH && body.endsWith("</p>")
                append(body, 0, if (inParagraph) body.length - 4 else body.length)
                for ((occurrence, id) in note.references.withIndex()) {
                    if (inParagraph || occurrence > 0) append(renderer.printHtml(" "))
                    val ordinal = if (occurrence == 0) "${note.index}" else "${note.index}-${occurrence + 1}"
                    append(renderer.openTag(
                        note.node, "a", "href=\"#${fragment(id)}\"", "class=\"data-footnote-backref\"",
                        "data-footnote-backref", "data-footnote-backref-idx=\"$ordinal\"",
                        "aria-label=\"Back to reference $ordinal\"", autoClose = false,
                    ))
                    append(renderer.printHtml("↩"))
                    if (occurrence > 0) {
                        append(renderer.openTag(note.node, "sup", autoClose = false))
                        append(renderer.printHtml((occurrence + 1).toString()))
                        append(renderer.closeTag("sup"))
                    }
                    append(renderer.closeTag("a"))
                }
                if (inParagraph) append("</p>") // Already counted by the renderer when generating the body.
                append(renderer.closeTag("li"))
            }
            append(renderer.closeTag("ol"))
            append(renderer.closeTag("section"))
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
