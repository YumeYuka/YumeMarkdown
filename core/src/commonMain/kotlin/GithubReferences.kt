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

private const val GithubOrigin = "https://github.com"
private const val ImplicitAutolink = "data-yume-autolink"
private const val ProtectedAutolink = "data-yume-no-autolink"

/** Enriches only locally generated GFM, before the HTML sanitizer validates link destinations. */
internal fun enrichGithubReferences(body: Element, options: HtmlParseOptions, remainingNodes: Int): Int {
    val repository = githubConversationRepository(options, allowCommitAndRoot = true)
    val budget = GithubLinkBudget(remainingNodes, options.maxHtmlBytes)
    val pending = ArrayDeque<GithubProseScope>()
    pending.addLast(GithubProseScope(body, 0, eligible = true))
    while (pending.isNotEmpty()) {
        val (parent, depth, eligible) = pending.removeLast()
        var replacement: MutableList<Node>? = null
        for (index in 0 until parent.childNodeSize()) {
            val child = parent.childNode(index)
            val enriched = when (child) {
                is Element -> {
                    val implicit = child.hasAttr(ImplicitAutolink)
                    val protected = child.hasAttr(ProtectedAutolink)
                    if (implicit) child.removeAttr(ImplicitAutolink)
                    if (protected) child.removeAttr(ProtectedAutolink)
                    val tag = child.normalName()
                    val prose = eligible && !protected
                    if (prose && tag == "a" && implicit) {
                        extendAutolink(child)
                        if (repository != null) shortenGithubAutolink(child, repository)
                    }
                    if (child.childNodeSize() > 0) {
                        pending.addLast(GithubProseScope(child, depth + 1, prose && tag != "a" && tag !in NonProseTags))
                    }
                    null
                }
                is TextNode -> if (eligible && depth + 2 <= options.maxDepth && budget.canAddLink) {
                    githubLinksInText(child, repository, budget, options.references)
                } else null
                else -> null
            }
            if (enriched != null && replacement == null) {
                replacement = ArrayList(parent.childNodeSize())
                for (prior in 0 until index) replacement.add(parent.childNode(prior))
            }
            if (enriched == null) replacement?.add(child) else replacement?.addAll(enriched)
        }
        // Reattach in one pass; repeated insertions before text siblings shift the remainder repeatedly.
        replacement?.let { children ->
            parent.empty()
            for (child in children) parent.appendChild(child)
        }
    }
    return budget.nodes
}

/** Whether the source is explicitly on an issue, pull request, or discussion page. */
internal fun isGithubConversation(options: HtmlParseOptions): Boolean =
    githubConversationRepository(options, allowCommitAndRoot = false) != null

/** A standalone list reference may follow a task marker. Never replace authored prose or links. */
internal fun githubListReference(
    parent: Element,
    references: Map<String, GithubReferenceSnapshot>,
): GithubReferenceSnapshot? {
    val item = if (parent.normalName() == "p") parent.parent() ?: return null else parent
    if (item.normalName() != "li") return null
    var needsCheckbox = item.hasClass("task-list-item")
    var link: Element? = null
    for (child in parent.childNodes()) {
        if (child is TextNode && child.getWholeText().isBlank()) continue
        if (child !is Element) return null
        when {
            needsCheckbox && child.normalName() == "input" && child.hasClass("task-list-item-checkbox") ->
                needsCheckbox = false
            !needsCheckbox && link == null && child.normalName() == "a" && child.hasClass("issue-link") ->
                link = child
            link != null && (child.normalName() == "ul" || child.normalName() == "ol") -> continue
            else -> return null
        }
    }
    val anchor = link ?: return null
    if (anchor.childNodeSize() != 1 || anchor.childNode(0) !is TextNode) return null
    val uri = githubHttpsUri(anchor.attr("href")) ?: return null
    if (uri.rawQuery != null || uri.rawFragment != null) return null
    val parts = githubPath(uri)
    if (parts.size != 4 || !GithubIssueNumber.matches(parts[3])) return null
    val repository = githubRepository(parts[0], parts[1]) ?: return null
    return repository.snapshot(parts[3], references)?.takeIf { it.state.path == parts[2] }
}

internal fun githubReferenceLabel(anchor: Element, key: String, reference: GithubReferenceSnapshot): List<HtmlNode> {
    val label = (anchor.childNode(0) as TextNode).getWholeText()
    val number = if (label.startsWith("GH-", ignoreCase = true)) "#${label.drop(3)}" else label
    val shorthand = HtmlElement(
        "$key.number", "span", mapOf("class" to "issue-shorthand"),
        listOf(HtmlText("$key.number.0", " $number")), HtmlSemantic(),
    )
    return freeze(listOf(HtmlText("$key.title", reference.title), shorthand))
}

private data class GithubProseScope(val element: Element, val depth: Int, val eligible: Boolean)

private class GithubLinkBudget(nodes: Int, private var bytes: Int) {
    var nodes: Int = nodes
        private set
    val canAddLink: Boolean get() = nodes > 0 && bytes > 0

    fun take(nodeCount: Int, link: GithubReference): Boolean {
        // Text is reused, so only the href and the added markup can increase its byte budget.
        // Destinations and CSS class names consist only of ASCII.
        val addedBytes = link.href.length + 15 + (link.cssClass?.let { 9 + it.length } ?: 0)
        if (nodeCount > nodes || addedBytes > bytes) return false
        nodes -= nodeCount
        bytes -= addedBytes
        return true
    }
}

private fun githubLinksInText(
    node: TextNode,
    repository: GithubRepository?,
    budget: GithubLinkBudget,
    references: Map<String, GithubReferenceSnapshot>,
): List<Node>? {
    val text = node.getWholeText()
    var replacement: MutableList<Node>? = null
    var copiedUntil = 0
    var cursor = 0
    while (cursor < text.length && budget.canAddLink) {
        if (text[cursor].separatesGithubToken()) {
            cursor++
            continue
        }
        val start = cursor
        var scheme = false
        var hasAt = false
        var hasHash = false
        while (cursor < text.length && !text[cursor].separatesGithubToken()) {
            when (text[cursor]) {
                '@' -> hasAt = true
                '#' -> hasHash = true
                ':' -> if (text.getOrNull(cursor + 1) == '/' && text.getOrNull(cursor + 2) == '/') scheme = true
            }
            cursor++
        }
        val tokenEnd = cursor
        // Never start a second reference in the same non-whitespace run after a URI scheme.
        if (scheme) {
            while (cursor < text.length && !text[cursor].isWhitespace() && text[cursor] !in "<>\"'") cursor++
        }
        var end = tokenEnd
        while (end > start && text[end - 1] in ".?!:") end--
        if (end <= start || end - start > 254) continue
        if (!hasAt && (repository == null ||
                !hasHash && !scheme && end - start != 40 && !text.startsWith("GH-", start, ignoreCase = true))
        ) continue
        if (start == 0 && node.previousSibling().joinsGithubToken(after = true)) continue
        if (tokenEnd == text.length && node.nextSibling().joinsGithubToken(after = false)) continue
        val written = text.substring(start, end)
        val link = githubReference(written, repository, references) ?: continue
        // The preceding text node (or the original unsplit text on the first match) is already counted.
        val addedNodes = 1 + (if (start > copiedUntil) 1 else 0) + (if (end < text.length) 1 else 0)
        if (!budget.take(addedNodes, link)) continue
        val children = replacement ?: mutableListOf<Node>().also { replacement = it }
        if (start > copiedUntil) children += TextNode(text.substring(copiedUntil, start))
        children.add(Element("a").attr("href", link.href).apply {
            link.cssClass?.let { addClass(it) }
            appendChild(TextNode(link.label ?: written))
        })
        copiedUntil = end
    }
    return replacement?.apply {
        if (copiedUntil < text.length) add(TextNode(text.substring(copiedUntil)))
    }
}

private fun Node?.joinsGithubToken(after: Boolean): Boolean {
    var node = this
    while (node is Element && node.normalName() in GithubInlineTags && node.childNodeSize() > 0) {
        node = node.childNode(if (after) node.childNodeSize() - 1 else 0)
    }
    if (node !is TextNode) return false
    val text = node.getWholeText()
    val edge = (if (after) text.lastOrNull() else text.firstOrNull()) ?: return false
    return !edge.separatesGithubToken()
}

private fun Char.separatesGithubToken(): Boolean =
    isWhitespace() || this in ",;()[]{}<>\"'`" || this > '\u007f' && category in GithubTokenPunctuation

private data class GithubRepository(val owner: String, val name: String) {
    val path: String get() = "$owner/$name"

    fun isSameAs(other: GithubRepository): Boolean =
        owner.equals(other.owner, ignoreCase = true) && name.equals(other.name, ignoreCase = true)

    fun snapshot(number: String, references: Map<String, GithubReferenceSnapshot>): GithubReferenceSnapshot? =
        if (references.isEmpty()) null else references["${path.lowercase()}#$number"]?.takeIf { it.title.isNotBlank() }
}

private data class GithubReference(val href: String, val label: String? = null, val cssClass: String? = null)

private fun githubReference(
    written: String,
    repository: GithubRepository?,
    references: Map<String, GithubReferenceSnapshot>,
): GithubReference? {
    if ('@' in written) {
        val address = if (written.startsWith("mailto:", ignoreCase = true)) written.substring(7) else written
        if (GithubEmail.matches(address)) {
            val href = "mailto:$address"
            return GithubReference(href).takeIf { isSafeHtmlMailto(href) }
        }
    }
    if (repository == null) return null
    if (written.startsWith("https://", ignoreCase = true)) return githubUrlReference(written, repository)
    if (written.startsWith('@')) {
        val target = written.substring(1)
        val slash = target.indexOf('/')
        if (slash < 0) {
            return if (GithubLogin.matches(target)) GithubReference("$GithubOrigin/$target", cssClass = "user-mention")
            else null
        }
        val organization = target.substring(0, slash)
        val team = target.substring(slash + 1)
        return if (GithubLogin.matches(organization) && GithubTeam.matches(team)) {
            GithubReference("$GithubOrigin/orgs/$organization/teams/$team", cssClass = "team-mention")
        } else null
    }
    val hash = written.indexOf('#')
    if (hash >= 0 || written.startsWith("GH-", ignoreCase = true)) {
        val number = written.substring(if (hash >= 0) hash + 1 else 3)
        if (!GithubIssueNumber.matches(number)) return null
        val target = if (hash <= 0) repository else githubRepository(written.substring(0, hash)) ?: return null
        // Without a snapshot GitHub can still redirect an issue URL to the corresponding PR.
        val path = target.snapshot(number, references)?.state?.path ?: "issues"
        return GithubReference("$GithubOrigin/${target.path}/$path/$number", cssClass = "issue-link")
    }
    val at = written.indexOf('@')
    val sha = if (at >= 0) written.substring(at + 1) else written
    if (!GithubCommitSha.matches(sha)) return null
    val target = when {
        at < 0 -> repository
        '/' in written -> githubRepository(written.substring(0, at)) ?: return null
        else -> {
            val owner = written.substring(0, at)
            if (!GithubLogin.matches(owner)) return null
            GithubRepository(owner, repository.name)
        }
    }
    return GithubReference("$GithubOrigin/${target.path}/commit/$sha", written.take(at + 8))
}

// Only *trailing* unmatched parentheses are excluded from a GFM autolink.
// The lexer can stop before an unmatched ')' inside a path or query.
private fun extendAutolink(anchor: Element) {
    if (anchor.childNodeSize() != 1) return
    val next = anchor.nextSibling() as? TextNode ?: return
    val suffix = next.getWholeText()
    if (!suffix.startsWith(')')) return
    val label = anchor.childNode(0) as? TextNode ?: return
    val href = anchor.attr("href")
    if (!href.endsWith(label.getWholeText())) return
    var end = 0
    while (end < suffix.length && !suffix[end].isWhitespace() && suffix[end] !in "<>\"`\\") end++
    while (end > 0 && suffix[end - 1] in ").,:!?\"'*_~]") end--
    if (end == 0) return
    val tail = suffix.substring(0, end)
    anchor.attr("href", href + tail)
    label.text(label.getWholeText() + tail)
    next.text(suffix.substring(end))
}

private fun shortenGithubAutolink(anchor: Element, repository: GithubRepository) {
    if (anchor.childNodeSize() != 1) return
    val label = anchor.childNode(0) as? TextNode ?: return
    val href = anchor.attr("href")
    if (label.getWholeText() != href) return
    githubUrlReference(href, repository)?.let { reference ->
        reference.label?.let { label.text(it) }
        reference.cssClass?.let { anchor.addClass(it) }
    }
}

private fun githubUrlReference(href: String, repository: GithubRepository): GithubReference? {
    val uri = githubHttpsUri(href) ?: return null
    if (uri.rawQuery != null || uri.rawFragment != null) return null
    val parts = githubPath(uri)
    if (parts.size != 4) return null
    val target = githubRepository(parts[0], parts[1]) ?: return null
    val name = parts[3]
    val same = repository.isSameAs(target)
    val label = when (parts[2]) {
        "labels" -> {
            if (!same) return null
            val text = decodeHtmlAnchor(name)
            if (text.isBlank() || text.any { it == '.' || it == '\uFFFD' || it.isISOControl() }) return null
            return GithubReference(href, text, cssClass = "issue-label")
        }
        "issues", "pull", "discussions" -> {
            if (!GithubIssueNumber.matches(name)) return null
            if (same) "#$name" else "${target.path}#$name"
        }
        "commit" -> {
            if (!GithubCommitSha.matches(name)) return null
            if (same) name.take(7) else "${target.path}@${name.take(7)}"
        }
        else -> return null
    }
    return GithubReference(href, label, cssClass = if (parts[2] == "commit") null else "issue-link")
}

private fun githubConversationRepository(options: HtmlParseOptions, allowCommitAndRoot: Boolean): GithubRepository? {
    if (options.readme) return null
    val root = options.repositoryRootUrl?.let { url ->
        val uri = githubHttpsUri(url) ?: return null
        if (uri.rawQuery != null || uri.rawFragment != null) return null
        val parts = githubPath(uri)
        if (parts.size != 2) return null
        githubRepository(parts[0], parts[1]) ?: return null
    }
    val page = options.pageUrl ?: return if (allowCommitAndRoot) root else null
    val uri = githubHttpsUri(page) ?: return null
    val parts = githubPath(uri)
    if (parts.size < 4) return null
    val repository = githubRepository(parts[0], parts[1]) ?: return null
    if (root != null && !root.isSameAs(repository)) return null
    val conversation = when (parts[2]) {
        "issues", "discussions" -> parts.size == 4 && GithubIssueNumber.matches(parts[3])
        "pull" -> (parts.size == 4 || parts.size == 5 && parts[4] in PullConversationTabs) &&
            GithubIssueNumber.matches(parts[3])
        "commit" -> allowCommitAndRoot && parts.size == 4 && GithubCommitSha.matches(parts[3])
        else -> false
    }
    return repository.takeIf { conversation }
}

private fun githubHttpsUri(value: String): HtmlUri? = parseHtmlUri(value)?.takeIf {
    it.scheme.equals("https", ignoreCase = true) && it.host.equals("github.com", ignoreCase = true) &&
        it.rawUserInfo == null && (it.port == -1 || it.port == 443)
}

private fun githubPath(uri: HtmlUri): List<String> =
    uri.rawPath.orEmpty().removePrefix("/").removeSuffix("/").split('/', limit = 6)

private fun githubRepository(value: String): GithubRepository? {
    val slash = value.indexOf('/')
    if (slash < 0) return null
    return githubRepository(value.substring(0, slash), value.substring(slash + 1))
}

private fun githubRepository(owner: String, name: String): GithubRepository? =
    if (GithubLogin.matches(owner) && GithubRepositoryName.matches(name) && name != "." && name != "..") {
        GithubRepository(owner, name)
    } else null

private val GithubLogin = Regex("[A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38}")
private val GithubTeam = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,98}[A-Za-z0-9])?")
private val GithubRepositoryName = Regex("[A-Za-z0-9_.-]{1,100}")
private val GithubIssueNumber = Regex("[1-9][0-9]{0,9}")
// Without a repository lookup a short bare hex token is indistinguishable from prose or a ticket ID.
private val GithubCommitSha = Regex("[0-9a-fA-F]{40}")
private val GithubEmail = Regex("[A-Za-z0-9._+-]+@[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*\\.[A-Za-z0-9_-]*[A-Za-z0-9]")
private val PullConversationTabs = setOf("checks", "commits", "files", "changes")
internal val NonProseTags = setOf(
    "code", "pre", "kbd", "samp", "var", "script", "style", "textarea", "select", "option",
    "button", "title", "template", "noscript", "svg", "math", "math-renderer", "iframe", "xmp",
)
private val GithubInlineTags = setOf("a", "span", "b", "em", "i", "strong", "del", "s", "ins", "code", "kbd", "sub", "sup")
private val GithubTokenPunctuation = setOf(
    CharCategory.START_PUNCTUATION, CharCategory.END_PUNCTUATION, CharCategory.OTHER_PUNCTUATION,
    CharCategory.INITIAL_QUOTE_PUNCTUATION, CharCategory.FINAL_QUOTE_PUNCTUATION,
)
