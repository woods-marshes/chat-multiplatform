# `:core:yjs`

Pure Kotlin Multiplatform Yjs-compatible document and wire-protocol core for native
collaborative editing. It is a common-Kotlin adaptation of [YKS](https://github.com/hwisu/yks)
with JVM-only platform code replaced, DOM rendering helpers removed, and `y-protocols`/
Hocuspocus message codecs added.

The module has no Compose, Ktor, Koin, `core:model`, `core:contract`, or `core:document`
dependency. It targets JVM 25, Android (JVM 17 bytecode), Kotlin/JS (ES2015), and Kotlin/Wasm
through the repository's `libs.plugins.project.kotlinMultiplatform` convention plugin.
Package: `com.github.woodsmarshes.chat.core.yjs`.

## Quick start

```kotlin
val writer = YDoc(clientId = 12345L)
val body = writer.getText("body")
body.insert(0, "hello")
writer.getMap("article-metadata").set("title", "Draft")

val reader = YDoc()
applyUpdate(reader, encodeStateAsUpdate(writer))

// Send only what reader is missing.
body.insert(body.length, " world")
applyUpdate(reader, encodeStateAsUpdate(writer, encodeStateVector(reader)))
check(reader.getText("body").toString() == "hello world")
```

Nested XML example matching the Tiptap collaboration schema used by `collab-server`:

```kotlin
val doc = YDoc(clientId = 12345L)
val fragment = doc.getXmlFragment("default")
val paragraph = doc.createXmlElement("paragraph")
paragraph.setAttr("blockId", "block-1")
val text = doc.createXmlText()
text.insert(0, "Hello", mapOf("bold" to emptyMap<String, Any?>()))
paragraph.push(text)
fragment.push(paragraph)
val update = encodeStateAsUpdate(doc)
```

## Supported API

### Documents and shared types

- `YDoc`: `getArray`, `getMap`, `getText`, `getXmlFragment`, `getXmlElement`, `getXmlHook`,
  `getXmlText`, `createArray`, `createMap`, `createText`, `createXmlElement`, `createXmlText`,
  `createXmlFragment`, `transact`, `destroy`, `rootNames`, `getSubdocs`, `onDoc`, `onSync`,
  `onUpdate`, `observeUpdates`, `onUpdateV2`.
- `YMap`: `set`, `get`, `has`, `delete`, `keys`, `entries`, `toMap`, `toJSON`.
- `YArray`: `insert`, `push`, `unshift`, `delete`, `get`, `toList`, `toArray`, `toJSON`, attributes.
- `YText`: `insert`, `insertEmbed`, `format`, `delete`, `applyDelta`, `toDelta`, `toString`.
- `YXmlFragment`, `YXmlElementType`, `YXmlTextType`, `YXmlHook`: insert/push/delete types and
  detached nodes, attributes, `toString`, `toJSON`, queries (`querySelector`/`querySelectorAll`),
  `YXmlTextType` extends `YText`.
- Detached XML nodes: `YXmlNode`, `YXmlElement`, `YXmlText` (no W3C DOM rendering).
- `YValue` values (`Null`, `Undefined`, `Bool`, `LongNumber`, `DoubleNumber`, `BigIntNumber`,
  `StringValue`, `BinaryValue`, `ListValue`, `MapValue`, `TypeRef`, `SubdocRef`), including
  nested shared types through `TypeRef`.
- Transactions/events: `YTransaction`, `YTransactionEvent`, `YEvent`/typed events,
  `observe`, `observeDeep`, `Subscription`.
- Ported YKS extras: `UndoManager`, `Snapshot`/`createDocFromSnapshot`, `RelativePosition`,
  `PermanentUserData`, `Renderer`/Yjs 14 schema markers, deltas (`YTextDelta`,
  `YMapDelta`, `YArrayDeltaOp`, deep deltas), `YRootSchemaRegistry`, `YUpdateLimits`.

### Updates, merging, and conversion

- `encodeStateAsUpdate(doc, stateVector?)`, `doc.encodeStateAsUpdate(stateVector?)`.
- `applyUpdate(doc, update, origin?)`, `doc.applyUpdate(update, origin?)`.
- V2: `encodeStateAsUpdateV2`, `applyUpdateV2`, `mergeUpdatesV2`, `diffUpdateV2`,
  `encodeStateVectorV2`.
- `encodeStateVector(doc)`, `doc.encodeStateVector()`, `encodeStateVectorFromUpdate`.
- `mergeUpdates(updates)`, `diffUpdate(update, stateVector)`.
- `parseUpdateMeta(update)`, `parseUpdateMetaV2(update)`, `decodeUpdate(update)`.
- `convertUpdateFormatV1ToV2`, `convertUpdateFormatV2ToV1`.
- `*Lossless` update APIs use the library's private envelope (`YKS` magic) and must only be
  exchanged with peers using this library.

### Awareness

`Awareness(doc, clock)` mirrors the `y-protocols/awareness` wire format:

- `getLocalState`, `setLocalState`, `setLocalStateField`, `removeLocalStateField`.
- `getStates`, `getMeta`, `onChange`, `onUpdate`, `onDestroy`.
- `encodeUpdate(clients?)`, `applyUpdate(update, origin)`, `removeStates(clients, origin)`.
- Free functions: `encodeAwarenessUpdate`, `applyAwarenessUpdate`, `removeAwarenessStates`,
  `decodeAwarenessUpdate`, `modifyAwarenessUpdate`.
- `AwarenessState` values are JSON-compatible `YValue` maps with the same JSON encoding as
  `y-protocols`.

### Sync and Hocuspocus message codecs (`YProtocol.kt`)

- `y-protocols/sync` messages:
  - `encodeSyncStep1(stateVector)` / `encodeSyncStep1(doc)`
  - `encodeSyncStep2(update)` / `encodeSyncStep2(doc, stateVector)`
  - `encodeSyncUpdate(update)`
  - `decodeSyncMessage(bytes)` -> `SyncMessage.Step1` / `Step2` / `Update`
  - `handleSyncMessage(doc, message, origin?)`: applies Step2/Update and returns a Step2 reply
    for Step1 (or `null` when no reply is needed).
- Hocuspocus outer protocol framing (matching `@hocuspocus/server` 4.x):
  - `HocuspocusMessageType` / `HocuspocusAuthType` constants.
  - `encodeHocuspocusSyncMessage`, `encodeHocuspocusSyncReplyMessage`,
    `encodeHocuspocusAwarenessMessage`, `encodeHocuspocusQueryAwarenessMessage`,
    `encodeHocuspocusAuthTokenMessage`, `encodeHocuspocusSyncStatusMessage`.
  - `decodeHocuspocusMessage(bytes)` -> `HocuspocusMessage.Sync` / `SyncReply` / `Awareness` /
    `QueryAwareness` / `Auth` / `SyncStatus` / `Stateless` / `Close` / `Unknown`.

The WebSocket client, authentication flow, reconnect/heartbeat scheduling, and Tiptap binding
are intentionally not implemented here.

## Tiptap and Hocuspocus integration notes

- The server (`collab-server`) uses `@hocuspocus/transformer` with the root name `"default"`:
  `TiptapTransformer.toYdoc(json, 'default', schemaExtensions)` and
  `TiptapTransformer.fromYdoc(doc, 'default')`. Paragraphs are `Y.XmlElement("paragraph")`
  with a `blockId` attribute; text runs live in `Y.XmlText` children.
- Text formatting attributes are keyed by mark name and carry the mark attributes object, for
  example `mapOf("bold" to emptyMap<String, Any?>())` or
  `mapOf("link" to mapOf("href" to "https://example.com"))`. Using `"bold" to true` makes
  `TiptapTransformer.fromYdoc` emit `marks: [{"type":"bold","attrs":true}]`, which the
  server's `canonicalBody` rejects; use an empty map for attribute-less marks.
- Hocuspocus message framing (all integers are lib0 varuints):
  - Outer Sync (`0`) / SyncReply (`4`): `[type][varUint8Array(inner y-protocols sync message)]`.
  - Outer Awareness (`1`): `[1][varUint8Array(encodeAwarenessUpdate(...))]`.
  - Outer QueryAwareness (`3`): `[3]`.
  - Outer Auth (`2`): `[2][authType varUint][optional varString payload]`.
  - Outer SyncStatus (`8`): `[8][saved 0|1]`.
- A server-initiated sync after a client sends SyncStep1 yields SyncStep2 carrying the server
  state; `applyUpdate` handles full-state updates re-applied to an existing document, including
  nested XML types whose wire parent is an item ID (the decoder remaps synthetic nested type
  aliases to the local type name).

## Limitations and deviations from YKS

- **Thread confinement removed.** Common Kotlin has no thread-local/atomic primitives, so
  `YDoc` and attached types are confined by convention: callers must serialize all access to a
  document on one context (for example, the UI main thread or a single actor/coroutine).
  Encoded updates, state vectors, and `YValue.toAny()` copies are safe to hand off. The JVM
  `YThreadAccessPolicy`, thread-confinement exceptions, `threadAccessPolicy` property, and
  `whenLoaded`/`whenSynced` `CompletableFuture` properties were removed; use `onDoc("load")`,
  `onSync`, and `onUpdate` callbacks.
- **Awareness maintenance timers removed.** There is no background heartbeat/scheduler and no
  automatic outdated-client expiry. Drive heartbeats/reconnects from the client layer and call
  `removeStates` when a peer times out. `AwarenessClientMeta.lastUpdatedMillis` uses a
  monotonic millisecond clock (`AwarenessClock.MONOTONIC`) rather than wall-clock Unix time.
- **W3C DOM helpers removed.** `toDOM`, `createXmlDomDocument`, `YXmlDomHook`, and
  `YXmlDomBinding` are not available; pure XML string/JSON/tree APIs remain.
- **Common type substitutions.** `YValue.BigIntNumber` stores a decimal `String` instead of
  `java.math.BigInteger`; `YDoc.guid` uses `kotlin.uuid.Uuid.random()`; JVM `TreeMap`/`TreeSet`/
  `PriorityQueue`/`Base64` usages use small common-Kotlin helpers. `YDoc` exposes `getSubdocs()`
  (the `subdocs` property alias was removed to avoid a JVM signature clash).
- **Experimental Yjs 14 facade not ported.** The upstream `experimental.v14` package was not
  copied; Yjs 14 schema marker values used by the renderer remain.
- **Nesting-depth system property removed.** The JVM `-Ddev.yks.maxDecodedNestingDepth` switch
  is gone; `YUpdateLimits` still bounds update bytes, structs, and delete ranges per document.
- **Extras are ported best-effort.** The cross-language suite verifies V1/V2 document
  updates, state vectors, merge/diff/conversion basics, shared types, XML, formatting,
  concurrent edits, awareness, and sync protocol messages. Undo, snapshots, relative positions,
  renderers, and deep deltas were carried over from YKS and compile for all targets but are not
  covered by cross-language tests in this module.

## Tests

```powershell
./gradlew.bat :core:yjs:jvmTest --console=plain
./gradlew.bat :core:yjs:compileKotlinJs :core:yjs:compileKotlinWasmJs :core:yjs:compileAndroidMain --console=plain
```

- `src/commonTest/.../YjsCoreTest.kt`: pure common tests for V1/V2 updates, incremental sync,
  merge/diff/convert, shared types, formatting, nested types, malformed input, awareness, and
  sync/Hocuspocus codecs.
- `src/jvmTest/.../YjsFixturesTest.kt`: deterministic offline checks against committed
  fixtures generated by Yjs 13.6.32 / y-protocols 1.0.7.
- `src/jvmTest/.../YjsNodeInteropTest.kt`: live cross-language tests that run
  `src/jvmTest/resources/yjs-oracle.cjs` with Node.js against `yjs` 13.6.32, `y-protocols`
  1.0.7, and `@hocuspocus/transformer` from `collab-server/node_modules` (or
  `tiptap-bridge/node_modules`, or `YJS_NODE_MODULES`). If Node or those packages are absent,
  these live tests print `SKIPPED` and the committed fixtures still run offline.
- Fixtures are regenerated from `yjs-oracle.cjs` modes `create-js-doc`,
  `kotlin-edit-js-reply`, and `awareness-js-create`; see `src/jvmTest/resources/fixtures/`.

## Attribution and license

Adapted from YKS (https://github.com/hwisu/yks), Copyright (c) 2026 hwisu, MIT License.
Yjs, lib0, and y-protocols notices are reproduced in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md),
which includes the full MIT license texts. Files under `src/commonMain/kotlin/` are derived
from YKS unless noted otherwise (`YProtocol.kt`, `SortedCollections.kt`, and the test sources
are new for this module).
