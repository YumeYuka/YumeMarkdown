/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GithubReferencesTest {
    @Test
    fun linksBareGfmEmailsWithoutARepository() {
        val source = "Contact build+bot@example.org, a.b-c_d@a.b. Not broken@mail+bad.example or a@b.c-."
        val document = MarkdownParser.parse(source)
        assertEquals(
            listOf("mailto:build+bot@example.org", "mailto:a.b-c_d@a.b"),
            document.hrefs(),
        )
        assertEquals(source, document.plainText)
        assertTrue(MarkdownParser.parse(source, flavor = MarkdownFlavor.COMMONMARK).hrefs().isEmpty())
    }

    @Test
    fun linksMentionsIssuesAndCommitsInConversationProse() {
        val document = MarkdownParser.parse(
            "Ask **@Octocat** and @acme/triage-team about (#19), GH-20, other/tools.js#21, " +
                "$CommitSha, other@$CommitSha, and other/tools.js@$CommitSha.",
            HtmlParseOptions(pageUrl = "$Repo/pull/101/files#discussion_r23", viewerLogin = "octocat"),
        )
        assertEquals(
            listOf(
                "$Origin/Octocat",
                "$Origin/orgs/acme/teams/triage-team",
                "$Repo/issues/19",
                "$Repo/issues/20",
                "$Origin/other/tools.js/issues/21",
                "$Repo/commit/$CommitSha",
                "$Origin/other/widget/commit/$CommitSha",
                "$Origin/other/tools.js/commit/$CommitSha",
            ),
            document.hrefs(),
        )
        assertTrue("user-mention-viewer" in document.links().first().attr("class").orEmpty().split(' '))
        assertEquals(
            "Ask @Octocat and @acme/triage-team about (#19), GH-20, other/tools.js#21, " +
                "a5c3785, other@a5c3785, and other/tools.js@a5c3785.",
            document.plainText,
        )
    }

    @Test
    fun shortensOnlyImplicitCleanGithubUrlsAndKeepsTheirDestinations() {
        val issue = "$Repo/issues/12"
        val pull = "$Origin/other/tools/pull/13"
        val sameRepoPull = "$Origin/ACME/Widget/pull/14"
        val comment = "$issue#issuecomment-123"
        val query = "$issue?subject=preview"
        val forkCommit = "$Origin/other/tools/commit/$CommitSha"
        val explicit = "[$issue]($issue)"
        val document = MarkdownParser.parse(
            "$issue, $pull, <$sameRepoPull>, $comment, $query, $forkCommit, and $explicit.",
            HtmlParseOptions(repositoryRootUrl = "$Repo/"),
        )
        assertEquals(listOf(issue, pull, sameRepoPull, comment, query, forkCommit, issue), document.hrefs())
        assertEquals(
            "#12, other/tools#13, #14, $comment, $query, other/tools@a5c3785, and $issue.",
            document.plainText,
        )
    }

    @Test
    fun skipsCodeExistingLinksEscapedTokensAndFalsePositives() {
        val source = """
            Escaped: \@alice, \#123, octo\/repo#124, name\@example.org, &#64;bob, and &#35;125.
            In code `@alice #126 $CommitSha` and <kbd>@alice</kbd>.
            [@explicit #127](https://example.org) and https://example.org/path#128.
            Not x@alice, @bad--login, @org/team/extra, what#129, /docs#130, foo/#131,
            #12px, #123456hex, 1234567, deadbee, or a@broken+host.test.

            ```text
            @alice example.org/#132 x@example.com $CommitSha
            ```

            Real: @ok, #133, mail@example.net.
        """.trimIndent()
        val document = MarkdownParser.parse(source, HtmlParseOptions(pageUrl = "$Repo/issues/4"))
        assertEquals(
            listOf("https://example.org", "https://example.org/path#128", "$Origin/ok", "$Repo/issues/133", "mailto:mail@example.net"),
            document.hrefs(),
        )
        assertTrue(document.plainText.contains("Escaped: @alice, #123, octo/repo#124, name@example.org, @bob, and #125."))
        assertTrue(document.plainText.contains("@alice #126 $CommitSha"))
    }

    @Test
    fun requiresGithubConversationContextForReferencesButNotForStandardAutolinks() {
        val issue = "$Repo/issues/7"
        val source = "@octocat #6 other/tools#7 $CommitSha $issue team@example.org"
        val contexts = listOf(
            HtmlParseOptions(),
            HtmlParseOptions(pageUrl = "$Repo/blob/main/README.md", repositoryRootUrl = Repo),
            HtmlParseOptions(pageUrl = "$Repo/wiki/References", repositoryRootUrl = Repo),
            HtmlParseOptions(repositoryRootUrl = Repo, readme = true),
            HtmlParseOptions(pageUrl = "$Origin/other/tools/issues/9", repositoryRootUrl = Repo),
            HtmlParseOptions(pageUrl = "https://github.com.evil.test/acme/widget/issues/9", repositoryRootUrl = Repo),
            HtmlParseOptions(repositoryRootUrl = "https://evil@github.com/acme/widget"),
            HtmlParseOptions(repositoryRootUrl = "$Origin/acme/%77idget"),
        )
        for (options in contexts) {
            val document = MarkdownParser.parse(source, options)
            assertEquals(listOf(issue, "mailto:team@example.org"), document.hrefs(), options.toString())
            assertEquals(source, document.plainText, options.toString())
        }
        val commonMark = MarkdownParser.parse(
            source,
            HtmlParseOptions(pageUrl = "$Repo/discussions/9"),
            MarkdownFlavor.COMMONMARK,
        )
        assertTrue(commonMark.hrefs().isEmpty())
        assertEquals(source, commonMark.plainText)
    }

    @Test
    fun trackedTasksUseRepositoryScopedSnapshotsAndKeepSourcePositions() {
        val options = HtmlParseOptions(
            pageUrl = "$Repo/issues/8",
            taskIssues = mapOf(
                "acme/widget#19" to GithubTaskIssue("Fix <b>literal</b> & #20", closed = true),
                "other/tools#19" to GithubTaskIssue("Still open", closed = false),
            ),
        )
        val source = "- [ ] #19\n  - [x] https://github.com/Other/Tools/issues/19\n- [ ] GH-19\n- [ ] Ship"
        val document = MarkdownParser.parse(source, options)
        val tasks = document.elements("input")
        assertEquals(listOf(true, false, true, false), tasks.map { it.semantic.task?.checked })
        assertEquals(listOf(' ', 'x', ' ', ' '), document.taskMarkerOffsets.map { source[it] })
        assertEquals(
            listOf("$Repo/issues/19", "$Origin/Other/Tools/issues/19", "$Repo/issues/19"),
            document.hrefs(),
        )
        assertEquals(
            listOf("Fix <b>literal</b> & #20 #19", "Still open Other/Tools#19", "Fix <b>literal</b> & #20 #19"),
            document.links().map { it.textContent() },
        )
        assertTrue("Still open Other/Tools#19" in document.plainText)
        val reopened = options.copy(taskIssues = mapOf("acme/widget#19" to GithubTaskIssue("Reopened", false)))
        val updated = MarkdownParser.parse(source, reopened)
        assertEquals(listOf(false, true, false, false), updated.elements("input").map { it.semantic.task?.checked })
        assertTrue("Reopened #19" in updated.plainText)
    }

    @Test
    fun taskExpansionLeavesOtherTextLinksAndMissingSnapshotsAlone() {
        val options = HtmlParseOptions(
            pageUrl = "$Repo/pull/1",
            taskIssues = mapOf("acme/widget#42" to GithubTaskIssue("Tracked title", closed = true)),
        )
        val source = """
            See #42

            - [ ] #43
            - [ ] other/widget#42
            - [ ] See #42
            - [ ] #42 and #42
            - [ ] `#42`
            - [ ] \#42
            - [ ] [custom]($Repo/issues/42)
            - [ ] $Repo/pull/42
            - [ ] $Repo/issues/42#issuecomment-1
        """.trimIndent()
        val document = MarkdownParser.parse(source, options)
        assertTrue(document.elements("input").all { it.semantic.task?.checked == false })
        assertTrue(document.links().all { it.semantic.taskIssue == null })
        assertTrue("Tracked title" !in document.plainText)
        assertTrue("custom" in document.plainText)
        for (context in listOf(options.copy(readme = true), options.copy(taskIssues = emptyMap()))) {
            assertEquals("#42", MarkdownParser.parse("- [ ] #42", context).plainText)
        }
        assertTrue("Tracked title" !in MarkdownParser.parse("- [ ] #42", options, MarkdownFlavor.COMMONMARK).plainText)
    }

    @Test
    fun retainsProseWhenLinksWouldExceedTheNodeOrDepthBudget() {
        for (options in listOf(
            HtmlParseOptions(repositoryRootUrl = Repo, maxNodes = 3),
            HtmlParseOptions(repositoryRootUrl = Repo, maxDepth = 2),
        )) {
            val document = MarkdownParser.parse("#19 #20", options)
            assertEquals("#19 #20", document.plainText)
            assertTrue(document.links().isEmpty())
        }
    }

    private fun Document.hrefs(): List<String> = links().mapNotNull { it.attr("href") }

    private fun Document.links() = elements("a")

    private fun Document.elements(tag: String): List<HtmlElement> = buildList {
        fun visit(nodes: List<HtmlNode>) {
            for (node in nodes) if (node is HtmlElement) {
                if (node.tag == tag) add(node)
                visit(node.children)
            }
        }
        visit(children)
    }

    private companion object {
        const val Origin = "https://github.com"
        const val Repo = "$Origin/acme/widget"
        const val CommitSha = "a5c3785ed8d6a35868bc169f07e40e889087fd2e"
    }
}
