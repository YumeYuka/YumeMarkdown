# YumeMarkdown usage guide

[Project home](../README.md) · **English** · [简体中文](guide.zh-CN.md)

[Rendering](#choose-a-renderer) · [GitHub context](#supply-github-page-context) · [Customization](#customize-rendering) · [Adapters](#add-optional-adapters) · [Limits](#offline-behavior-and-limits) · [Examples](#run-the-example-app) · [Contributing](#contributing)

## Choose a renderer

Use `Markdown` when the parent owns scrolling. Use `LazyMarkdown` for a standalone reader: it owns the scroll container and composes document blocks lazily. Both default to GitHub Flavored Markdown (GFM). Pass `DocumentParser.CommonMark` to omit the GFM extensions or `DocumentParser.Html` for an HTML fragment, such as one returned by the GitHub API.

```kotlin
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.LazyMarkdown
import moe.yumeyuka.markdown.core.DocumentParser

@Composable
fun Reader(source: String, isHtml: Boolean) {
    LazyMarkdown(
        content = source,
        parser = if (isHtml) DocumentParser.Html else DocumentParser.Gfm,
    )
}
```

For a non-scrolling HTML fragment, use `Html(content = source)`. For an already parsed `Document`, use `MarkdownDocument(document)` or `LazyMarkdown(document)`; neither reparses the source. If you only need the immutable document tree, use [`core`](../core) without Compose. The `compose` module already exposes `core` to consumers.

## Supply GitHub page context

The same text can mean different things in a README and a comment. For example, `#42` in a comment can link to an issue in the current repository. Pass the page URL in `HtmlParseOptions`; no GitHub token or API call is needed to interpret it.

```kotlin
import moe.yumeyuka.markdown.core.GithubReferenceSnapshot
import moe.yumeyuka.markdown.core.GithubReferenceState
import moe.yumeyuka.markdown.core.HtmlParseOptions
import moe.yumeyuka.markdown.core.MarkdownParser

fun parseComment(source: String) = MarkdownParser.parse(
    markdown = source,
    options = HtmlParseOptions(
        pageUrl = "https://github.com/octocat/Hello-World/issues/1",
        references = mapOf("octocat/hello-world#42" to GithubReferenceSnapshot("Update the guide", GithubReferenceState.PR_MERGED)),
    ),
)
```

- Issue, pull request, and discussion URLs enable comment-style line breaks, repository references, and inline color previews.
- Supply viewer-visible `references` keyed by lowercase `owner/repo#number`. In conversation lists, a standalone `#42`, `GH-42`, `owner/repo#42` or full issue, pull request or discussion URL expands to its title and state. In prose it stays short. Explicit link labels, review anchors and file links are preserved.
- A tracked checkbox follows the snapshot, not the source marker. Merged and closed PRs are checked; drafts and open PRs are not. An answer alone does not close a discussion. Missing snapshots leave ordinary links and task editing intact.
- In conversations, same-repository label URLs render as clickable badges. Names with periods and labels from other repositories remain URLs. Badge colors use the local theme, not remote label settings.
- For a GitHub README, set `repositoryRootUrl` and `readme = true`. Local GFM resolves `./docs/guide.md` and `/LICENSE` against the repository revision (`ref`, default `HEAD`). For nested READMEs, also supply the file’s `pageUrl` and its matching `ref`. Issue numbers remain plain text. Server HTML keeps its original site-relative link semantics.
- `MarkdownParser.parse` is synchronous. For large documents, parse off the UI thread where the target supports it, or use `rememberMarkdownDocument` in Compose to handle `MarkdownState.Loading`, `Ready`, and `Failed` yourself.

## Put a document in an existing lazy list

Use the `markdown` extension to make the document’s blocks items in the host `LazyColumn`. The post and its comments then scroll together, without a second vertical scroll container. If the list contains more than one document, give each a unique, stable key.

```kotlin
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.MarkdownDefaults
import moe.yumeyuka.markdown.compose.markdown
import moe.yumeyuka.markdown.compose.rememberNativeHtmlBlocksState
import moe.yumeyuka.markdown.core.Document

@Composable
fun ThreadBody(documentKey: String, document: Document, comments: List<String>) {
    val blocks = rememberNativeHtmlBlocksState(
        content = document,
        style = MarkdownDefaults.style(),
        actions = MarkdownDefaults.actions(),
    )
    LazyColumn {
        markdown(key = documentKey, state = blocks)
        items(comments.size) { index -> BasicText(comments[index]) }
    }
}
```

## Customize rendering

| To customize | Use |
| --- | --- |
| Light or dark mode, colors, typography, spacing, or UI strings | [`MarkdownDefaults.style(dark = true)`](../compose/src/commonMain/kotlin/MarkdownDefaults.kt) and [`HtmlStyles`](../compose/src/commonMain/kotlin/HtmlStyles.kt) |
| Show underlines on prose links only on hover or keyboard focus | `MarkdownDefaults.style().copy(underlineLinks = false)`. The demo starts in this mode; use **U** to toggle it. Explicit `<ins>` underlines are preserved. |
| Link handling, task checkbox changes, or rendering errors | `onOpenLink`, `onTaskChanged`, or `onError` in [`NativeHtmlActions`](../compose/src/commonMain/kotlin/NativeHtmlApi.kt) |
| Images, media, icons, or action buttons | [`NativeHtmlSlots`](../compose/src/commonMain/kotlin/NativeHtmlApi.kt) |
| Block rendering or syntax highlighting | `renderBlock` or `highlight` in [`MarkdownExtension`](../compose/src/commonMain/kotlin/MarkdownExtension.kt). Put custom extensions before `MarkdownDefaults.extensions` to keep the built-in fallbacks. |
| Math, Mermaid, or SVG | Set `math`, `mermaid`, or `svg` to `false` in [`HtmlParseOptions.features`](../core/src/commonMain/kotlin/HtmlModel.kt) to disable the corresponding feature. |

## Add optional adapters

Add the adapter you need under the Maven group `moe.yumeyuka.markdown` to your Compose module’s `commonMain` dependencies.

| Module | How to use it |
| --- | --- |
| [`coil`](../coil) | Pass `coilHtmlSlots()` as `slots` to load images with Coil 3. |
| [`sketch`](../sketch) | Pass `sketchHtmlSlots()` as `slots` to load images with Sketch 4. |

Pick one image adapter, or supply your own `NativeHtmlSlots.image`. Android apps need the `INTERNET` permission for remote images; browser requests are subject to cross-origin restrictions. Inline SVG does not need an image adapter.

## Use your app theme

If your app already uses Material 3, map its colors and typography to `HtmlStyles` in the app instead of adding a theme adapter. Other design systems can pass the same values without Material. The GitHub palette supplies the remaining colors, including syntax highlighting.

```kotlin
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import moe.yumeyuka.markdown.compose.Markdown
import moe.yumeyuka.markdown.compose.MarkdownDefaults

@Composable
fun ThemedArticle(source: String) {
    val colors = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge
    val defaults = MarkdownDefaults.style(dark = colors.surface.luminance() < colors.onSurface.luminance())
    val style = remember(defaults, colors, body) {
        defaults.copy(
            palette = defaults.palette.copy(
                textPrimary = colors.onSurface,
                background = colors.surface,
                link = colors.primary,
                codeBackground = colors.surfaceContainer,
            ),
            typography = defaults.typography.copy(
                bodyFontFamily = body.fontFamily ?: defaults.typography.bodyFontFamily,
                bodyFontSize = body.fontSize.takeIf { it.isSp && it.value > 0f }
                    ?: defaults.typography.bodyFontSize,
            ),
        )
    }
    Markdown(content = source, style = style)
}
```

## Use a local Maven repository

As an alternative to the composite build in the [README](../README.md), run `./gradlew publishToMavenLocal` from the YumeMarkdown checkout. Remove `includeBuild` for YumeMarkdown, add `mavenLocal()` to your app’s dependency repositories, and use versioned coordinates, for example `implementation("moe.yumeyuka.markdown:compose:0.1.0-SNAPSHOT")`. Use the `VERSION_NAME` in [gradle.properties](../gradle.properties) for your checkout, including for any adapters.

## Offline behavior and limits

Desktop JVM and Wasm use the bundled Inter and JetBrains Mono fonts by default. Set custom prose and code fonts separately with `HtmlTypography`. On Wasm, Compose may download fallback fonts for missing glyphs such as Chinese characters, kana, and emoji. For fully offline use, bundle fonts that cover the characters your app needs.

Markdown and HTML fragments are parsed and sanitized locally. YumeMarkdown does not render full web pages or execute scripts. It does not contact GitHub to resolve short commit hashes, check permissions or reference status, or expand custom autolinks. Image loading, if configured, is separate from parsing.

| Content | Coverage |
| --- | --- |
| Syntax highlighting | Preserves GitHub’s `pl-*` classes in HTML. Built-in highlighting covers Markdown (`markdown`, `md`, `gfm`), Kotlin, Java, JS/TS, Python, C/C++, SQL, Diff, and more. Unknown languages and blocks that exceed the highlighting limits display as plain code. |
| Math | Inline and display math, including `math` fences. Supports fractions, roots, sums, matrices, and more. Each expression is limited to 1,024 characters. |
| Mermaid | `graph` / `flowchart` in TD, TB, BT, LR and RL directions, 14 classic shapes, labeled and bidirectional links, branches, loops, and single-level `subgraph` groups. Also basic sequence diagrams. Up to 32 nodes and 48 edges. Nested groups, links to groups, scripts and unsupported syntax display as source. |
| SVG | Static graphics, concurrent CSS keyframes with per-segment easing, and a subset of SMIL. Supports timed `set` changes, local targets and timing references, compatible path morphs, and motion along lines, Bézier curves, elliptical arcs and multiple contours (including local `mpath` references). Playback pauses offscreen and respects disabled system animations where reported by Compose. Text uses system fonts. Event-driven animation, embedded web fonts, complex `foreignObject` layouts and the full browser CSS cascade are not supported. |

## Run the example app

The [playground](../example/shared/src/commonMain/kotlin/Sample.kt) uses one Compose UI on all four platforms. Choose an [example](../example/shared/src/commonMain/kotlin/DemoPage.kt) from the tabs or the first menu on a phone.

**Overview** indexes examples based on [Writing on GitHub](https://docs.github.com/en/get-started/writing-on-github). Inspect the read-only checklist, follow a footnote or expand the code block.

- **Syntax** covers six heading levels, styling, quotes, line breaks, nested lists, tables, five alerts, anchors, footnotes, emoji shortcodes, comments and escapes.
- **Images** shows relative paths, linked images and a `<picture>` that switches between **Red Fuji** and **Storm below Mount Fuji**. All five prints work offline. Pasting Markdown with external HTTPS images requests them from their hosts. The web demo uses browser image elements; native apps render downloaded SVGs locally. Failed images show alt text.
- **Discussion** and **References** cover tasks, colors, mentions, issues, PRs, discussions, review suggestions, commits and permalinks. **References** uses offline snapshots. Try checking the third task. The demo cannot apply review suggestions, close issues or merge PRs.
- **Code** and **Languages** cover indentation, fences, nested code blocks and every built-in highlighting language.
- **Math** and **Diagrams** show inline and display math, matrices, cases, Mermaid flowcharts and sequences. GeoJSON, TopoJSON and ASCII STL display as source only.
- **SVG**, **HTML** and **Long read** show an animated sailboat at moonrise, raw HTML and navigation through a long document.

Controls:

- Select **Source** to edit. Wide windows show a live preview beside the editor. On a phone, tap **Preview** to see your changes.
- Switch between **GFM**, **CommonMark**, and **HTML** without changing the source. Each example keeps its own draft and parser selection. **Reset** restores only the current example.
- Only **Discussion** (an editable issue) and **References** (an editable pull request) let you toggle GFM tasks in the preview, updating `[ ]` and `[x]` in the local draft. Document and README previews, raw HTML and unmapped tasks are read-only. You can edit the source of any example. Nothing is sent to GitHub.

Building from source requires JDK 21 and Android SDK Platform 37.2. Set `ANDROID_HOME` or set `sdk.dir` in `local.properties` at the repository root. JS and Wasm tasks also require Node.js 24 and npm. Run commands from the YumeMarkdown root; on Windows use `gradlew.bat` instead of `./gradlew`.

Building Android packages from source (including `includeBuild`) also requires [rustup](https://rustup.rs/) and `sdkmanager "ndk;27.1.12297006"`. Rustup provisions the pinned compiler and Android targets on first use. The `compose` AAR includes the native SVG renderer; consuming it from Maven requires no Rust toolchain or NDK.

| Target | Command |
| --- | --- |
| Launch the desktop app | `./gradlew :example:shared:run` |
| Build a runnable desktop JAR for the current OS | `./gradlew :example:shared:packageUberJarForCurrentOS` |
| Start the browser development server | `./gradlew :example:shared:wasmJsBrowserDevelopmentRun` |
| Build the Android debug APK | `./gradlew :example:android:assembleDebug` |
| Build the production web app | `./gradlew :example:shared:wasmJsBrowserDistribution` |
| Generate the iOS app project (macOS and Xcode) | `xcodegen generate --spec example/ios/project.yml` |

On macOS, install XcodeGen (`brew install xcodegen`), generate the project, and open `example/ios/YumeMarkdownDemo.xcodeproj`. Select the `YumeMarkdownDemo` scheme and an arm64 iPhone simulator, then run. The build embeds the shared Kotlin framework. For a device, select your signing team and a unique bundle identifier.

Serve `example/shared/build/dist/wasmJs/productionExecutable/` over HTTP rather than opening the HTML file directly. The desktop JAR in `example/shared/build/compose/jars/` runs with `java -jar` on the OS and architecture it was built for.

## Contributing

For rendering reports, include the smallest Markdown or HTML input that reproduces the issue, the target platform, the expected result, and a screenshot of the actual output. For parser or layout changes, add a regression test and run the relevant tasks:

```sh
./gradlew :core:jvmTest :core:jsNodeTest :core:wasmJsNodeTest
./gradlew :compose:desktopTest :compose:testAndroidHostTest
```

The [verification workflow](../.github/workflows/verify.yml) runs the playground tests, builds the Android, web and desktop demos, and checks local Maven publication on Ubuntu, including iOS device and simulator libraries. Download `yumemarkdown-android-debug`, `yumemarkdown-web`, or `yumemarkdown-desktop-linux` under **Artifacts**.

To run the iPhone simulator tests, link the device framework and launch the demo, select **Run workflow** and enable **Run iPhone simulator tests and build the iOS demo on macOS**. This optional check does not block the [release workflow](../.github/workflows/release.yml), which stages a version on Ubuntu only after the same commit has passed push verification on `main`.

To publish the [web demo](https://yumeyuka.github.io/YumeMarkdown/), select **GitHub Actions** under **Settings → Pages → Build and deployment → Source** in YumeMarkdown. Once Pages is enabled, pushes to `main` and manual runs of **YumeMarkdown** on `main` deploy the web build after the browser tests pass. Pull requests only build and test the demo.

## Licenses

YumeMarkdown is licensed under [BSD-3-Clause-Clear](../LICENSE), which grants no express or implied patent rights.

- [resvg](https://github.com/linebender/resvg) for Android SVG rendering: Apache-2.0 or MIT.
- [gemoji data](../core/src/commonMain/kotlin/GithubEmojiAliases.kt): [MIT](https://github.com/github/gemoji/blob/fadaeaf1f1a9be82b321316a6c5502e43138b2f6/LICENSE)
- Desktop JVM and Wasm bundle [Inter 4.1](https://github.com/rsms/inter/releases/tag/v4.1) for prose and JetBrains Mono for code. Both use the SIL Open Font License 1.1 ([Inter](../compose/src/desktopWebMain/composeResources/files/Inter-OFL.txt), [JetBrains Mono](../compose/src/desktopWebMain/composeResources/files/JetBrainsMono-OFL.txt)).
- Katsushika Hokusai, *Thirty-six Views of Mount Fuji*, c. 1830–32. The Metropolitan Museum of Art, [Open Access (CC0)](https://www.metmuseum.org/about-the-met/policies-and-documents/open-access): [Red Fuji](https://www.metmuseum.org/art/collection/search/57007), [Storm below Mount Fuji](https://www.metmuseum.org/art/collection/search/56229), [The Great Wave](https://www.metmuseum.org/art/collection/search/45434), [Ejiri](https://www.metmuseum.org/art/collection/search/56988), [Kajikazawa](https://www.metmuseum.org/art/collection/search/56727).
