# 文章回收站（30 天自动清理）

## 范围与语义
- 回收站只管理文章；书籍、卷、章节的删除/编辑是独立操作，不连带删除或回收文章。
- 文章进入回收站后，历史版本、分支/协作提案、草稿房间、Yjs 状态、发布记录、批注/评论/收藏、书稿引用与图片都保留，30 天内可整体恢复。
- `deleted_at` 复用为入回收站时间；30 天固定保留期，从首次删除起算，重复 DELETE 不重置。到期文章立即在列表/恢复接口不可见且不可恢复，后台任务最终物理删除。
- 恢复保留原草稿/已发布状态、公开链接、slug、发布时间、版本图、提案、批注/收藏与书稿位置；恢复后原状态继续生效。
- 仅作者可查看/恢复/永久删除自己的回收站；其他用户/不存在统一 404。
- 已存在的软删数据按原 `deleted_at` 加入回收站，不增加宽限期；超过 30 天的由首次清理任务物理删除。

## 服务端
- 合同：`core/contract/.../dto/article/ArticleTrash.kt`（`ArticleTrashItem`、`ArticleTrashPage`、`ArticleTrashPurgeResult`）；`V1.Articles.Trash` 资源；`ArticleError.TrashExpired` -> HTTP 410。
- 路由：
  - `DELETE /v1/articles/{id}`：移入回收站（幂等，不重置计时）。
  - `GET /v1/articles/trash?beforeDeletedAt=&beforeId=&limit=`：复合游标分页（`deleted_at DESC, id DESC`）。
  - `POST /v1/articles/trash/{id}/restore`：恢复，返回恢复后的 `Article`。
  - `DELETE /v1/articles/trash/{id}`：永久删除单篇。
  - `DELETE /v1/articles/trash`：清空本人回收站，返回 `purgedCount`。
- 核心实现：`ArticleTrashService` + `ArticleTrashRepository`；`Articles` 新增命名索引 `idx_articles_author_deleted_at(author_id, deleted_at)`。
- 书稿联动：新表 `article_space_detached_entries`。文章移入回收站时在同一事务中把它从所有书稿 `draft` 和发布/审阅 `release` manifest 中摘除，记录 entry JSON、原 index、前后邻居 id、parentId；恢复时按邻居定位（邻居不在回退 index；父卷消失则 parentId 置空；entry 已存在则跳过）。书/卷/章节或 release 被删除时恢复跳过它并清理 detach 行。陈旧书稿保存会被 `validateChapters` 阻止写回已回收章节。
- 永久清理：同一事务内清理 `article_space_feed`、`article_branches`、`article_publications`、`article_revisions`、`article_draft_rooms`、`article_draft_migration_candidates`、`yjs_documents`、`article_annotations` 及 messages/reports、`article_reactions`、`article_annotation_requests`、detach 行和 `articles`。批注按 `article:{id}`、`chapter:*:{id}` 及由 detach 行推导的 `review:{space}:{entry}:{release}` scope 清理。
- 30 天清理任务：`Frameworks.kt` 的 `configureArticleTrashCleanup()`，启动延迟 3 分钟、每 15 分钟一轮，批次 100，事务性 `deleted_at <= now - 30d` 清理；错误记录日志并下轮重试。到期判断在读取/恢复 API 也立即生效。
- Node 协作服务：`article-access.js` 集中加载/存储守卫；所有鉴权、document load、history、checkpoint、room update 与 draft inventory 都校验 `deleted_at IS NULL`；文章进回收站即拒绝新访问/写入，现有连接最迟由 15 秒轮询关闭，恢复后可重新连接；永久清理后不会重新写回 Yjs 状态。

## 文章图片清理
- 上传接口不变：`POST /v1/files/article-image` 写入 `uploads/article/{uuid}.{ext}`，正文/快照只存 URL。
- `ArticleImageReferenceRepository` 扫描全部存活文章状态的图片引用：`articles.content/cover_image/published_snapshot`、`article_revisions.snapshot/checkpoint_state`、`article_draft_rooms.state`、`yjs_documents.state`、`article_draft_migration_candidates.legacy_rest/legacy_yjs`；支持 JSON 递归、绝对/相对 URL、裸文件名、Yjs 字节明文与 gzip/zlib 解压。扫描失败时保守保留全部图片。
- `ArticleImageLifecycle`：永久删除/清空/过期清理在事务提交前收集候选，提交后全局复查并仅删除无引用候选；周期任务沿用 artifact sweep（60 分钟），默认 24 小时宽限期兜底清理历史孤儿与失败重试。
- `FileService` 新增严格受管文件名校验、规范路径与符号链接防护；只触碰 `uploads/article` 下的受管文件，不触碰头像、聊天私有附件和 S3。

## 客户端
- 共享 Compose（Android/Desktop）：文章列表顶栏 `⋮` -> 回收站；`ArticleTrashNavKey` / `articleTrashEntry`，`NavConfiguration` 已注册。
- 回收站页面 `ArticleTrashScreen` + `ArticleTrashViewModel`：在线优先、游标分页/加载更多、下拉刷新、空/错/加载态；行内显示标题/摘要/封面/状态/删除时间/到期时间/剩余天数（`<=1` 高亮，`0` 兜底今天到期）；恢复直接执行，永久删除/清空使用危险确认；`TrashExpired` 提示不可恢复并移除。
- 恢复后通过 `MainApp` 的刷新版本重建文章列表 Pager，恢复文章重新出现在“我的/全部”。本地 SQLDelight 新增 `restoreArticle`、`deleteArticleById`、`deleteSoftDeletedArticles`；恢复先清作者与公开两套墓碑再 upsert，永久删除/清空后清理本地行。
- 删除入口文案统一为“移入回收站”，说明 30 天自动删除、公开链接失效与协作提案暂时不可访问。
- Web：`#/my/articles/trash`（`TrashPage.kt`），`MyArticlesPage` 入口，`ArticleEditorPage` 删除入口与成功卡，`web/.../storage/ArticleRepository` 封装 API，`web/.../i18n/TrashText.kt` 局部中英文案；未改 `tiptap-bridge`/UMD。

## 验证
- 服务端：`:server:test` 406 项（63 suites，5 skipped，0 failures/errors），覆盖回收站列表/恢复/幂等/过期 410/永久清理依赖/书稿摘除恢复/陈旧保存/图片候选清理/事务回滚/路由。
- 客户端：`:core:contract:jvmTest` 36、`:core:data:jvmTest` 120、`:core:database:jvmTest` 47、`:features:article:jvmTest` 88、`:composeApp:jvmTest` 27；`:web:compileKotlinJs`、`:androidApp:assembleDebug` 通过。
- Node：`cd collab-server && npm test` 26 项（24 pass，2 skipped 因未配置 `TEST_COLLAB_DATABASE_URL`）。
- Spotless：修改模块全部通过。
- 真机/VPS 端到端结果见交付说明；未完成的已知限制：Node 连接关闭最长 15 秒延迟、图片引用扫描对加密或跨 Yjs CRDT item 拆分的 URL 不具备解析能力（失败保守保留）、生产 PostgreSQL 的真实外键/并发路径需在上线后冒烟验证。
