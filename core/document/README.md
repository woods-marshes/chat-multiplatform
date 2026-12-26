# `:core:document`

Pure Kotlin Multiplatform model, schema, strict codec, and text projection for the persisted
Tiptap/ProseMirror JSON document format used by articles.

The module has no Compose, Ktor, `core:model`, or `core:contract` dependency. Reader, editor,
server, and web consumers can depend on it without coupling to a platform or API protocol.

## Responsibilities

- `TiptapDocument`, `TiptapBlock`, `TiptapInline`, `TiptapMark`: immutable typed document model.
- `TiptapSchema`: node/mark names, block and inline groups, mark rank order.
- `TiptapCodec`: strict `JsonElement`/JSON-string decoding, schema validation, and canonical
  encoding back to Tiptap JSON.
- `TiptapTextProjector` / `TiptapDocument.textProjection()`: top-level block text and paragraph
  ranges aligned with `server`'s `AnnotationDocument` flattening and annotation offsets.
- `TiptapUrls`: scheme-level link/media safety checks aligned with
  `collab-server/article-document.js`.

## Persisted schema

The persisted format stays Tiptap JSON. The codec mirrors the schema created in
`collab-server/article-document.js` from Tiptap 3.31.3.

| Node | Content | Attributes (defaults) |
| --- | --- | --- |
| `doc` | `block+` | none |
| `paragraph` | `inline*` | `blockId=null`, `textAlign=null` |
| `heading` | `inline*` | `blockId=null`, `textAlign=null`, `level=1` |
| `blockquote` | `block+` | `blockId=null` |
| `bulletList` | `listItem+` | `blockId=null` |
| `orderedList` | `listItem+` | `blockId=null`, `start=1`, `type=null` |
| `listItem` | `paragraph block*` | none |
| `taskList` | `taskItem+` | `blockId=null` |
| `taskItem` | `paragraph block*` | `checked=false` |
| `codeBlock` | `text*` | `blockId=null`, `language=null` |
| `image` | leaf | `blockId=null`, `src`, `alt=null`, `title=null`, `width=null`, `height=null` |
| `horizontalRule` | leaf | `blockId=null` |
| `text` | leaf | none |
| `hardBreak` | inline leaf | none |

Marks: `link` (`href`, `target="_blank"`, `rel="noopener noreferrer nofollow"`, `class=null`,
`title=null`), `bold`, `code`, `italic`, `strike`, `underline`, `highlight` (`color=null`),
`superscript`, `subscript`. Marks are canonically ordered by Tiptap rank: `link`, `bold`, `code`,
`italic`, `strike`, `underline`, `highlight`, `superscript`, `subscript`.

The editor's transient `imageUpload` node is intentionally not part of this schema: it is rejected
by `collab-server` and must not be persisted.

## Canonical encoding

- Blank sentinels `{}`, `{"type":"doc"}`, and `{"type":"doc","content":[]}` decode to one empty
  paragraph.
- Schema defaults are filled for every node and mark (explicit `null` is kept where nullable).
- Adjacent text nodes with equal marks are merged; marks are sorted by schema rank.
- Duplicate marks and `code` combined with any other mark are rejected.
- Unknown fields, unknown node/mark names, unknown attributes and invalid content nesting are
  rejected. Unsafe link/image schemes are rejected before a document reaches a renderer.
- `code` and `link` safety checks mirror `article-document.js`; typed attribute validation in
  Kotlin is stricter than JavaScript for malformed values (`level` must be 1..6, `textAlign` must
  be one of `left/center/right/justify`, `checked` must be boolean, `start` must be an integer).
- TipTap has no document version field; compatibility is defined by this schema.

## Usage

```kotlin
val document = TiptapCodec.decode(article.content)
val canonical = TiptapCodec.encode(document)
val canonicalString = TiptapCodec.encodeToString(document)
val projection = document.textProjection()

val blockText: String = projection.blocks.first().text
val paragraphRanges: List<IntRange> = projection.blocks.first().paragraphs
```

`ProjectJson` in `core:contract` remains the REST/Protobuf payload configuration and is not reused
as the Tiptap document codec.

## Module dependency graph

<!--region graph-->
```mermaid
---
config:
  layout: elk
  elk:
    nodePlacementStrategy: SIMPLE
---
graph TB
  subgraph :core
    direction TB
    :core:document[document]:::kotlin-multiplatform
  end

classDef android-application fill:#CAFFBF,stroke:#000,stroke-width:2px,color:#000;
classDef desktop-application fill:#BDB2FF,stroke:#000,stroke-width:2px,color:#000;
classDef compose-multiplatform fill:#FFD6A5,stroke:#000,stroke-width:2px,color:#000;
classDef ktor-server fill:#FDFFB6,stroke:#000,stroke-width:2px,color:#000;
classDef kotlin-multiplatform fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
classDef unknown fill:#FFADAD,stroke:#000,stroke-width:2px,color:#000;
```

<details><summary>📋 Graph legend</summary>

```mermaid
graph TB
  AndroidApplication[Android App]:::android-application
  DesktopApplication[Desktop App]:::desktop-application
  ComposeMultiplatform[Compose UI]:::compose-multiplatform
  KtorServer[Ktor Server]:::ktor-server
  KotlinMultiplatform[Kotlin Multiplatform]:::kotlin-multiplatform

  AndroidApplication -.-> KotlinMultiplatform
  KotlinMultiplatform --> ComposeMultiplatform

classDef android-application fill:#CAFFBF,stroke:#000,stroke-width:2px,color:#000;
classDef desktop-application fill:#BDB2FF,stroke:#000,stroke-width:2px,color:#000;
classDef compose-multiplatform fill:#FFD6A5,stroke:#000,stroke-width:2px,color:#000;
classDef ktor-server fill:#FDFFB6,stroke:#000,stroke-width:2px,color:#000;
classDef kotlin-multiplatform fill:#9BF6FF,stroke:#000,stroke-width:2px,color:#000;
classDef unknown fill:#FFADAD,stroke:#000,stroke-width:2px,color:#000;
```

</details>
<!--endregion-->
