# chat-multiplatform

[English](./README.md) | [简体中文](./README.zh-CN.md)

> 同一套 Kotlin 代码，同时跑在 Android、桌面和浏览器上的全栈聊天 + 协作写作应用。

[![CI](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/ci.yml/badge.svg)](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/ci.yml)
[![Docker Test](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/docker-test.yml/badge.svg)](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/docker-test.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/github/license/woods-marshes/chat-multiplatform)](./LICENSE)

一个仓库里包含**三个客户端**（Compose Android / Compose Desktop / Compose Web JS+Wasm）、**一个 Kotlin/JS + React 网页版**、**Ktor 服务端**和**Node.js 协作编辑服务**。即时通讯走 WebSocket；文章功能把 Tiptap 富文本编辑器同时交付给网页版（React UMD）和原生客户端（WebView 自包含 HTML），并用 Yjs + Hocuspocus 支持多人实时协作编辑。

想快速判断能不能跑：**改不改一行代码就能启动** —— 服务端默认用 H2 内存库，客户端默认连 `127.0.0.1:9051`。

<!-- TODO: 放一张桌面端聊天 + 一张文章协作编辑的截图或 GIF（约 5-10 秒）。这是目前 README 最缺的东西。 -->

## 快速开始

需要 JDK 25（Gradle 工具链可自动下载）。客户端和服务端都可以零配置启动：

```bash
# 1. 启动服务端（H2 内存库，监听 http://127.0.0.1:9051）
./gradlew :server:run

# 2. 另开一个终端启动桌面客户端
./gradlew :desktopApp:run
```

其他运行方式：

```bash
./gradlew :androidApp:installDebug -PenableAndroid=true   # Android（需模拟器/真机）
./gradlew :webApp:jsBrowserDevelopmentRun                 # Compose Web（JS）
./gradlew :web:jsBrowserDevelopmentRun                   # 网页版（Kotlin/JS + React）
cp .env.example .env                                     # 首次使用：生成 Compose 变量文件
docker compose up -d                                     # 服务端 + PostgreSQL + 协作服务
```

服务端开发模式提供 Swagger UI：`http://127.0.0.1:9051/openapi`。

## 功能

**聊天**
- 单聊 / 群聊，WebSocket 实时收发，输入状态、撤回、回复引用
- 会话列表、创建与加入群组、置顶、免打扰
- 联系人（好友请求、A-Z 索引、在线状态）、会话与联系人搜索
- 离线优先：消息先落本地库（SQLDelight），断网可继续写，恢复后由 outbox 自动重发

**文章**
- Tiptap 所见即所得编辑器，草稿 / 发布 / 软删除
- 列表用 UUIDv7 游标分页 + RemoteMediator 离线缓存
- 多人实时协作：Yjs 增量同步，服务端 2 秒防抖持久化
- 同一份编辑器跑在 WebView（Android / Desktop）和 Kotlin/JS 网页版上

**通用**
- 自适应布局：手机 / 平板 / 桌面窗口自动切换单栏与 ListDetail
- 主题（明暗 + 品牌色）、Lyricist 国际化、离线登录态持久化
- JWT 认证 + BCrypt 密码散列，WebSocket 走 query token（浏览器 API 限制）

## 架构

```
androidApp / desktopApp / webApp   ← 平台入口，只写启动代码
            │
        composeApp                  ← 共享 UI 装配 + Koin 初始化
            │
     features/*  +  core/*         ← 业务模块 / 基础设施（见下表）
            │
   ┌────────┴─────────┬──────────────────┐
 web (Kotlin/JS)   tiptap-bridge     server (Ktor)
 React 前端          React 组件库      REST + WebSocket
                    ├ UMD → web      Exposed + PostgreSQL/H2
                    └ HTML → WebView
                          │
                   collab-server (Node.js)
                   Yjs / Hocuspocus 持久化
```

| 模块 | 内容 |
|---|---|
| `core/model` | 领域模型、`DomainError` 密封类、UI 模型（客户端与服务端共享） |
| `core/network` `core/contract` | Ktor Client、WebSocket、DTO、Ktor Resources 路由定义（两端共用同一份声明） |
| `core/data` | Repository 接口与实现，离线优先编排、RemoteMediator、outbox 重发 |
| `core/database` | SQLDelight（7 表）、DAO、`QueryPagingSource` 游标分页 |
| `core/ui` `core/navigation` | Compose 共享组件、Material 3 Adaptive、Navigation 3 路由 |
| `features/*` | `auth` `chat` `contacts` `conversations` `article` `article-editor` `profile` `search` `settings` |
| `web` | Kotlin/JS + React 网页版，通过 Koin 复用 `core/*` |
| `tiptap-bridge` | Tiptap React 组件库，双产物：UMD（网页版）+ 自包含 HTML（原生 WebView） |
| `server` | Ktor + Netty，REST API、WebSocket、文件上传、OpenAPI |
| `collab-server` | Node.js + Hocuspocus，Yjs 文档持久化，鉴权回调 `server` 的 `/v1/auth/verify` |

一个值得注意的设计：REST 用 JSON、WebSocket 用 Protobuf，**但共用同一套 DTO**（`core/model` 里带 `@ProtoNumber`），所以新增字段只需要改一处。

## 技术栈

| 领域 | 选型 |
|---|---|
| 语言 / 构建 | Kotlin 2.4.20、Gradle 9.7.1（Version Catalog + `build-logic` 约定插件） |
| UI | Compose Multiplatform 1.13.0、Material 3 Adaptive、Miuix 主题、Navigation 3 |
| 依赖注入 | Koin 4.2.2 |
| 网络 | Ktor 3.6.1（Client + Server）、Ktor Resources、WebSocket + kotlinx.serialization Protobuf |
| 客户端存储 | SQLDelight 2.4.0、DataStore、Paging 3.5.1 |
| 服务端存储 | Exposed 1.6.1 + PostgreSQL 17（生产）/ H2（开发默认） |
| 协作编辑 | Tiptap 3.27.1、Yjs 13.6、Hocuspocus 4.3 |
| Web | Kotlin/JS、React 19、Vite 8、Tailwind CSS 4 |
| 工程 | GitHub Actions（客户端编译矩阵 + 服务端测试 + Docker 构建）、Dependabot |

版本号不在 README 里维护，以 `gradle/libs.versions.toml` 为唯一来源。

## API

服务端默认监听 `9051`，路由定义在 `core/contract/.../api/V1.kt`，客户端和服务端共用：

```bash
TOKEN=$(curl -s -X POST http://127.0.0.1:9051/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","email":"alice@example.com","password":"Passw0rd!"}' | jq -r '.accessToken')

# 发消息（WebSocket 线格式为 Protobuf，这里用 REST 演示鉴权）
curl -s http://127.0.0.1:9051/v1/users/me -H "Authorization: Bearer $TOKEN"

# 文章列表，UUIDv7 游标分页
curl -s "http://127.0.0.1:9051/v1/articles?limit=20"
curl -s "http://127.0.0.1:9051/v1/articles?beforeId=<上一页最后一个 id>"
```

## 多人协作编辑

```bash
./gradlew :server:run                    # 终端 1：REST + JWT
cd collab-server && npm install && \
  PORT=1234 \
  DATABASE_URL=postgres://postgres:postgres@localhost:5432/chat_db \
  KTOR_AUTH_URL=http://127.0.0.1:9051/v1/auth/verify \
  node index.js                          # 终端 2：Yjs 协作服务
```

打开文章编辑器后，客户端连 `ws://127.0.0.1:1234`；多人同时编辑时 Yjs 增量实时同步，2 秒防抖后落库到 `yjs_documents` 表。协作房只允许作者进入，普通读者通过 REST 读取最后一次发布的快照；保存草稿不会覆盖公开版本。

`docker compose up -d` 会把服务端、PostgreSQL 和协作服务一起拉起（首次需先 `cp .env.example .env`，生产部署前请修改其中密钥）。

远程自部署时，客户端使用登录服务器的同一个域名访问协作服务，例如 `wss://chat.example.com/collab`。在现有 Nginx 站点的 HTTPS `server` 块中加入以下配置；REST API 和聊天 WebSocket 仍转发到 Ktor（`9051`）。`proxy_pass` 末尾的 `/` 会将 `/collab` 映射到协作服务的 `/`。登录页选择 `HTTPS`，地址填写 `chat.example.com`（非默认端口请一并填写）。

```nginx
location = /collab {
    proxy_pass http://127.0.0.1:1234/;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "Upgrade";
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    client_max_body_size 10m;
    # proxy_read_timeout 3600s;
    # proxy_send_timeout 3600s;
}
```

### 创建初始管理员

在 `.env` 填 `BOOTSTRAP_ADMIN_USERNAME` 和 `BOOTSTRAP_ADMIN_EMAIL`。用 secret 文件（默认 `secrets/bootstrap-admin-password`）提供独立的初始密码，至少 12 字符、不超过 72 UTF-8 字节；只允许部署人员和容器运行用户读取。首次用 `docker compose -f compose.yml -f compose.bootstrap.yml up -d` 启动。确认能以管理员登录后，移除引导变量和 secret 挂载，用 `docker compose up -d` 重新创建服务容器。重启不会重设账号或密码。不要把密码写入 `.env` 或提交到 Git。

`ADMIN_EMAILS` 不再授予角色。已有部署丢失管理员时，由可信的数据库运维人员在事务里按 UUID 提升已核验的本地账号，并单独记录该操作；首次引导不会按邮箱接管现有账号。

群聊归档后，原成员可从「已归档会话」读取历史；新设备也会同步归档列表和消息。归档不删除成员或附件，不影响现有私聊操作。

### 私有聊天媒体

聊天附件和预览保存在 `private_uploads_data` 卷；请和 PostgreSQL 一起备份。公开上传路径现在只服务头像，旧的公开聊天媒体路径不再提供访问。已有部署应先保留旧卷、备份并手动迁移旧私有字节再替换容器；本版本不自动搬迁此前公开的聊天媒体。

Nginx 或 CDN 不要缓存 `/v1/files/content/` 和 `/v1/files/play/`；播放路由的访问日志只记录路径（如 `$uri`），不要记录含票据的查询串（如 `$request_uri`）。播放票据有效期 15 分钟，仅对指定对象和会话有效；会话或消息权限撤销后，新请求会失败，已经开始的流不会被追回。Local 附件清理只支持单 Ktor 实例运行。

本版本不回填缺失的 `messages.attachment_key`。如果还有需要保留的未建索引附件，请先核对并回填引用再升级。

### 可选的 S3 存储

在**全新的 PostgreSQL 数据库**上，先创建专用的私有 bucket，再设置 `STORAGE_DRIVER=s3`、`STORAGE_S3_BUCKET`、`STORAGE_S3_REGION`。AWS 不需要填写 `STORAGE_S3_ENDPOINT`；其他兼容服务填写 HTTPS 地址，如需路径式访问，再设 `STORAGE_S3_PATH_STYLE=true`。HTTP 仅限开发模式。服务启动时检查 bucket：运行账号需要 bucket 的 `s3:ListBucket`（也用于区分对象不存在），以及对象的 `s3:GetObject`、`s3:PutObject`、`s3:DeleteObject`。不要开放公开访问，也不要让多个部署共用同一个 bucket。

凭据走 AWS SDK 的标准凭据链。能用工作负载角色就优先使用；Docker Compose 使用静态凭据时，在只读 secret 文件的 `[default]` profile 中配置 `aws_access_key_id`、`aws_secret_access_key`（临时凭据再配 `aws_session_token`）。默认文件为 `secrets/aws-credentials`，可用 `STORAGE_S3_CREDENTIALS_FILE` 覆盖。用 `docker compose -f compose.yml -f compose.s3.yml up -d` 启动；首次引导管理员时可以同时叠加管理员配置。不要把 key 写进 `.env` 或 Git。

数据库会绑定首次使用的存储位置。同一个数据库切换驱动、bucket、endpoint 或 region 会拒绝启动，清空附件也不会解除绑定；不提供自动迁移。PostgreSQL 和 bucket 要一起备份。继续保留本地卷用于上传暂存和头像；只有私有聊天对象进入 S3。客户端仍经 Ktor 鉴权和流式下载，支持 Range，不做直传、公开 bucket 或给浏览器发 S3 签名链接。当前清理机制仍只支持单 Ktor 实例。

### 可选的 Generic OIDC 单点登录

将 `OIDC_PUBLIC_ORIGIN` 设为客户端实际访问的公网 HTTPS 源地址。把身份提供商配置（JSON 数组）放到只读 secret 文件中，默认 `secrets/oidc-providers.json`，并使用 `docker compose -f compose.yml -f compose.oidc.yml up -d` 启动。未配置该文件时，原来的密码登录不变。身份提供商须注册机密 Web 应用，启用授权码流程和 PKCE S256，并登记精确回调 `https://chat.example.com/v1/auth/oidc/callback/<id>`。

配置文件示例（`clientSecret` 是占位符，不要提交实际值）：

```json
[
  {
    "id": "google",
    "label": "Google",
    "issuer": "https://accounts.google.com",
    "clientId": "replace-with-web-client-id",
    "clientSecret": "replace-with-client-secret",
    "allowSignup": false
  }
]
```

- **Casdoor**：使用 Discovery 返回的 issuer；应用级 Discovery 地址与 issuer 不同时，显式填写 `discoveryUrl`。需要 GitHub 登录时，由 Casdoor 接入 GitHub；本项目尚不直接对接 GitHub OAuth。
- **Okta**：填写实际授权服务器的完整 issuer。**Google Workspace** 可选 `hostedDomain`，服务端校验 Google 的 `hd` 声明，不依据邮箱后缀。
- **私有 OIDC**：Discovery、Token 和 JWKS 均要求 HTTPS；私有 CA 加入 JVM 信任库。支持 `RS256` / `ES256` 和 `client_secret_basic` / `client_secret_post`。不要记录回调查询串，也不要把提供商密钥写入 `.env` 或 Git。

从客户端选择提供商，浏览器验证成功后，**五分钟内把完成码粘回原 App 或发起登录的标签页**。只使用自己发起的登录链接，不分享完成码。服务器仍签发项目自己的会话；第三方令牌不会交给客户端。`allowSignup` 默认关闭，显式开启后才允许有已验证邮箱的外部用户创建普通成员；关闭后已绑定用户仍可登录。同邮箱不自动合并、不提升管理员；首版没有现有账号绑定界面、全局登出或上游令牌存储。请保留独立的本地应急管理员。

**联调验收：** 每个提供商使用独立测试租户和测试账号。先确认 Discovery 的 `issuer` 与配置精确相同、回调地址已登记，再在 Compose 和独立 Web 分别验证：成功兑换、同一完成码仅能兑换一次、五分钟后需重新开始、取消或切服后不写入会话。Compose 还要验证浏览器无法打开时能提示并重试。成功后检查本地会话绑定到发起时的 HTTPS 实例。不要在工单、截图或聊天中贴 client secret、完成码或令牌。

## 开发

```bash
./gradlew :server:test       # 服务端测试
./gradlew check              # 全部测试
./gradlew :desktopApp:compileKotlin   # 客户端编译检查

cd tiptap-bridge && npm ci && npm run build && npm run build:webview   # 仅在改了编辑器源码时需要
```

提交规范 `<scope>: <summary>`，改动前请看 [CONTRIBUTING.md](./CONTRIBUTING.md)；更详细的模块说明在 [`notes/`](./notes) 和 [`CLAUDE.md`](./CLAUDE.md)。

## License

MIT
