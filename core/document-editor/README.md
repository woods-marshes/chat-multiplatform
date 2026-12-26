# `:core:document-editor`

Pure Kotlin Multiplatform editor engine for the persisted Tiptap document schema in
[`:core:document`](../document). The module has no Compose, Koin, or network dependency: it is the
single source of truth for editing logic shared by native editor UI, tests, and collaboration
adapters.

## What it provides

- **Immutable document model** — `TiptapEditorDocument` wraps a `TiptapDocument` with stable
  `blockId`s assigned to every block, editable leaf metadata (`TiptapEditorLine`), and a flattened
  UTF-16 buffer (`text`) exposed to text-input adapters. Metadata is indexed by line and block id so
  selection resolution and block lookups avoid scanning the document tree.
- **Flat selection model** — `EditorSelection` mirrors Compose's anchor/focus selection over the
  flattened buffer; `EditorPosition` resolves to a leaf line and in-line offset. Block separators
  occupy one `'\n'` offset, hard breaks and code-block newlines occupy one offset inside their line.
- **Text editing commands** — `insertText`, `pasteText`, `deleteSelection`, `deleteBackward`,
  `deleteForward`, `deleteWordBackward`, `deleteToLineStart`, `deleteToLineEnd`, `insertLineBreak`,
  and `insertHardBreak`. Surrogate pairs are deleted as one code point. Cross-block deletion merges
  boundary blocks and removes every leaf/atomic block between them, pruning containers while keeping
  schema invariants (paragraph-first list/task items and non-empty containers).
- **Marks** — toggle/set/remove marks (`bold`, `italic`, `strike`, `underline`, `code`,
  `superscript`, `subscript`, `link`, `highlight`) with Tiptap canonical mark ordering, adjacent run
  merging, code-mark exclusivity, link URL validation, and range intersection for toolbar state.
  Collapsed selections stage marks for subsequent typing through `storedMarks`.
- **Block commands** — headings, paragraphs, text alignment, code blocks and language labels,
  blockquotes, bullet/ordered/task lists (wrap, convert, lift), list indentation/outdent, task item
  checked state, horizontal rules, and block images. Converting the first paragraph of a list item
  to a heading or code block keeps the leading paragraph required by the schema.
- **Undo/redo history** — bounded undo groups with a configurable idle window that coalesces
  continuous typing and same-direction deletion. Selection jumps, stored-mark changes, formatting,
  structural edits, paste, and transactions seal the coalesced group. Failed transactions roll back
  document, selection, revision, and history effects.
- **Transactions and collaboration boundary** — every committed change emits a transport-neutral
  `TiptapEditorTransaction` containing before/after snapshots, revision, origin (`LOCAL`, `UNDO`,
  `REDO`, `PROGRAMMATIC`, `REMOTE`), trigger, and whether the document changed. `transaction { }`
  groups many commands into one undo entry and one notification. `replaceDocument(...)` applies
  remote/external documents with selection preservation and optional history recording;
  `load(...)` starts a fresh session with cleared history.
- **Schema fidelity** — `tiptapDocument` always exports a valid `TiptapDocument` (with canonical
  marks and merged text runs), so `TiptapCodec` remains the only JSON persistence boundary. Block
  ids are preserved on existing blocks and generated uniquely for split/inserted blocks.

## Architecture

| File | Responsibility |
| --- | --- |
| `TiptapEditorModels.kt` | Public selections, lines, snapshots, transactions, config, listeners, origins/triggers. |
| `TiptapEditorDocument.kt` | Immutable document wrapper, line layout, flat text, offset resolution, block-id lookup. |
| `TiptapEditorInline.kt` | Inline run normalization, slicing, mark merging, range mark mapping, cursor mark lookup. |
| `TiptapEditorTree.kt` | Block path model, block-id allocation, tree traversal/update, pruning removal, leaf flattening. |
| `TiptapEditorHistory.kt` | Undo/redo stacks and typing/deletion coalescing rules. |
| `TiptapEditorState.kt` | State machine, selection/navigation, transactions, listeners, history, load/replace. |
| `TiptapEditorTextEditing.kt` | Text insertion/deletion, Enter/Shift+Enter, paste, block splitting/merging. |
| `TiptapEditorMarks.kt` | Mark toggles/setters/removers, links, highlights, staged marks. |
| `TiptapEditorBlocks.kt` | Headings, alignment, code blocks, quotes, lists, indentation, rules/images, task checks. |

## Usage

```kotlin
val editor = TiptapEditorState(TiptapCodec.decode(article.content))
val subscription =
    editor.subscribe { transaction ->
        if (transaction.documentChanged) {
            // Forward transaction.after.document to a collaboration adapter or dirty tracker.
        }
    }

editor.transaction("toolbar bold") {
    editor.setSelection(0, 5)
    editor.toggleBold()
}

editor.insertText("Hello")
editor.insertLineBreak()
editor.toggleBulletList()
editor.setLink("https://example.com")
editor.insertHardBreak()
editor.deleteWordBackward()

val snapshot = editor.snapshot
val savedJson = TiptapCodec.encode(editor.tiptapDocument)

editor.undo()
editor.redo()
editor.replaceDocument(remoteDocument, origin = EditorOrigin.REMOTE)
subscription.dispose()
```

### Compose 1.13 editor UI integration

The engine is deliberately Compose-free. Native editor UI stays in `features/article-editor` and
maps Compose 1.13 state-based text input onto engine commands:

- Use state-based `BasicTextField(state = TextFieldState)` with `InputTransformation` /
  `OutputTransformation` instead of the deprecated `value + onValueChange` API. Route committed
  insertions/deletions to `insertText`, `deleteBackward`, `deleteForward`, `insertLineBreak`, and
  `pasteText`, or sync a `TextFieldState` selection to `setSelection`.
- Use `rememberSelectionState()` when the editor owns a `SelectionContainer`; it is `rememberSaveable`
  and survives recomposition/configuration changes.
- Drive toolbar state from `activeMarks`, `currentLine`, `canUndo`, and `canRedo`; subscribe once and
  key UI updates on `transaction.revision`.
- Use `transaction { }` for compound UI gestures (toolbar action plus selection change, paste
  normalization, or multi-command ribbon actions) so undo treats them as one step.

## Policies

- **Block ids**: missing or duplicate ids are regenerated when a document enters the editor; edits
  never reuse a deleted id. A block keeps its id across text edits, type conversions, wrapping, and
  list moves so annotation anchors stay stable.
- **List item invariant**: `TiptapListItem`/`TiptapTaskItem` must start with a paragraph. Editing
  commands preserve this by inserting a blank leading paragraph when needed and by pruning empty
  containers/items during deletion.
- **Mark exclusivity**: applying `code` replaces other marks; applying any other mark replaces
  `code`. Marks are always exported in Tiptap schema rank order with adjacent equal-mark text
  merged.
- **External updates**: `replaceDocument(..., recordHistory = false)` preserves the undo stack,
  clears redo, clamps/preserves selection, and emits a `REMOTE` transaction. Use `load(...)` to reset
  both document and history.

## Testing

```bash
./gradlew :core:document-editor:jvmTest
```

The common test suite covers document invariants, flat offsets, marks, text editing across blocks,
list/quote/heading/code commands, history coalescing/limits/transactions, and remote replacement.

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
    :core:document-editor[document-editor]:::kotlin-multiplatform
  end

  :core:document-editor --> :core:document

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
