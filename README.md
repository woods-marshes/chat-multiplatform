# chat-multiplatform

[English](./README.md) | [简体中文](./README.zh-CN.md)

> One Kotlin codebase for chat and collaborative writing, running on Android, desktop and the browser.

[![CI](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/ci.yml/badge.svg)](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/ci.yml)
[![Docker Test](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/docker-test.yml/badge.svg)](https://github.com/woods-marshes/chat-multiplatform/actions/workflows/docker-test.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![License](https://img.shields.io/github/license/woods-marshes/chat-multiplatform)](./LICENSE)

A single repository containing **three Compose clients** (Android, Desktop, and Compose Web on JS + Wasm), a **Kotlin/JS + React web client**, a **Ktor server**, and a **Node.js collaboration service**. Messaging runs over WebSocket. The article feature ships one Tiptap editor to two very different hosts: a React UMD bundle for the web client, and a self-contained HTML bundle loaded by a native WebView. Multi-user editing is powered by Yjs + Hocuspocus.

To decide whether you can run it: **no code changes required** — the server defaults to an in-memory H2 database and the clients default to `127.0.0.1:9051`.

<!-- TODO: drop in a short screen recording or screenshot of the chat and of two people editing the same article (5-10s). This is the biggest remaining gap. -->

## Quick start

Requires JDK 25 (the Gradle toolchain can provision it). Both the server and the clients start with zero configuration:

```bash
# 1. Start the server (in-memory H2, listens on http://127.0.0.1:9051)
./gradlew :server:run

# 2. In another terminal, start the desktop client
./gradlew :desktopApp:run
```

Other ways to run it:

```bash
./gradlew :androidApp:installDebug -PenableAndroid=true   # Android (emulator or device)
./gradlew :webApp:jsBrowserDevelopmentRun                 # Compose Web (JS)
./gradlew :web:jsBrowserDevelopmentRun                   # Web client (Kotlin/JS + React)
cp .env.example .env                                     # one-time: compose env file
docker compose up -d                                     # server + PostgreSQL + collaboration service
```

In development the server also serves Swagger UI at `http://127.0.0.1:9051/openapi`.

## Features

**Messaging**
- One-to-one and group chats, realtime over WebSocket, typing indicators, revoke, threaded replies
- Conversation list, create and join groups, pin, mute
- Contacts (friend requests, A-Z index, presence), search across contacts and conversations
- Offline-first: messages are written to the local database (SQLDelight) first, so you can keep typing without a network; an outbox resends them on reconnect

**Articles**
- Tiptap WYSIWYG editor with drafts, publishing and soft delete
- List paging with a UUIDv7 cursor, backed by a RemoteMediator over the offline cache
- Realtime collaboration: Yjs incremental sync, persisted with a 2s debounce
- The same editor runs both in a WebView (Android / Desktop) and in the Kotlin/JS web client

**Everything else**
- Adaptive layouts: single pane or list-detail depending on the window size
- Theming (light/dark plus brand accent), Lyricist for i18n, persisted login state
- JWT auth with BCrypt password hashing; the WebSocket carries its token in the query string (browser API limitation)

## Architecture

```
androidApp / desktopApp / webApp   <- platform entry points, bootstrap only
            |
        composeApp                  <- shared UI wiring + Koin startup
            |
     features/*  +  core/*         <- feature modules / infrastructure
            |
   +--------+---------+------------------+
 web (Kotlin/JS)   tiptap-bridge     server (Ktor)
 React client       React library     REST + WebSocket
                    |- UMD  -> web     Exposed + PostgreSQL/H2
                    `- HTML -> WebView
                          |
                   collab-server (Node.js)
                   Yjs / Hocuspocus persistence
```

| Module | Contents |
|---|---|
| `core/model` | Domain models, sealed `DomainError` hierarchy, UI models (shared by client and server) |
| `core/network`, `core/contract` | Ktor client, WebSocket, DTOs, Ktor Resources route definitions (one declaration used by both sides) |
| `core/data` | Repository interfaces and implementations, offline-first orchestration, RemoteMediator, outbox retries |
| `core/database` | SQLDelight (7 tables), DAOs, `QueryPagingSource` cursor paging |
| `core/ui`, `core/navigation` | Shared Compose components, Material 3 Adaptive, Navigation 3 routes |
| `features/*` | `auth` `chat` `contacts` `conversations` `article` `article-editor` `profile` `search` `settings` |
| `web` | Kotlin/JS + React client, reuses `core/*` through Koin |
| `tiptap-bridge` | Tiptap React library with two artifacts: UMD (web) and self-contained HTML (native WebView) |
| `server` | Ktor + Netty: REST API, WebSocket, file uploads, OpenAPI |
| `collab-server` | Node.js + Hocuspocus, Yjs document persistence, authenticates by calling the server's `/v1/auth/verify` |

One design note worth calling out: REST speaks JSON and the WebSocket speaks Protobuf, but **both share the same DTOs** (annotated with `@ProtoNumber` in `core/model`), so adding a field means editing one place.

## Tech stack

| Area | Choice |
|---|---|
| Language / build | Kotlin 2.4.20, Gradle 9.7.1 (version catalog + `build-logic` convention plugins) |
| UI | Compose Multiplatform 1.13.0, Material 3 Adaptive, Miuix theming, Navigation 3 |
| DI | Koin 4.2.2 |
| Network | Ktor 3.6.1 (client + server), Ktor Resources, WebSocket with kotlinx.serialization Protobuf |
| Client storage | SQLDelight 2.4.0, DataStore, Paging 3.5.1 |
| Server storage | Exposed 1.6.1 + PostgreSQL 17 (production) / H2 (development default) |
| Collaboration | Tiptap 3.27.1, Yjs 13.6, Hocuspocus 4.3 |
| Web | Kotlin/JS, React 19, Vite 8, Tailwind CSS 4 |
| CI | GitHub Actions (client compile matrix, server tests, Docker build), Dependabot |

Versions are not maintained in this file: `gradle/libs.versions.toml` is the single source of truth.

## API

The server listens on `9051` by default. Routes are declared in `core/contract/.../api/V1.kt` and shared with the client:

```bash
TOKEN=$(curl -s -X POST http://127.0.0.1:9051/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","email":"alice@example.com","password":"Passw0rd!"}' | jq -r '.accessToken')

# Authenticated request
curl -s http://127.0.0.1:9051/v1/users/me -H "Authorization: Bearer $TOKEN"

# Article list, UUIDv7 cursor paging
curl -s "http://127.0.0.1:9051/v1/articles?limit=20"
curl -s "http://127.0.0.1:9051/v1/articles?beforeId=<last id of the previous page>"
```

## Collaborative editing

```bash
./gradlew :server:run                    # terminal 1: REST + JWT
cd collab-server && npm install && \
  PORT=1234 \
  DATABASE_URL=postgres://postgres:postgres@localhost:5432/chat_db \
  KTOR_AUTH_URL=http://127.0.0.1:9051/v1/auth/verify \
  node index.js                          # terminal 2: Yjs collaboration service
```

Open an article editor and the client connects to `ws://127.0.0.1:1234`. Concurrent edits sync as Yjs updates and are written to the `yjs_documents` table after a 2s debounce. Only the author can open the collaboration room. Readers retrieve the last published snapshot via REST; saving a draft does not replace it.

`docker compose up -d` brings up the server, PostgreSQL and the collaboration service together (copy `.env.example` to `.env` first, and change its secrets before any real deployment).

For remote self-hosting, the client uses the same server origin for collaboration, for example `wss://chat.example.com/collab`. Add this location to the existing HTTPS Nginx `server` block; keep proxying REST and the chat WebSocket to Ktor (`9051`). The trailing `/` in `proxy_pass` maps `/collab` to `/` on the collaboration service. In the login form, select `HTTPS` and enter `chat.example.com` (include the port if it is not the default).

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

### Create the initial administrator

Set `BOOTSTRAP_ADMIN_USERNAME` and `BOOTSTRAP_ADMIN_EMAIL` in `.env`. Provision a secret file (default `secrets/bootstrap-admin-password`) containing a unique password of at least 12 characters and at most 72 UTF-8 bytes, readable only by the deployment operator and the container user. Use `docker compose -f compose.yml -f compose.bootstrap.yml up -d` for the first start. Once you have logged in and verified the administrator role, remove the bootstrap variables and secret mount, then recreate the server using `docker compose up -d`. Reboots do not change the administrator or password. Never put the password in `.env` or commit it.

`ADMIN_EMAILS` no longer grants roles. For an existing deployment without an administrator, a trusted database operator can restore access by promoting an already verified local account by UUID in a transaction; record the operation separately. Bootstrap does not claim existing accounts by email.

Group archives are read-only for existing members. Archived chats stay available from the Archived conversations list and are restored when a new device synchronizes. Direct-message removal keeps its existing behavior.

This version does not backfill missing `messages.attachment_key` values. If you still need messages with unindexed attachments, verify and backfill their references before upgrading.

### Optional S3 storage

For a **new PostgreSQL database**, create a private bucket first and set `STORAGE_DRIVER=s3`, `STORAGE_S3_BUCKET`, and `STORAGE_S3_REGION`. Leave `STORAGE_S3_ENDPOINT` blank for AWS; for an S3-compatible service set its HTTPS origin and enable `STORAGE_S3_PATH_STYLE=true` if it requires path-style requests. HTTP is accepted only in development. The server checks the bucket on startup; the runtime needs `s3:ListBucket` on the bucket (including to distinguish missing objects) and `s3:GetObject`, `s3:PutObject`, and `s3:DeleteObject` on its objects. Use a bucket dedicated to this server; never enable public access.

The AWS SDK reads its normal credential chain. Prefer a workload role where available. For static credentials with Docker Compose, mount an AWS shared credentials file using `docker compose -f compose.yml -f compose.s3.yml up -d` (the default host path is `secrets/aws-credentials`, override with `STORAGE_S3_CREDENTIALS_FILE`). The file uses a `[default]` profile with `aws_access_key_id`, `aws_secret_access_key`, and, for temporary credentials, `aws_session_token`. Limit file read permissions and do not put keys in `.env`. For initial admin setup you can include both Compose overlays.

The database binds to its first storage location. Switching driver, bucket, endpoint or region on the same database is rejected, even if you have purged the attachments; no automatic migration is provided. Back up PostgreSQL and the bucket together. Keep the local volume for upload staging and avatars; only private chat objects go to S3. Downloads remain behind application authorization, with Range requests streamed through Ktor (no public bucket, signed browser URL, or direct uploads). Use a single Ktor instance until coordinated cleanup is implemented.

### Generic OpenID Connect (optional)

Set `OIDC_PUBLIC_ORIGIN` to the exact public HTTPS origin clients use. Put a JSON array of provider definitions in the read-only secret file (default `secrets/oidc-providers.json`) and start with `docker compose -f compose.yml -f compose.oidc.yml up -d`. Without a provider file, password login is unchanged. The provider registration must allow the exact callback `https://chat.example.com/v1/auth/oidc/callback/<id>` on a confidential Web application with Authorization Code + PKCE S256.

Each provider accepts `id`, `label`, `issuer`, `clientId`, `clientSecret`, optional `discoveryUrl`, optional `hostedDomain` (Google Workspace `hd`), and `allowSignup` (default `false`). Discovery, token endpoint and JWKS require HTTPS and the JVM must trust their CA. Auth supports RS256/ES256 and `client_secret_basic` or `client_secret_post`. The AWS/SSO/admin Compose overlays can be combined. Never log query strings on the callback or put provider secrets in `.env` or Git.

Casdoor: use the issuer returned by discovery and set `discoveryUrl` explicitly if the app requires an application-specific discovery URL. Okta: use the full issuer of the configured authorization server. Google Web application: `issuer` is `https://accounts.google.com`, then use the same callback pattern. For GitHub social login, configure GitHub as an upstream provider of Casdoor; direct GitHub OAuth is not implemented.

Click the provider in the app, open the browser, and paste the completion code into the original app/tab within five minutes. Only use sign-in links you personally started; do not share the completion code. The chat server issues its own session. Existing accounts are not linked by email; matching local email is rejected. To allow first-time OIDC signup, set `allowSignup: true` for that provider; it requires a verified email and creates a local member without a password. Turning signup off still permits already-linked members. No account-linking UI, enterprise global logout, or upstream token storage. Keep the local bootstrap administrator as the recovery entry point.

## Development

```bash
./gradlew :server:test       # server tests
./gradlew check              # all tests
./gradlew :desktopApp:compileKotlin   # client compile check

cd tiptap-bridge && npm ci && npm run build && npm run build:webview   # only after editing the editor sources
```

Commit format: `<scope>: <summary>`. See [CONTRIBUTING.md](./CONTRIBUTING.md) before opening a change; deeper module notes live in [`notes/`](./notes) and [`CLAUDE.md`](./CLAUDE.md).

## License

MIT
