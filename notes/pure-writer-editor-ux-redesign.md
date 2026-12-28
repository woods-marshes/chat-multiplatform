# 编辑器 Pure Writer 风格 UX 改造计划

> 状态：进行中。范围：Compose 原生文章编辑器（Android + Desktop，共用 `commonMain`），以及 Android 真机联调。
> 目标：对齐纯纯写作（`com.drakeet.purewriter` v34.3.1）的触屏/IME 双态极简体验，并保留本项目已有的协作、历史、提案、发布与自定义快捷栏能力。

## 1. 纯纯写作实测结论（2026-12-28 真机 1080x2460）

### 无输入法 / 触屏态
- 正文边到边，直接渲染在透明状态栏和手势条下方；无常驻顶栏/底栏，只有半透明悬浮胶囊：
  - 左上：圆形菜单按钮 → 打开「篇章」抽屉（当前书 + 篇章列表）。
  - 右上：`TXT •••` 胶囊。`TXT` 区域打开快捷菜单（切换 Markdown、最近打开、历史、写作缓存、备份、帮助等）；`•••` 区域打开底部大菜单（复制标题/正文、锁定当前文章、查找替换、搜索文章、导出、历史、每日统计、格式化、双栏、朗读、清空、年度回顾、敏感词、第二编辑器、时光机、稿纸、发送到应用、找回文章，支持长按拖动排序）。
  - 右上胶囊下方：小圆角进度胶囊 `光标字符位置/全文总字符数`（实测随光标从 `138/1283` → `239/1283` → `228/1283` → `11/1283` 变化；不是单纯总字数）。点击进入「每日统计」页。
  - 左下：书籍胶囊，大字当前书名（如「随意」），小字当前篇章标题/摘要；点击打开「书籍」底部面板（全部/书籍列表/默认书/废纸篓/新建）。
  - 右下：圆形 `+`，弹出小菜单「双击进入编辑」「创建新文章」。点击「双击进入编辑」会弹出提示：可对全局启用双击进入编辑，或只锁定当前文章；锁定入口在右上 `•••`。
- 点击正文立即进入编辑并弹出输入法。

### 输入法弹出态
- 输入法上沿正上方立即出现一行悬浮快捷栏，透明背景、半透明白色圆形/胶囊按钮，正文在缝隙中可见；整行可横向滑动，末尾有圆形 `+`。
- 第一个按钮是「当前功能」按钮：
  - 短按执行当前功能（实测当前为「插入图片」，触发 Pro 提示）。
  - 长按弹出「切换功能」菜单：插入图片、格式化选项、搜索文章、查找 & 替换、工具面板。
- 其余按钮是快捷输入项/功能项：
  - 长按打开底部面板「编辑快捷输入项 / 或选择快捷功能」。
  - 顶部横向功能胶囊：文字快捷输入项、粘贴、移动光标、上移当前段落、下移当前段落、重做、段首缩进、一键排版、聚焦到文末、聚焦到顶部、复制选择的文本或当前全文、搜索文章/快速跳转等；当前项带对勾。
  - 右上：删除（垃圾桶）、保存（对勾）。
  - 文字项：内容（必填，内容内的光标位置决定插入后的光标落点）、简短描述（非必填，显示在快捷栏）、排序；支持 `${yyyy-MM-dd HH:mm}` 等日期时间变量，大小写敏感。
  - 功能项：只显示图标开关、排序、功能专属设置（例如段首缩进默认 2 个全角空格）。
- 「移动光标」快捷项实测：
  - 在快捷栏按住该项并立即拖动到正文，无须先静止长按。
  - 拖动中正文出现一根新黑色光标跟随手指，**旧光标仍保留**，屏幕同时存在两根光标。
  - 手指靠近屏幕上下边缘时正文自动滚动，新光标始终跟随。
  - 松开后旧光标消失、新光标取代原光标；右上 `位置/总字数` 立即更新（姿态不变：`228/1283` → `11/1283`）；正文文字完全未改动；输入法保持弹出。

## 2. 我们的目标设计

### 编辑态判定
- Android：`WindowInsets.ime` 高度 > 0 视为输入法/键盘态。
- Desktop（jvm）与 Web：视为始终有键盘，悬浮快捷栏常驻显示（仍保留浮动无底板样式）。
- 使用 `expect fun isImeDrivenEditorPlatform(): Boolean`（Android=true，jvm/js/wasm=false）区分。

### 全屏正文 + 浮动控件（替代持久 AppBar / 工具栏 / 底栏）
- `ArticleEditorScreen` 原生编辑器成功加载后不再使用 `Scaffold` + `ChatTopAppBar`，直接全屏渲染 `NativeArticleEditorHost`；Loading / Error / 非原生 WebView 路径保留原 Scaffold。
- 正文保持内容宽度选项；顶部/底部留出安全区 + 控件空间；不显示任何整条底色栏。
- 左上圆形返回按钮（返回前提交标题与未提交预览）。
- 右上 `正文 •••` 胶囊：
  - 左半「正文」：打开「显示设置」底部面板（页面宽度：舒适/宽/全宽；快捷栏开关；格式工具栏开关）。
  - 右半 `•••`：打开「编辑器菜单」底部面板：保存版本、发布、版本历史、协作提案（带待处理角标）、显示设置、返回。只读/提案房间继续保留精简上下文提示。
  - 胶囊下方固定小浮窗：`当前光标位置/全文字符总数`（`binding.snapshot.selection.focus / document.text.length`），Android 与 Desktop 一致生效。
  - 连接异常/只读状态：右上额外显示小状态胶囊或保留精简房间横幅；错误/恢复提示仍以底部轻提示呈现。
- 左下书籍/文档胶囊：
  - 大字：当前文章标题（空时显示「未命名文章」占位）。
  - 小字：保存状态/字数（如「字数 1283」或「草稿已保存」）。
  - 点击打开「编辑器菜单」底部面板（承载保存/发布/历史/提案/返回）。
- 右下圆形 `+`：弹出小菜单（保存版本、发布、显示设置、编辑器菜单；根据可编辑/只读状态裁剪）。
- 有 IME / 有键盘时隐藏左下书籍胶囊与右下 `+`，仅保留顶部悬浮控件 + 字数定位小窗 + 输入法上方悬浮快捷栏。

### 悬浮快捷栏（IME 上沿）
- 单行横向滚动，不再使用多行 `FlexBox` 换行；透明背景、胶囊按钮、轻边框/阴影，高度约 52dp。
- 第一项：主功能圆形按钮。长按弹出「切换功能」；点击执行当前功能。
  - 主功能枚举 `EditorQuickBarPrimaryFunction`：`FORMAT_OPTIONS`（默认，切换悬浮格式工具栏）、`INSERT_IMAGE`（打开图片选择上传）、`HISTORY`（版本历史）、`PROPOSALS`（协作提案）、`TOOL_PANEL`（打开编辑器菜单/显示设置）。
  - `EditorQuickBarConfig.primaryFunction` 持久化，旧数据缺省回退 `FORMAT_OPTIONS`。
- 其余项：复用 `EditorQuickBarItem`，新增函数 `EditorQuickBarFunction.MOVE_CURSOR`（默认列表中放在复制之后的第 7 项，图标 I-beam/TextFields，默认 `iconOnly = true`）。
- 点击项执行；长按项打开底部面板编辑（不再使用 DropdownMenu）。
- 末尾圆形 `+` 添加新项（上限不变）。
- 快捷项编辑底部面板（`AppModalBottomSheet`）：
  - 标题「编辑快捷输入项」/「新建快捷项」+ 副标题「或选择快捷功能」；右上：删除、左移、右移、保存。
  - 顶部横向选择胶囊：`文字快捷输入项` + 所有 `EditorQuickBarFunction`（当前选中带对勾）。切换胶囊即可改类型/功能。
  - 文字项：内容（必填）、简短描述、日期变量示例与帮助（保留现有能力）；内容内光标位置/选区机制保留。
  - 功能项：只显示图标开关；`MOVE_CURSOR` 显示拖拽说明。
  - 保存、删除、移动都即时回写 `EditorQuickBarConfig` 并持久化；关闭后恢复编辑器焦点。
- 悬浮格式工具栏：仅在「有键盘/IME 且主功能为格式化选项并已点击展开」时显示在顶部控件下方，圆角浮层包裹现有 `TiptapEditorToolbar`；隐藏持久标签栏。切换主功能、点击遮罩/再次点击主按钮可收起；超链接点击时自动展开以保证链接编辑浮层可用。

### 移动光标拖拽
- 在 `core:document-editor-ui` 新增 `EditorTextGeometry`：
  - 由 `TiptapNativeEditor` 绑定当前 `LayoutCoordinates`（编辑器根与内部文本字段）、`TextLayoutResult`/`EditorDisplayPlan`；提供 `rawOffsetForRootPosition(rootOffset: Offset): Int?`（root → inner local → TextLayoutResult.getOffsetForPosition → displayOffsetToRaw）。
  - `TiptapNativeEditor` 新增 `previewCursorOffset: Int?`（绘制临时新光标）与 `geometry: EditorTextGeometry?` 参数。
- `EditorQuickBar` 的 `MOVE_CURSOR` 项使用自定义手势：
  - 按下后未移动且超过长按阈值 → 打开编辑面板（onEdit）。
  - 移动超过 touchSlop → 立刻进入拖拽，持续回调 root 坐标 `onCursorDragStart/onCursorDragMove/onCursorDragEnd`。
  - 单击若无移动 → 不插入内容（可恢复焦点）。
- Host 处理拖拽：
  - 拖拽开始/移动时用 geometry 解析 raw offset，更新 `cursorDragPreviewOffset`，并在靠近 host 顶部/底部边缘时自动滚动 `editorScrollState`（循环协程，约 16ms 步进），滚动后重新解析。
  - 拖拽期间旧光标保留（TextField 自身），新光标由 `TiptapNativeEditor` 绘制（accent 色竖线）；可显示轻微高亮/标签若需要，但以 Pure Writer 简洁竖线为主。
  - 松开：若预览 offset 有效，`binding.performCommand { setSelection(offset, offset) }`（先 commitPendingPreview），清除预览；请求编辑器焦点；保持键盘/快捷栏状态。
  - 取消（指针丢失/宿主销毁）：清除预览不改变原选区。
- 拖拽落点与总字数一致：右上小窗实时反映新光标位置（例如拖拽期间预览值可立即显示预览位置，松开后确认）。
  - 计数器显示：拖拽中若 `previewCursorOffset != null` 显示预览位置，否则显示 `snapshot.selection.focus`，总数 `document.text.length`。

## 3. 代码任务清单

### 3.1 模型与持久化（主代理）
- [x] `EditorQuickBarModels.kt`
  - 新增 `EditorQuickBarPrimaryFunction` + label。
  - `EditorQuickBarFunction` 新增 `MOVE_CURSOR`（`@SerialName("move_cursor")`、label、requiresWritableEditor）。
  - `EditorQuickBarConfig` 新增 `primaryFunction: EditorQuickBarPrimaryFunction = FORMAT_OPTIONS`。
  - `normalizeEditorQuickBarConfig` 保留/规范化 `primaryFunction`。
  - `defaultEditorQuickBarItems()` 追加 `quickBarFunction("default-move-cursor", MOVE_CURSOR, iconOnly = true)`（放在末尾，保留原有 Alt+1..0 映射：撤销 Alt+9、重做 Alt+0 不变），更新测试。
- [x] `EditorQuickBarDataSource.kt` 手动 decode 增加 `primaryFunction`（未知值回退默认）；补充 roundtrip 测试。
- [x] `strings.xml` 新增所有新 key（主函数标签、切换功能、快捷项面板、悬浮 UI 计数/菜单等）。

### 3.2 悬浮快捷栏与编辑面板（子代理 A）
- [x] 重写 `EditorQuickBar.kt`（及必要时 `EditorQuickBarDialog` 留在同文件）：
  - 新签名（主代理按此调用）：
    ```kotlin
    @Composable
    internal fun EditorQuickBar(
        items: List<EditorQuickBarItem>,
        primaryFunction: EditorQuickBarPrimaryFunction,
        onPrimaryFunctionChange: (EditorQuickBarPrimaryFunction) -> Unit,
        onPrimaryExecute: () -> Unit,
        onCursorDragStart: (Offset) -> Unit,
        onCursorDragMove: (Offset) -> Unit,
        onCursorDragEnd: () -> Unit,
        onExecute: (EditorQuickBarItem) -> Unit,
        onAdd: () -> Unit,
        onEdit: (EditorQuickBarItem) -> Unit,
        modifier: Modifier = Modifier,
        writable: Boolean = true,
        onRestoreEditorFocus: () -> Unit = {},
    )
    ```
  - 单行横向滚动；透明/半透明胶囊；主功能按钮带长按 DropdownMenu；MOVE_CURSOR 自定义拖拽手势（长按未移动打开编辑面板）。
  - `EditorQuickBarItemDialog` 改为 `AppModalBottomSheet`：
    ```kotlin
    @Composable
    internal fun EditorQuickBarItemDialog(
        initial: EditorQuickBarItem?,
        canMoveLeft: Boolean = false,
        canMoveRight: Boolean = false,
        onDismiss: () -> Unit,
        onSave: (EditorQuickBarItem) -> Unit,
        onMove: (Int) -> Unit = {},
        onDelete: () -> Unit = {},
    )
    ```
  - 顶部横向功能胶囊（文字快捷输入项 + 所有函数，选中带对勾）；文字项字段/日期变量；功能项仅图标开关 + MOVE_CURSOR 说明；右上删除/左移/右移/保存。
  - 不使用 `AlertDialog`/`DropdownMenu`（主功能菜单除外）/`PrimaryTabRow`。
- [x] 更新/重写 `EditorQuickBarLayoutTest.kt`（横向滚动、长按编辑面板、主功能长按菜单、MOVE_CURSOR 拖拽回调、只读、添加按钮、字号）。
- [x] 可选新增 `EditorQuickBarSheetTest` 验证切换函数类型/保存/删除。
- 实现补充：主功能长按改为回调 `onPrimaryLongClick`，由 Host 在正文层内渲染非 Popup 悬浮 `EditorPrimaryFunctionMenu`（避免 Android DropdownMenu 抢占焦点导致 IME 隐藏、快捷栏卸载）；`MOVE_CURSOR` 图标用 `Icons.Outlined.OpenWith` 与主功能默认 `TextFields` 区分。

### 3.3 悬浮编辑器壳（主代理）
- [x] `ArticleEditorScreen.kt`：原生编辑器加载成功后全屏渲染 Host，传入 `onBack/canSave/canPublish/onSaveVersion/onPublish`；Loading/Error/WebView 保留 Scaffold。
- [x] 新增 `EditorChromeOverlay.kt`：左上返回圆钮、右上 `正文 •••` 胶囊、光标计数小窗、左下文档胶囊、右下 `+` 菜单、编辑器菜单底部面板、显示设置底部面板。
- [x] `NativeArticleEditorHost.kt`：
  - 移除持久顶部 `TiptapEditorToolbar`、底部 `EditorQuickBar` 块、底部状态栏；改为 Box 全屏正文 + 浮动层。
  - 跟踪 IME 可见性/平台；控制快捷栏与底部悬浮控件显隐。
  - 接入主功能执行（格式化工具栏开关、图片选择、历史、提案、工具面板）。
  - 接入浮动格式工具栏（`TiptapEditorToolbar` 包裹在顶部圆角浮层，条件显示）。
  - 接入快捷项编辑面板的移动/删除回调。
  - 将版本历史/提案/保存/发布/显示设置收进菜单；保留只读/提案房间横幅、错误/恢复/上传提示、滚动条、标题、链接编辑。
  - 光标计数：`CursorPositionChip` 读 `binding.snapshot`；支持 `previewCursorOffset`；桌面与 Android 共用。
  - 连接状态：降级状态小胶囊；正常时不打扰。
- [x] 新增 `EditorPlatform.kt` expect/actual：`isImeDrivenEditorPlatform()`（android true；jvm/js/wasm false）。
- 实现补充：正文空白区域点击通过滚动容器上的 `detectTapGestures` 聚焦正文（输入框只包住文字内容高度，原实现点击下方空白不弹输入法）；左下文档胶囊/菜单字数改用字符数 `document.text.length` 与右上计数保持一致；菜单历史项用 `strings.articleHistory`「版本历史」。

### 3.4 移动光标核心（主代理）
- [x] `core/document-editor-ui`：`EditorTextGeometry` + `TiptapNativeEditor` 参数 `geometry`、`previewCursorOffset` + 绘制预览光标（raw → display，处理空文档/虚拟字符）。
- [x] Host 拖拽状态、自动滚动、落点解析、松开设置选区、取消清理、计数预览。
- [x] 测试：`EditorTextGeometryTest`（未挂载返回 null、根坐标↔raw offset、外层滚动后映射、预览不修改文档/选区）；`EditorChromeOverlayTest`、`EditorQuickBarLayoutTest`、`EditorQuickBarSheetTest`、`EditorQuickBarModelsTest`、`EditorQuickBarDataSourceTest`。

### 3.5 验证与真机联调
- [x] `spotlessApply/spotlessCheck`；`core:document-editor-ui:jvmTest`、`features:article-editor:jvmTest`、`spotlessCheck`（相关模块）、`:desktopApp:compileKotlin`。
- [x] JS/Wasm 编译（`core:document-editor-ui`、`features:article-editor`、`core:ui`、`composeApp` 的 `compileKotlinJs`/`compileKotlinWasmJs`、`:web:compileKotlinJs`）。
- [x] `:androidApp:assembleDebug -PenableAndroid=true`；`adb install -r` 保留登录态。
- [x] 真机验证（2026-12-28，远程 VPS 登录态保留）：
  - 无键盘态：极简布局、顶部返回/正文•••、右上光标位置/总字数、左下文档胶囊、右下 + 菜单；无持久顶/底栏；点击空白处也可聚焦并弹出 IME。
  - 有 IME：快捷栏贴在 IME 上沿、可横滑、主功能长按打开「切换功能」并保持键盘显示、选择后图标切换、长按快捷项打开编辑面板（删除/左移/右移/保存）、字符项可插入且计数更新（`0/0`→`2/2`）。
  - MOVE_CURSOR 拖拽实测：原光标 `4/6` 保留，拖动中预览光标出现在目标位置且计数为 `6/6`，松手后光标落到目标处并更新为 `0/6`，正文与 IME 保持；`OpenWith` 图标与主功能区分。
  - 底部 + 菜单、编辑器菜单底部面板、显示设置底部面板、返回列表均验证。
- [x] Desktop Compose（JVM 窗口，Miuix 主题，远程 VPS 登录态）：
  - 初版误套移动端悬浮壳（已废弃）；修正后恢复原始桌面分栏编辑界面：`写文章` 顶栏 + 保存版本/发布、常驻格式工具栏、底部 3 行换行快捷栏（10 项全可见，无 MOVE_CURSOR）+ 添加按钮、状态行显示 `字数 0 0/0` 及可见性/历史/提案图标。
  - 不再显示移动端悬浮控件、`•••/+` 菜单壳或横向滚动快捷栏；`EditorQuickBarLayoutTest`（含隐藏 MOVE_CURSOR 用例）、`EditorCursorPositionCounterText` 测试通过。
- [x] 最终验证：`spotlessCheck`（document-editor-ui/article-editor/ui/desktopApp）、`core:document-editor-ui:jvmTest`、`features:article-editor:jvmTest`、`core:ui:jvmTest`、`features:article:jvmTest`、`:desktopApp:compileKotlin`、JS/Wasm/Web 编译、`:androidApp:assembleDebug` + `adb install -r`、生产 Kotlin 非注释 CJK 扫描 0、`strings.xml` 重复 key 检查 0。
- [x] 清理测试进程与记录；git commit。

## 4. 平台分流修正（用户反馈：键盘/桌面端沿用原界面）

首次实现把 Android 触屏的纯纯写作悬浮壳直接套到了桌面端，导致桌面端丢失原顶栏（返回/标题/保存版本/发布）、常驻格式工具栏、底部多行换行快捷栏和状态行，操作被藏进 `•••`/`+` 菜单，还需横向滚轮找快捷项。这不是正确的自适应设计。

修正后的最佳实践分流：
- **Android 触屏/IME（`isImeDrivenEditorPlatform() == true`）**：保持纯纯写作方案——全屏正文 + 极简悬浮 chrome + 字数/光标位置浮窗 + 单行悬浮快捷栏（`PureWriterQuickBar` / `PureWriterQuickBarItemDialog`，含主功能切换、MOVE_CURSOR 拖拽、底部编辑面板、`EditorPlatform` 分流）。
- **Desktop / Web 键盘鼠标（`isImeDrivenEditorPlatform() == false`）**：完整恢复 `228e62e` 原始布局：
  - `ArticleEditorScreen` 使用 `Scaffold + ChatTopAppBar`（返回/标题/显示可见性按钮/保存版本/发布）与窗口宽度 breakpoint 的紧凑可见性控件。
  - `NativeArticleEditorHost` 桌面分支使用常驻顶部 `TiptapEditorToolbar`、只读/提案横向提示条、正文滚动区、底部原 `EditorQuickBar`（FlexBox 多行换行、原长按编辑/排序/删除 DropdownMenu 与 `AlertDialog` 编辑框）以及底部状态行（原字数额、保存/连接状态、协作者、紧凑可见性按钮、历史与提案入口）。
  - 按先前要求把 `光标位置/全字符总数` 计数器加入桌面底部状态行（`EditorCursorPositionCounterText`，显示 `pos/total`，语义 `articleEditorChromeCursorCounterCd`），不引入移动端悬浮壳。
  - 仅触屏使用的 `MOVE_CURSOR` 项在桌面快捷栏和桌面编辑面板中隐藏，避免出现无效按钮；桌面原界面与交互保持不变。
- 共享会话/协作/保存/链接编辑/历史提案逻辑保持不变，仅在 UI 根分支显式按平台切换，避免“桌面被当成无 IME 的手机”处理。

## 5. 重要约束
- 所有回复中文；代码/注释/KDoc 英文。
- 不修改无关业务；不破坏现有历史/提案/只读/恢复逻辑。
- 继续使用 `AppModalBottomSheet` / `AppTooltip` 等双主题组件；避免硬编码中文；新增字符串必须进 `strings.xml`。
- 保留 `EditorVisibilityControlsTest` 对现有 `EditorVisibilityButtons` 的覆盖（组件继续存在并在显示设置面板中使用或保留）。
