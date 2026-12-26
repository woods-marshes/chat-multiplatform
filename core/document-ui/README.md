# `:core:document-ui`

Compose Multiplatform presentation layer for [`:core:document`](../document). Reader screens, editor
previews, and future native editor blocks share the same inline mark mapping, block layout, and
theme tokens instead of maintaining separate renderers.

## What it provides

- `TiptapDocumentContent`: renders a full `TiptapDocument` as a selectable `Column`; callers own
  scrolling, reading width, padding, selection containers, and chrome. An optional trailing
  `blockContent` slot replaces top-level block rendering when a caller needs extra block chrome.
- `TiptapLazyDocumentContent`: `LazyColumn`-based variant for long documents with many images. It
  owns scrolling, uses stable per-block keys/content types, and passes a Compose 1.13
  `LazyLayoutCacheWindow` (default: one viewport ahead, half a viewport behind, only while
  scrolling). The same optional `blockContent` slot is available.
- `TiptapBlockContent`: renders one `TiptapBlock` with the same primitives (useful for previews and
  block surfaces).
- `TiptapInlineMarker`: presentation-only inline overlay marker anchored at a block's flattened-text
  offset. `TiptapDocumentContent`, `TiptapLazyDocumentContent`, and `TiptapBlockContent` accept
  `inlineMarkers` plus an `inlineMarkerContent` slot for caller-supplied Compose content (for
  example, an annotation comment affordance at the end of a highlight).
- `TiptapTextAnchor` / `TiptapTextAnchorRect`: caret geometry queries for block-relative flattened
  text offsets, reported in Compose root coordinates with leading/trailing leaf affinity. Callers
  use these rects for selection toolbars and other caret-anchored overlays.
- `TiptapDocumentStyle`: immutable typography, color, spacing, list, inline-code, code-block, link,
  and image configuration.
- `rememberTiptapDocumentStyle()`: resolves the active app theme once per theme token change:
  - `ThemeBrand.MIUIX`: uses `MiuixTheme.colorScheme` and `MiuixTheme.textStyles` (`title1`..`title4`,
    `paragraph`, `body1`, `body2`, `footnote2`), with Miuix surfaces, dividers, and accents.
  - `ThemeBrand.MATERIAL3`: uses `MaterialTheme.colorScheme` and `MaterialTheme.typography`.
  - Both branches detect dark mode from the active surface luminance and switch the Tiptap highlight
    palette accordingly. Link styles cover base, focused, hovered, and pressed states.
- Inline marks: bold, italic, strike, underline, inline code, link, highlight, superscript,
  subscript, and hard breaks. Link clicks use stable `LinkAnnotation` (custom callback or platform
  URI handler). State link styling comes from `TextLinkStyles` while base link color/decoration stays
  in the merged `SpanStyle` so underline/strike combinations survive.
- Blocks: paragraph and headings (alignment + heading semantics), blockquote, bullet list, ordered
  list (HTML `type` markers `a`/`A`/`i`/`I` plus Tiptap aliases), task list with read-only checkbox
  semantics, code block (language label, copy button, horizontal scroll), Coil 3 images with relative
  URL resolution and placeholder/error states, and horizontal rules.
- Tiptap highlight colors persisted as CSS variables (`var(--tt-color-highlight-*)`) are mapped to
  the web editor's light/dark palette; raw hex or `rgb()`/`rgba()` values also resolve.

## Compose 1.13 features

Used here:

- `LinkAnnotation` (stable in 1.13) with complete `TextLinkStyles` state styles.
- `LazyLayoutCacheWindow` + `LazyColumn` stable keys/content types for the lazy document variant.
- `rememberUpdatedState`-backed `rememberStableCallback` wrappers so fresh caller lambdas do not
  rebuild annotated strings; `rememberTiptapDocumentStyle()` is keyed on theme tokens; paragraph /
  heading text styles and block decoration filters are remembered.
- `rememberSelectionState()` is the recommended way for callers to own a stable `SelectionContainer`
  state (the content renderer itself does not create a selection container).

Not used here (and why):

- State-based `BasicTextField` / `TextFieldState` / `InputTransformation` / `OutputTransformation`:
  this module is read-only content; they belong in the native editor UI and drive
  `:core:document-editor` commands.
- `FlexBox` / `Grid`: document layout is a simple vertical flow with per-block spacing; `Column` /
  `LazyColumn` are the right primitives.
- `PolygonShape`, progressive blur, `computedStateOf`: no polygon shapes, blur effects, or derived
  composition state are needed by document rendering.

## Decorations and selection

`TiptapTextDecoration` overlays a `SpanStyle` on a range of one top-level block's flattened text
(`TiptapBlock.flattenedText()`). A non-null `tag` with `onDecorationClick` adds a clickable
annotation for reader annotation groups and future collaboration overlays.

`TiptapInlineMarker` attaches caller-supplied Compose content at a caret offset in that same
flattened text without touching `BasicText`'s string. Offsets on a leaf boundary attach to the end
of the preceding leaf. Marked leaves wrap the text in a `Box` whose overlay positions marker
content from `TextLayoutResult.getCursorRect` (LTR after the caret, RTL before it, fanned out for
shared anchors). When text follows the caret on the same line or the line has no room left, the
marker moves to the right gutter aligned with the caret line and stacks below any marker already
there, so it never covers article text; callers must leave horizontal gutter room for their marker
content. Because markers are sibling nodes rather than inline text, they stay out of
`SelectionContainer`'s selectable/selected text and never shift annotation offsets. Marker content
is ignored when `inlineMarkerContent` is null or when `blockContent` replaces the built-in block
renderer.

`TiptapTextAnchor` uses the same observed leaf layout to measure `TextLayoutResult.getCursorRect`
without rendering anything: `Leading` prefers the following leaf on a boundary (selection start),
`Trailing` prefers the preceding leaf (selection end, inline markers). Results arrive through
`onTextAnchorsPositioned` in Compose root coordinates and are recomputed when layout, position or
the requested anchor list changes. Only leaves that carry anchors or markers take the observed
`Box` path; all other leaves stay a bare `BasicText`.

List markers, code-block language labels, copy controls, and image error text are wrapped in
`DisableSelection`. Wrapping `TiptapDocumentContent` in a `SelectionContainer` therefore produces
selected text that matches the projection offsets in `:core:document`.

`TiptapDocumentContent` is the right choice when full-document selection/copy across all blocks is
required. `TiptapLazyDocumentContent` only composes visible/cached items; Compose's `SelectionContainer`
documents that text in uncomposed lazy items is not included in copy/select-all (selected lazy items
are pinned). Use the lazy variant for long, image-heavy documents where scroll performance matters
more than whole-document select-all, or when selection is collected through annotations/custom UI.

## Usage

```kotlin
@Composable
fun ArticleBody(document: TiptapDocument) {
    val style = rememberTiptapDocumentStyle()
    val selection = rememberSelectionState()
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SelectionContainer(state = selection) {
            TiptapDocumentContent(
                document = document,
                modifier = Modifier.widthIn(max = 720.dp).padding(horizontal = 20.dp, vertical = 24.dp),
                style = style,
                decorations = emptyList(),
                onLinkClick = { href -> /* open link */ },
                onDecorationClick = { tag -> /* open annotation */ },
                onImageClick = { image -> /* open viewer */ },
            )
        }
    }
}

@Composable
fun LongArticleBody(document: TiptapDocument) {
    TiptapLazyDocumentContent(
        document = document,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        onImageClick = { image -> /* open viewer */ },
    )
}
```

Reader-specific annotation state, selection mapping, reading bar, and discussion UI remain in
`features/article`.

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
    :core:common[common]:::kotlin-multiplatform
    :core:document[document]:::kotlin-multiplatform
    :core:document-ui[document-ui]:::compose-multiplatform
    :core:model[model]:::kotlin-multiplatform
    :core:ui[ui]:::compose-multiplatform
  end

  :core:document-ui --> :core:document
  :core:document-ui -.-> :core:ui
  :core:ui -.-> :core:common
  :core:ui --> :core:model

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
