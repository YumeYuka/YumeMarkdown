# YumeMarkdown

**English** | [简体中文](README.zh-CN.md)

Render Markdown and GitHub HTML natively in Compose Multiplatform on Android, desktop JVM, iOS, and the web (Wasm). No WebView required.

[Quick start](#quick-start) · [Modules and platforms](#modules-and-platforms) · [Examples](#examples) · [Run the sample app](#run-the-sample-app) · [License](#license)

<p align="center">
  <img src="docs/images/light.png" width="49%" alt="Light theme with a GitHub alert, task list, table, and highlighted Kotlin code">
  <img src="docs/images/dark.png" width="49%" alt="The same Markdown document in the dark theme">
</p>

Pass in Markdown source or HTML returned by the GitHub API. YumeMarkdown parses and sanitizes both locally, then renders them with the same Compose components. If you only need the document tree, use `core` without Compose.

- **GitHub formatting:** Light and dark themes, tables, task lists, strikethrough, all five alert types, footnotes, emoji shortcodes, and heading anchors.
- **Code and graphics:** Syntax highlighting, copy and wrap controls, math, Mermaid diagrams, and inline SVG.
- **Long documents:** Load blocks lazily in a standalone reader or add them to an existing `LazyColumn` so the article and comments scroll together.

## Quick start

You can use YumeMarkdown from source in an existing Compose Multiplatform project without publishing any artifacts. Clone the repository next to your app's project directory:

```sh
git clone https://github.com/YumeYuka/YumeMarkdown.git
```

Add the following to your app's `settings.gradle.kts`:

```kotlin
includeBuild("../YumeMarkdown")
```

Declare the dependency in your Compose module. Gradle resolves it from the included build, so you don't need a version number:

```kotlin
// build.gradle.kts
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("moe.yumeyuka.markdown:compose")
    }
}
```

Render your first document in `commonMain`:

```kotlin
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.Markdown

@Composable
fun Welcome() {
    Markdown(content = "# Hello, Compose\n\n- [x] **Markdown** is ready")
}
```

`Markdown` uses GitHub Flavored Markdown (GFM) by default and leaves scrolling to its parent. For a full-page reader, use `LazyMarkdown` instead.

<details>
<summary>Use a local Maven repository instead</summary>

Run `./gradlew publishToMavenLocal` from the YumeMarkdown root. Add `mavenLocal()` to your app's dependency repositories, remove `includeBuild`, and specify a version, for example `implementation("moe.yumeyuka.markdown:compose:0.1.0-SNAPSHOT")`. Check `VERSION_NAME` in [gradle.properties](gradle.properties) for the current local version.

</details>

## Modules and platforms

All modules use the Maven group `moe.yumeyuka.markdown`. The `compose` module exposes `core` as an API dependency, so you don't need to declare both.

| Module | Purpose | Targets |
| --- | --- | --- |
| [`core`](core) | Offline parsing, HTML sanitization, and an immutable `Document` tree | JVM, iOS, JS, Wasm JS |
| [`compose`](compose) | Document rendering, lazy lists, GitHub themes, and inline graphics | Android API 33+, desktop JVM, iOS, web (Wasm) |
| [`material3`](material3) | Apply the current `MaterialTheme` with `material3HtmlStyles()` | Same as `compose` |
| [`coil`](coil) | Load images with Coil 3 using `coilHtmlSlots()` | Same as `compose` |
| [`sketch`](sketch) | Load images with Sketch 4 using `sketchHtmlSlots()` | Same as `compose` |

The parser makes no network requests. Inline SVG works without an image loader. For remote images, choose one of the image adapters or implement `NativeHtmlSlots.image`. Android apps need the `INTERNET` permission to fetch images. Browsers enforce cross-origin restrictions.

## Examples

### Display a long document or server-rendered HTML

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

For an HTML fragment, call `Html(content = source)` directly. To parse Markdown without GFM extensions, pass `parser = DocumentParser.CommonMark`.

### Match GitHub's formatting for a page

GitHub treats some text differently in a README and a comment. For example, `#42` in a comment can link to an issue in the current repository. Pass the page URL through `HtmlParseOptions` to supply this context without a GitHub token:

```kotlin
import moe.yumeyuka.markdown.core.HtmlParseOptions
import moe.yumeyuka.markdown.core.MarkdownParser

fun parseComment(source: String) = MarkdownParser.parse(
    markdown = source,
    options = HtmlParseOptions(pageUrl = "https://github.com/octocat/Hello-World/issues/1"),
)
```

- Issue, pull request, and discussion URLs enable comment-style line breaks, repository references, and inline color previews.
- If you only know the repository URL, set `repositoryRootUrl`. For a README, set `readme = true` to leave repository references as plain text.
- `MarkdownParser.parse` runs synchronously. Parse long documents off the UI thread, or use `rememberMarkdownDocument` in Compose to observe the `Loading`, `Ready`, and `Failed` states.

### Add a document to an existing list

If you already have a `Document`, you can render it with `MarkdownDocument(document)`. To display a post and its comments in a single list, use the `markdown` extension instead of nesting vertical scroll containers:

```kotlin
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.MarkdownDefaults
import moe.yumeyuka.markdown.compose.markdown
import moe.yumeyuka.markdown.compose.rememberNativeHtmlBlocksState
import moe.yumeyuka.markdown.core.Document

@Composable
fun ThreadBody(document: Document, comments: List<String>) {
    val blocks = rememberNativeHtmlBlocksState(
        content = document,
        style = MarkdownDefaults.style(),
        actions = MarkdownDefaults.actions(),
    )
    LazyColumn {
        markdown(key = "post", state = blocks)
        items(comments.size) { index -> BasicText(comments[index]) }
    }
}
```

Give each document in the same list a unique, stable `key`.

### Customize rendering

| To customize | Use |
| --- | --- |
| Theme, colors, typography, or UI strings | [`MarkdownDefaults.style(dark = true)`](compose/src/MarkdownDefaults.kt) and [`HtmlStyles`](compose/src/HtmlStyles.kt) |
| Links, task checkboxes, or rendering errors | `onOpenLink`, `onTaskChanged`, and `onError` in [`NativeHtmlActions`](compose/src/NativeHtmlApi.kt) |
| Images, media, icons, or action buttons | [`NativeHtmlSlots`](compose/src/NativeHtmlApi.kt) |
| Block rendering or syntax highlighting | Implement `renderBlock` or `highlight` in a [`MarkdownExtension`](compose/src/MarkdownExtension.kt). Put your extensions before `MarkdownDefaults.extensions` to keep the built-in fallbacks. |
| Math, Mermaid, or SVG support | Set `math`, `mermaid`, or `svg` to `false` in [`HtmlParseOptions.features`](core/src/HtmlModel.kt) to disable it. |

## Support and limitations

YumeMarkdown renders documents and comments, not full web pages. It doesn't execute scripts or query GitHub to resolve short commit hashes, check permissions or reference status, or expand custom autolinks.

| Content | Coverage |
| --- | --- |
| Syntax highlighting | Preserves GitHub's `pl-*` classes in HTML. Built-in highlighting covers Kotlin, Java, JS/TS, Python, C/C++, SQL, Diff, and more. Unknown languages and blocks that exceed the highlighting limits display as plain code. |
| Math | Inline and display math, including `math` fences. Supports fractions, roots, sums, matrices, and more. Each expression is limited to 1,024 characters. |
| Mermaid | Flowcharts and basic sequence diagrams. Flowcharts support up to 32 nodes and 48 edges. Unsupported diagrams display as source. |
| SVG | Static graphics and a subset of CSS keyframe and SMIL animations. Text uses system fonts. Embedded web fonts, complex `foreignObject` layouts, and the full browser CSS cascade aren't supported. |

## Run the sample app

The [sample app](sample/src/Sample.kt) lets you edit the source, compare GFM, CommonMark, and HTML, and switch between GitHub and Material 3 styles in light or dark mode.

Building from source requires JDK 21 and Android SDK Platform 37.2. Set `ANDROID_HOME` or add `sdk.dir` to `local.properties` at the repository root. JS and Wasm tasks also require Node.js 24 and npm. Run these commands from the YumeMarkdown root. On Windows, replace `./gradlew` with `gradlew.bat`.

| Target | Command |
| --- | --- |
| Launch the desktop app | `./gradlew :sample:run` |
| Start the browser development server | `./gradlew :sample:wasmJsBrowserDevelopmentRun` |
| Build the Android debug APK | `./gradlew :sample-android:assembleDebug` |
| Build the iOS simulator framework (macOS and Xcode) | `./gradlew :sample:linkDebugFrameworkIosSimulatorArm64` |

In your iOS app, import `YumeMarkdownSample` and present the view controller returned by [`MainKt.mainViewController()`](sample/iosMain/kotlin/Main.kt).

## Contributing

When reporting a rendering issue, include the smallest Markdown or HTML input that reproduces it, the target platform, the expected result, and a screenshot of the actual output. For parser or layout changes, add a regression test and run the relevant tasks:

```sh
./gradlew :core:jvmTest :core:jsNodeTest :core:wasmJsNodeTest
./gradlew :compose:desktopTest :compose:testAndroidHostTest
```

See the [GitHub Actions workflow](.github/workflows/verify.yml) for the full set of platform checks and the release process.

## License

YumeMarkdown is licensed under [BSD-3-Clause-Clear](LICENSE). This license grants no express or implied patent rights.

The [gemoji data](core/src/GithubEmojiAliases.kt) is licensed under MIT. The [JetBrains Mono font](compose/src/wasmJsMain/composeResources/files/JetBrainsMono-OFL.txt) is licensed under the SIL Open Font License 1.1.
