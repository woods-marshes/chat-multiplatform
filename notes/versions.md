# 依赖版本清单

> 所有依赖版本以 `gradle/libs.versions.toml` 为准，本文档为参考快照。
> `settings.gradle.kts` 里另有两个外部 catalog：Ktor（`ktorLibs`）与 Kotlin Wrappers（`kotlinWrappers`）。

## Kotlin & Compose

| 依赖 | 版本 |
|---|---|
| Kotlin | 2.4.21 |
| Compose Multiplatform | 1.13.0 |
| Compose Material3 | 1.13.0 |
| Nucleus（桌面插件、运行时及原生 WebView） | 3.0.7 |
| Material3 Adaptive | 1.4.0-alpha01 |
| Compose Material Icons | 1.7.3 |

## AndroidX

| 依赖 | 版本 |
|---|---|
| AGP | 9.5.0 |
| compileSdk / targetSdk | 37.1 / 37 |
| minSdk | 24 |
| Navigation 3 | 1.2.0 |
| Navigation Event | 1.1.0 |
| Lifecycle | 2.11.0 |
| Activity | 1.13.0 |
| Core KTX | 1.19.1 |
| Window Core | 1.5.1 |
| SavedState | 1.4.0 |
| DataStore | 1.3.0 |
| Paging | 3.5.3 |

## Server

| 依赖 | 版本 |
|---|---|
| Ktor | 3.6.2 |
| Exposed ORM | 1.6.1 |
| H2 | 2.5.252 |
| PostgreSQL JDBC | 42.7.15 |
| HikariCP | 7.1.0 |
| Logback | 1.6.8 |
| kotlin-logging | 8.0.7 |
| Commons Codec | 1.23.0 |
| BCrypt | 0.10.2 |
| Jave2 (ffmpeg) | 4.2.0 |
| AWS SDK (S3) | 2.60.3 |
| Nimbus JOSE JWT | 10.11 |
| Micrometer | 1.18.0 |
| SLF4J | 2.0.20 |

## Koin DI

| 依赖 | 版本 |
|---|---|
| Koin Core / Compose / Ktor | 4.2.2 |

## 数据库（客户端）

| 依赖 | 版本 |
|---|---|
| SQLDelight | 2.4.1 |
| SQL.js (Web) | 1.8.0 |

## 序列化 & 协程

| 依赖 | 版本 |
|---|---|
| kotlinx-serialization | 1.13.0 |
| kotlinx-coroutines | 1.11.0 |
| kotlinx-datetime | 0.8.0 |
| kotlinx-io | 0.9.3 |
| kotlinx-browser | 0.6.1 |

## 其他

| 依赖 | 版本 |
|---|---|
| Coil 3 | 3.6.3 |
| Lyricist (i18n) | 1.9.0 |
| Miuix (主题) | 0.9.4 |
| Multiplatform Settings | 1.3.0 |
| Kotlin Result | 2.3.1 |
| UUID Creator | 6.1.1 |
| Thumbnailator | 0.4.21 |
| FileKit | 0.17.1 |
| KSP | 2.3.15 |
| BuildKonfig | 0.24.1 |
| MockK | 1.14.13 |
| Spotless | 8.12.0 |
| AboutLibraries | 15.3.0 |
| ZoomImage | 1.7.0 |
| ComposeMediaPlayer | 0.11.4 |
| Kotlin CSS（server） | 2026.12.1 |
| Store5（catalog 中保留，当前无模块引用） | 5.1.0-beta01 |

## Web (Kobweb)

| 依赖 | 版本 |
|---|---|
| Kobweb | 0.25.1 |
| Kotlin Wrappers（`kotlinWrappers` catalog） | 2026.9.2 |

## Gradle Daemon

- `-Xmx3072M`
- 代理 `127.0.0.1:10808`：未写入 `gradle.properties`，需要时以 `-Dhttp(s).proxyHost/Port` 传入
- 配置缓存已启用

## 依赖添加流程

1. 在 `gradle/libs.versions.toml` 的 `[versions]` 中添加版本号
2. 在 `[libraries]` 中添加 library 引用（`module` + `version.ref`）
3. 在模块 `build.gradle.kts` 中用 `implementation(libs.<alias>)` 引用
4. 如需 plugin，在 `[plugins]` 中注册，根 `build.gradle.kts` 中 apply
