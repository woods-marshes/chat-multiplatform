package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
enum class EditorQuickBarItemKind {
    TEXT,
    FUNCTION,
}

@Serializable
enum class EditorQuickBarFunction(
    val label: String,
) {
    @SerialName("undo")
    UNDO("撤销"),

    @SerialName("redo")
    REDO("重做"),

    @SerialName("cursor_left")
    CURSOR_LEFT("光标左移"),

    @SerialName("cursor_right")
    CURSOR_RIGHT("光标右移"),

    @SerialName("indent_list")
    INDENT_LIST("增加列表缩进"),

    @SerialName("outdent_list")
    OUTDENT_LIST("减少列表缩进"),

    @SerialName("scroll_top")
    SCROLL_TOP("滚动到顶部"),

    @SerialName("scroll_bottom")
    SCROLL_BOTTOM("滚动到底部"),

    @SerialName("copy")
    COPY("复制"),

    @SerialName("paste")
    PASTE("粘贴"),

    @SerialName("bold")
    BOLD("加粗"),

    @SerialName("italic")
    ITALIC("斜体"),

    @SerialName("underline")
    UNDERLINE("下划线"),

    @SerialName("strike")
    STRIKE("删除线"),

    @SerialName("inline_code")
    INLINE_CODE("行内代码"),

    @SerialName("highlight")
    HIGHLIGHT("高亮"),

    @SerialName("bullet_list")
    BULLET_LIST("无序列表"),

    @SerialName("ordered_list")
    ORDERED_LIST("有序列表"),

    @SerialName("task_list")
    TASK_LIST("任务列表"),

    @SerialName("blockquote")
    BLOCKQUOTE("引用"),

    @SerialName("code_block")
    CODE_BLOCK("代码块"),

    @SerialName("paragraph")
    PARAGRAPH("正文"),

    @SerialName("heading_1")
    HEADING_1("标题 1"),

    @SerialName("heading_2")
    HEADING_2("标题 2"),

    @SerialName("heading_3")
    HEADING_3("标题 3"),
    ;

    val requiresWritableEditor: Boolean
        get() =
            this != COPY &&
                this != SCROLL_TOP &&
                this != SCROLL_BOTTOM &&
                this != CURSOR_LEFT &&
                this != CURSOR_RIGHT
}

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
    val displayTitle: String
        get() =
            title.ifBlank {
                when (kind) {
                    EditorQuickBarItemKind.TEXT -> {
                        content
                            .lineSequence()
                            .firstOrNull()
                            .orEmpty()
                            .trim()
                    }

                    EditorQuickBarItemKind.FUNCTION -> {
                        function?.label.orEmpty()
                    }
                }
            }
}

@Serializable
enum class EditorContentWidth(
    val label: String,
) {
    @SerialName("comfortable")
    COMFORTABLE("舒适"),

    @SerialName("wide")
    WIDE("宽屏"),

    @SerialName("full")
    FULL("铺满"),
    ;

    fun next(): EditorContentWidth = entries[(ordinal + 1) % entries.size]
}

@Serializable
data class EditorQuickBarConfig(
    val version: Int = 1,
    val items: List<EditorQuickBarItem> = defaultEditorQuickBarItems(),
    val showQuickBar: Boolean = true,
    val showFormatToolbar: Boolean = true,
    val contentWidth: EditorContentWidth = EditorContentWidth.COMFORTABLE,
)

fun newEditorQuickBarItemId(): String = Uuid.random().toString()

internal const val MAX_EDITOR_QUICK_BAR_ITEMS: Int = 40
internal const val MAX_EDITOR_QUICK_BAR_TEXT_LENGTH: Int = 2_000
internal const val MAX_EDITOR_QUICK_BAR_TITLE_LENGTH: Int = 60

fun defaultEditorQuickBarItems(): List<EditorQuickBarItem> =
    listOf(
        quickBarText("default-dash", "——", "破折号", cursorOffset = 2),
        quickBarText("default-indent", "　　", "段首缩进", cursorOffset = 2),
        quickBarText("default-quotes", "“”", "双引号", cursorOffset = 1),
        quickBarText("default-corner-quotes", "「」", "直角引号", cursorOffset = 1),
        quickBarText("default-parens", "（）", "圆括号", cursorOffset = 1),
        quickBarFunction("default-copy", EditorQuickBarFunction.COPY, "复制"),
        quickBarFunction("default-scroll-top", EditorQuickBarFunction.SCROLL_TOP, "顶部"),
        quickBarFunction("default-scroll-bottom", EditorQuickBarFunction.SCROLL_BOTTOM, "底部"),
        quickBarFunction("default-undo", EditorQuickBarFunction.UNDO, "撤销"),
        quickBarFunction("default-redo", EditorQuickBarFunction.REDO, "重做"),
    )

fun defaultEditorQuickBarConfig(): EditorQuickBarConfig = EditorQuickBarConfig()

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
        version = 1,
        items = items,
        showQuickBar = config.showQuickBar,
        showFormatToolbar = config.showFormatToolbar,
        contentWidth = config.contentWidth,
    )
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
