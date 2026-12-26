# YumeMarkdown

[English](README.md) | **简体中文**

用 Compose Multiplatform 原生渲染 Markdown 和 GitHub HTML，无需 WebView。

[![构建](https://github.com/YumeYuka/YumeMarkdown/actions/workflows/verify.yml/badge.svg?branch=main)](https://github.com/YumeYuka/YumeMarkdown/actions/workflows/verify.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF)](gradle/libs.versions.toml)
[![Compose 插件](https://img.shields.io/badge/Compose_plugin-1.13.0-4285F4)](gradle/libs.versions.toml)
[![许可证](https://img.shields.io/badge/License-BSD--3--Clause--Clear-blue)](LICENSE)

## 支持平台

![Android API 33+](https://img.shields.io/badge/Android-API_33%2B-3DDC84?logo=android&logoColor=white)
![iOS](https://img.shields.io/badge/iOS-000000?logo=apple&logoColor=white)
![桌面 JVM](https://img.shields.io/badge/Desktop-JVM-007396?logo=openjdk&logoColor=white)
![Web Wasm](https://img.shields.io/badge/Web-Wasm-654FF0?logo=webassembly&logoColor=white)

解析器还可以独立运行在 Kotlin/JS 上，不依赖 Compose。文档在本地解析和清洗，不会调用 GitHub API。

## 示例应用

在 Android、桌面、iOS 和 Web 上对照[在 GitHub 上写入](https://docs.github.com/zh/get-started/writing-on-github)体验[可编辑示例](example/shared/src/commonMain/kotlin/DemoPage.kt)。在 **Syntax** 比较 GFM 和 CommonMark，在 **Images** 切换明暗图片，在 **Discussion** 勾选任务并查看源码变化。**Profile** 用动态 [GitHub Card](https://github.com/ShiinaSaku/Github-Card) 和 [SVG 徽章、贡献日历、每周趋势及可点击的项目卡片](example/shared/src/commonMain/kotlin/ProfileArt.kt)展示个人主页。

[在线体验](https://yumeyuka.github.io/YumeMarkdown/) · [本地运行](docs/guide.zh-CN.md#运行示例应用) · [下载演示构建](https://github.com/YumeYuka/YumeMarkdown/actions/workflows/verify.yml)

## 模块

| 模块 | 功能 |
| --- | --- |
| [`core`](core) | 离线解析和不可变文档树，不依赖 UI 框架。 |
| [`compose`](compose) | 原生排版、懒列表、GitHub 主题、代码高亮、公式、Mermaid 和内联 SVG。已包含 `core`。 |
| [`material3`](material3) | 从应用的 `MaterialTheme` 读取样式。 |
| [`coil`](coil) | 通过 Coil 3 加载远程图片。 |
| [`sketch`](sketch) | 通过 Sketch 4 加载远程图片。 |

## 快速开始

将 [YumeMarkdown](https://github.com/YumeYuka/YumeMarkdown) 克隆到应用工程的同级目录，使用 Gradle 组合构建直接接入本地源码，无需先发布依赖。

```kotlin
// settings.gradle.kts
includeBuild("../YumeMarkdown")
```

```kotlin
// build.gradle.kts
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("moe.yumeyuka.markdown:compose")

        // 可选：沿用应用的 Material 3 主题。
        // implementation("moe.yumeyuka.markdown:material3")

        // 可选：选择一个远程图片加载器。
        // implementation("moe.yumeyuka.markdown:coil")
        // implementation("moe.yumeyuka.markdown:sketch")
    }
}
```

## 用法

外层已有滚动容器时使用 `Markdown`，显示 GitHub HTML 片段时使用 `Html`，整页阅读器使用 `LazyMarkdown`。

```kotlin
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.Html
import moe.yumeyuka.markdown.compose.LazyMarkdown
import moe.yumeyuka.markdown.compose.Markdown

@Composable
fun Greeting() {
    Markdown(content = "# Hello, Compose\n\n- [x] **Markdown** 已就绪")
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

GitHub 页面上下文、在 `LazyColumn` 中插入正文、自定义渲染和格式限制见[使用指南](docs/guide.zh-CN.md)。

## 效果截图

<p>
  <a href="assets/light.png"><img src="assets/light.png" width="49%" alt="GitHub 浅色主题下的提示框、任务列表、表格和 Kotlin 代码"></a>
  <a href="assets/dark.png"><img src="assets/dark.png" width="49%" alt="同一篇文档在 GitHub 深色主题下的效果"></a>
</p>

<a href="assets/profile.png"><img src="assets/profile.png" width="640" alt="Mira Field 的示例主页：GitHub 名片、技术栈、贡献记录和精选项目"></a>

## 许可证

[BSD-3-Clause-Clear](LICENSE)。第三方数据和字体遵循[各自的许可证](docs/guide.zh-CN.md#许可证)。
