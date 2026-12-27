package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorQuickBarModelsTest {
    @Test
    fun defaultConfigHasTenUniqueUsableItems() {
        val items = defaultEditorQuickBarConfig().items
        assertEquals(10, items.size)
        assertEquals(10, items.map { it.id }.distinct().size)
        assertTrue(items.all { it.displayTitle.isNotBlank() })
        assertEquals(
            listOf("Alt+1", "Alt+2", "Alt+3", "Alt+4", "Alt+5", "Alt+6", "Alt+7", "Alt+8", "Alt+9", "Alt+0"),
            items.indices.map { index -> quickBarShortcutLabel(index) },
        )
    }

    @Test
    fun defaultConfigShowsBothToolbars() {
        val config = defaultEditorQuickBarConfig()
        assertTrue(config.showQuickBar)
        assertTrue(config.showFormatToolbar)
        assertEquals(EditorContentWidth.COMFORTABLE, config.contentWidth)
    }

    @Test
    fun contentWidthCyclesThroughAllModes() {
        assertEquals(EditorContentWidth.WIDE, EditorContentWidth.COMFORTABLE.next())
        assertEquals(EditorContentWidth.FULL, EditorContentWidth.WIDE.next())
        assertEquals(EditorContentWidth.COMFORTABLE, EditorContentWidth.FULL.next())
    }

    @Test
    fun normalizePreservesToolbarVisibilityFlags() {
        val config =
            normalizeEditorQuickBarConfig(
                EditorQuickBarConfig(
                    items = listOf(quickBarText("a", "——", "破折号")),
                    showQuickBar = false,
                    showFormatToolbar = false,
                    contentWidth = EditorContentWidth.WIDE,
                ),
            )
        assertEquals(false, config.showQuickBar)
        assertEquals(false, config.showFormatToolbar)
        assertEquals(EditorContentWidth.WIDE, config.contentWidth)
    }

    @Test
    fun normalizeDropsMalformedItemsAndRepairsDuplicateIds() {
        val valid = quickBarText("dup", "——", "破折号", cursorOffset = 2)
        val duplicate = quickBarText("dup", "“”", "双引号", cursorOffset = 1)
        val emptyText = quickBarText("empty", "", "空")
        val missingFunction = EditorQuickBarItem(id = "fn", kind = EditorQuickBarItemKind.FUNCTION)
        val function = quickBarFunction("fn-ok", EditorQuickBarFunction.UNDO, "撤销", iconOnly = true)
        val config =
            normalizeEditorQuickBarConfig(
                EditorQuickBarConfig(
                    items = listOf(valid, duplicate, emptyText, missingFunction, function),
                ),
            )
        assertEquals(3, config.items.size)
        assertEquals(valid.id, config.items[0].id)
        assertTrue(config.items[1].id != duplicate.id && config.items[1].id.isNotBlank())
        assertTrue(config.items[2].iconOnly)
        assertEquals(EditorQuickBarFunction.UNDO, config.items[2].function)
    }

    @Test
    fun normalizeRepairsPlaceholderAndCursorRanges() {
        val item =
            EditorQuickBarItem(
                id = "text",
                kind = EditorQuickBarItemKind.TEXT,
                content = "【占位】",
                title = "标题".repeat(40),
                cursorOffset = 99,
                placeholderStart = 9,
                placeholderEnd = 12,
                iconOnly = true,
            )
        val normalized = normalizeEditorQuickBarConfig(EditorQuickBarConfig(items = listOf(item))).items.single()
        assertNull(normalized.placeholderStart)
        assertNull(normalized.placeholderEnd)
        assertEquals(normalized.content.length, normalized.cursorOffset)
        assertEquals(MAX_EDITOR_QUICK_BAR_TITLE_LENGTH, normalized.title.length)
        assertEquals(false, normalized.iconOnly)

        val placeholder =
            EditorQuickBarItem(
                id = "placeholder",
                content = "【占位】",
                placeholderStart = 1,
                placeholderEnd = 3,
            )
        val kept = normalizeEditorQuickBarConfig(EditorQuickBarConfig(items = listOf(placeholder))).items.single()
        assertEquals(1, kept.placeholderStart)
        assertEquals(3, kept.placeholderEnd)
    }

    @Test
    fun normalizeCapsItemCount() {
        val items =
            (0 until MAX_EDITOR_QUICK_BAR_ITEMS + 5).map { index ->
                quickBarText("id-$index", "x", "item $index")
            }
        val normalized = normalizeEditorQuickBarConfig(EditorQuickBarConfig(items = items))
        assertEquals(MAX_EDITOR_QUICK_BAR_ITEMS, normalized.items.size)
        assertEquals("id-0", normalized.items.first().id)
        assertEquals("id-39", normalized.items.last().id)
    }

    @Test
    fun displayTitleFallsBackToContentOrFunctionLabel() {
        assertEquals("破折号", quickBarText("a", "——", "破折号").displayTitle)
        assertEquals("第一行", quickBarText("b", "第一行\n第二行").displayTitle)
        val function = EditorQuickBarItem(id = "c", kind = EditorQuickBarItemKind.FUNCTION, function = EditorQuickBarFunction.REDO)
        assertEquals("重做", function.displayTitle)
        assertNotNull(function.function)
    }
}
