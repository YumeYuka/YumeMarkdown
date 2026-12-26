# YumeMarkdown

原生 Android Compose 正文渲染库。`:core`（Kotlin/JVM）通过 `GithubHtmlParser.parse(html, options)` 将 GitHub HTML 清洗成不可变文档。`:compose` 提供 `NativeHtmlDocument`、`NativeHtmlViewport` 和供宿主懒列表使用的 `NativeHtmlBlockItem`。渲染不依赖 WebView 或 JavaScript。

输入是 HTML，不是原始 Markdown。内联 `<svg>` 默认由库直接渲染，无需配置图片加载器。宿主负责 Markdown 转换、远程资源请求和业务回调，可通过 `NativeHtmlSlots` 和 `NativeHtmlActions` 接入。下文的阅读工具、图片预取和磁盘缓存策略描述的是 Yumehub 的宿主实现。

## 独立构建与接入

使用 JDK 21 或更高版本和 Android SDK 37.2，设置 `ANDROID_HOME` 或在本仓库的 `local.properties` 中指定 `sdk.dir`。

```sh
./gradlew :core:test :compose:testDebugUnitTest :compose:assembleDebug
```

Windows 使用 `gradlew.bat`。无需检出 Yumehub 或配置 GitHub Packages。其他 Gradle 工程可在 `settings.gradle.kts` 中添加 `includeBuild("路径/YumeMarkdown")`，然后在 Android 模块中声明 `implementation("moe.yumeyuka.markdown:compose")`，该模块同时导出 `:core`。

## 支持范围

- Compose 处理标题、链接、引用、任务列表、代码块、表格、图片、折叠内容和锚点。代码块可复制和切换换行。`<kbd>` 中的常用按键显示为 macOS 键帽，例如 `Ctrl` 对应 ⌃，`Command+Shift+P` 对应 ⌘⇧P。文档的纯文本保留原按键名。
- 公式支持 GitHub 的数学标签、`math` 代码块和正文中成对的 `$…$`、`$$…$$`、`\(…\)`、`\[…\]`。可排版上下标、分数、根式、求和、矩阵、分段函数和多行对齐公式。每个表达式最多 1024 个字符。
- `mermaid` 代码块支持流程图和基础时序图。流程图可画分支、汇合、循环和跨层连线，最多 32 个节点、48 条连线。公式和图表均在本地绘制，超出支持范围时保留源码。
- `nativeHtmlHeadings` 根据实际切片生成目录，`NativeHtmlViewport` 可注入列表状态和阅读工具。应用侧支持手动开启联网分屏预览、长按全屏看图、导出 PNG 和记录阅读位置。
- `sanitizeSvgDocument` 清洗内联和远程 SVG。静态图和复杂底图由 resvg 绘制。简单变换、矩形网格和水平打字效果由 Compose 图层或 Canvas 播放。
- 自定义 `NativeHtmlSlots.image` 优先接管内联 SVG 和远程图片。可在后台通过 `sanitizeSvgDocument` 清洗源码并创建 `NativeSvgSource`，调用 `NativeSvgImage` 复用同一套绘制和动画逻辑。`NativeSvgSource.prefetch` 可预热底图，`trimNativeSvgBitmapCache` 用于响应内存压力。
- CSS 关键帧和 SMIL 支持部分数值、颜色、位移、缩放、描边、透明度和多边形动画。可拆分的图形复用底图并按显示帧时钟绘制。其余可插值的图形在后台生成帧，复杂文件的帧率取决于设备。未支持的效果尽量保留可读的静态画面。
- SVG 文字使用系统字体。嵌入的网页字体、复杂 `foreignObject` 布局、脚本、任意路径变形和完整浏览器 CSS 级联均未实现。

## 长文档与资源调度

- 普通文档和懒列表中的同一份文档各自共享一个 SVG 帧时钟。可见动画可独立暂停和继续，最后一个订阅退出后停止请求帧。矢量场景按显示帧绘制，复杂光栅场景按 33 ms 分桶，只处理最新进度，准备和失败时显示静态底图。
- 长 Issue、PR 描述和 Discussion 主帖与评论共用外层列表。含远程图的虚拟化文档优先加载在屏图片，滚动停稳再预取后续块；快速跳转会取消过时的预取。短正文、纯文本和仅含内联 SVG 的文档不启动额外的预取任务。
- 应用侧按内存压力缩减文档、布局和图片缓存。允许持久缓存的会话可在应用缓存目录短期复用清洗过的远程 SVG，按会话、主题和地址隔离，限 16 MiB、256 项，读取时重新校验和清洗。

## 回归验证

在 [Yumehub](https://github.com/YumeYuka/Yumehub) 中运行 `:feature:markdown:testDebugUnitTest`。在 Android 设备上运行宿主的 `NativeMarkdownSvgRenderingTest` 和 `NativeMarkdownBlocksTest`，检查动画进度、暂停续播、静态文字、代码换行与表格滚动。性能复测见 [Android 阅读性能测试](https://github.com/YumeYuka/Yumehub/blob/Moe/benchmark/README.md)。
