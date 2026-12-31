package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorQuickBarModelsTest {
    @Test
    fun defaultConfigHasTwelveUniqueUsableItems() {
        val items = defaultEditorQuickBarConfig().items
        assertEquals(12, items.size)
        assertEquals(12, items.map { it.id }.distinct().size)
        assertTrue(items.all { it.displayTitle(ZhStrings).isNotBlank() })
        assertTrue(items.all { it.semanticTitle(ZhStrings).isNotBlank() })
        assertEquals(
            listOf("Alt+1", "Alt+2", "Alt+3", "Alt+4", "Alt+5", "Alt+6", "Alt+7", "Alt+8", "Alt+9", "Alt+0"),
            items.take(10).indices.map { index -> quickBarShortcutLabel(index) },
        )
    }

    @Test
    fun defaultConfigShowsBothToolbarsAndFormatPrimaryFunction() {
        val config = defaultEditorQuickBarConfig()
        assertTrue(config.showQuickBar)
        assertTrue(config.showFormatToolbar)
        assertEquals(EditorContentWidth.COMFORTABLE, config.contentWidth)
        assertEquals(EditorQuickBarPrimaryFunction.FORMAT_OPTIONS, config.primaryFunction)
    }

    @Test
    fun defaultItemsIncludeMoveCursorWithoutRequiringWritableEditor() {
        val moveCursor = defaultEditorQuickBarItems().single { it.function == EditorQuickBarFunction.MOVE_CURSOR }
        assertTrue(moveCursor.iconOnly)
        assertEquals(ZhStrings.editorQuickBarMoveCursor, moveCursor.displayTitle(ZhStrings))
        assertEquals(ZhStrings.editorQuickBarMoveCursor, moveCursor.semanticTitle(ZhStrings))
        assertTrue(!EditorQuickBarFunction.MOVE_CURSOR.requiresWritableEditor)
        assertTrue(EditorQuickBarFunction.BOLD.requiresWritableEditor)
        assertEquals(ZhStrings.editorPrimaryFunctionFormatOptions, EditorQuickBarPrimaryFunction.FORMAT_OPTIONS.label(ZhStrings))
        assertEquals(ZhStrings.editorPrimaryFunctionToolPanel, EditorQuickBarPrimaryFunction.TOOL_PANEL.label(ZhStrings))
    }

    @Test
    fun normalizePreservesPrimaryFunction() {
        val config =
            normalizeEditorQuickBarConfig(
                EditorQuickBarConfig(
                    primaryFunction = EditorQuickBarPrimaryFunction.PROPOSALS,
                ),
            )
        assertEquals(EditorQuickBarPrimaryFunction.PROPOSALS, config.primaryFunction)
    }

    @Test
    fun contentWidthCyclesThroughAllModes() {
        assertEquals(EditorContentWidth.WIDE, EditorContentWidth.COMFORTABLE.next())
        assertEquals(EditorContentWidth.FULL, EditorContentWidth.WIDE.next())
        assertEquals(EditorContentWidth.COMFORTABLE, EditorContentWidth.FULL.next())
        assertEquals(ZhStrings.editorContentWidthComfortable, EditorContentWidth.COMFORTABLE.label(ZhStrings))
        assertEquals(ZhStrings.editorContentWidthWide, EditorContentWidth.WIDE.label(ZhStrings))
        assertEquals(ZhStrings.editorContentWidthFull, EditorContentWidth.FULL.label(ZhStrings))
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
    fun displayTitleUsesContentSymbolsAndSemanticTitleKeepsDescriptions() {
        assertEquals("——", quickBarText("default-dash", "——").displayTitle(ZhStrings))
        assertEquals(
            ZhStrings.editorQuickBarDefaultDash,
            quickBarText("default-dash", "——").semanticTitle(ZhStrings),
        )
        assertEquals("⇥", quickBarText("default-indent", "　　").displayTitle(ZhStrings))
        assertEquals("第一行", quickBarText("b", "第一行\n第二行").displayTitle(ZhStrings))
        assertEquals("第一行", quickBarText("b", "第一行\n第二行").semanticTitle(ZhStrings))
        assertEquals("⇥", quickBarText("spaces", "   ").displayTitle(ZhStrings))
        assertEquals("", quickBarText("empty", "").displayTitle(ZhStrings))
        val titled = quickBarText("titled", "——", "自定义标题")
        assertEquals("自定义标题", titled.displayTitle(ZhStrings))
        assertEquals("自定义标题", titled.semanticTitle(ZhStrings))
        val function = EditorQuickBarItem(id = "c", kind = EditorQuickBarItemKind.FUNCTION, function = EditorQuickBarFunction.REDO)
        assertEquals(ZhStrings.editorToolbarRedo, function.displayTitle(ZhStrings))
        assertEquals(ZhStrings.editorToolbarRedo, function.semanticTitle(ZhStrings))
        assertNotNull(function.function)
    }

    @Test
    fun defaultItemsShowSymbolsWithLocalizedSemanticLabelsWithoutChangingInsertedContent() {
        val items = defaultEditorQuickBarItems().associateBy { it.id }
        val expectedSymbols =
            listOf(
                "default-dash" to "——",
                "default-indent" to "⇥",
                "default-quotes" to "“”",
                "default-corner-quotes" to "「」",
                "default-parens" to "（）",
                "default-copy" to ZhStrings.copy,
                "default-scroll-top" to ZhStrings.editorQuickBarScrollTop,
                "default-scroll-bottom" to ZhStrings.editorQuickBarScrollBottom,
                "default-undo" to ZhStrings.editorToolbarUndo,
                "default-redo" to ZhStrings.editorToolbarRedo,
                "default-paste" to ZhStrings.editorQuickBarPaste,
            )
        expectedSymbols.forEach { (id, label) ->
            assertEquals(label, items.getValue(id).displayTitle(ZhStrings))
        }
        val expectedSemanticLabels =
            listOf(
                "default-dash" to ZhStrings.editorQuickBarDefaultDash,
                "default-indent" to ZhStrings.editorQuickBarDefaultIndent,
                "default-quotes" to ZhStrings.editorQuickBarDefaultQuotes,
                "default-corner-quotes" to ZhStrings.editorQuickBarDefaultCornerQuotes,
                "default-parens" to ZhStrings.editorQuickBarDefaultParens,
                "default-copy" to ZhStrings.copy,
                "default-scroll-top" to ZhStrings.editorQuickBarDefaultTop,
                "default-scroll-bottom" to ZhStrings.editorQuickBarDefaultBottom,
                "default-undo" to ZhStrings.editorToolbarUndo,
                "default-redo" to ZhStrings.editorToolbarRedo,
                "default-paste" to ZhStrings.editorQuickBarPaste,
            )
        expectedSemanticLabels.forEach { (id, label) ->
            assertEquals(label, items.getValue(id).semanticTitle(ZhStrings))
        }
        assertEquals("——", items.getValue("default-dash").content)
        assertEquals("　　", items.getValue("default-indent").content)
        assertEquals("“”", items.getValue("default-quotes").content)
        assertEquals("「」", items.getValue("default-corner-quotes").content)
        assertEquals("（）", items.getValue("default-parens").content)
    }

    @Test
    fun legacyDefaultConfigGainsPasteWithoutShiftingExistingShortcuts() {
        val legacyItems = defaultEditorQuickBarItems().filterNot { it.id == "default-paste" }
        val migrated = normalizeEditorQuickBarConfig(EditorQuickBarConfig(version = 1, items = legacyItems))
        assertEquals(EDITOR_QUICK_BAR_CONFIG_VERSION, migrated.version)
        val redoIndex = migrated.items.indexOfFirst { it.id == "default-redo" }
        assertEquals("default-paste", migrated.items[redoIndex + 1].id)
        assertEquals(EditorQuickBarFunction.PASTE, migrated.items[redoIndex + 1].function)
        assertEquals("default-move-cursor", migrated.items[redoIndex + 2].id)

        val saved = normalizeEditorQuickBarConfig(EditorQuickBarConfig(version = 2, items = legacyItems))
        assertTrue(saved.items.none { it.function == EditorQuickBarFunction.PASTE })
    }

    @Test
    fun moveEditorQuickBarItemSkipsHiddenMoveCursor() {
        val moveCursor =
            EditorQuickBarItem(id = "move", kind = EditorQuickBarItemKind.FUNCTION, function = EditorQuickBarFunction.MOVE_CURSOR)
        val a = quickBarText("a", "A")
        val b = quickBarText("b", "B")
        val c = quickBarText("c", "C")
        val items = listOf(a, moveCursor, b, c)

        val movedLeft = moveEditorQuickBarItem(items, b.id, -1)
        assertEquals(listOf(b.id, a.id, moveCursor.id, c.id), movedLeft.map { it.id })

        val movedRight = moveEditorQuickBarItem(items, a.id, 1)
        assertEquals(listOf(moveCursor.id, b.id, a.id, c.id), movedRight.map { it.id })

        assertEquals(items, moveEditorQuickBarItem(items, a.id, -1))
        assertEquals(items, moveEditorQuickBarItem(items, c.id, 1))
        assertEquals(items, moveEditorQuickBarItem(items, "missing", 1))
    }
}
