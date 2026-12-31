package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.runtime.Immutable
import com.github.woodsmarshes.chat.feature.articleeditor.ui.defaultFormatToolbarVisible
import com.github.woodsmarshes.chat.feature.articleeditor.ui.isImeDrivenEditorPlatform
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
enum class EditorQuickBarItemKind {
    TEXT,
    FUNCTION,
}

@Serializable
enum class EditorQuickBarPrimaryFunction {
    @SerialName("format_options")
    FORMAT_OPTIONS,

    @SerialName("insert_image")
    INSERT_IMAGE,

    @SerialName("history")
    HISTORY,

    @SerialName("proposals")
    PROPOSALS,

    @SerialName("tool_panel")
    TOOL_PANEL,
    ;

    fun label(strings: Strings): String =
        when (this) {
            FORMAT_OPTIONS -> strings.editorPrimaryFunctionFormatOptions
            INSERT_IMAGE -> strings.editorPrimaryFunctionInsertImage
            HISTORY -> strings.editorPrimaryFunctionHistory
            PROPOSALS -> strings.editorPrimaryFunctionProposals
            TOOL_PANEL -> strings.editorPrimaryFunctionToolPanel
        }
}

@Serializable
enum class EditorQuickBarFunction {
    @SerialName("undo")
    UNDO,

    @SerialName("redo")
    REDO,

    @SerialName("move_cursor")
    MOVE_CURSOR,

    @SerialName("cursor_left")
    CURSOR_LEFT,

    @SerialName("cursor_right")
    CURSOR_RIGHT,

    @SerialName("indent_list")
    INDENT_LIST,

    @SerialName("outdent_list")
    OUTDENT_LIST,

    @SerialName("scroll_top")
    SCROLL_TOP,

    @SerialName("scroll_bottom")
    SCROLL_BOTTOM,

    @SerialName("copy")
    COPY,

    @SerialName("paste")
    PASTE,

    @SerialName("bold")
    BOLD,

    @SerialName("italic")
    ITALIC,

    @SerialName("underline")
    UNDERLINE,

    @SerialName("strike")
    STRIKE,

    @SerialName("inline_code")
    INLINE_CODE,

    @SerialName("highlight")
    HIGHLIGHT,

    @SerialName("bullet_list")
    BULLET_LIST,

    @SerialName("ordered_list")
    ORDERED_LIST,

    @SerialName("task_list")
    TASK_LIST,

    @SerialName("blockquote")
    BLOCKQUOTE,

    @SerialName("code_block")
    CODE_BLOCK,

    @SerialName("paragraph")
    PARAGRAPH,

    @SerialName("heading_1")
    HEADING_1,

    @SerialName("heading_2")
    HEADING_2,

    @SerialName("heading_3")
    HEADING_3,
    ;

    fun label(strings: Strings): String =
        when (this) {
            UNDO -> strings.editorToolbarUndo
            REDO -> strings.editorToolbarRedo
            MOVE_CURSOR -> strings.editorQuickBarMoveCursor
            CURSOR_LEFT -> strings.editorQuickBarCursorLeft
            CURSOR_RIGHT -> strings.editorQuickBarCursorRight
            INDENT_LIST -> strings.editorToolbarIndent
            OUTDENT_LIST -> strings.editorToolbarOutdent
            SCROLL_TOP -> strings.editorQuickBarScrollTop
            SCROLL_BOTTOM -> strings.editorQuickBarScrollBottom
            COPY -> strings.copy
            PASTE -> strings.editorQuickBarPaste
            BOLD -> strings.editorToolbarBold
            ITALIC -> strings.editorToolbarItalic
            UNDERLINE -> strings.editorToolbarUnderline
            STRIKE -> strings.editorToolbarStrike
            INLINE_CODE -> strings.editorToolbarInlineCode
            HIGHLIGHT -> strings.editorToolbarHighlight
            BULLET_LIST -> strings.editorToolbarBulletList
            ORDERED_LIST -> strings.editorToolbarOrderedList
            TASK_LIST -> strings.editorToolbarTaskList
            BLOCKQUOTE -> strings.editorToolbarQuote
            CODE_BLOCK -> strings.editorToolbarCodeBlock
            PARAGRAPH -> strings.editorToolbarParagraph
            HEADING_1 -> strings.editorToolbarHeading("1")
            HEADING_2 -> strings.editorToolbarHeading("2")
            HEADING_3 -> strings.editorToolbarHeading("3")
        }

    val requiresWritableEditor: Boolean
        get() =
            this != COPY &&
                this != SCROLL_TOP &&
                this != SCROLL_BOTTOM &&
                this != CURSOR_LEFT &&
                this != CURSOR_RIGHT &&
                this != MOVE_CURSOR
}

@Immutable
@Serializable
data class EditorQuickBarItem(
    val id: String,
    val kind: EditorQuickBarItemKind = EditorQuickBarItemKind.TEXT,
    val content: String = "",
    val title: String = "",
    val function: EditorQuickBarFunction? = null,
    val cursorOffset: Int = 0,
    val placeholderStart: Int? = null,
    val placeholderEnd: Int? = null,
    val iconOnly: Boolean = false,
) {
    /** Compact label for the chip; text items show a symbol derived from their content. */
    fun displayTitle(strings: Strings): String =
        title.ifBlank {
            when (kind) {
                EditorQuickBarItemKind.TEXT -> {
                    val firstLine = content.lineSequence().firstOrNull().orEmpty()
                    firstLine.trim().ifBlank { if (firstLine.isNotEmpty()) "⇥" else "" }
                }

                EditorQuickBarItemKind.FUNCTION -> {
                    function?.label(strings).orEmpty()
                }
            }
        }

    /** Descriptive localized name for tooltips and accessibility services. */
    fun semanticTitle(strings: Strings): String =
        title.ifBlank {
            defaultQuickBarLabel(id, strings)
                ?: when (kind) {
                    EditorQuickBarItemKind.TEXT -> {
                        content
                            .lineSequence()
                            .firstOrNull()
                            .orEmpty()
                            .trim()
                    }

                    EditorQuickBarItemKind.FUNCTION -> {
                        function?.label(strings).orEmpty()
                    }
                }
        }
}

private fun defaultQuickBarLabel(
    id: String,
    strings: Strings,
): String? =
    when (id) {
        "default-dash" -> strings.editorQuickBarDefaultDash
        "default-indent" -> strings.editorQuickBarDefaultIndent
        "default-quotes" -> strings.editorQuickBarDefaultQuotes
        "default-corner-quotes" -> strings.editorQuickBarDefaultCornerQuotes
        "default-parens" -> strings.editorQuickBarDefaultParens
        "default-copy" -> strings.copy
        "default-scroll-top" -> strings.editorQuickBarDefaultTop
        "default-scroll-bottom" -> strings.editorQuickBarDefaultBottom
        "default-undo" -> strings.editorToolbarUndo
        "default-redo" -> strings.editorToolbarRedo
        else -> null
    }

@Serializable
enum class EditorContentWidth {
    @SerialName("comfortable")
    COMFORTABLE,

    @SerialName("wide")
    WIDE,

    @SerialName("full")
    FULL,
    ;

    fun label(strings: Strings): String =
        when (this) {
            COMFORTABLE -> strings.editorContentWidthComfortable
            WIDE -> strings.editorContentWidthWide
            FULL -> strings.editorContentWidthFull
        }

    fun next(): EditorContentWidth = entries[(ordinal + 1) % entries.size]
}

@Immutable
@Serializable
data class EditorQuickBarConfig(
    val version: Int = EDITOR_QUICK_BAR_CONFIG_VERSION,
    val items: List<EditorQuickBarItem> = defaultEditorQuickBarItems(),
    val showQuickBar: Boolean = true,
    val showFormatToolbar: Boolean = true,
    val contentWidth: EditorContentWidth = EditorContentWidth.COMFORTABLE,
    val primaryFunction: EditorQuickBarPrimaryFunction = EditorQuickBarPrimaryFunction.FORMAT_OPTIONS,
)

fun newEditorQuickBarItemId(): String = Uuid.random().toString()

/** Moves [itemId] one visible slot, skipping hidden desktop-only quick bar entries. */
internal fun moveEditorQuickBarItem(
    items: List<EditorQuickBarItem>,
    itemId: String,
    delta: Int,
): List<EditorQuickBarItem> {
    val visibleIndices =
        items
            .withIndex()
            .filterNot { (_, item) -> item.function == EditorQuickBarFunction.MOVE_CURSOR }
            .map { it.index }
    val visiblePosition = visibleIndices.indexOfFirst { items[it].id == itemId }
    if (visiblePosition < 0) return items
    val targetPosition = (visiblePosition + delta).coerceIn(0, visibleIndices.lastIndex)
    if (targetPosition == visiblePosition) return items
    val from = visibleIndices[visiblePosition]
    val to = visibleIndices[targetPosition]
    return items.toMutableList().apply {
        val moved = removeAt(from)
        add(to, moved)
    }
}

internal const val MAX_EDITOR_QUICK_BAR_ITEMS: Int = 40
internal const val MAX_EDITOR_QUICK_BAR_TEXT_LENGTH: Int = 2_000
internal const val MAX_EDITOR_QUICK_BAR_TITLE_LENGTH: Int = 60
internal const val EDITOR_QUICK_BAR_CONFIG_VERSION: Int = 2

fun defaultEditorQuickBarItems(): List<EditorQuickBarItem> =
    listOf(
        quickBarText("default-dash", "——", cursorOffset = 2),
        quickBarText("default-indent", "　　", cursorOffset = 2),
        quickBarText("default-quotes", "“”", cursorOffset = 1),
        quickBarText("default-corner-quotes", "「」", cursorOffset = 1),
        quickBarText("default-parens", "（）", cursorOffset = 1),
        quickBarFunction("default-copy", EditorQuickBarFunction.COPY),
        quickBarFunction("default-scroll-top", EditorQuickBarFunction.SCROLL_TOP),
        quickBarFunction("default-scroll-bottom", EditorQuickBarFunction.SCROLL_BOTTOM),
        quickBarFunction("default-undo", EditorQuickBarFunction.UNDO),
        quickBarFunction("default-redo", EditorQuickBarFunction.REDO),
        quickBarFunction("default-paste", EditorQuickBarFunction.PASTE),
        quickBarFunction("default-move-cursor", EditorQuickBarFunction.MOVE_CURSOR, iconOnly = true),
    )

fun defaultEditorQuickBarConfig(): EditorQuickBarConfig =
    EditorQuickBarConfig(
        showFormatToolbar = defaultFormatToolbarVisible(isImeDrivenEditorPlatform()),
    )

fun quickBarText(
    id: String,
    content: String,
    title: String = "",
    cursorOffset: Int = content.length,
    placeholderStart: Int? = null,
    placeholderEnd: Int? = null,
): EditorQuickBarItem =
    EditorQuickBarItem(
        id = id,
        kind = EditorQuickBarItemKind.TEXT,
        content = content,
        title = title,
        cursorOffset = cursorOffset,
        placeholderStart = placeholderStart,
        placeholderEnd = placeholderEnd,
    )

fun quickBarFunction(
    id: String,
    function: EditorQuickBarFunction,
    title: String = "",
    iconOnly: Boolean = false,
): EditorQuickBarItem =
    EditorQuickBarItem(
        id = id,
        kind = EditorQuickBarItemKind.FUNCTION,
        title = title,
        function = function,
        iconOnly = iconOnly,
    )

/**
 * Keeps valid items from a stored payload and repairs duplicate ids.
 *
 * Persisted preferences are a trust boundary: one malformed item must not discard the whole bar.
 */
fun normalizeEditorQuickBarConfig(config: EditorQuickBarConfig): EditorQuickBarConfig {
    val seenIds = mutableSetOf<String>()
    val items =
        buildList {
            for (raw in config.items) {
                if (size >= MAX_EDITOR_QUICK_BAR_ITEMS) break
                val item = normalizeEditorQuickBarItem(raw) ?: continue
                val id =
                    if (item.id.isNotBlank() && seenIds.add(item.id)) {
                        item.id
                    } else {
                        val repaired = newEditorQuickBarItemId()
                        seenIds += repaired
                        repaired
                    }
                add(item.copy(id = id))
            }
        }
    return EditorQuickBarConfig(
        version = EDITOR_QUICK_BAR_CONFIG_VERSION,
        items = migrateLegacyPasteItem(config.version, items),
        showQuickBar = config.showQuickBar,
        showFormatToolbar = config.showFormatToolbar,
        contentWidth = config.contentWidth,
        primaryFunction = config.primaryFunction,
    )
}

private fun migrateLegacyPasteItem(
    version: Int,
    items: List<EditorQuickBarItem>,
): List<EditorQuickBarItem> {
    if (version >= EDITOR_QUICK_BAR_CONFIG_VERSION) return items
    if (items.size >= MAX_EDITOR_QUICK_BAR_ITEMS) return items
    if (items.any { it.function == EditorQuickBarFunction.PASTE }) return items
    val anchorIndex =
        items.indexOfFirst { it.id == "default-redo" }.takeIf { it >= 0 }
            ?: items.indexOfFirst { it.id == "default-copy" }
    if (anchorIndex < 0) return items
    val pasteId =
        if (items.any { it.id == "default-paste" }) newEditorQuickBarItemId() else "default-paste"
    return items.toMutableList().apply {
        add(anchorIndex + 1, quickBarFunction(pasteId, EditorQuickBarFunction.PASTE))
    }
}

private fun normalizeEditorQuickBarItem(item: EditorQuickBarItem): EditorQuickBarItem? {
    val title = item.title.take(MAX_EDITOR_QUICK_BAR_TITLE_LENGTH)
    return when (item.kind) {
        EditorQuickBarItemKind.TEXT -> {
            val content = item.content.take(MAX_EDITOR_QUICK_BAR_TEXT_LENGTH)
            if (content.isEmpty()) return null
            val start = item.placeholderStart?.coerceIn(0, content.length)
            val end = item.placeholderEnd?.coerceIn(0, content.length)
            val hasPlaceholder = start != null && end != null && start < end
            item.copy(
                content = content,
                title = title,
                function = null,
                cursorOffset =
                    if (hasPlaceholder) start else item.cursorOffset.coerceIn(0, content.length),
                placeholderStart = if (hasPlaceholder) start else null,
                placeholderEnd = if (hasPlaceholder) end else null,
                iconOnly = false,
            )
        }

        EditorQuickBarItemKind.FUNCTION -> {
            val function = item.function ?: return null
            item.copy(
                content = "",
                title = title,
                function = function,
                cursorOffset = 0,
                placeholderStart = null,
                placeholderEnd = null,
            )
        }
    }
}
