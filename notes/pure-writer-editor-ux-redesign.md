# 编辑器 Pure Writer 风格 UX 改造计划

> 状态：Android 触屏/IME 深度修复已完成并真机验证（2026-12-29）。范围：Compose 原生文章编辑器（Android + Desktop，共用 `commonMain`），以及 Android 真机联调。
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

## 6. 2026-12-29 Android 触屏 / IME 深度修复（真机实测）

### 6.1 底部弹窗与 IME 协同
- `AppModalBottomSheet`（`core/ui`）新增可选参数 `onDismissFinished` 与 IME 网关：
  - 新增 `rememberImeSheetAnimation()` expect/actual（Android 读取 `WindowInsets.ime` / `imeAnimationTarget` / `isImeVisible`；JVM/Web 为 no-op）。
  - 当 `show=true` 且 IME 活跃时：先 `clearFocus(force=true)` + `keyboardController.hide()`，等待当前/目标 IME inset 归零（600ms 超时兜底）后再挂载 M3 `ModalBottomSheet` / Miuix `WindowBottomSheet`，避免 Sheet 先弹出、键盘后落下的双模态叠加。
  - M3 分支在 `sheetState.hide()` 完成且弹窗卸载后恰好触发一次 `onDismissFinished`；Miuix 分支透传 `WindowBottomSheet.onDismissFinished`；离开组合或从未显示不触发。
- 快捷项编辑面板、编辑器菜单、显示设置 Sheet 均透传 `show` / `onDismissFinished`；Host 在面板真正退场后清理编辑项并恢复上一次输入框（标题/正文）的焦点与键盘（`withFrameNanos` 延后请求焦点，再 `keyboardController.show()`）。
- 菜单项触发的「显示设置 / 版本历史 / 协作提案 / 返回」改为 `pendingMenuAction`，等待菜单 Sheet 完全退场后再串行打开目标，避免双层 Sheet/Dialog 重叠。
- 从快捷栏主功能打开历史/提案时同样先等键盘收起再展示目标覆盖层，退场后恢复原焦点。
- 过渡期间（`restoreEditorFocusAfterModal && 面板打开` 或等待覆盖层打开）隐藏左下/右下文档胶囊，消除键盘落下与 Sheet 出现之间闪现底栏的闪烁。
- 真机帧序列验证：长按快捷项 → 键盘先收起（无底栏闪烁）→ 编辑 Sheet 出现；返回关闭 Sheet → 原正文焦点与 IME 自动恢复；从标题聚焦打开菜单/显示设置 → 关闭后标题焦点与 IME 恢复（键盘 Next 动作键保持）。

### 6.2 移动光标（触摸板模型）
- 快捷栏「移动光标」项：
  - 拖动开始时以旧光标根坐标初始化虚拟指针（不再以手指位置为起点）；手指与光标保持距离。
  - 拖动开始/触发长按归还 `HapticFeedbackType.LongPress` 触觉；`MOVE_CURSOR` 补齐无障碍 `onClick` 语义（点击恢复编辑焦点）。
  - 选区非折叠时通过 `canStartCursorDrag` 禁止起拖（把横滑让给快捷栏），与纯纯写作一致。
- 拖拽期间旧光标（蓝色 BasicTextField 光标）保留闪烁；新光标由 `TiptapNativeEditor` 绘制为不闪烁的深色粗竖条（`style.colors.content`，3dp），与旧光标明显区分；右上计数不再显示预览值，松手提交选区后才更新（修正原计划中「拖拽中实时显示预览位置」）。
- 垂直移动按速度动态加速（`CursorDragMath.kt`）：
  - `verticalGain = (0.2 + speedDpPerSec * 0.04).coerceIn(1, 2.5)`，速度用 0.65/0.35 EMA 平滑（与纯纯写作实测慢速约 1×、中速约 1.8–2.3×、快速上限约 2.5× 对齐）；水平 1:1 并夹在正文宽度内。
  - 光标可被手指带到 IME 上方任意位置（拖拽流由快捷栏项持续捕获）；仅当虚拟光标越过顶部阈值（状态栏 + 108dp）或底部阈值（快捷栏顶部 − 16dp）时才通过 `dispatchRawDelta` 滚动页面，并在阈值处固定光标；未触边时页面不滚动。
  - 松手时用最新布局解析虚拟光标根坐标为 raw offset 并 `setSelection`；帧循环在清理预览前检查 `cursorDragActive`，修复松手后预览竖条残影的竞态。
- 真机验证：
  - 慢/中速上滑：旧蓝色光标停在原处闪烁，深色粗竖条平滑移动，计数保持原值；松手变回蓝色光标并更新计数。
  - 向下拖到 IME 区域：光标向下移动、接近底部阈值固定并滚动页面，松手落点正确。
  - 向上拖到顶部阈值：页面反向滚动显示更早内容，松手选区和计数正确。
  - 松手后无深色残影；IME 与快捷栏保持显示。

### 6.3 输入法弹出后的光标抬升
- Host 通过 `snapshotFlow` 监听 `imeInsets.getBottom`、`binding.snapshot.selection`、快捷栏顶部根坐标、Host 位置/高度；仅当 `usePureWriterChrome && keyboardVisible && bodyFocused` 时执行 `ensureCaretAboveQuickBar()`。
- 目标：让光标行底部位于「快捷栏顶部 − 8dp − 2 × 行高（光标包围盒高度）」之上；低于该线则 `editorScrollState.scrollTo` 上滚，高于顶部安全线（状态栏 + 96dp）则下滚；最多两帧修正。
- 快捷栏在 `onGloballyPositioned` 记录顶部根坐标，隐藏时清空；点击正文、点击底部行、换行输入、由无键盘变为有键盘时都会触发。
- 真机验证：点击接近 IME/快捷栏的底部文字后，目标行停在快捷栏上方并额外露出约两行文本（光标行下方可见一整行 + 下一行的大部分），不再被快捷栏遮挡。

### 6.4 滚动条与正文宽度
- Android 触屏不再使用 10dp 全高可拖拽滚动条（避免误触与挤占宽度）；改为仅在滚动时出现的 4dp 宽、`alpha=0.35`、不可交互、无无障碍语义的自动淡出指示器（750ms 后消失）。
- `EditorScrollbar` 新增 `interactive`、`thumbInset`、`minThumbHeight` 参数；桌面默认值不变、仍可拖拽。
- `TiptapNativeEditor` 新增 `reserveTrailingGutter: Boolean = true`；Android 传 `false`，移除正文/代码块尾部永久 28dp gutter，正文与标题左右边距对称；桌面保持原有 gutter。

### 6.5 其他一并修复的体验问题
- **空白点击**：滚动容器空白区域点击用 `EditorTextGeometry.rawOffsetForRootPosition` 先移动光标到点击位置再聚焦；真机点击文末空白处，光标移到 302/302。
- **系统返回键**：Android 纯写作分支接入 `NavigationBackHandler`：依次关闭链接浮层 → 主功能菜单 → 快捷项面板 → 编辑器菜单 → 显示设置 → 格式栏；否则提交标题与未提交预览后执行 `onBack`。真机验证返回两次：先收键盘，再回到作者预览且正文草稿完整。
- **顶部遮罩不挡标题**：实测顶部覆盖层（房间横幅/格式工具栏）底部根坐标并动态提升正文 `topPadding`（至少 16dp 间距）；展开格式工具栏后标题自动下移，不再被工具栏遮挡；收起后恢复。
- **主功能菜单小视口适配**：`BoxWithConstraints` 限制菜单最大高度（快捷栏上方可用空间），内部可滚动，极小高度/横屏不再裁切顶部。
- **焦点与输入类型**：
  - 标题 `BasicTextField` 接入 `FocusRequester`/`onFocusChanged`；正文与标题均关闭 `autoCorrectEnabled`（正文另设 `KeyboardCapitalization.None`）；标题 `ImeAction.Next`，键盘 Next 直接聚焦正文。
  - Host 记录 `lastFocusedField`（标题/正文），Sheet 退场后按来源恢复实际输入框。
- **快捷栏滚动状态**：`PureWriterQuickBar` 新增可注入 `scrollState`，由 Host 持有 `rememberScrollState()`，Sheet 开关或重组后不回到开头；`PointerEventType.Scroll` 滚轮横向滚动保留。
- **底栏/提示安全区**：无键盘态底部提示 `noticeBottomPadding = navigationBarBottom + 96dp`；左下文档胶囊/右下 + 仍保留导航栏与手势条空间。
- **链接编辑浮层**：宽度改为 `min(320dp, 宿主宽度 - 左右边距)`，并根据实测高度在锚点下方放不下时翻转到上方/夹紧在宿主内，避免靠底部链接被裁切。
- **横屏挖孔安全区**：Host 根布局应用 `WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)` 内边距，横屏/挖孔屏内容与悬浮胶囊不贴入切口（竖屏无影响）。
- **键盘可见性计算**：`keyboardVisible` 改为 `derivedStateOf` 并仅在 `usePureWriterChrome` 时读取 IME inset，避免每帧 IME 动画引发整棵重组；非纯写作（桌面）恒为 true，保持原界面行为。

### 6.6 测试与验证记录
- 新增/更新测试：
  - `core/ui/.../AppModalBottomSheetTest.kt`（5 例：M3/Miuix 显示隐藏、`onDismissFinished` 单次触发、离开组合/未显示不触发）。
  - `core/document-editor-ui/.../EditorTextGeometryTest.kt`（caret bounds 与编辑器根坐标 bounds）；新增 `EditorScrollbarPassiveTest.kt`（非交互滚动条不暴露语义）。
  - `features/article-editor/.../CursorDragMathTest.kt`（4 例：速度增益与上限、EMA 平滑、水平夹紧、越界才滚动）；
  - `PureWriterQuickBarLayoutTest.kt` 新增选区保护禁止起拖、无障碍点击、提升 `ScrollState` 持久化 3 例；`PureWriterQuickBarSheetTest.kt` 新增 `show/onDismissFinished` 透传 1 例。
- 执行命令结果（全部通过）：
  - `./gradlew.bat :core:ui:spotlessApply :core:document-editor-ui:spotlessApply :features:article-editor:spotlessApply :core:ui:spotlessCheck :core:document-editor-ui:spotlessCheck :features:article-editor:spotlessCheck :core:ui:jvmTest :core:document-editor-ui:jvmTest :features:article-editor:jvmTest :desktopApp:compileKotlin`
  - JS/Wasm/Web 编译：`:core:document-editor-ui:compileKotlinJs/WasmJs`、`:features:article-editor:compileKotlinJs/WasmJs`、`:core:ui:compileKotlinJs/WasmJs`、`:composeApp:compileKotlinJs/WasmJs`、`:web:compileKotlinJs`
  - `:androidApp:assembleDebug -PenableAndroid=true` + `adb install -r`（同 debug 签名，保留登录态）。
- 真机（6T4TBID6EEQG7T5D，1080×2460，Android 16）：
  - 本轮用 `我的 → Untitled 草稿 → 作者预览 → 编辑` 进入本地草稿做离线交互验证（当时远程 VPS 在设备端偶发超时）。
  - 帧序列与截图素材存放于本地临时目录 `pw-exp` / `mc*-*.png`；未修改任何已发布文章。
- 桌面端：`EditorQuickBar` / `EditorQuickBarItemDialog`、`Scaffold + ChatTopAppBar`、常驻格式栏、底部状态行与计数均未改动布局；桌面 Applicable 测试与 `:desktopApp:compileKotlin` 通过。
