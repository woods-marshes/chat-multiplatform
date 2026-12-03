# 第一步：文章保存与公开版本

新建文章在同一事务内创建文章及 `draft:<articleId>` 房间；Compose 和独立 Web 使用同一个 Tiptap 保存协议。编辑器重开从 Yjs 恢复，标题和正文同属一个文档。

- **保存草稿**：编辑器先发待同步更新，再发 `article-checkpoint:draft:<requestId>`。Hocuspocus 落库时同时更新 Yjs 和作者预览投影，事务提交后回执。不创建版本，不改公开指针或发布时间。
- **发布**：`article-checkpoint:<requestId>` 捕获精确状态并落库，返回不可变 `revisionId`。`POST /v1/articles/{id}/publish` 使用该 ID、预期公开版本和请求 ID，不接受全文。Ktor 校验作者与归属并更新公开指针；同一请求可重试。
- 旧 REST 全文创建/保存路由已关闭。`Articles.content` 是作者侧投影；公开详情只读 `publishedRevisionId` 指向的快照。保留已有房间和发布记录结构，不为此阶段扩展旧稿接管。
- 先用新库：未为旧文章分配新房间，旧本地稿件不会自动进入新编辑器。不要覆盖或删除已有开发库。历史、合并、目录、批注和离线恢复不在本步。

以下是此前已有的保全工具说明，仅供参考；第一步不运行这些工具。

## 存量草稿盘点和保全

通过环境变量提供目标 PostgreSQL 的 `DATABASE_URL`，不要把连接串写进命令行历史或日志。从仓库根目录运行：

```powershell
node collab-server/article-draft-inventory.js
```

默认是真正的只读事务，只输出分类计数，不输出 ID、正文或凭据。`matching` 表示两份**正文**在当前持久化 schema 下相同，不表示它们的 Yjs 身份可混用；旧标题来源是 REST。`rest_only` 表示没有旧协作二进制。`diverged`、`invalid_rest`、`invalid_yjs`、`invalid_both` 都不自动选择或转换。已删除文章不参加接管盘点，原有存储保持不变。

需要保全时：先在副本演练；让新服务端完成建表，停止旧 REST 和协作服务的所有写入口并确保没有剩余写入，再运行：

```powershell
node collab-server/article-draft-inventory.js --preserve --legacy-writers-stopped
```

该命令在一个事务中锁定两个旧来源，原样复制 JSONB 和 Yjs 二进制到 `article_draft_migration_candidates`，不改任何正文、协作房间和公开指针。并发写入导致锁忙时直接失败；重跑遇到内容已更改也会失败并整批回滚，不能覆盖旧备份。锁会阻挡旧写入直到事务结束，但不是永久门禁；生产启用前必须另行封住两条旧写路径。运行保全不等于完成接管，也不会使冲突可在客户端解决。
