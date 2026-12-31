# 原生文章编辑器迁移方案（已确认）

> 这是用户确认后的长期实施基准。上下文压缩后先读本文件，不要改方向或缩范围。

## 已确认的产品/技术决策

- 采用**单 `BasicTextField(state = TextFieldState)`** 作为唯一编辑面；不采用每块一个输入框。
- **历史与提案（History & proposals）必须在第一个原生版本完成**，不能留到后续版本。
- Pure Writer 风格中能做的功能尽量纳入：无干扰排版、字数统计、快捷标点/成对引号/缩进快捷键、预览等；多标签页/左侧文稿库由 App 列表承担，不复制。
- 保持 Tiptap JSON 为唯一持久化正文格式；`TiptapCodec` 是唯一文档 JSON 边界，不把 `ProjectJson` 当文档 codec。
- 不扩展现有 Tiptap schema（不加表格、公式、文字颜色、字号等）；避免 server/web/原生 schema 漂移。
- 保留现有 Yjs + Hocuspocus 房间、检查点、发布、离线恢复、权限/撤权、历史提案协议，Web 与原生必须能同时协作并收敛。
- 原生 UI 必须与现有原生阅读器共享 `TiptapDocumentStyle`/主题 token，保持 WYSIWYG 与阅读器视觉一致。
- 所有平台目标保持可持续：Desktop JVM、Android、WasmJs/JS；平台差异走 `expect/actual`，不要引入仅 JVM 的文档内核依赖。
- 沿用 `:core:document-editor` 纯 KMP、无 Compose/Ktor/Koin 依赖的边界。

## 架构与模块

```text
:core:document                 纯 KMP：Tiptap 模型/schema/codec/投影
:core:document-editor          纯 KMP：编辑状态机/命令/历史/事务/呈现模型/变更集/输入规则
:core:document-editor-ui       新增 Compose KMP：单 BasicTextField 绑定、OutputTransformation、装饰/Overlay、工具栏原语
:core:document-ui              已有 Compose 只读渲染，复用于预览/历史快照
:core:yjs                      新增纯 KMP：Yjs 核心、V1/V2 update、state vector、YXml/YMap/YText、sync/awareness
:core:document-collab          新增纯 KMP：Tiptap 文档/变更集 <-> Yjs XML/metadata 绑定
:core:collab 或 core:data      Hocuspocus WebSocket provider、检查点、恢复存储、协议封装
:features:article-editor       原生编辑页面、标题/保存/发布/历史/协作编排
```

## 已确认的技术路线

### 1. 引擎 (`:core:document-editor`)

- 保持现有扁平文本缓冲与不可变文档结构。
- 补齐：
  - 呈现投影：行样式、mark 区间、列表层级/编号、引用深度、任务状态、代码语言、原子块在文本边界的顺序。
  - 结构化 `EditorChangeSet`（增量文本/mark/块变更），供 Yjs 同步和增量渲染使用。
  - 输入规则：标题、列表、任务、引用、代码块、行内 mark、分割线、自动链接；支持一次撤销恢复字面输入。
  - 富剪贴板模型（plain/HTML/Tiptap JSON）；平台读写走 expect/actual。
  - 图片/原子块更新、删除；代码块语言/退出；字数统计等查询。
- 不在每次按键做 JSON 编解码或整棵树深拷贝。

### 2. 编辑 UI (`:core:document-editor-ui`)

- 单 `BasicTextField(TextFieldState)`：
  - `InputTransformation` 将 Compose ChangeList delta 分类回放到引擎（文本插入/删除、换行、结构命令、输入规则）。
  - 保持 `TextFieldState.text == engine.text`（显示层虚拟内容只存在于 OutputTransformation）。
  - `OutputTransformation` 通过 `TextFieldBuffer.addStyle` 输出 SpanStyle/ParagraphStyle，并通过 replace 插入虚拟块行（块间距、图片/分割线占位）；raw↔display 偏移映射要可计算、可测试。
  - 图片/分割线/引用条/代码块背景与按钮/列表标记/任务复选框由 `drawBehind` / Overlay 层用 `TextLayoutResult` 定位；点击交互（checkbox/copy 等）通过命中测试转成引擎命令。
  - IME composition 期间允许临时模型更新但**不写历史、不广播 Yjs、不发检查点**；提交时合并为一次事务；取消回滚。标题同样 composition 期间不同步 Yjs。
  - 引擎 `TiptapEditorState` 历史是唯一撤销权威；拦截撤销/重做快捷键，程序化同步后清空 `TextFieldState.undoState` 原生历史。
  - 工具栏按钮/链接弹层不得抢走编辑器焦点或丢失选区（非 focusable / 保存恢复引擎选区）；复用阅读器已验证的非抢焦点做法。
  - 快捷键走 `onPreviewKeyEvent`，使用 Nucleus `KeyEvent.isRepeat` 防止长按重复触发切换类命令。
  - 标题是独立 `BasicTextField`，写入 Yjs metadata map，不塞进正文引擎。
- 先在 P0 原型验证 OutputTransformation 虚拟块行、光标/选区/IME、长文布局性能。

### 3. 协作与持久化

- `:core:yjs` 用纯 Kotlin KMP 实现（可参考 YKS 的 MIT 实现并移植 commonMain，保留许可证与来源说明），必须与真实 JS `yjs` / `y-prosemirror` / `y-tiptap` / Hocuspocus 字节级互操作。
- Tiptap ↔ Yjs 绑定：
  - 加载 `default` XmlFragment + `article-metadata` Y.Map。
  - 本地 `EditorChangeSet` 增量写 Yjs XML（不整篇重建）。
  - 远端更新合并进引擎，尽量保持本地选区，不写本地历史，忽略自己 origin 回声。
  - 远程光标 awareness 覆盖层。
- Hocuspocus 客户端实现 sync/awareness/stateless；复现现有：
  - 鉴权、token 更新、周期复验、撤权只读
  - 离线恢复存储（Desktop/Android 文件、Web IndexedDB/等价存储）
  - 草稿检查点（idle 节流/显式保存串行队列）、版本检查点、发布请求与冲突处理
  - 阶段性能日志与现有 `article-editor:*` 对齐
- 历史与提案：原生 UI + `article-history:*` stateless RPC（版本列表/diff、提案创建/邀请/送审/审批/合并预览与冲突解决/恢复/撤销合并），复用只读渲染和原生 diff。
- 不修改服务端和 web Tiptap 协作协议；现有 `web/` React 编辑器保留。

### 4. 迁移与上线

- 原生编辑器在 feature flag 后开发，WebView 编辑器保留作过渡回退，直到原生版本满足等价能力（含历史/提案），再按平台切换（桌面优先验证，再 Android/Wasm），稳定后删除 article-editor 的 WebView 壳与资源。
- 功能范围：现有编辑器能力等价 + Pure Writer 风格增强（字数、快捷标点/预览等）。
- 测试：引擎单测、Compose UI 交互测试、真实 IME/选区测试、Tiptap 黄金 JSON 对照、Yjs 跨语言并发/离线/检查点互操作测试、长文性能基线。

## 实施阶段

- [x] P0：OutputTransformation 虚拟块原型 + 长文性能基准；Kotlin↔Yjs/Tiptap/Hocuspocus 互操作原型。
- [x] P1：引擎呈现/变更集/输入规则/剪贴板补齐；`core:document-editor-ui` 编辑面、工具栏、图片/代码/列表、IME、撤销、测试。（结构化 `EditorChangeSet`、HTML/Tiptap JSON 富剪贴板模型与 JVM/Android/JS/Wasm 平台桥接已补齐）
- [x] P2：`core:yjs`、Tiptap Yjs 绑定、Hocuspocus provider、恢复、检查点/发布、远程光标。（远端选区/光标与本地 cursor awareness 已实现，并有会话/UI 测试）
- [x] P3：原生日志/历史提案 UI、merge/diff、Pure Writer 风格增强。（原生历史提案/diff/合并预览/冲突处理/恢复/撤销合并已实现；真实 VPS 全流程自动化联调与桌面 UI 关键路径走查完成）
- [ ] P4：feature flag 切换、性能验收、移除 WebView 编辑器。（四端默认启用原生并保留 `-Dchat.article.editor.native=false` 回退；WebView 编辑器源码与性能基线验收仍待清理）

## 当前进展

### 已完成并验证

- **`:core:yjs`**（由子代理移植 YKS MIT 核心并修复嵌套 XML 远程别名/节点名问题）：V1/V2 update、state vector、Awareness、y-protocols sync、Hocuspocus 消息编解码；18 个 jvmTest（含 Node 实测 fixture）通过；JS/Wasm/Android 编译通过。
- **`:core:document` / `:core:document-editor`**：`EditorPresentation`（行样式/mark/列表层级/编号/引用/任务/原子块边界）、`TiptapEditorInputRules`（标题/列表/任务/引用/围栏/分割线/粗斜删高亮行内代码/链接/自动链接，非预览与预览下撤销恢复字面输入）、预览模式撤销基准、`OutputTransformation` 虚拟块行方案（去掉分隔符 `\n`，用零宽占位 + ParagraphStyle 区间切段，规避 Compose ParagraphStyle 额外空行）。`core:document-editor:jvmTest` 全部通过。
- **`:core:document-ui` / `:core:document-editor-ui`**：
  - `EditorDisplayPlan`（raw/display 双向 offset 映射、虚拟 spacer/atom 行、mark/paragraph 样式、尾空行/中间空行占位、空文档占位）测试覆盖。
  - `TiptapEditorBinding`：`TextFieldState` ↔ `TiptapEditorState`、文本 diff 回放、IME 预览延迟提交/取消、原生 undo 历史清理、程序化命令同步、成对引号/括号自动闭合与跳过闭合符。
  - `TiptapNativeEditor`：单 `BasicTextField` + OutputTransformation + drawBehind 装饰（引用条、代码块背景、列表标记、任务复选框可点击、分割线）+ Coil 图片覆盖层与自适应行高。
  - `TiptapEditorToolbar`：非抢焦点按钮、撤销重做、标题菜单、全部 marks、链接弹层、列表/任务/引用/代码块、对齐、分割线、图片、缩进。
  - `core:document-editor-ui` 测试：原型、display plan、原生编辑器渲染/输入/命令/markdown 规则/成对引号，全部通过。
- **`:core:document-collab`**：`TiptapYjsCodec`（Tiptap ↔ Yjs XML/`article-metadata`，与 `@hocuspocus/transformer` 格式一致）、`TiptapYjsSync`（按 blockId/结构 LCS 增量更新，保留未改动节点，行内文本/mark/hardBreak 增量、列表/任务/代码块/图片属性、并发收敛）、`syncBlockIds` 补齐。commonTest 14 个同步/codec 测试通过；Node 实测 `TiptapYjsNodeInteropTest`（本端写入经 `TiptapTransformer.fromYdoc` + `canonicalBody` 校验、JS 文档反向投影）通过。
- **`:core:collab`**：手写正确 Hocuspocus 帧前缀/外层 Sync 直嵌 inner sync（修复 core:yjs 外层长度包裹差异）、Ktor WebSocket Connector、`TiptapHocuspocusProvider`（鉴权/令牌刷新/同步握手/增量合并发送/awareness/stateless/重连与撤权/回调）、协议单元测试 4 个通过；与真实 Node `@hocuspocus/server` 双向同步/awareness 互操作 jvmTest 通过。
- **`features:article-editor` 原生编辑接入**：
  - `ArticleNativeEditorSession`：恢复存储（Yjs update 快照，桌面与 WebView 同路径/同 key）、`TiptapYjsMetadata` 标题/摘要/封面、Awareness user、远端投影、本地事务→Yjs、自动草稿检查点（2s 防抖）与手动版本检查点（`article-checkpoint:*` 串行回调）、历史 stateless RPC 请求分发、房间切换。
  - `NativeArticleEditorHost`：标题独立 `BasicTextField`（composition 期间不写 Yjs，打开历史/提案前提交最新标题与 IME 预览）、原生编辑器/工具栏、图片选择（FileKit）与上传（multipart `file`）、状态栏（字数、同步、草稿、协作人数、历史详情与协作提案入口）、提案分支与只读审阅上下文条；概览列表等待连接鉴权并在认证/重连/关闭弹窗后重试；受邀 `draft:` 提案房间不伪造主线身份（隐藏历史与返回主线入口）。
  - `ArticleHistoryDialog`：仅承载主线历史详情：左侧沿 `mainHeadId` 的 parent 链过滤主线版本（排除提案分支 revision），右侧提供“全部 / 仅差异 / 仅正文”、与当前版本的块级 diff（新增/删除/移动/格式变化、unified `---/+++` 文本复制）和只读历史正文；底部固定恢复、撤销当前合并、以此版本创建提案；快照优先加载当前选中版本，解析失败进入明确错误态且按版本重试；恢复与撤销合并在内部确认层完成并切换新主线草稿房间。
  - `ArticleProposalDialog`：独立协作提案中心：进行中 / 待我处理 / 已结束筛选与当前房间自动定位、提案详情与版本差异、新建提案（名称 + 主线基线版本）、邀请/移除编辑者、送审/撤回/审阅、复制提案/审阅链接（仅指定审阅者时显示审阅链接）、多共同基础选择、冲突处理（主线/提案/手动 JSON 形状校验）与合并确认；审阅者只读取并展示 `reviewRevisionId` 及其父版本（作者更新后显示“待重新送审”和旧审阅版本）；动作成功但列表刷新失败时锁定动作并提示刷新；内层确认/送审覆盖层与窄屏详情优先消费返回/Escape。
  - `ArticleHistoryCommon` / `ArticleHistoryModels` / `ArticleVersionDiff`：共享大弹窗壳（`usePlatformDefaultWidth = false`、宽度断点 840dp、双栏/单栏、Escape 与返回调度器、覆盖层焦点与语义隔离）、严格快照解析（失败转错误态而非永久骨架）、与编辑器一致的纯文本字数/摘要、后端错误统一中文映射（未知英文回退兜底）及块级 diff 引擎；新增模型/时间/权限/错误/冲突校验/diff/弹窗返回与覆盖层 UI 测试。
  - `EditorRecoveryStorage` 原生 actual 已四端落地：JVM 文件、Android 应用 `filesDir`、JS/Wasm `localStorage` + Base64；`isNativeArticleEditorEnabled` 四端默认启用，仍保留 `-Dchat.article.editor.native=false` 回退 WebView。
  - `ArticleNativeEditorSessionTest`（真实 Node Hocuspocus + stateless 桩）通过：同步、编辑、标题元数据、自动草稿、版本保存、历史列表/版本/fork/preview、本地 cursor awareness 发布与远端光标映射。
- **跨目标**：`:desktopApp:compileKotlin`、`:features:article-editor:compileKotlinJvm/Js/WasmJs`、`:core:collab:compileKotlinJs/WasmJs/AndroidMain`、相关核心模块 JS/Wasm/Android 编译通过；相关 jvmTest 全部通过。

### 本轮补齐并验证（六项尚存问题）

- **首尾原子块渲染**：`EditorDisplayPlan` 为首尾原子块生成占位段落、映射与锚点；`EditorDisplayPlanTest`/`TiptapNativeEditorTest` 回归测试通过。
- **远端协作光标/选区**：新增 `TiptapYjsCursorMapper`（RelativePosition ↔ raw offset）与 `EditorRemoteCursors` 叠层绘制；`ArticleNativeEditorSession` 输出 `remoteCursors` 并随选区发布本地 cursor awareness；会话测试与 UI 渲染测试通过。
- **可见滚动条与拖拽**：新增 `EditorScrollbar`（几何/拖拽/轨道点击）；`EditorScrollbarTest` 与 JVM Compose UI 拖拽测试通过，并在真实桌面 UI 上验证内容随拖动滚动。
- **四端原生启用与恢复存储**：Android/JS/Wasm 原生入口启用；恢复存储改为 `rememberNativeEditorRecoveryStore()`，各端持久化实现完成；四端编译通过。
- **真实后端联调**：`RemoteVpsArticleSmokeTest`（`REMOTE_VPS_SMOKE=1` 才执行）在 VPS 上跑通创建临时文章 → 自动草稿检查点 → 版本保存 → fork 提案 → 分支保存 → 送审/通过 → 无冲突合并 → 文本冲突预览 → 选择主线解决 → 冲突合并 → 最终文档断言 → 删除临时文章。另用桌面 UI 对真实 VPS 走查：打开已有文章原生编辑器、滚动条拖拽、历史对话框版本列表/快照、新建文章输入/自动草稿保存/保存版本，随后删除临时文章。修复了 `ArticleHistoryDialog` 首次打开时右侧版本快照不自动加载的问题。
- **富剪贴板与结构化变更集**：新增 `TiptapHtmlCodec`、`EditorClipboardContent` 富剪贴板引擎逻辑（copy/cut/paste、优先级 JSON→HTML→纯文本、单段内联与多块单次撤销）及平台桥接（JVM 多 flavor、Android HTML+嵌入 JSON、JS/Wasm 浏览器 Clipboard API 并回退纯文本）；新增 `EditorChangeSet` 结构化变更模型并在事务上懒计算，单测通过。
- **引用块容器语义（编辑面与阅读视图对齐）**：TipTap/ProseMirror `blockquote` 是容器节点，Web CSS 和 `TiptapBlockquoteView` 都为整个容器绘制一条连续竖线；原编辑面把扁平化行各自当作引用块绘制，导致段落间竖线断开、嵌套时缺外层竖线、纯原子引用无竖线，且引用内块间距误用 `blockSpacing`。现 `EditorPresentation`/`EditorDisplayPlan` 记录 blockquote 容器范围（行/原子半开区间与嵌套深度），`EditorDecorations` 按容器一次性绘制连续圆角竖线，引用内子块间距使用 `nestedBlockSpacing`；新增 presentation、display plan 与 Compose 几何测试，并在真实桌面原生编辑器验证多段引用竖线连续。

### 已确认待办 / 验证边界

- **历史遗留已发布版本**：若主分支 head 指向历史 `article_revisions` 且其 `checkpoint_state` 为空（旧版本数据），服务端 `persistCheckpoint` 会以 "Checkpoint precedes the branch head" 失败，桌面端显示“保存失败”。需要服务端数据迁移或向后兼容逻辑；本轮未改动生产服务端。
- **多端实机走查**：Android/JS/Wasm 原生编辑器与恢复存储已编译启用，但尚未在真实设备/浏览器做手工验收；浏览器富剪贴板依赖安全上下文与用户激活，未做浏览器级自动化测试。
- **多人实时光标**：远端光标/选区已通过 Yjs 映射、会话和 Compose UI 单测验证，尚未做两台真实客户端同时编辑的目视走查。
- **图片上传/原子块 UI**：图片上传代码路径已编译，未在桌面 UI 实际上传图片验收；首尾原子块由显示计划/UI 回归测试覆盖，未做带图片文档的真实 UI 手工验收。
- **WebView 编辑器清理**：WebView 壳与资源仍保留作为 `-Dchat.article.editor.native=false` 回退，待稳定性确认后删除。

### 审计修复（本轮）

- **协作同步**：
  - IME 预览期间通过 `TiptapEditorBinding` 的预览状态回调让 `TiptapYjsSync` 延迟远端更新，提交/取消后先按基线应用本地 patch 再按序合并远端更新；provider 的 `Step2/Update` 改走 `applyRemoteUpdate`。补预览期间远端插块 + 本地提交与延迟 flush 测试。
  - `TiptapYjsCodec` 读取空 `blockquote`/列表/列表项/任务项时过滤空容器、补齐 listItem 首段；`TiptapYjsSync` 的远端投影监听容错，避免并发删除合并出空容器时崩溃并重连死循环；补并发删除列表项测试。
  - `TiptapYjsCursorMapper` 修复尾部/连续 hardBreak 偏移、原子块边界定位、listItem 结束位置与空房间首次光标映射；补对应测试。
  - 空 Yjs 房间不再在 `onSyncCompleted` 自动写入空段落，只有存在 legacy seed 时才写入；避免双端同时打开空草稿合并出两个空段落（由既有 session 集成测试覆盖）；会话测试已适配。
  - `TiptapYjsCodec`/`TiptapYjsSync` 支持 hardBreak 的 marks 编码、读取与增量格式更新；补同步往返测试。
- **编辑**：
  - `TiptapEditorBinding.applyUserInput` 仅选区变化时 `setSelection`，保留工具栏切换后的 `storedMarks`；补 `performTextInput` UI 测试。
  - 列表/任务项首段粘贴非 paragraph 块时补前导空段落避免 schema 异常；补测试。
  - 首尾原子块 Backspace/Delete 与全选/范围删除覆盖边界原子；纯原子文档可删除并生成可编辑段落；补测试。
  - 标题中间 Enter 右侧保留标题（末尾仍为段落）；空引用段落 Enter 提升出引用（含拆分/移除空引用）；补测试。
- **宿主**：
  - 离线恢复 `onSaveReady(true)` 后允许保存并清除离线提示；补 ViewModel 测试。
  - 历史操作区分主房间切换（restore/revert/merge）与提案分支（fork）：更新 host `mainRoomId`、恢复索引与 `isProposalRoom`，历史对话框 `busy` 时禁止关闭。
  - 保存前提交预览并同步当前标题文本（含 composition 文本）；标题单行化并在远端同步时保留（夹取）光标；底栏可横向滚动。
  - 草稿保存成功后清除过期 `pendingPublication`；补 ViewModel 测试。
  - 邀请 `draft:` 房间按可编辑提案打开（显示“保存版本”、隐藏“发布”），`isProposalRoom` 隐藏提案分支发布按钮；补 ViewModel 测试。
  - 图片上传协程按会话作用域隔离并在切房后取消，状态按 session 重置，结果只写入原 session。
- **渲染**：
  - `EditorDisplayPlan` 为纯原子文档生成可见 flow/虚拟行/映射；补测试。
  - 引用竖线、代码块背景、列表 marker、复选框、图片占位/覆盖层、分割线均尊重引用/列表缩进并支持 RTL 镜像；分割线 inset 单位修复为 `dp.toPx()`；引用条位置随列表深度；补缩进测试。
  - 图片覆盖层按 `LocalServerBaseUrl` 解析相对 URL，支持声明宽高比/加载后内在比例并在尺寸变化时重新测量高度，错误态使用本地化文案；列表嵌套步进对齐阅读视图（30dp）；编辑面滚动条预留右侧 gutter 不覆盖正文。
- **剪贴板**：`TiptapHtmlCodec` 保留链接 `class` 属性，并解码 `<p><img></p>` 为图片块；补测试。

本轮验证命令：
`./gradlew.bat :desktopApp:compileKotlin :core:document:jvmTest :core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document-collab:jvmTest :core:collab:jvmTest :features:article-editor:jvmTest :features:article:jvmTest :core:document-editor-ui:compileKotlinJs :core:document-editor-ui:compileKotlinWasmJs :core:document-collab:compileKotlinJs :core:document-collab:compileKotlinWasmJs :core:document:compileKotlinJs :core:document:compileKotlinWasmJs :features:article-editor:compileKotlinJs :features:article-editor:compileKotlinWasmJs` 通过；`REMOTE_VPS_SMOKE=1` 的 `RemoteVpsArticleSmokeTest` 通过。Android 目标在当前环境未配置（enableAndroid 未开启），未执行 Android 编译。

### 审计尚未修复（明确未完成）

- **编辑语义（中大）**：容器边界 Backspace/Delete 跨 blockquote/listItem 的结构化合并/提升、列表项内标题与多块拆分/`keepMarks` 细节、输入规则（代码围栏 timing/language、有序列表 start、行内规则词边界与 code mark/预览门禁）、预览输入规则 undo 组、代码块 Enter/Mod-Enter/Backspace 退出语义，以及 `toggleBlockquote`/`toggleList`/缩进对非折叠选区只作用首块容器而非整个选区。原因：需要按 ProseMirror 命令模型重写选区到容器路径的映射。
- **渲染差异**：编辑面代码块无语言/复制 header、无垂直/右内边距与横向滚动；多块列表项/嵌套列表/引用内间距分类仍按相邻行简化；任务项 checked 文本未划线变淡；列表长序号 marker 宽度自适应未实现；RTL 仅覆盖装饰/覆盖层，编辑布局本身仍依赖 Compose bidi。原因：属于编辑器表面布局大改，未在本轮风险预算内完成。
- **宿主低中优先级**：链接弹层不自动聚焦、工具栏 `restoreFocus` 仍会从标题抢回编辑器焦点、历史对话框列表失败/父快照失败/非 owner 合并预览/`outdated` 标签状态，以及 Android/JS/Wasm `EditorKeyRepeat` 恒 false 导致长按快捷键不重复、Web 非安全上下文剪贴板失败仍吞快捷键、Web 恢复存储配额错误展示。原因：低风险/跨平台实机验证受限。
- **剪贴板结构**：`extractSelectionDocument` 复制列表/引用内多行选区仍退化为普通段落（丢失容器结构）；`<a class>`/`<p><img></p>` 已修复，但并非完整 ProseMirror slice 算法。
- **验证边界**：本轮未做桌面 UI 手工走查与 Android/浏览器实机走查；新增宿主/历史/发布/上传路径仅通过单测与编译覆盖。

### 第二轮审计修复（编辑语义与渲染补齐）

- **编辑语义**：
  - 容器边界 Backspace/Delete 结构化处理：引用内直接子块起点 Backspace 拆分/提升出引用；引用后顶层文本块起点 Backspace 合并进引用末尾文本块；列表项首块起点 Backspace 提升列表项；列表项末尾 Delete 合并下一个列表项内容并保留其后续块；引用末尾 Delete 合并后续段落；多块容器前 Delete 不再扁平化拼接。代码块起点 Backspace 按 Tiptap `clearNodes`/合并语义处理。
  - 选区级结构命令：`toggleBlockquote`/`toggleList`/`indentListItem`/`outdentListItem` 基于选区公共块路径与列表项范围操作，只包裹/提升/缩进选中的块或列表项，不再作用于整个容器；保留块 id 映射选区。
  - 输入规则对齐 Tiptap 正则与触发时机：代码围栏支持 ```/~~~、可选语言与空格/Enter 触发且不再在第三个反引号立即触发；有序列表解析 `start`；行内规则校验空白边界/捕获组并保留前导空白与后缀；修复 URL 自动链接保留尾随空格；代码 mark 邻接时跳过所有输入规则；列表项首段跳过无法替换的块类型规则；预览下规则保留 literal undo 快照（新增行内规则预览 undo 测试）。
  - keepMarks 对齐：`splitBlock`/`splitListItem` 在 Enter 分块后按 `storedMarks || (parentOffset && $from.marks())` 保留待输入 marks（标题、段落、列表项）；标题起点 Enter 在标题前生成空段落；代码块三连 Enter 退出并裁剪尾部双换行；Shift-Enter/Mod-Enter 对代码块执行 exitCode，Shift/Mod-Enter 在文本块插入硬换行；新增快捷键（Mod-Enter、Mod-Shift-b、Mod-Shift-9、Mod-Alt-c）。
- **渲染补齐**：
  - `EditorPresentation` 记录每行/原子的容器路径（引用、列表项含 marker/checked）与引用列表路径；`EditorDisplayPlan` 按公共容器路径分类边界间距（根 blockSpacing、引用/列表项内 nestedBlockSpacing、同列表项间 itemSpacing）；长有序 marker 按实测宽度扩展列表列宽并同步引用条/嵌套缩进。
  - 编辑面代码块：DisplayPlan 生成顶部虚拟 header/padding 行与底部 padding 行、卡片渲染一次且保留段落样式铺满；绘制语言与复制按钮（点击写入剪贴板并显示“已复制”反馈）；BasicTextField 文本区预留滚动条 gutter + 代码右内边距；新增代码块 chrome geometry 与复制按钮 UI 测试。
  - 任务项 checked 文本在编辑面（被选中任务项直接段落）与阅读视图（直接段落 `graphicsLayer(alpha=0.5)` + `LineThrough`）均划线变淡，补 DisplayPlan span 测试。
- 第二轮验证：`./gradlew.bat :desktopApp:compileKotlin :core:document:jvmTest :core:document-ui:jvmTest :core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document-collab:jvmTest :core:collab:jvmTest :features:article-editor:jvmTest :features:article:jvmTest` 通过（document-editor 103 tests、document-editor-ui 全量含新增代码块复制 UI 测试）；相关模块 JS/Wasm 编译通过。
- **仍未完成（明确残余）**：
  - 编辑面代码块横向滚动未实现：当前架构是单个多行 `BasicTextField`，Compose 多行输入不支持按段关闭换行/横向滚动；实现真正按块横向滚动需要将代码块拆成独立输入控件或自定义布局，风险与改动面超出本轮范围。
  - 多块容器边界 Delete 目前保持结构不变（不做扁平拼接），未实现 ProseMirror NodeSelection 的“选中后二次删除”；其余低优先级宿主项（链接弹层自动聚焦、restoreFocus 抢焦点、历史快照失败状态、`EditorKeyRepeat` 非桌面恒 false、Web 配额/非安全上下文剪贴板、克隆多行选区结构保持）与实机走查仍未处理。

### 第三轮增强（借鉴 compose-rich-editor 的 8 项，实际执行命令与结果）

- **纯点击门控**：新增 `EditorTapGestureTracker` 与编辑器指针事件循环（Initial pass）。仅主键/触摸、非 Shift、未滚动/未消费、移动未超过 touch slop、非长按、up 仍在同一目标矩形内且未被消费时，才触发 checkbox 切换或复制按钮；通过 `onPlaced` 捕获外层编辑器与 `TextFieldDecorator` 内层文本框坐标，经 `editorTextLayoutPositionOf` + 滚动偏移映射到文本布局坐标做命中（支持垂直滚动；scroll offset helper 覆盖 LTR/RTL 横向）。拖动/滑动不触发，滚动后的 checkbox/copy 命中由 Compose UI 测试覆盖。
- **IME 段落分隔符保护**：`TiptapEditorBinding` 输入管线新增 `EditorInputPlan`/`planEditorInput` 与 caret 对齐的 `smallestEditorTextEdit`：IME 用尾随空格替换/删除 `\n` 时保留分隔符并在其前插入空格；单个 `\n` 删除被忽略并回退 buffer；IME 提交使 caret 跨过段尾分隔符且原始替换非空、无换行时，在分隔符前补空格并保持 caret。`rawReplacement` 从 `TextFieldBuffer.changes` 读取；单纯删除不补空格。补纯函数与 binding 层测试（保护后 undo 仍恢复两段原文）。
- **最小 diff 同步**：`applyUserInput`、`syncStateFromEngine`、`loadDocument`/取消预览/命令同步等所有 buffer 写回均改用 `reconcileEditorText`，仅替换前后缀之间的差异区间，不再整段 `replace(0, length, ...)`；保留闭合符跳过、成对自动闭合、preview/undo 语义。
- **行内输入规则与自动链接边界**：行内 delimiter 规则仅作用于无任何 mark 的纯文本，且开标记必须早于本次插入起点（整段一次插入不转换、逐字符输入转换）；转换后显式 `storedMarks = emptyList()`，后续输入不继续继承格式。自动链接改为纯 Kotlin 识别：`http(s)://`/`www.`（转 https）、剥离起始开标点与结尾句读、平衡圆括号（含全角）、host 起始字母数字/终止符校验、`www.` 至少 3 个非空 label，并经 `TiptapMark.Link` 校验；仅折叠光标、paragraph/heading、无 mark 纯文本范围生效，支持空格、整段插入、单行粘贴与 Enter 换行前触发，跳过代码块/已格式化区域。
- **撤销合并细化**：`EditorHistoryContext.Typing` 增加 `addedLength`；仅时间窗内、连续 caret 且 `afterCaret == beforeCaret + addedLength`（addedLength > 0）时合并；preview 路径按实际净增长和焦点推进判断，同长度替换/结构/换行/格式/粘贴/规则等强制新组；选区跳转只封口。新增显式 `TiptapEditorState.group(label) { ... }`（委托 `transaction`）将多步结构命令合成一个 undo 条目；补直接 `EditorHistory` 与 group 测试。
- **段落级键盘集中处理**：`EditorKeyboardShortcuts` 统一拦截撤销/重做、格式快捷键、Enter/Backspace/Delete、Tab；新增 Ctrl/Alt（异或、排除 Meta）Up/Down 段落导航（跨块、hardBreak、代码块内部换行，Shift 扩展选区），只改选区不写历史；只读模式允许段落导航与选择/复制，编辑类快捷键返回 false 交还原生只读文本；Tab 仅在列表项且 `canIndentListItem()` 可缩进时拦截，Shift+Tab 仅在 `canOutdentListItem()` 时可提升，判定前先 `syncSelectionFromState()`，不可操作时不困住焦点；代码块 Tab 两空格保留。
- **代码块高亮与安全 tokenizer**：`:core:document` 新增 `TiptapCodeHighlighter`（手写线性扫描，覆盖 Kotlin/Java/JS/TS/Python/JSON/SQL/Shell/C/C++/C#/Go/Rust/Swift/Dart/YAML 及别名；字符串/注释/数字/注解/关键字，未闭合结构安全截断）与有界 LRU `TiptapCodeTokenCache`（语言别名归一化、异常隔离、外部 token 越界/重叠过滤）。`:core:document-ui` 新增 `TiptapCodeHighlightColors`（可主题配置，注释斜体），阅读视图通过缓存生成展示用 `SpanStyle` 叠加在 decoration 之下；编辑面 `EditorDisplayPlan`/`OutputTransformation` 将 token 样式投影到显示区间，高亮仅展示、不写入文档/复制文本/协作数据。
- **布局坐标边界（按本项目适配）**：编辑器通过 `onPlaced` 捕获外层与内层文本坐标，装饰/复选框/复制按钮命中全部使用文本布局坐标；滚动与内边距参与映射。本项目没有 trigger suggestion popup 或自定义 Android 选区手柄层，因此 compose-rich-editor 的弹层 anchoring 与 `adjustTextIndicatorOffset` 平台 actual 无对应落点，未添加死代码；后续若新增弹层可直接复用坐标 helper。

本轮验证命令与结果：
- `./gradlew.bat :desktopApp:compileKotlin :core:document:jvmTest :core:document-ui:jvmTest :core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document-collab:jvmTest :core:collab:jvmTest :features:article-editor:jvmTest :features:article:jvmTest` → BUILD SUCCESSFUL（document 31、document-ui 21、document-editor 120、document-editor-ui 70 tests，其余模块测试通过）。
- `./gradlew.bat :core:document:jvmTest :core:document-ui:jvmTest :core:document-editor:jvmTest :core:document-editor-ui:jvmTest --rerun-tasks` → BUILD SUCCESSFUL（强制重跑全部通过）。
- JS/Wasm 编译：`:core:document*`、`:core:document-editor*`、`:core:document-ui*`、`:core:document-editor-ui*`、`:features:article-editor`、`:features:article` 的 `compileKotlinJs`/`compileKotlinWasmJs` → BUILD SUCCESSFUL（最后小改动后再次验证 `document-editor`/`document-editor-ui` 的 JS/Wasm 与 `:desktopApp:compileKotlin` 通过）。
- 未执行 Android 编译（当前环境 `enableAndroid` 未开启）与 `REMOTE_VPS_SMOKE=1`（本轮未改协作协议/服务端）。

明确残余/未验证：
- 编辑面代码块横向滚动仍未实现（单个多行 `BasicTextField` 限制，代码中保留 `shortcut:` 注释）；阅读视图代码块已有横向滚动。
- tokenizer 为轻量词法高亮，不是完整语法解析器（如 JS 正则字面量、模板嵌套等极端语法可能不精确）；缓存按单线程/主线程使用设计（源码有 shortcut 注释）。
- 真实桌面/Android/浏览器 IME composition 下的 `changes` 形态、鼠标右键/Shift 点击、长按手势未做实机验收，仅由 common 单测与桌面 Compose UI 测试覆盖。
- **桌面端实机走查（2026-12-25）**：运行 `./gradlew.bat :desktopApp:run`，默认登录账号 `wood` 并连接 VPS（状态“已同步”）；新建临时草稿实测：`# ` 转 H1、逐字 `**bold**` 转粗体、URL 自动链接、` ```kotlin ` + Enter 建代码块、Kotlin 语法高亮（注解/关键字/字符串/数字/注释）、代码卡片语言与复制按钮（点击后剪贴板为精确代码文本并显示“已复制”）、Ctrl+Enter 退出代码块、预览阅读视图语法高亮；`Ctrl+Up` 段落导航（两次到第二段开头）与插入、`Ctrl+Z` 撤销、`Ctrl+Shift+Z` 重做、真实按键 `- ` 列表规则、Tab 缩进嵌套、Shift+Tab 提升、`[ ] ` 任务列表、点击复选框勾选并划线变淡、拖过第二复选框不触发、Ctrl+A/C 整篇复制均正常。测试后已通过文章右键菜单删除临时草稿（“文章已删除”），恢复窗口位置并关闭应用。自动化注入说明：AUV `input.pressKeys` 的组合键在该窗口下不可靠，组合键改用 Win32 `keybd_event` 验证；带 Shift 的 Ctrl+Shift+Down 选区扩展在实机遇到了自动注入不确定性，仅由 Compose UI 单测断言覆盖；未在真实中文输入法 composition 下手工验证 IME 分隔符保护。

### 光标首末行高度修复与同类排查（2026-12-25）

- **根因**：`EditorDisplayPlan` 为段落创建 `ParagraphStyle(lineHeight=…)` 时未设置 `lineHeightStyle`，Compose 默认 `Trim.Both` 会裁掉首行顶部与末行底部行距，导致首行光标矩形明显矮于中间行。编辑面统一使用 `LineHeightStyle(Proportional, Trim.None)`：不能改用 `Center`，因为当基础字号（正文）小于 span 字号（标题）时，Compose 会在包裹标题的视觉行之间多出约 5px 间距；`Proportional` 可保持行盒连续且光标高度一致。
- **同类排查**：Miuix 主题 `textStyles` 默认 `lineHeightStyle = null`，阅读视图 `TiptapDocumentContent` 的段落/标题、注释锚点与行内 marker 首末行同样会被裁剪。`rememberTiptapDocumentStyle()` 现在为 body、h1–h6、列表 marker、行内代码、代码块及语言样式显式写入共享的 `TiptapDocumentLineHeightStyle`（`Center + Trim.None`）；Material 3 与 Miuix 两种主题行为一致，标题输入框、占位符、阅读视图/预览/版本预览自动继承。已核查其他 Miuix/Material 输入框（聊天输入、评论输入）使用主题自带 `Center + Trim.None` 或默认无显式 lineHeight，`RoleMicroBadge` 使用显式紧凑 `Trim.Both` 属有意设计，未改。
- **连带对齐**：行高完整后首行行盒变高，编辑面与阅读视图的任务复选框改为在首行行盒内垂直居中；`TiptapListStyle.taskCheckboxTopPadding` 改为居中后的额外偏移（默认 `0.dp`），编辑面点击命中矩形与绘制使用同一 `editorTaskCheckboxTop` 计算。
- **回归测试**：`EditorCursorHeightTest` 覆盖换行标题首/中/末行光标高度一致、视觉行不产生额外间距、任务复选框居中对齐；`TiptapDocumentContentTest` 覆盖双主题文档样式显式行高策略、Miuix hardBreak 段落首/中/末行光标与文本锚点矩形等高等、任务复选框居中。
- **本轮验证**：`./gradlew.bat :desktopApp:compileKotlin :core:document-ui:jvmTest :core:document-editor-ui:jvmTest :features:article:jvmTest :features:article-editor:jvmTest :core:document-ui:compileKotlinJs :core:document-ui:compileKotlinWasmJs :core:document-editor-ui:compileKotlinJs :core:document-editor-ui:compileKotlinWasmJs :features:article:compileKotlinJs :features:article:compileKotlinWasmJs :features:article-editor:compileKotlinJs :features:article-editor:compileKotlinWasmJs` → BUILD SUCCESSFUL（document-ui 23、document-editor-ui 72 tests）。未重启桌面实机复验；当前运行的 PID 12692 仍为旧代码，需重启后目视确认 Miuix 下正文/标题首行光标与复选框对齐。

### 方向键导航修复（2026-12-25）

- **根因**：编辑面光靠原生 `BasicTextField` 处理方向键时，方向键作用于经 `OutputTransformation` 投影后的显示文本；块间分隔符被替换为零宽虚拟行/锚点字符，导致上键在段首落到虚拟行后被映射回当前段开头、左右键在段首/段尾被锚点卡住；到达边界时按键未被消费，Compose 焦点遍历把焦点移到外层可聚焦控件（工具栏/标题栏）。同时代码直接用 `.reversed` 推导焦点端，和 `TiptapEditorBinding` 的 `start=anchor, end=focus` 约定相反，反向选区的光标定位/扩展会错位。
- **修复**：新增 `EditorArrowNavigation.kt` 在 `onPreviewKeyEvent` 最前层接管纯方向键及 Shift 方向键：左右按原始文档偏移移动（跨段/硬换行不再命中虚拟字符），上下基于 `TextLayoutResult` 仅枚举真实可编辑视觉行，跳过占位/图片/代码头尾虚拟行并映射回原始偏移；所有纯方向键（含边界与 key up）都返回已消费，阻止焦点逃逸。`EditorVerticalGoal` 在连续上下移动时保留目标列（跨过短行/空行后回到原列），点击、横向移动或其他按键重置。`Ctrl/Cmd+Left/Right` 走引擎 `WORD_LEFT/RIGHT`（支持 Shift 扩展），`Ctrl/Alt+Up/Down` 继续走既有段落导航；只读模式仍可导航。
- **回归测试**：新增 `EditorArrowNavigationTest`（6 tests）：跨段上下左右、边界方向键保持焦点（外层可聚焦按钮场景）、换行段落视觉行顺序与跨段往返、空段落/硬换行/图片/代码块虚拟行跳过、Shift 上下左右正向与反向选区扩展/普通方向键折叠选区、短行目标列保持、只读导航；同时保留原有 `EditorKeyboardBehaviorTest` 的 Ctrl/Alt 段落导航覆盖。
- **本轮验证**：`./gradlew.bat :desktopApp:compileKotlin :core:document-ui:jvmTest :core:document-editor-ui:jvmTest :features:article:jvmTest :features:article-editor:jvmTest :core:document-ui:compileKotlinJs :core:document-ui:compileKotlinWasmJs :core:document-editor-ui:compileKotlinJs :core:document-editor-ui:compileKotlinWasmJs :features:article:compileKotlinJs :features:article:compileKotlinWasmJs :features:article-editor:compileKotlinJs :features:article-editor:compileKotlinWasmJs` → BUILD SUCCESSFUL（document-editor-ui 78 tests）。已关闭旧进程并重启桌面端加载最新代码（PID 25868，WebSocket 已连接）；尚未在实机文章内手动复测方向键与中文 IME 组合键边界。

### 引用/列表首行突到竖线左侧（TextIndent 精确宽度缺陷，2026-12-25）

- **现象与根因**：用户截图中部分引用段落首行从引用竖线左侧开始，其余行正常缩进。经拉取线上文章 JSON 并用真实 Miuix 样式在 Compose UI 测试中复现，确定为 Compose/Skia `TextIndent` 布局缺陷：当 `缩进 + 该行文本宽度 == 段落可用宽度`（整行刚好填满）时，`getLineLeft`/光标 x 会被错误置为 0，跳过缩进；只要宽度差 1px 或不完全相等则正常。该问题与文档数据、Marks、`lineHeightStyle` 无关，read view 使用容器 padding 不受影响。
- **修复**：`EditorDisplayPlan.editorParagraphStyle` 计算 `TextIndent` 时减去亚像素保护值 `EDITOR_INDENT_EPSILON_SP = 0.01f`（`safeIndent = indentSp - 0.01sp`，视觉不可感知），避免进入精确相等触发条件，同时保持换行结果不变；覆盖引用、列表及嵌套缩进。
- **回归测试**：新增 `EditorQuoteIndentTest.quotedParagraphKeepsIndentWhenLinesFillWidthExactly`，使用 150 个中文字符与 `1645.dp` 宽度构造“缩进后 100 字正好填满 1617px 行宽”的精确命中场景，断言所有视觉行起始 x 与 `indentPx` 一致；修复前首行 x=0。真实文章（测试，测测又试试）在 2000dp 编辑宽度下修复后所有引用段落视觉行 x 均为 16.99。
- **验证**：`./gradlew.bat :desktopApp:compileKotlin :core:document-editor-ui:jvmTest :features:article:jvmTest :features:article-editor:jvmTest :core:document-editor-ui:compileKotlinJs :core:document-editor-ui:compileKotlinWasmJs` → BUILD SUCCESSFUL（document-editor-ui 79 tests）。已重启桌面端加载本次修复（PID 34388，WebSocket 已连接）。

### 移除专注/打字机与连接体验重做（2026-12-26）

- **功能删除**：彻底移除原生编辑器专注/打字机模式（`TiptapNativeEditor` 参数/遮罩/自动滚动、底栏两个按钮、测试、demo 文案与文档引用）；底栏不再保留无说明的裸文字开关。
- **状态呈现**：新增纯状态机 `NativeEditorConnectionPresenter`（假时钟单测 8 项）并接入 `NativeArticleEditorHost`：删除顶部 in-flow 连接横幅；启动/断线恢复分别 1s/2.5s 滞回，短抖动完全静默；离线且有本地恢复显示“离线编辑 · 本地已保存”；仅展示过降级状态或离线编辑刚同步完成时才在底部 overlay 给出 3.5s “文档已同步/已恢复同步/更改已同步”；最小化隐藏并冻结计时，回前台重新计滞回；撤权立即常驻提示。草稿房间工具栏常驻、未就绪时禁用，上传/草稿状态放入底栏固定槽，避免启动/连接变化造成正文垂直跳动。
- **传输韧性**：`TiptapHocuspocusProvider` 每 20s 在已鉴权连接上发送应用层 `article-ping:<seq>` stateless 心跳；服务端 `beforeHandleMessage` 回 `article-pong:<seq>` 并刷新 Hocuspocus `lastMessageReceivedAt`（不触碰文档状态）。收到 pong 确认服务端支持后，连续 2 个周期无回包或挂钟判定空闲超时才会断开重连；旧版服务端不回 pong 时仅持续 ping 保活而不误断（兼容线上尚未部署的服务端）。重连单飞，指数退避 + equal jitter（base 1s、x2、cap 30s），稳定同步 15s 后次数清零；`ensureConnected()` 仅唤醒退避/检测并重建超时僵死连接，健康连接不重建；最小化/启动前已背景会暂停重连（暂停优先于立即重连）但保持现有连接与心跳；close/closeInfo 带超时，Ktor connector 关闭握手超时后强制取消 session；JVM/Android 的 OkHttp 均配置真实 `pingInterval=20s`（Ktor `pingIntervalMillis` 对 OkHttp 引擎不生效）。
- **鉴权与续期**：`AuthRepository.refreshedAccessToken(rejectedAccessToken)` 复用 `TokenRefresher` 单飞刷新；握手、心跳、回前台都会续期临近过期 JWT，服务端以 `article-auth-unavailable` 关闭时只把被拒 token 传入下次重连（若已被其他路径替换则不重复轮换）；传输层刷新区分 `Refreshed/Transient/DeadOrSuperseded`，仅瞬时失败回退旧 token，401/403（过期/封禁）或无 refresh token 的旧会话被拒时清理会话；`collab-server` 将 `/v1/auth/verify` 401/403 归类为可恢复 `article-auth-unavailable`，仅文章权限查询失败才发送永久 `article-access-revoked`；`beforeHandleMessage` 对 Auth token sync 帧同步校验新 token 并立即更新 `context.token`（避免异步 `onTokenSync` 与后续队列帧竞态），对心跳 ping 直接回 pong 避免重复鉴权；`ArticleEditorViewModel.refreshCollabToken` 阻止旧会话结果覆盖新会话。
- **生命周期与保存边界**：`NativeArticleEditorHost` 监听 `LocalLifecycleOwner`：`ON_START/ON_RESUME` 恢复前台并去重触发 `onAppForegrounded()`（解除重连暂停、健康检查、同步 token），`ON_STOP` 标记后台并暂停重连；桌面失焦 `ON_PAUSE` 不改变连接与 UI；初始已后台会主动暂停。保存请求绑定发起房间/session，切房不向新房间重放旧请求；自动草稿与手动保存 waiter 分离，手动保存失败不再污染草稿状态；只读/撤权状态忽略任务复选框点击；`checkpointStatus` 只表示自动草稿。宿主错误提示改为底部 overlay，底栏字数/连接/草稿/协作固定槽，工具栏就绪前禁用预留高度，避免状态变化推挤正文。
- **验证**：`./gradlew.bat :core:collab:jvmTest :core:data:jvmTest :core:network:jvmTest :core:document-editor-ui:jvmTest :features:article-editor:jvmTest :composeApp:jvmTest :desktopApp:compileKotlin` 通过；`:core:collab`/`:core:data`/`:core:network`/`:core:document-editor-ui`/`:features:article-editor` 的 JS 与 WasmJs 编译通过；`collab-server` `node --check` + `npm test`（9 pass / 2 skipped）；`REMOTE_VPS_SMOKE=1` 的 `RemoteVpsArticleSmokeTest` 在生产 VPS 通过（临时文章已删除）。
- **最终核验（2026-12-26）**：`spotlessApply`/`spotlessCheck` 通过（同时规范化新增模块的文件名、常量命名与超长行）；全部相关 JVM 测试（含新增 `core:document*`、`core:yjs`、`core:collab`）通过；JS/Wasm 编译（含 `web:compileKotlinJs`、`webApp:compileKotlinWasmJs`）通过；`:androidApp:assembleDebug -PenableAndroid=true` 构建 Debug APK 通过；`collab-server` `node --check` 与 `npm test`（9 pass / 2 skipped）通过。CI JVM 测试分片已纳入新增核心模块，Docker 工作流增加 `workflow_dispatch` 以支持按分支手动发布镜像。

### 桌面编辑器体验与历史/协作提案双弹窗（2026-12-26）

- **格式工具栏**：`TiptapEditorToolbar` 不再使用固定宽度档位或横向滚轮滚动，而是在单行内按实际可用宽度测量（`BoxWithConstraints`）：高优先级动作内联，超出时分批把低优先级动作按 `tier` 移入“更多格式”菜单，菜单按历史操作/文本样式/段落与列表/对齐/插入与缩进分组展示图标、名称、快捷键与激活状态；“更多格式”紧跟最后一个可见按钮并有分隔线，右侧不留空白，窗口重新变宽时自动收起溢出菜单并复位状态。段落样式按钮（H1-6/P）与文本样式同组，不再产生双分隔线；Heading 按钮宽度随系统字体缩放扩展。保留非抢焦点击与链接弹窗；按钮使用 Material 3 `AppTooltip`，显示中文名称及平台快捷键（Windows/Linux 用 `Ctrl+Shift+…`，macOS 用 `⌘⇧…`/`⌘⌥…` 全符号）；禁用/只读状态透传所有内联、溢出和图片动作，列表缩进按 `canIndentListItem`/`canOutdentListItem` 启用。
- **底部区域与预览**：移除与所见即所得重复的“预览”按钮和弹窗；底部改为紧凑快捷栏 + 34dp 状态条（字数、草稿状态、只读/连接状态、协作人数、版本与提案入口），去掉原有固定空槽与横向滚动；提案分支的“返回主线”移到正文上方上下文条；恢复/错误提示 overlay 移入正文区域底部（宿主自行避让底部快捷栏与状态条），避免与页面错误卡重叠；只读模式标签不再被连接提示覆盖。
- **快捷栏（Pure Writer 风格）**：改为 `FlowRow` 平铺自动换行、最多显示约 5 行（`QUICK_BAR_MAX_HEIGHT = 188dp`）后内部纵向滚动并带底部渐隐提示，默认 10 项与末尾添加按钮在常见窄屏下尽量全部可见，超高才滚动；文本 chip 最小高度 32dp 并随字体行高增长，长标题单行省略且 `weight(1f, fill=false)` 防止挤压快捷键，图标模式隐藏 Alt 文本；默认 10 项（破折号、段首缩进、双引号、直角引号、圆括号、复制、顶部、底部、撤销、重做），支持 `Alt+1..9/0`（IME 组合中与自动重复不插入文字，窗口失焦/后台与失焦恢复时清理按键追踪，隐藏快捷栏后快捷键仍可用；Windows AWT 在 Alt+数字后额外派发的 KEY_TYPED 数字由 `TiptapEditorBinding` 一次性丢弃，避免快捷动作后多插入数字，下一次 KeyDown 或 300ms 超时自动解除抑制）；可添加文本/功能两类快捷项，文本支持 `${yyyy-MM-dd HH:mm}` 等日期时间 token、光标落点、占位选区替换与包裹文章选区，功能覆盖撤销/重做/光标移动/列表缩进/滚动/剪贴板/标题/格式；支持描述、只显示图标、右键/长按菜单编辑、左右排序、删除，最多 40 项，只读模式下需编辑的项变淡并标注只读不可用。数据按 `serverBaseUrl + actorId` 隔离存入现有 `DataStore<Preferences>`（全量/部分/本地 scope 分别隔离，损坏 JSON 或无效项降级/过滤修复，未知 kind 跳过），未新增数据库表；显隐状态 `showQuickBar`/`showFormatToolbar` 一并持久化，旧配置缺省按显示兼容，首次加载完成前不挂载宿主避免闪变，保存在独立长生命周期串行队列中完成。引擎新增 `insertLiteralText(text, caretOffset)` 绕过输入规则/自动链接并单次记入撤销栈；新增 `EditorQuickBarDataSource`、默认项/规范化测试、日期模板与选区测试、DataStore 隔离/损坏测试、动作与 Alt 快捷键 Compose UI 测试。
- **显隐控制（2026-12-27）**：`EditorVisibilityControls.kt` 提供共享显隐按钮与“显示设置”紧凑菜单；宽屏（≥680dp，构造为可测试的 `isCompactEditorChrome`）在编辑页顶栏显示格式栏/快捷栏两个独立非抢焦图标，窄屏（<680dp）收进底部状态条右侧菜单，避免 360dp 窄屏文字区被挤压；`EditorQuickBarDataSource` 的读取仅首次失败降级默认值，之后错误保留已加载状态；宿主错误/恢复提示统一放入正文区域底部，快捷栏右键/长按菜单与紧凑菜单关闭或执行排序/删除后恢复编辑器焦点。`HorizontalWheelScroll` 及平台 actual 已无引用并删除。
- **撤回工具窗，改为独立大弹窗**：移除 `ArticleHistoryPanel`/`LocalArticleHistoryPanelController`/`contentFrame`/`ProvideChatEnvironment` 卫星窗方案，`desktopApp/Main.kt` 与 `composeApp/ChatApp.kt` 恢复原样。底栏拆成两个图标按钮：`历史详情`（仅真实主线房间且非只读显示）与 `协作提案`（带待我处理角标）；提案分支顶部显示提案名/状态/查看提案/返回主线（受邀无主线时不显示返回主线），只读审阅顶部显示审阅提案。
- **历史详情（参考纯纯写作）**：主线版本链沿 head parent 过滤、排除提案 revision；左侧列表，右侧“与当前版本的差异 / 此历史版本正文”及“全部/仅差异/仅正文”分段，默认选中当前 head 的父版本；底部固定恢复、撤销当前合并、创建提案，owner 权限门控。diff 为块级 unified 风格，支持移动/格式 NOTE 与复制差异；修复了移动与删除交错时重复输出删除行的问题，并统一摘要/字数与编辑器纯文本投影。确认恢复/撤销合并使用内部覆盖层，主线已变化时提示刷新并重载列表。
- **协作提案中心**：提案筛选（进行中/待我处理/已结束）、详情与上一版本差异、新建提案（名称 + 主线基线版本，80 字计数校验）、参与者与送审管理、复制链接、多共同基础与冲突处理、合并预览确认。审阅者在作者更新版本后只加载/展示 `reviewRevisionId` 及父版本并提示等待重新送审，不再请求无权访问的新 head；手动 JSON 冲突按 key 校验形状，预览快照严格解析并映射后端校验错误；动作成功但列表刷新失败时标记数据过期并锁定后续动作提示刷新；复制审阅链接仅在指定审阅者时提供，文章列表入口解析支持 `review:<id>` 前缀。
- **弹窗交互与平台**：`ArticleWorkspaceShell` 使用禁用平台默认宽度的大弹窗、840dp 断点、焦点与 `Escape` 显式处理、`ArticleWorkspaceBackDispatcher`（先覆盖层、再新建/合并、再窄屏详情、最后关闭），动作进行中忽略返回；覆盖层阻止卡片点击穿透并在忙碌时禁用操作。受邀 `draft:` 提案房间通过 `initialMainRoomId = null` 与主线区分；宿主概览请求等待认证/连接并在重连与关闭弹窗后重试，弹窗通过当前房间 ID 自行补选当前提案。
- **验证**：`spotlessCheck`、`:core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document:jvmTest :core:ui:jvmTest :features:article-editor:jvmTest :features:article:jvmTest :composeApp:jvmTest :desktopApp:compileKotlin` 通过（含新增 diff 回归、主线链、审阅者可见性、错误映射、冲突形状校验、返回调度与覆盖层 Compose UI 测试）；相关 JS/Wasm 编译（`article-editor`/`article`/`document-editor-ui`/`ui`/`composeApp`/`web`/`webApp`）通过；`:androidApp:assembleDebug -PenableAndroid=true` 通过。桌面端 `:desktopApp:run` 实测打开/关闭两个大弹窗（含离线错误态、空态、`Escape` 返回），并在此前实机走查了历史差异与新建提案表单布局；尚未在带完整提案/冲突数据的真实后端上重新逐项手测，也未在真机中文 IME 下复测。

### 快捷栏/格式栏自适应与显隐控制审查修复（2026-12-27）

- **审查与修复**：在实现完成后并行完成设计/清理、UI/交互、跨平台/状态/测试三轮只读审查，随后修复：格式栏取消固定 960/800/560dp 档位与横向滚轮，按实际宽度自适应分组溢出菜单、Heading 同组并随字体缩放扩宽、溢出菜单禁用/激活语义与宽度稳定、变宽自动收起；快捷栏改为 `FlowRow` 平铺换行、最多 5 行（188dp）内滚动并带底部渐隐提示、长标题省略、只读态变淡并标注、添加按钮上限提示可读；显隐状态写入现有 `EditorQuickBarConfig`/DataStore，首次加载门控避免闪变，后台串行写入不随页面销毁取消，读取仅首次失败降级、未知 kind 过滤、局部 scope 与 `local` 隔离；宽屏顶栏两个非抢焦图标、窄屏（<680dp，`isCompactEditorChrome` 可测）合并为底部状态条“显示设置”菜单，菜单/右键操作后恢复编辑器焦点；错误/恢复提示移入正文区域底部并避让底部栏；按键追踪在失焦/后台/编辑器失焦时清理；Windows 上 Alt+数字额外 KEY_TYPED 数字一次性抑制；删除无引用的 `HorizontalWheelScroll` 及 actual，补默认段落左对齐激活、字体缩放 1.3、长标题、只读项、层级持久化、可见性/状态语义与 Alt+0/Ctrl+Alt 回归测试，EditorDemo 缩小最小宽度并开启显隐设置入口。
- **最终验证**：`spotlessApply` 与 `spotlessCheck` 通过；`./gradlew.bat :core:document-editor-ui:jvmTest :features:article-editor:jvmTest :desktopApp:compileKotlin -PenableAndroid=false --no-configuration-cache` 通过（document-editor-ui 全部测试，其中工具栏 9、输入绑定 5；article-editor 全部测试，其中显隐 4、快捷栏布局 6、DataSource 14、快捷键 1）；`:core:document-editor-ui:compileKotlinJs :core:document-editor-ui:compileKotlinWasmJs :features:article-editor:compileKotlinJs :features:article-editor:compileKotlinWasmJs` 通过；`:androidApp:assembleDebug -PenableAndroid=true` 通过。桌面端 `:desktopApp:run` 实测：宽窗（2400x1720 物理像素）顶栏两个显隐图标可分别隐藏/恢复格式栏与快捷栏且无重叠；缩至 1000x1600 物理像素（500dp）顶栏不再重叠、显隐入口移入状态条“显示设置”菜单；隐藏快捷栏重启后仍保持隐藏（DataStore 持久化），隐藏状态按 `Alt+1` 仅在正文插入“——”（修复前会额外插入“1”），`Ctrl+Z` 可撤销，随后已恢复显示并退出将窗口恢复为非置顶。剩余风险：Android 真机大字体/触控目标（32dp 快捷项与 36dp 工具栏按钮低于 48dp 建议值）及自定义 IME 组合场景未实机复测；真实后端提案/冲突数据与多端实机仍受既有验证边界限制。

### 点击链接打开链接编辑框（2026-12-27）

- **交互对齐 web 端**：`TiptapNativeEditor` 通过已有指针轨迹识别对链接文字的非拖动点击（不拦截基本文本选择），按命中字符的字形包围盒精确判断（避免首字符左半区、链接后紧邻普通字符左半区、行尾空白和 RTL 文本的边界误判），点击后同步移动选区并通过 `onLinkClick` 发出一次性 `LinkEditorRequest`。`TiptapLinkEditorOverlay` 改为与编辑器同窗口的浮层（不再使用独立 Popup/DropdownMenu），锚定在工具栏链接按钮下方（窄屏链接按钮进入“更多”时锚定“更多”按钮）；点击链接文字打开时**不抢编辑器焦点**，正文光标与鼠标文本光标保持编辑状态，可直接继续输入或点击其他正文位置（外层指针监听仅在未消费的 Initial pass 记录并按浮层边界关闭，不吞掉点击）；点击 URL 输入框后才正常聚焦编辑。通过工具栏链接按钮显式打开时自动聚焦并全选 URL；支持输入框回车/应用按钮提交、`Escape`（编辑器焦点或输入框焦点下均生效）/点击外部关闭、在新窗口打开链接、移除链接；输入法使用 URI 键盘并关闭自动纠错，弹层动作使用可聚焦的 Material 3 `IconButton` 支持 Tab/回车/空格操作；应用/关闭/取消后恢复编辑器焦点。
- **链接范围与安全**：`core/document-editor` 新增 `linkAtCharacterOffset` 命中查询与 `updateActiveLink`、`removeActiveLink` 整段操作，内部按同一行内连续的相同 Link mark 扩展完整链接范围，因此点击链接任意字符后修改 URL 或删除链接会作用于整段链接而不是只设置光标处 stored mark，同时保留原选区/光标及其他 mark（粗体/斜体等）；链接按钮在链接激活时改为打开/切换链接编辑框（图标保持链接图标并高亮，不再直接移除），不再弹出旧的“添加链接”AlertDialog；新增 URL 协议校验（http/https/mailto/tel 或相对链接，非法地址显示行内错误并阻止写入），并保留原有 target/rel/className/title 属性；点击普通文本、行尾空白、拖动选择、只读房间或禁用态不会误开编辑框。
- **测试与验证（含独立只读审查与焦点体验修复）**：独立审查指出边界命中、URL 全选和弹层按钮键盘可达性问题，已全部修复并补测；随后根据实机反馈修正“点击一次退出编辑”的焦点问题：浮层改为同窗口渲染且点击链接不自动聚焦 URL 输入框，用户点击正文可直接恢复编辑。`core/document-editor` 增补 `linkAtCharacterOffset`（含精确字符边界）、整段更新/删除、相邻不同链接隔离、混合 mark 保留、移除链接保留其他 mark、非法 URL 拒绝等测试（`TiptapEditorMarksTest` 19 项通过）；`core/document-editor-ui` 增补工具栏链接按钮回调与锚点测试（`TiptapEditorToolbarTest` 11 项通过）、同窗口链接编辑浮层 12 项测试（`TiptapLinkEditorOverlayTest`：点击链接不抢焦点且正文保持聚焦、点击正文关闭并恢复编辑、URL 全选直接输入替换、提交/移除/校验/属性保留/打开链接/工具栏按钮开关/Escape 焦点恢复/窄屏溢出入口）、真实编辑面点击与字形边界/行尾空白/RTL/只读/拖动测试（`TiptapNativeEditorLinkClickTest` 6 项通过）、URL 校验测试（`TiptapLinkEditorHrefTest` 2 项通过）。`spotlessApply`/`spotlessCheck` 通过；`./gradlew.bat :core:document-editor:jvmTest :core:document-editor-ui:jvmTest :features:article-editor:jvmTest :desktopApp:compileKotlin -PenableAndroid=false --no-configuration-cache` 通过；相关 JS/Wasm 编译通过；`:androidApp:assembleDebug -PenableAndroid=true` 通过。桌面端 `:desktopApp:run` 实测：打开带链接文章后点击链接文字，链接按钮下方出现 URL 编辑框但正文仍保持编辑焦点；弹层打开时直接按键可在正文链接文字处插入字符（随后 `Ctrl+Z` 撤销），`Escape` 可关闭弹层且不改变正文；工具栏链接按钮显式打开时 URL 全选聚焦，回车/应用/打开/删除图标齐全。测试文章未写入修改。剩余风险：打开外链在桌面端仅通过本地 `UriHandler` 单测（未实际弹出系统浏览器），Android/Web 端未做真机点击与键盘验证。

### 编辑页居中阅读栏与页面宽度（2026-12-27）

- **布局**：新增共享 `TiptapDocumentLayout`（舒适最大宽度 `736.dp` 对齐 Web `46rem`，宽屏最大宽度 `960.dp`，左右内边距取可用宽度的 `4%` 并夹在 `20–40.dp`，对应 Web `clamp(1rem, 4vw, 2.6rem)`）；`EditorContentColumnLayout` 将舒适/宽屏/铺满映射为不同列宽，铺满保持原全宽与 `24.dp` 边距。`NativeArticleEditorHost` 用 `BoxWithConstraints` 将标题与正文放入居中内容列，顶栏、格式栏、快捷栏和状态栏仍保持全宽，链接编辑浮层继续使用宿主根坐标不受影响；`NativeTiptapArticleReader` 最大列宽从 `720.dp` 调整为共享的 `736.dp`。
- **页面宽度偏好**：`EditorQuickBarConfig` 新增 `contentWidth: EditorContentWidth`（`COMFORTABLE` / `WIDE` / `FULL`，默认 `COMFORTABLE`），随现有 DataStore 持久化；解码旧数据、非法值或未知值时回落舒适。宽屏顶栏的显示控制新增页面宽度按钮，不抢编辑器焦点，点击按 舒适 → 宽屏 → 铺满 循环并更新 tooltip 与状态语义；窄屏底部“显示设置”菜单新增“页面宽度”单选三项，选择后恢复编辑器焦点。
- **测试与验证**：`EditorContentLayoutTest` 2 项、`EditorQuickBarModelsTest` 8 项、`EditorQuickBarDataSourceTest` 15 项、`EditorVisibilityControlsTest` 6 项、`NativeArticleReaderTest` 23 项（含 736dp 列宽左边界测试）通过；`./gradlew.bat :core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document-ui:jvmTest :features:article-editor:jvmTest :features:article:jvmTest :desktopApp:compileKotlin -PenableAndroid=false --no-configuration-cache`、`spotlessApply`/`spotlessCheck`、相关模块 JS/Wasm 编译和 `:androidApp:assembleDebug -PenableAndroid=true` 均通过。桌面端实测（2400x1720，DPI 192）：舒适模式下正文列宽约 `656dp` 居中，标题与正文左边界一致（由居中栏左右留白与 `40.dp` 内边距构成）；顶栏按钮可循环切换宽屏、铺满并回到舒适；窗口缩放至 `1280x920` 进入窄屏后，“显示设置”菜单显示三项单选并正确切换、恢复编辑焦点；链接点击弹出浮层仍锚定工具栏按钮且正文保持编辑焦点。测试文章未写入修改，结束时已将窗口恢复为 `2400x1720`、非置顶并恢复舒适模式，桌面端继续运行。剩余风险：Android/Web 端实际设备的列宽与菜单交互未做真机验证；原生宿主布局通过纯函数测试与桌面实测覆盖，未新增宿主整页 Compose 布局断言。

### 滚动条贴编辑器边缘、标题居中随文滚动（2026-12-27）

- **问题与调研**：居中窄栏后，`TiptapNativeEditor` 内部滚动条位于文字列右缘，宽屏下落在页面中间且右侧大片空白；优秀桌面写作/网页编辑器的滚动条固定在视口/编辑区右侧边缘。另原生文章标题固定在格式栏下方不随正文滚动，而 Web 编辑器标题位于同一滚动内容流中；纯纯写作也支持标题居中设置，并在标题滚出屏幕后通过顶栏提示当前标题。
- **实现**：`NativeArticleEditorHost` 改由外层 `verticalScroll(editorScrollState)` 统一滚动标题与正文，`TiptapNativeEditor` 在未约束高度下只渲染完整内容（内部滚动范围归零），标题改为 `TextAlign.Center` 且随正文上下滚动；提示浮层固定在编辑区底部。`EditorScrollbar` 对外公开并由宿主渲染在编辑区视口最右侧，绑定外层 `editorScrollState`，仅在内容可滚动时显示；快捷栏“顶部/底部”、滚轮、光标自动滚动、滚动条拖拽/轨道点击共用同一外层滚动状态。`TiptapNativeEditor` 单独使用时仍保留内部滚动条行为。
- **测试与验证**：新增 `TiptapNativeEditorTest.editorInsideParentVerticalScrollLeavesOuterScrollInControl` 验证外层 `verticalScroll` 接管滚动且编辑器内部滚动范围为 0；`spotlessApply`/`spotlessCheck` 通过；`:core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document-ui:jvmTest :features:article-editor:jvmTest :features:article:jvmTest :desktopApp:compileKotlin` 通过；相关模块 JS/Wasm 编译和 `:androidApp:assembleDebug -PenableAndroid=true` 通过。桌面端实测：标题在内容列内居中，滚动后随正文滚出视口；滚动条固定在窗口右侧边缘；滚轮、`Alt+7` 回顶、点击滚动条轨道、正文内光标自动滚入视口（PageDown）以及点击链接弹出编辑框均正常。未实现“标题滚出后顶栏显示当前文章标题”的额外提示。

### 历史详情/协作提案双弹窗主题化与 UX 重做（2026-12-27）

- **主题根因**：`miuixBridgedM3ColorScheme` 未覆盖 Material 3 的 `surfaceTint`，Miuix 主题下 `Surface(tonalElevation)` 被 M3 基色 tint 成紫色（历史/提案弹窗背景发紫）。已在 `core/ui/theme/Color.kt` 将 `surfaceTint = miuix.surface`，并在 `ThemeAdaptationTest` 增加断言；弹窗同时彻底移除对 M3 分段按钮/文本按钮/描边按钮/下拉菜单/分割线/固定字体与圆角的直接依赖。
- **工作区外壳与主题令牌**：两弹窗改用右侧全高工作区 Sheet（窗口宽度 >1080dp 时贴右边缘、宽 1080dp、仅左侧圆角；≤1080dp 铺满窗口无圆角），保留 `Dialog` + Escape/返回分层，点击 Sheet 左侧遮罩走 `ArticleWorkspaceBackDispatcher`。新增 `ArticleWorkspaceTheme.kt`：sheet/paper/controlTrack/border/muted/overlay/scrim 颜色、diff 新增/删除/NOTE 语义色（浅/深色各自取值）、warning 容器/内容色、Miuix/Material3 字体样式映射（标题/正文/标签/按钮），以及 `WorkspaceIconButton`、`WorkspaceUnderlineTabs`、`WorkspaceSegmentedControl`；`core/ui` 的 `AppDropdownMenuItem` 新增可选 `subtitle` 与对应布局。所有弹窗内文本/图标按钮/页签/菜单/按钮统一走这些令牌与自适应控件。
- **历史详情**：删除原“全部/仅差异/仅正文”三段 M3 分段按钮，改为 `差异 | 正文` 下划线页签（当前版本及单版本不显示差异入口）；单版本隐藏左侧时间线和差异页签，只保留一个居中阅读列且标题仅出现一次；源版本预览去掉嵌套卡片，保留与阅读页一致的文档样式和居中标题；差异方向统一为“历史版本 → 当前草稿”（base=历史快照、target=当前文档），diff 行用语义红/绿 + 非等宽正文，顶部摘要+复制按钮；底栏主操作“以此版本创建提案”，恢复/撤销合并降级为次要按钮；去掉重复说明文案；紧凑宽度下返回按钮移入弹窗头部。
- **协作提案**：桌面空态保留双栏骨架（左侧筛选+空列表，右侧三步引导与唯一主 CTA）；无主线版本时主 CTA 变为“返回编辑器保存版本”，非作者显示 Lock 图标和专属只读文案；有提案时“新建提案”按钮移入 Sheet 顶栏（紧凑宽度缩写为“新建”），空态只保留一个主 CTA。筛选 Tab 改为带数量的下划线页签，切换筛选重置列表滚动并同步选中项；列表项为三层信息+注意力圆点；详情把原顶部/底部重复说明合并为单一 `ProposalNextStep` 摘要条（title + detail），底部按状态只保留一组明确操作；参与者与链接用分隔线分区并主题化按钮；新建表单与基线选择器使用 `AppDropdownMenu`/`AppDropdownMenuItem(subtitle)`；`SubmitReviewOverlay` 改为复用 `ArticleConfirmOverlay(formContent = ...)`，不再维护重复遮罩；合并预览与冲突选择复用主题化组件；提案详情 Tab 左对齐；成功 notice 改为 3 秒自动消失，避免与下一步摘要重复；紧凑宽度下已通过审阅状态的次要操作“继续编辑提案”并入底栏与主按钮堆叠（移除审阅者行内与“撤回审阅”并排的继续编辑快捷入口）。
- **验证**：新增 `ArticleWorkspaceUiTest`（空提案双主题引导与 CTA、无主线版本返回编辑器、非作者只读、diff 方向与语义行、下划线页签选择与点击）；保留 `ArticleHistoryOverlayUiTest` 忙碌态禁用节点断言与 `ThemeAdaptationTest`（含 `surfaceTint`）。`spotlessApply`/`spotlessCheck`、`./gradlew.bat :features:article-editor:jvmTest :core:ui:jvmTest :core:document-editor:jvmTest :core:document-editor-ui:jvmTest :core:document-ui:jvmTest :features:article:jvmTest :desktopApp:compileKotlin -PenableAndroid=false --no-configuration-cache`、相关 JS/Wasm 编译（`:web:compileKotlinJs :webApp:compileKotlinJs :webApp:compileKotlinWasmJs`）与 `:androidApp:assembleDebug -PenableAndroid=true` 全部通过。桌面端在 Miuix 与 Material 3 双主题、2400x1720 与 1600x1400（800dp 紧凑）窗口实测：历史空态/单版本/双版本差异与正文切换/当前版本、历史紧凑列表与详情、协作提案空态/新建表单与基线菜单/详情（草稿→待审阅→已通过→待重新送审）/提交遮罩/与上一版本差异/合并预览/紧凑列表与详情及新底栏布局、3 秒 notice 自动消失；结束时恢复 Miuix 主题、关闭弹窗、窗口非置顶 49,49 2400x1720 并保持桌面端运行。
- **测试数据与残余**：为覆盖多版本/提案路径，远端账号中由空 `Untitled` 草稿改出测试文章 `TestDoc`（2 个主线版本 + 提案 `Test Proposal 1` 已通过审阅，含 2 个提案版本）。实测发现旧文章（如“测试，测测又试试”）的旧 revision 缺少 `checkpoint_state`，服务端返回 `Create a new checkpoint before forking this version.`，客户端映射为“该版本尚未完成保存，暂时无法创建提案。”；这是服务端历史数据/兼容性问题，本轮未改服务端，仅记录风险。Android 真机与大字体/真实 IME 未实机验证。

### 文章空间重写为“书 / 卷 / 章节”（2026-12-27）

- **产品与命名**：按用户确认，用户侧彻底去掉抽象的“空间”和“书房/工作台”造词，改为“书”页（`我的书 / 发现 / 收藏` 三个 Tab）；书内分为 `目录 / 预览 / 发布 / 成员` 四个分区，目录里用 `卷 / 章节 / 未分卷`，章节号由目录顺序派生（`第 N 章`，不写进标题）。保留“协作提案”作为文章修订审阅层不变。
- **契约（全部在 `core/contract` 与 `V1`）**：
  - `SpaceManifest` 新增 `description`；`SpaceEntry` 新增 `numbered`（卷/章可退出自动编号）。
  - `SpaceSummary` 新增 `description / owner / chapterCount / volumeCount / updatedAt / status(SpaceStatus) / isPublic / discoverable`；`SpaceRelease` 新增 `author`；`SpaceWorkspace` 新增 `reviewStale / hasUnpublishedChanges`；`ArticleBookmark` 新增 `spaceTitle / authorName`；新增 `SpaceDraftChapter`。
  - `V1.Spaces.Id.Draft.Chapter` 新增 `GET /v1/spaces/{id}/draft/chapters/{entryId}`；`V1.ArticleFeed` 新增可选 `standalone` 查询参数，文末独立文章流不再混入书内章节。
  - 共享纯函数：`SpaceManifest.chapterNumbers()`、`insertEntry`、`moveEntryTo`；`changes()` 新增 `DESCRIPTION`。
- **服务端**：`ArticleSpaces.updatedAt` 可空列（自动迁移）；列表返回富摘要（作者、简介、卷/章数、状态机 DRAFT/IN_REVIEW/CHANGES_REQUESTED/APPROVED/PUBLISHED/UPDATED、更新时间）；workspace 返回审阅过期与未发布修改标志；发布/保存/审阅/成员更新维护 `updatedAt`；`draftChapter` 预览当前已保存草稿章节；`feed` 支持 `standalone=true`；书签查询补齐书标题与作者名；`submit` 对同 token 的 PENDING 审阅幂等。
- **Compose 客户端**：
  - `SpaceTheme.kt` 重写为双主题语义令牌与共享组件：`SpaceCard / SpaceBadge / SpaceNotice / SpaceEmptyState / SpaceChip / SpaceSwitchRow / SpaceDropdown / SpaceIconButton / SpaceCover / SpaceDialog` 及 Miuix/Material3 字体映射；全部移除直接裸用的 M3 `AlertDialog/OutlinedTextField/DropdownMenu/TextButton/Switch`。
  - `SpaceHome.kt` 改为三 Tab；我的书展示富信息书卡（文字封面、简介、状态/可见性徽标、卷章数、更新时间、⋮ 删除确认）；发现页支持搜索、`全部/书/文章` 筛选、标签 Chips、公开书/独立文章分区、编辑文章标签与加载更多；收藏按类型区分并修复章节收藏跳转丢 `entryId`。
  - `SpaceWorkspace.kt` + `SpaceWorkspaceSettings.kt` + `SpaceDialogs.kt`：桌面双栏（目录树 + 右侧章节预览，宽屏阈值 760dp，紧凑宽度单列下钻）；卷折叠、自动编号、不参与编号、上下文插入/移动/上下移/重命名/删除确认；添加章节使用已保存文章最新版本；预览通过新接口加载草稿章节并以只读 `ArticleReader` 展示；发布区拆成书信息、公开范围、发布状态、本次改动/审阅目录；成员区补齐角色管理与邀请；审阅过期/未保存/等待审阅者/等待发布者状态明确，未通过审阅的旧 `PUBLISHED` 记录不当活跃审阅展示。
  - `SpaceReader.kt` + `SpaceBookPage.kt`：新书页（封面首字、书名、作者、简介、卷/章节自动编号目录、开始阅读）与章节阅读页（返回目录、面包屑、`第 x / 共 y 章`、`上一章 | 返回目录 | 下一章`）；`SimpleUser/ArticleAuthorDto` 空 displayName 统一回退 username。
  - `SpaceScreenStateHolder` 新增 `draftChapter` 状态与 `loadDraftChapter/clearDraftChapter`、`clearError`，同一书重进保留本地未保存草稿，`activeSpaceId` 切换不同书信任服务端；`ArticleSpaceScreen` 创建/删除改用主题化 `SpaceDialog/SpaceTextInputDialog`；导航改为 `openDetailFromList` 替换详情并在顶栏实现“章节 → 书页 → 书首页 → 文章列表”的明确返回层级。
  - 字符串资源补充大量新中文文案并清理重复 key，目录空态/错误提示去重，发现页对公开书额外按 `discoverable` 过滤。
- **Web 端**：同步重写 `web/src/jsMain/kotlin/com/github/woodsmarshes/web/pages/ArticleSpacePage.kt` 与 `style.css` 的 space 样式，对齐书/卷/章节三 Tab、目录/预览/发布/成员、草稿章节预览、封面与响应式阅读页；`tiptap-bridge/src/article-strings.js` 补充新文案 key 并重建 UMD 资源。
- **测试与验证**：
  - 新增/更新 `SpaceContractTest`（章节编号、插入/移动、简介 diff）、`SpaceScreenStateHolderTest`（同书保留草稿、切换书信任服务端等）、`ArticleSpaceRoutesTest`（书摘要元数据/草稿章节预览/审阅过期与未发布修改/独立文章 feed/书签元数据）、`SpaceUiRenderTest`（三 Tab、目录自动编号、未保存提示、文章选择、书页/发布页/章节编辑）与 fixtures。
  - `spotlessApply`/`spotlessCheck` 通过；`:core:contract:jvmTest :core:data:jvmTest :core:network:jvmTest :core:ui:jvmTest :features:article:jvmTest :server:test :composeApp:jvmTest :desktopApp:compileKotlin -PenableAndroid=false --no-configuration-cache` 通过；`:web:compileKotlinJs :webApp:compileKotlinJs :webApp:compileKotlinWasmJs` 通过；`:androidApp:assembleDebug -PenableAndroid=true` 通过。
  - 桌面端 Miuix 与 Material 3 双主题、2400x1720 与 1600x1400 紧凑窗口实测：书首页三 Tab、我的书/收藏空态、发现列表、新建书/新建卷/添加章节弹窗、目录双栏与移动端单列下钻、保存/提交审阅/通过审阅/发布/阅读已发布版本/章节阅读、成员页、返回层级；期间创建的远端正向测试书 `BookTest` 已通过删除确认清理，原始 `wood` 书保留。
- **残余风险**：桌面端实测连接的是尚未部署新服务端的远端环境，因此 `draftChapter` 真实正文预览走的是新单测覆盖，实机仅看到 404 错误态；新接口/摘要字段待本次镜像部署后生效；Web 端仅完成编译与代码层面对齐，未在浏览器逐页走查；Android 真机/大字体与真实中文 IME 未实机验证。
- **2026-12-31 补充：修复历史/协作提案工作区底部手势条漏色与表面色不统一**：Android 上 `ArticleWorkspaceShell` 的 `Dialog` 原先使用默认 `decorFitsSystemWindows=true`，窗口在状态栏/手势条处被系统内缩，底部横条露出被遮罩压暗的编辑器底页；现新增 `articleWorkspaceDialogProperties()` expect/actual，Android 传 `decorFitsSystemWindows=false`，内容仍由 `safeDrawing` 留边，并在对话框窗口内按表面亮度设置系统栏深浅图标（`WorkspaceDialogSystemBars`）。随后量色发现工作区表面色（`surface`，247）与正文纸面色（`surfaceContainerLow`，255）仍造成底部安全区出现浅灰条，现将工作区表面色统一为 `workspacePaperColor()`。真机 1080×2460 Android 16 实测历史详情与协作提案空态：状态栏、页头、正文、按钮区与底部手势条像素均为 (255,255,255)，系统图标为深色；`features/article-editor` 的 jvmTest、JS/Wasm 编译与 `:androidApp:assembleDebug -PenableAndroid=true` 通过。
