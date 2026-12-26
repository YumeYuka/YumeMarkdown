# YumeMarkdown

原生 Compose Multiplatform 正文渲染库，不使用 WebView。`:core` 在 JVM、iOS、JS、Wasm 上提供离线解析；`:compose` 面向 Android、Desktop JVM、iOS 和 Web Wasm。内联 SVG 无需安装图片加载器。

```kotlin
Markdown(content = "# Hello\n\n**Compose**")
Html(content = "<details><summary>More</summary>正文</details>")
```

`Markdown` 默认使用 GFM。用 `parser = DocumentParser.CommonMark` 切换语法，或用 `DocumentParser.Html` 读取含 GitHub 语义的 HTML。三种输入共用安全清洗、不可变 `Document`、锚点和排版。跨输入使用 `node.role` 区分块级与行内语义，原始布局信息仍可通过 `HtmlElement` 访问。解析器不请求网络，也不调用 GitHub API。

```kotlin
// 在后台预解析并缓存，也可以直接用 rememberMarkdownDocument 观察加载和失败状态。
val document = MarkdownParser.parse(source, HtmlParseOptions(pageUrl = pageUrl))
```

```kotlin
val style = MarkdownDefaults.style()
val actions = NativeHtmlActions(onOpenLink = ::openLink, onTaskChanged = ::setChecked)
MarkdownDocument(document, style = style, actions = actions) // 由外层滚动
LazyMarkdown(document, style = style, actions = actions) // 独立滚动，按块加载
```

把正文插入已有列表时，为每篇文档指定不同的稳定键：

```kotlin
val blocks = rememberNativeHtmlBlocksState(document, style, actions)
LazyColumn {
    item { ArticleHeader() }
    markdown("article", blocks)
    item { Comments() }
}
```

`HtmlParseOptions.features` 可独立关闭数学公式、Mermaid 和内联 SVG。`MarkdownExtension.renderBlock` 接管指定语义块，`highlight` 返回源码样式区间。按 `extensions` 顺序取第一个处理者；追加 `MarkdownDefaults.extensions` 可保留默认高亮。`NativeHtmlSlots` 用于图片、媒体、图标和业务按钮。`HtmlStyles` 可覆盖 `MarkdownDefaults.githubPalette(dark)`、排版、间距及 `HtmlStrings` 文案。

## 独立构建与接入

使用 JDK 21 或更高版本和 Android SDK 37.2，设置 `ANDROID_HOME` 或在本仓库的 `local.properties` 中指定 `sdk.dir`。JS 和 Wasm 任务需要 Node.js 24 与 npm。

```sh
./gradlew :core:jvmTest :core:jsNodeTest :core:wasmJsNodeTest
./gradlew :compose:desktopTest :compose:testAndroidHostTest :sample-android:assembleDebug
./gradlew :sample:run
./gradlew :sample:wasmJsBrowserDevelopmentRun
```

Windows 使用 `gradlew.bat`。macOS 上执行 `./gradlew :sample:linkDebugFrameworkIosSimulatorArm64`，Swift 通过 `YumeMarkdownSample` 的 `MainKt.mainViewController()` 挂载控制器。示例可编辑源文档，切换输入格式、明暗模式和主题。

无需检出 Yumehub 或配置 GitHub Packages。在消费方 `settings.gradle.kts` 添加 `includeBuild("路径/YumeMarkdown")`，然后声明 `implementation("moe.yumeyuka.markdown:compose")`，该模块同时导出 `:core`。不使用组合构建时可先 `./gradlew publishToMavenLocal`，再通过 `mavenLocal()` 和版本 `0.1.0-SNAPSHOT` 接入。独立仓库的手动发布工作流只为 `main` 分支指定的版本签名并上传至 Central 待审核区；需要命名空间权限、Central 凭据和签名密钥。

可选模块均使用相同的 group 和版本，按需添加：

| 模块 | 使用方式 |
| --- | --- |
| `material3` | `style = material3HtmlStyles()`，读取当前 `MaterialTheme` |
| `coil` | `slots = coilHtmlSlots()`，使用 Coil 3 单例与 Ktor |
| `sketch` | `slots = sketchHtmlSlots()`，使用 Sketch 4 单例与 Ktor |

远程资源由宿主授权。Android 网络访问需要 `INTERNET` 权限，浏览器受跨域策略限制。两个图片适配器均将内联 SVG 交给库处理。下文的阅读工具、预取和磁盘缓存策略指 Yumehub 宿主实现。

## 支持范围

- Compose 默认采用 GitHub 的浅色和深色样式，覆盖标题、引用、列表、表格、键帽、代码、提示框和脚注。`<kbd>` 在各平台保留原始按键名。代码块可复制和切换换行。
- 本地 GFM 支持表格、任务列表、单/双波浪线删除线、五种 GitHub 提示框、脚注和 `:shortcode:`。Unicode 别名离线展开；GitHub 专有表情走图片槽，无法加载时保留替代文本。
- `HtmlParseOptions.pageUrl` 指向 GitHub Issue、PR 或 Discussion 时启用评论换行、行内 HEX/RGB/HSL 色块和仓库引用。另可用提交页或只传 `repositoryRootUrl` 启用引用。`readme = true` 不展开仓库引用。离线模式不查询短 SHA、引用状态、权限或自定义自动链接。
- 保留 GitHub HTML 的 `pl-*` 语法着色。本地围栏内置 Kotlin、Java、JS/TS、Python、C/C++、Shell、SQL、HTML、CSS、YAML、Diff 等词法高亮。未知语言、超过 64 Ki 个字符或 4096 个着色区间时仍显示原文；不是完整的 GitHub Linguist 语法集。
- 公式支持 GitHub 的数学标签、`math` 代码块和正文中成对的 `$…$`、`$$…$$`、`\(…\)`、`\[…\]`。可排版上下标、分数、根式、求和、矩阵、分段函数和多行对齐公式。每个表达式最多 1024 个字符。
- `mermaid` 代码块支持流程图和基础时序图。流程图可画分支、汇合、循环和跨层连线，最多 32 个节点、48 条连线。公式和图表均在本地绘制，超出支持范围时保留源码。
- `nativeHtmlHeadings` 根据实际切片生成目录，`NativeHtmlViewport` 可注入列表状态和阅读工具。应用侧支持手动开启联网分屏预览、长按全屏看图、导出 PNG 和记录阅读位置。
- `sanitizeSvgDocument` 清洗内联和远程 SVG。Android 静态图和复杂底图使用 resvg，其他平台使用 Skia SVGDOM。简单变换、矩形网格和水平打字效果由 Compose 图层或 Canvas 播放。
- 自定义 `NativeHtmlSlots.image` 优先接管内联 SVG 和远程图片。可在后台通过 `sanitizeSvgDocument` 清洗源码并创建 `NativeSvgSource`，调用 `NativeSvgImage` 复用同一套绘制和动画逻辑。`NativeSvgSource.prefetch` 可预热底图，`trimNativeSvgBitmapCache` 用于响应内存压力。
- CSS 关键帧和 SMIL 支持部分数值、颜色、位移、缩放、描边、透明度和多边形动画。可拆分的图形复用底图并按显示帧时钟绘制。其余可插值的图形在后台生成帧，复杂文件的帧率取决于设备。未支持的效果尽量保留可读的静态画面。
- SVG 文字使用系统字体。嵌入的网页字体、复杂 `foreignObject` 布局、脚本、任意路径变形和完整浏览器 CSS 级联均未实现。

## 长文档与资源调度

- 普通文档和懒列表中的同一份文档各自共享一个 SVG 帧时钟。可见动画可独立暂停和继续，最后一个订阅退出后停止请求帧。矢量场景按显示帧绘制，复杂光栅场景按 33 ms 分桶，只处理最新进度，准备和失败时显示静态底图。
- 长 Issue、PR 描述和 Discussion 主帖与评论共用外层列表。含远程图的虚拟化文档优先加载在屏图片，滚动停稳再预取后续块；快速跳转会取消过时的预取。短正文、纯文本和仅含内联 SVG 的文档不启动额外的预取任务。
- 应用侧按内存压力缩减文档、布局和图片缓存。允许持久缓存的会话可在应用缓存目录短期复用清洗过的远程 SVG，按会话、主题和地址隔离，限 16 MiB、256 项，读取时重新校验和清洗。

## 回归验证

在 [Yumehub](https://github.com/YumeYuka/Yumehub) 中运行 `:feature:markdown:testDebugUnitTest`。在 Android 设备上运行宿主的 `NativeMarkdownSvgRenderingTest` 和 `NativeMarkdownBlocksTest`，检查动画进度、暂停续播、静态文字、代码换行与表格滚动。性能复测见 [Android 阅读性能测试](https://github.com/YumeYuka/Yumehub/blob/Moe/benchmark/README.md)。

## 许可证

YumeMarkdown 采用 [BSD-3-Clause-Clear](LICENSE)，不授予任何明示或默示的专利许可。

[gemoji 表情数据](core/src/GithubEmojiAliases.kt) 和 [JetBrains Mono 字体](compose/src/wasmJsMain/composeResources/files/JetBrainsMono-OFL.txt) 分别遵循 MIT 和 SIL OFL 1.1 许可证。
