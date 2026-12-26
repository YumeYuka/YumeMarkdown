# YumeMarkdown

[English](README.md) | **简体中文**

用 Compose Multiplatform 原生渲染 Markdown 和 GitHub HTML。支持 Android、桌面 JVM、iOS 和 Web（Wasm），无需 WebView。

[快速开始](#快速开始) · [模块与平台](#模块与平台) · [使用示例](#使用示例) · [运行示例应用](#运行示例应用) · [许可证](#许可证)

<p align="center">
  <img src="docs/images/light.png" width="49%" alt="浅色主题：GitHub 提示框、任务列表、表格和 Kotlin 代码高亮">
  <img src="docs/images/dark.png" width="49%" alt="同一篇 Markdown 在深色主题下的渲染效果">
</p>

YumeMarkdown 可以直接显示本地 Markdown，也可以接收 GitHub API 返回的 HTML。两种输入都在本地解析、清洗，再由同一套 Compose 组件排版。只需要文档树时，可以单独使用不依赖 Compose 的 `core` 模块。

- **GitHub 风格**：明暗主题、表格、任务列表、删除线、五种提示框、脚注、表情短码和标题锚点。
- **代码与图形**：语法高亮、复制和换行，内置数学公式、Mermaid 图表及内联 SVG 渲染。
- **长文档**：按块懒加载，也能把正文插入已有的 `LazyColumn`，与标题、评论共用滚动状态。

## 快速开始

以下示例使用 Gradle 组合构建，适用于已有的 Compose Multiplatform 项目，不需要先发布依赖。将两个仓库放在同一目录下：

```sh
git clone https://github.com/YumeYuka/YumeMarkdown.git
```

在应用的 `settings.gradle.kts` 中加入：

```kotlin
includeBuild("../YumeMarkdown")
```

在使用 Compose 的模块中添加依赖。组合构建会使用本地源码，不需要写版本号：

```kotlin
// build.gradle.kts
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("moe.yumeyuka.markdown:compose")
    }
}
```

在 `commonMain` 中显示第一篇文档：

```kotlin
import androidx.compose.runtime.Composable
import moe.yumeyuka.markdown.compose.Markdown

@Composable
fun Welcome() {
    Markdown(content = "# Hello, Compose\n\n- [x] **Markdown** 已就绪")
}
```

`Markdown` 默认使用 GitHub Flavored Markdown（GFM），不创建滚动容器。整页阅读器可以直接换成 `LazyMarkdown`。

<details>
<summary>使用本地 Maven 仓库</summary>

在 YumeMarkdown 根目录运行 `./gradlew publishToMavenLocal`，然后在应用的依赖仓库中加入 `mavenLocal()`。移除 `includeBuild`，改用带版本号的依赖，例如 `implementation("moe.yumeyuka.markdown:compose:0.1.0-SNAPSHOT")`。本地版本以 [gradle.properties](gradle.properties) 的 `VERSION_NAME` 为准。

</details>

## 模块与平台

所有模块使用同一个 Maven group：`moe.yumeyuka.markdown`。`compose` 已导出 `core`，无需重复声明。

| 模块 | 用途 | 目标平台 |
| --- | --- | --- |
| [`core`](core) | 离线解析、HTML 清洗、不可变 `Document` | JVM、iOS、JS、Wasm JS |
| [`compose`](compose) | 正文、懒列表、GitHub 主题和内联图形 | Android 33+、桌面 JVM、iOS、Web Wasm |
| [`material3`](material3) | 通过 `material3HtmlStyles()` 使用当前 `MaterialTheme` | 同 `compose` |
| [`coil`](coil) | 通过 `coilHtmlSlots()` 接入 Coil 3 | 同 `compose` |
| [`sketch`](sketch) | 通过 `sketchHtmlSlots()` 接入 Sketch 4 | 同 `compose` |

解析器不会请求网络。内联 SVG 无需图片加载器；远程图片可选用一个图片适配器，也可以自行实现 `NativeHtmlSlots.image`。Android 应用需声明 `INTERNET` 权限，浏览器仍受跨域策略限制。

## 使用示例

### 显示长文档或服务端 HTML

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

只显示一段 HTML 时可直接调用 `Html(content = source)`。不需要 GFM 扩展时，传入 `parser = DocumentParser.CommonMark`。

### 按 GitHub 页面类型解析

同一段文字在 README 和评论里有不同的含义。例如，评论里的 `#42` 可以链接到当前仓库的 Issue。使用 `HtmlParseOptions` 提供页面上下文，无需 GitHub 令牌：

```kotlin
import moe.yumeyuka.markdown.core.HtmlParseOptions
import moe.yumeyuka.markdown.core.MarkdownParser

fun parseComment(source: String) = MarkdownParser.parse(
    markdown = source,
    options = HtmlParseOptions(pageUrl = "https://github.com/octocat/Hello-World/issues/1"),
)
```

- Issue、Pull Request 和 Discussion 页面启用评论换行、仓库引用和行内颜色预览。
- 只知道仓库地址时，使用 `repositoryRootUrl`。渲染 README 时设置 `readme = true`，避免展开仓库引用。
- `MarkdownParser.parse` 是同步调用。长文档建议在后台解析；Compose 中可用 `rememberMarkdownDocument` 获取 `Loading`、`Ready` 和 `Failed` 状态。

### 把正文插入已有列表

已有 `Document` 时，可直接用 `MarkdownDocument(document)` 渲染。若页面还包含评论等列表项，用 `markdown` 将正文拆成同一个列表中的条目，避免嵌套纵向滚动容器：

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

同一列表中有多篇文档时，为每篇文档提供唯一且稳定的 `key`。

### 自定义渲染

| 需求 | 入口 |
| --- | --- |
| 指定明暗模式、配色、排版或文案 | [`MarkdownDefaults.style(dark = true)`](compose/src/MarkdownDefaults.kt)、[`HtmlStyles`](compose/src/HtmlStyles.kt) |
| 处理链接、任务勾选或渲染错误 | [`NativeHtmlActions`](compose/src/NativeHtmlApi.kt) 的 `onOpenLink`、`onTaskChanged`、`onError` |
| 替换图片、媒体、图标或操作按钮 | [`NativeHtmlSlots`](compose/src/NativeHtmlApi.kt) |
| 扩展块级渲染或代码高亮 | [`MarkdownExtension`](compose/src/MarkdownExtension.kt) 的 `renderBlock`、`highlight`。自定义扩展放在 `MarkdownDefaults.extensions` 之前可保留内置回退 |
| 关闭数学公式、Mermaid 或 SVG | [`HtmlParseOptions.features`](core/src/HtmlModel.kt) 中的 `math`、`mermaid`、`svg` |

## 支持范围与限制

YumeMarkdown 面向文档和评论，不是浏览器，也不执行脚本。它不会查询 GitHub 的短提交哈希、权限、引用状态或自定义自动链接。

| 内容 | 支持范围 |
| --- | --- |
| 代码高亮 | 保留 GitHub HTML 的 `pl-*` 样式；内置 Kotlin、Java、JS/TS、Python、C/C++、SQL、Diff 等语言的词法高亮。未知语言或超出高亮预算时保留源码。 |
| 数学公式 | 支持行内公式、独立公式和 `math` 代码块，可排版分数、根式、求和和矩阵等。每个表达式最多 1,024 个字符。 |
| Mermaid | 支持流程图和基础时序图。流程图最多 32 个节点、48 条连线；不支持的图表保留源码。 |
| SVG | 支持静态图形及部分 CSS 关键帧和 SMIL 动画。使用系统字体，不支持嵌入网页字体、复杂 `foreignObject` 布局或完整浏览器 CSS 级联。 |

## 运行示例应用

[示例应用](sample/src/Sample.kt) 可编辑源码、对比 GFM、CommonMark 和 HTML，并切换 GitHub 明暗主题与 Material 3 样式。

从源码构建需要 JDK 21 和 Android SDK Platform 37.2。通过 `ANDROID_HOME` 或根目录 `local.properties` 中的 `sdk.dir` 指定 SDK 路径。JS 和 Wasm 任务还需要 Node.js 24 与 npm。在 YumeMarkdown 根目录运行以下命令，Windows 使用 `gradlew.bat` 替代 `./gradlew`。

| 目标 | 命令 |
| --- | --- |
| 启动桌面应用 | `./gradlew :sample:run` |
| 启动浏览器开发服务器 | `./gradlew :sample:wasmJsBrowserDevelopmentRun` |
| 构建 Android 调试 APK | `./gradlew :sample-android:assembleDebug` |
| 构建 iOS 模拟器框架（macOS、Xcode） | `./gradlew :sample:linkDebugFrameworkIosSimulatorArm64` |

iOS 宿主导入 `YumeMarkdownSample` 后，通过 [`MainKt.mainViewController()`](sample/iosMain/kotlin/Main.kt) 挂载示例界面。

## 参与贡献

报告渲染问题时，请附上最小 Markdown 或 HTML 输入、目标平台、预期效果和实际截图。提交解析或排版改动时，请为对应场景添加回归用例，并运行相关测试：

```sh
./gradlew :core:jvmTest :core:jsNodeTest :core:wasmJsNodeTest
./gradlew :compose:desktopTest :compose:testAndroidHostTest
```

完整的平台检查和发布流程见 [GitHub Actions](.github/workflows/verify.yml)。

## 许可证

YumeMarkdown 采用 [BSD-3-Clause-Clear](LICENSE)，不授予任何明示或默示的专利许可。

[gemoji 表情数据](core/src/GithubEmojiAliases.kt) 和 [JetBrains Mono 字体](compose/src/wasmJsMain/composeResources/files/JetBrainsMono-OFL.txt) 分别遵循 MIT 和 SIL OFL 1.1 许可证。
