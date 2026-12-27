# YumeMarkdown 使用指南

[项目主页](../README.zh-CN.md) · [English](guide.md) · **简体中文**

[渲染](#选择渲染方式) · [GitHub 上下文](#提供-github-页面上下文) · [自定义](#自定义渲染) · [适配器](#添加可选适配器) · [限制](#离线行为与限制) · [示例](#运行示例应用) · [贡献](#参与贡献)

## 选择渲染方式

由父容器负责滚动时，使用 `Markdown`。独立的整页阅读器可用 `LazyMarkdown`，它自带滚动容器，按需渲染文档块。两者默认使用 GitHub Flavored Markdown（GFM）。不需要 GFM 扩展时传入 `DocumentParser.CommonMark`；显示 HTML 片段（例如 GitHub API 的返回内容）时传入 `DocumentParser.Html`。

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

显示无需独立滚动的 HTML 片段时，可用 `Html(content = source)`。已有解析好的 `Document` 时，使用 `MarkdownDocument(document)` 或 `LazyMarkdown(document)`，两者都不会重新解析源码。若只需要不可变的文档树，可单独使用不依赖 Compose 的 [`core`](../core)。`compose` 已将 `core` 作为 API 依赖导出，无需重复声明。

## 提供 GitHub 页面上下文

同一段文字在 README 和评论中的含义可能不同。例如，评论里的 `#42` 可以链接到当前仓库的 Issue。通过 `HtmlParseOptions` 传入页面 URL 即可识别这些引用，无需 GitHub 令牌或 API 请求。

```kotlin
import moe.yumeyuka.markdown.core.GithubReferenceSnapshot
import moe.yumeyuka.markdown.core.GithubReferenceState
import moe.yumeyuka.markdown.core.HtmlParseOptions
import moe.yumeyuka.markdown.core.MarkdownParser

fun parseComment(source: String) = MarkdownParser.parse(
    markdown = source,
    options = HtmlParseOptions(
        pageUrl = "https://github.com/octocat/Hello-World/issues/1",
        references = mapOf("octocat/hello-world#42" to GithubReferenceSnapshot("更新指南", GithubReferenceState.PR_MERGED)),
    ),
)
```

- Issue、Pull Request 和 Discussion 页面的 URL 会启用评论换行、仓库引用和行内颜色预览。
- 在 `references` 中按小写 `owner/repo#编号` 传入当前用户可见的快照。会话列表中，单独的 `#42`、`GH-42`、`owner/repo#42` 或完整议题、拉取请求、讨论 URL 会展开标题和状态。正文中保留短链接，自定义链接文字、评审锚点和文件链接不变。
- 关联任务的勾选框跟随快照，不能手动修改。已合并或已关闭的 PR 显示勾选，草稿和开放的 PR 不勾选。讨论有回答不等于已关闭。缺少快照时保留普通链接和任务编辑行为。
- 会话中，同仓库的标签 URL 显示为可点击徽标。名称含句点或跨仓库的标签保留原 URL。徽标使用本地主题色，不查询远端标签配置。
- 对于 GitHub README，请设置 `repositoryRootUrl` 和 `readme = true`。本地 GFM 会根据 `ref`（默认 `HEAD`）解析 `./docs/guide.md`、`/LICENSE` 等路径。对于子目录中的 README，还需传入文件的 `pageUrl` 和对应的 `ref`。Issue 编号保留为纯文本，服务端 HTML 中的站点相对链接不变。
- `MarkdownParser.parse` 是同步调用。处理长文档时，在目标平台支持的情况下将解析放到后台线程，或在 Compose 中用 `rememberMarkdownDocument` 自行处理 `MarkdownState.Loading`、`Ready` 和 `Failed` 状态。

## 把正文插入已有懒列表

使用 `markdown` 扩展函数，把文档块作为现有 `LazyColumn` 的条目。这样正文和评论能一起滚动，无需嵌套纵向滚动容器。同一列表中有多篇文档时，请为每篇文档提供唯一且稳定的键。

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

## 自定义渲染

| 需求 | 入口 |
| --- | --- |
| 设置明暗模式、配色、排版、间距或界面文案 | [`MarkdownDefaults.style(dark = true)`](../compose/src/commonMain/kotlin/MarkdownDefaults.kt) 和 [`HtmlStyles`](../compose/src/commonMain/kotlin/HtmlStyles.kt) |
| 普通链接仅在悬停或键盘聚焦时显示下划线 | `MarkdownDefaults.style().copy(underlineLinks = false)`。示例默认使用此模式，点顶部的 **U** 切换。`<ins>` 指定的下划线始终保留。 |
| 处理链接、任务勾选变化或渲染错误 | [`NativeHtmlActions`](../compose/src/commonMain/kotlin/NativeHtmlApi.kt) 的 `onOpenLink`、`onTaskChanged` 或 `onError` |
| 替换图片、媒体、图标或操作按钮 | [`NativeHtmlSlots`](../compose/src/commonMain/kotlin/NativeHtmlApi.kt) |
| 扩展块级渲染或代码高亮 | [`MarkdownExtension`](../compose/src/commonMain/kotlin/MarkdownExtension.kt) 的 `renderBlock` 或 `highlight`。将自定义扩展放在 `MarkdownDefaults.extensions` 之前可保留内置回退行为。 |
| 开关数学公式、Mermaid 或 SVG | 将 [`HtmlParseOptions.features`](../core/src/commonMain/kotlin/HtmlModel.kt) 中相应的 `math`、`mermaid` 或 `svg` 设为 `false`。 |

## 添加可选适配器

在应用的 Compose 模块中，将所需适配器添加到 `commonMain` 依赖。各适配器的 Maven group 均为 `moe.yumeyuka.markdown`。

| 模块 | 用法 |
| --- | --- |
| [`coil`](../coil) | 将 `coilHtmlSlots()` 传给 `slots` 参数，使用 Coil 3 加载图片。 |
| [`sketch`](../sketch) | 将 `sketchHtmlSlots()` 传给 `slots` 参数，使用 Sketch 4 加载图片。 |

选择一个图片适配器，或自行实现 `NativeHtmlSlots.image`。Android 应用需要声明 `INTERNET` 权限才能加载远程图片，浏览器请求则受跨域策略限制。内联 SVG 不需要图片适配器。

## 沿用应用主题

如果应用已经使用 Material 3，可以在应用侧把主题色和字体传入 `HtmlStyles`，不必额外引入主题适配模块。其他设计系统也可以直接提供这些值，不需要 Material。其余配色（包括代码高亮）继续使用 GitHub 主题。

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

## 使用本地 Maven 仓库

除了 [README](../README.zh-CN.md) 中的组合构建，还可以在 YumeMarkdown 根目录运行 `./gradlew publishToMavenLocal`。移除应用中引入 YumeMarkdown 的 `includeBuild`，在应用的依赖仓库中加入 `mavenLocal()`，再改用带版本号的坐标，例如 `implementation("moe.yumeyuka.markdown:compose:0.1.0-SNAPSHOT")`。库和适配器的版本均以当前检出版本的 [gradle.properties](../gradle.properties) 中的 `VERSION_NAME` 为准。

## 离线行为与限制

桌面 JVM 和 Wasm 默认使用随库分发的 Inter 和 JetBrains Mono。正文和代码可通过 `HtmlTypography` 分别指定字体。Wasm 遇到内置字体不包含的字符（如汉字、假名和 Emoji）时，Compose 可能需要联网下载回退字体。完全离线的应用应随应用提供覆盖所需字符的字体。

Markdown 和 HTML 片段都在本地解析和清洗。YumeMarkdown 不渲染完整网页，也不执行脚本。它不会向 GitHub 请求解析短提交哈希、检查权限或引用状态，也不会展开自定义自动链接。如果配置了图片加载，加载过程独立于解析。

| 内容 | 支持范围 |
| --- | --- |
| 代码高亮 | 保留 GitHub HTML 中的 `pl-*` 类。内置 Markdown（`markdown`、`md`、`gfm`）、Kotlin、Java、JS/TS、Python、C/C++、SQL、Diff 等语言的高亮。遇到未知语言或超出高亮限制时，以纯文本代码显示。 |
| 数学公式 | 支持行内公式、独立公式和 `math` 代码块，可排版分数、根式、求和和矩阵等。每个表达式最多 1,024 个字符。 |
| Mermaid | `graph` / `flowchart` 支持 TD、TB、BT、LR、RL，14 种经典节点形状、带标签和双向连线、分支、回路及单层 `subgraph` 分组。另支持基础时序图。最多 32 个节点、48 条连线。嵌套分组、直接连到分组、脚本等不支持的写法显示为源码。 |
| SVG | 支持静态图形、并行 CSS 关键帧与分段缓动，以及部分 SMIL 动画。可用 `set` 定时改变属性、引用图内目标与动画起止时间、在结构兼容的路径之间变形，也可沿直线、贝塞尔曲线、椭圆弧和多段轮廓运动（含本地 `mpath` 引用）。移出可见区域后暂停；Compose 报告系统已关闭动画时显示静态内容。文本使用系统字体；不支持事件驱动的动画、嵌入的网页字体、复杂的 `foreignObject` 布局或完整的浏览器 CSS 级联。 |

## 运行示例应用

[演示工作台](../example/shared/src/commonMain/kotlin/Sample.kt)在四个平台上共用一套 Compose 界面。通过标签栏或手机上的第一个菜单选择[示例](../example/shared/src/commonMain/kotlin/DemoPage.kt)。

**Overview** 是[GitHub 写作指南](https://docs.github.com/zh/get-started/writing-on-github)的示例目录，可查看只读任务清单、跟随脚注、展开代码块。

- **Syntax**：六级标题、文本样式、引用与换行、嵌套列表、表格、五类提示、锚点、脚注、表情短码、注释和转义。
- **Images**：相对路径、图片链接和随明暗主题切换《凯风快晴》与《山下白雨》的 `<picture>`。五幅版画均可离线查看。粘贴含外部 HTTPS 图片的 Markdown 时，预览会向对应站点请求图片。网页版使用浏览器图片元素，原生应用在本地渲染下载的 SVG。加载失败时显示替代文本。
- **Discussion** 和 **References**：任务、色块、提及、议题、PR、讨论、评审建议、提交和永久链接。**References** 使用离线快照，第三条任务可手动勾选。示例不会应用评审建议、关闭议题或合并 PR。
- **Code** 和 **Languages**：缩进、围栏、嵌套代码块，以及每种内置高亮语言的示例。
- **Math** 和 **Diagrams**：行内和独立公式、矩阵、分段函数、Mermaid 流程图与时序图。GeoJSON、TopoJSON 和 ASCII STL 仅显示源码。
- **SVG**、**HTML** 和 **Long read**：富士山月夜帆船动画、HTML 片段和长文目录跳转。

操作：

- 点击 **Source** 编辑源码。宽窗口在右侧实时预览，手机上点击 **Preview** 查看结果。
- 切换 **GFM**、**CommonMark** 和 **HTML** 不会更改源码。各示例分别保留草稿和解析模式，**Reset** 只重置当前示例。
- 只有 **Discussion**（有编辑权限的议题）和 **References**（有编辑权限的拉取请求）允许在 GFM 预览中勾选任务，同步修改本地草稿的 `[ ]` 和 `[x]`。普通文档、README、原始 HTML 和无法对应到源码的任务只读。所有示例都能直接编辑源码，不会提交到 GitHub。

从源码构建需要 JDK 21 和 Android SDK Platform 37.2。通过 `ANDROID_HOME` 或仓库根目录 `local.properties` 中的 `sdk.dir` 指定 SDK 路径。JS 和 Wasm 任务还需要 Node.js 24 与 npm。请在 YumeMarkdown 根目录运行以下命令；Windows 上用 `gradlew.bat` 替代 `./gradlew`。

从源码打包 Android 版（包括 `includeBuild`）还需安装 [rustup](https://rustup.rs/) 并运行 `sdkmanager "ndk;27.1.12297006"`。首次构建时 rustup 会自动安装指定版本的编译器和 Android 目标。`compose` 的 AAR 已包含原生 SVG 渲染器，通过 Maven 引入时不需要 Rust 工具链或 NDK。

| 目标 | 命令 |
| --- | --- |
| 启动桌面应用 | `./gradlew :example:shared:run` |
| 打包当前系统可运行的桌面 JAR | `./gradlew :example:shared:packageUberJarForCurrentOS` |
| 启动浏览器开发服务器 | `./gradlew :example:shared:wasmJsBrowserDevelopmentRun` |
| 构建 Android 调试 APK | `./gradlew :example:android:assembleDebug` |
| 构建 Web 生产包 | `./gradlew :example:shared:wasmJsBrowserDistribution` |
| 生成 iOS 应用工程（macOS 和 Xcode） | `xcodegen generate --spec example/ios/project.yml` |

在 macOS 上安装 XcodeGen（`brew install xcodegen`），生成工程后打开 `example/ios/YumeMarkdownDemo.xcodeproj`。选择 `YumeMarkdownDemo` 方案和 arm64 iPhone 模拟器，点击运行。构建时会自动嵌入共享 Kotlin 框架。真机运行需选择签名团队，并设置唯一的应用标识符。

通过 HTTP 服务打开 `example/shared/build/dist/wasmJs/productionExecutable/`，不要直接双击 HTML 文件。桌面 JAR 位于 `example/shared/build/compose/jars/`，在与打包环境相同的系统和架构上使用 `java -jar` 运行。

## 参与贡献

报告渲染问题时，请附上可复现问题的最小 Markdown 或 HTML 输入、目标平台、预期效果和实际截图。提交解析或排版改动时，请添加回归测试并运行相关任务：

```sh
./gradlew :core:jvmTest :core:jsNodeTest :core:wasmJsNodeTest
./gradlew :compose:desktopTest :compose:testAndroidHostTest
```

[验证工作流](../.github/workflows/verify.yml)在 Ubuntu 上运行演示用例，构建 Android、Web 和桌面示例，并检查 Maven 本地发布，包括 iOS 真机和模拟器的库产物。运行页面的 **Artifacts** 中提供 `yumemarkdown-android-debug`、`yumemarkdown-web` 和 `yumemarkdown-desktop-linux`。

如需运行 iPhone 模拟器测试、链接真机框架并启动示例，请在 **Run workflow** 中勾选 **Run iPhone simulator tests and build the iOS demo on macOS**。此项不阻塞发布。[发布工作流](../.github/workflows/release.yml)只允许将 `main` 上推送验证通过的同一提交从 Ubuntu 上传至 Maven Central 待审核区。

首次发布 [Web 示例](https://yumeyuka.github.io/YumeMarkdown/)时，在 YumeMarkdown 仓库的 **Settings → Pages → Build and deployment → Source** 选择 **GitHub Actions**。启用 Pages 后，推送到 `main` 或在 `main` 上手动运行 **YumeMarkdown** 工作流，浏览器测试通过后就会部署 Web 生产包。拉取请求只测试和构建示例，不部署。

## 许可证

YumeMarkdown 采用 [BSD-3-Clause-Clear](../LICENSE) 许可证，不授予任何明示或默示的专利许可。

- Android SVG 渲染器 [resvg](https://github.com/linebender/resvg)：Apache-2.0 或 MIT。
- [gemoji 表情数据](../core/src/commonMain/kotlin/GithubEmojiAliases.kt)：[MIT](https://github.com/github/gemoji/blob/fadaeaf1f1a9be82b321316a6c5502e43138b2f6/LICENSE)
- 桌面 JVM 和 Wasm 的正文字体 [Inter 4.1](https://github.com/rsms/inter/releases/tag/v4.1) 与代码字体 JetBrains Mono 随库分发，分别附带 [Inter 许可](../compose/src/desktopWebMain/composeResources/files/Inter-OFL.txt) 和 [JetBrains Mono 许可](../compose/src/desktopWebMain/composeResources/files/JetBrainsMono-OFL.txt)（SIL Open Font License 1.1）。
- 葛饰北斋《富岳三十六景》，约 1830–1832 年。大都会艺术博物馆[开放馆藏（CC0）](https://www.metmuseum.org/about-the-met/policies-and-documents/open-access)：[凯风快晴](https://www.metmuseum.org/art/collection/search/57007)、[山下白雨](https://www.metmuseum.org/art/collection/search/56229)、[神奈川冲浪里](https://www.metmuseum.org/art/collection/search/45434)、[骏州江尻](https://www.metmuseum.org/art/collection/search/56988)、[甲州石班泽](https://www.metmuseum.org/art/collection/search/56727)。
