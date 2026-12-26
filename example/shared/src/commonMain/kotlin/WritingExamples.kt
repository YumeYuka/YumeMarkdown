/*
 * Copyright (c) 2026 YumeYuka
 * All rights reserved.
 *
 * SPDX-License-Identifier: BSD-3-Clause-Clear
 */

package moe.yumeyuka.markdown.sample

internal fun imagesSource() = """
    # Five views of Mount Fuji

    Switch themes to see Katsushika Hokusai's **Red Fuji** give way to **Storm below Mount Fuji**.

    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="../assets/hokusai/storm.jpg">
      <source media="(prefers-color-scheme: light)" srcset="../assets/hokusai/red_fuji.jpg">
      <img alt="Mount Fuji rising above the clouds" src="../assets/hokusai/red_fuji.jpg" width="720">
    </picture>

    ## The Great Wave · Relative path

    ![Three boats beneath a breaking wave, with a tiny Mount Fuji in the distance](../assets/hokusai/wave.jpg "Under the Wave off Kanagawa")

    From `docs/`, open a [sibling file](./guide.md), go up to the [README](../README.md), or start at the [repository root](/LICENSE).

    ## Ejiri · Linked image

    Select the print to return to the top. The reference path starts at the repository root.

    [![A gust carries sheets of paper above travelers on a winding path][ejiri]](#five-views-of-mount-fuji)

    [ejiri]: /assets/hokusai/ejiri.jpg "Ejiri in Suruga Province"

    ## Kajikazawa · Absolute URL

    ![A fisherman casting lines from a rocky ledge](https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/hokusai/kajikazawa.jpg)

    *Thirty-six Views of Mount Fuji*, c. 1830–32 · The Metropolitan Museum of Art, Open Access.

    All five prints are bundled. Edit a path to see the alt text instead.
""".trimIndent()

private const val revision = "bc6c0e4b38cea529fb89944d4143c9fabfe40dfb"

internal fun referencesSource() = """
    # References in a pull request

    ## Task references

    - [x] #739
    - [ ] https://github.com/octo-org/octo-repo/issues/740
    - [ ] Add delight to the experience when all tasks are complete :tada:

    ## Pull requests

    - [ ] #741
    - [ ] GH-742
    - [x] https://github.com/octo-org/octo-repo/pull/743
    - [x] octo-org/tools#44

    Draft, open, merged and closed without merging, in order. These boxes follow offline snapshots. Only the plain task above is editable.

    ## Discussions

    - https://github.com/octo-org/octo-repo/discussions/745
    - #746
    - #747

    In prose, #741 and https://github.com/octo-org/octo-repo/pull/743 stay short. [Review the changes](https://github.com/octo-org/octo-repo/pull/743/files) keeps its label.

    ## Review comments

    Use a `suggestion` fence in a line review to propose a replacement:

    ```suggestion
    return tasks.filter { it.isOpen }
    ```

    Without a selected diff and review permissions this is just code. Compare the original and proposed lines:

    ```diff
    -return tasks
    +return tasks.filter { it.isOpen }
    ```

    ## People and teams

    Thanks @YumeYuka for the review. Could @github/docs check the wording? :+1:

    ## Issues and pull requests

    - Same repository: #12 and GH-13
    - Across repositories: github/docs#14 and jlord/sheetsee.js#26
    - Issue URL: https://github.com/octo-org/octo-repo/issues/15
    - Pull request URL: https://github.com/github/docs/pull/16
    - Keep a custom title: [review notes](https://github.com/github/docs/pull/16)

    To start a task description with parentheses, escape the first one: \(Optional) Ask for a second review.

    ## Commits

    - Full SHA: $revision
    - Owner and SHA: octo-org@$revision
    - Repository and SHA: octo-org/octo-repo@$revision
    - Commit URL: https://github.com/octo-org/octo-repo/commit/$revision

    ## Permalinks and attachments

    [A range of source lines](https://github.com/YumeYuka/YumeMarkdown/blob/$revision/core/src/commonMain/kotlin/DocumentParser.kt#L10-L19) · [One Markdown line](https://github.com/YumeYuka/YumeMarkdown/blob/$revision/README.md?plain=1#L5) · [Attached screenshot](https://raw.githubusercontent.com/YumeYuka/YumeMarkdown/main/assets/profile.png)

    ## Automatic links

    https://docs.github.com and www.github.com become links, as do help@example.org and <review@example.org>. Angle brackets work for URLs too: <https://github.com>.

    Keep tokens literal with escapes (\@YumeYuka, \#12) or code (`@github/docs`, `GH-13`). An explicit [#17](https://github.com/github/docs/issues/17) keeps its own target.

    ## What stays on GitHub

    Closes #12, FIXES: github/docs#14, resolves #15. Duplicate of #16.

    GitHub recognizes `close`, `fix` and `resolve` (also `closes`, `closed`, `fixes`, `fixed`, `resolves`, `resolved`) in PR descriptions targeting the default branch. Repeat the keyword for each issue. The preview only links the references; it cannot close issues, send notifications or upload files.

    Same-repository label: https://github.com/octo-org/octo-repo/labels/good%20first%20issue

    A different repository's label, https://github.com/github/docs/labels/enhancement, stays a URL. Custom references like `TEAM-42` need repository settings; short hashes need a lookup.
""".trimIndent()

internal fun mathSource() = $$$"""
    # Mathematical expressions

    ## Inline math

    A right triangle has a diagonal of $\sqrt{a^2+b^2}$. Subscripts and exponents can share a base: $x_i^2$.

    Backticks inside the dollar signs protect Markdown punctuation: $`\sqrt{3x-1}+(1+x)^2`$.

    ## Display math

    Use double dollar signs on their own lines for a centered expression.

    $$
    \sum_{i=1}^n \left(\frac{x_i}{n}\right)^2
    $$

    ## Math fences

    A matrix with a cube root:

    ```math
    \begin{bmatrix}1 & \sqrt[3]{x} \\ 0 & 1\end{bmatrix}
    ```

    A piecewise definition:

    ```math
    f(x)=\begin{cases}x & x \ge 0 \\ -x & x < 0\end{cases}
    ```

    Aligned steps:

    ```math
    \begin{aligned}x&=1\\y&=\left|a\rightarrow b\right|\end{aligned}
    ```

    ## Literal dollar signs

    Split <span>$</span>100 between two people: $100/2=50$. Compare escaped \$x\$ with code `$x$`.

    In math, escape the currency sign: $`\sqrt{\$4}`$.

    The renderer lays out a subset of TeX locally, not a full MathJax runtime.
""".trimIndent()

internal fun languagesSource() = """
    # Syntax highlighting

    Try editing a language identifier. Unknown languages keep their source as plain code.

    [Applications](#applications) · [Systems](#systems) · [Web](#web) · [Scripts](#scripts) · [Data](#data) · [Review](#review)

    ## Applications

    ```kotlin
    val level: Int? = null
    ```

    ```java
    final int samples = 3;
    ```

    ```csharp
    public record Station(string Name);
    ```

    ```swift
    let station: String = "North Pier"
    ```

    ## Systems

    ```c
    const double scale = 0.01;
    ```

    ```cpp
    constexpr auto limit = 100u;
    ```

    ```go
    func double(n int) int { return n * 2 }
    ```

    ```rust
    let height: Option<i32> = Some(84);
    ```

    ## Web

    ```javascript
    const label = value => value ?? "No reading";
    ```

    ```typescript
    type Reading = { cm: number | null };
    ```

    ```html
    <span class="gauge">84 cm</span>
    ```

    ```css
    .gauge { color: #0969da; }
    ```

    ```xml
    <station id="north"><cm>84</cm></station>
    ```

    ## Scripts

    ```python
    def fresh(age):
        return age < 300
    ```

    ```ruby
    puts "Current" if age < 300
    ```

    ```php
    <?php echo ${'$'}level ?? 'No reading'; ?>
    ```

    ```shell
    printf '%s\n' "${'$'}STATION"
    ```

    ## Data

    ```json
    { "height": 84, "valid": true }
    ```

    ```jsonc
    { "height": null } // no measurement
    ```

    ```yaml
    station: north
    enabled: true
    ```

    ```toml
    [station]
    interval = 300
    ```

    ```sql
    SELECT height FROM readings WHERE valid = true;
    ```

    ## Review

    ```diff
    -interval = 600
    +interval = 300
    ```

    ```markdown
    ## Review **North Pier**
    - [ ] Check the [log](./log.md)
    ```

    [Back to languages](#syntax-highlighting)
""".trimIndent()
