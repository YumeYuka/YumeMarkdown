# YumeMarkdown

**English** | [简体中文](README.zh-CN.md)

A native Markdown and GitHub HTML renderer for Compose Multiplatform. No WebView required.

[![Build](https://github.com/YumeYuka/YumeMarkdown/actions/workflows/verify.yml/badge.svg?branch=main)](https://github.com/YumeYuka/YumeMarkdown/actions/workflows/verify.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF)](gradle/libs.versions.toml)
[![Compose plugin](https://img.shields.io/badge/Compose_plugin-1.13.0-4285F4)](gradle/libs.versions.toml)
[![License](https://img.shields.io/badge/License-BSD--3--Clause--Clear-blue)](LICENSE)

## Supported platforms

![Android API 24+](https://img.shields.io/badge/Android-API_24%2B-3DDC84?logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-000000?logo=apple&logoColor=white)
![Desktop JVM](https://img.shields.io/badge/Desktop-JVM-007396?logo=openjdk&logoColor=white)
![Web Wasm](https://img.shields.io/badge/Web-Wasm-654FF0?logo=webassembly&logoColor=white)

The parser also runs on Kotlin/JS without Compose. It parses and sanitizes documents locally, without calling the GitHub API.

## Demo

Explore [editable examples](example/shared/src/commonMain/kotlin/DemoPage.kt) based on [Writing on GitHub](https://docs.github.com/en/get-started/writing-on-github) on Android, desktop, iOS, or the web. Compare GFM and CommonMark in **Syntax**, switch light and dark pictures in **Images**, or check a task in **Discussion** and watch the source change.

[Try it online](https://yumeyuka.github.io/YumeMarkdown/) · [Run locally](docs/guide.md#run-the-example-app) · [Download demo builds](https://github.com/YumeYuka/YumeMarkdown/actions/workflows/verify.yml)

## Modules

| Module | What it provides |
| --- | --- |
| [`core`](core) | Offline parsing and an immutable document tree. No UI dependencies. |
| [`compose`](compose) | Native rendering, lazy lists, GitHub themes, syntax highlighting, math, Mermaid, and inline SVG. Includes `core`. |
| [`coil`](coil) | Remote images via Coil 3. |
| [`sketch`](sketch) | Remote images via Sketch 4. |

`compose` needs neither a Material theme nor an image loader. For an existing theme, [pass your own colors and typography](docs/guide.md#use-your-app-theme).

## Getting started

Clone [YumeMarkdown](https://github.com/YumeYuka/YumeMarkdown) next to your app and include it as a Gradle composite build. This uses the local source without a published version.
For Android source builds, also install [rustup and the Android NDK](docs/guide.md#run-the-example-app). Applications using the published AAR do not need either tool.

```kotlin
// settings.gradle.kts
includeBuild("../YumeMarkdown")
```

```kotlin
// build.gradle.kts
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("moe.yumeyuka.markdown:compose")

        // Optional: choose one remote image loader.
        // implementation("moe.yumeyuka.markdown:coil")
        // implementation("moe.yumeyuka.markdown:sketch")
    }
}
```

## Usage

Use `Markdown` for text inside a scrollable parent, `Html` for a GitHub HTML fragment, or `LazyMarkdown` for a full-page reader.

```kotlin
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.Html
import moe.yumeyuka.markdown.compose.LazyMarkdown
import moe.yumeyuka.markdown.compose.Markdown

@Composable
fun Greeting() {
    Markdown(content = "# Hello, Compose\n\n- [x] **Markdown** is ready")
}

@Composable
fun Comment(html: String) {
    Html(content = html)
}

@Composable
fun Reader(source: String) {
    LazyMarkdown(content = source)
}
```

See the [guide](docs/guide.md) for GitHub page context, embedding blocks in a `LazyColumn`, custom rendering, and format limits.

## Screenshots

<p>
  <a href="assets/light.png"><img src="assets/light.png" width="49%" alt="GitHub light theme with an alert, tasks, a table, and Kotlin code"></a>
  <a href="assets/dark.png"><img src="assets/dark.png" width="49%" alt="The same document in the GitHub dark theme"></a>
</p>
