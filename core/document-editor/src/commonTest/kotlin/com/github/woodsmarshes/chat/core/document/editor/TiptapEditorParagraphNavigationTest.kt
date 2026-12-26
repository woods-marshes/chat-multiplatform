package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TiptapEditorParagraphNavigationTest {
    @Test
    fun movesBetweenParagraphBoundariesAcrossBlocksAndKeepsSelectionOnly() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("aaa", blockId = "p1"),
                    testParagraph("bbb", blockId = "p2"),
                    testParagraph("ccc", blockId = "p3"),
                ),
                testConfig(),
            )
        assertEquals("aaa\nbbb\nccc", state.text)

        state.setSelection(5, 5)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(4, 4), state.selection)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), state.selection)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), state.selection)

        state.setSelection(5, 5)
        state.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(7, 7), state.selection)
        state.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(11, 11), state.selection)
        state.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(11, 11), state.selection)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)

        // An offset on a separator belongs to the preceding paragraph.
        state.setSelection(3, 3)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), state.selection)
        state.setSelection(3, 3)
        state.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(7, 7), state.selection)

        // Moving after typing seals coalescing but never creates a history entry.
        state.setSelection(11, 11)
        state.insertText("!")
        assertTrue(state.canUndo)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(8, 8), state.selection)
        assertTrue(state.undo())
        assertEquals("aaa\nbbb\nccc", state.text)
        assertFalse(state.canUndo)
    }

    @Test
    fun navigatesEmptyParagraphsAndExtendsSelectionFromSelectionStart() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("a", blockId = "p1"),
                    testParagraph("", blockId = "p2"),
                    testParagraph("c", blockId = "p3"),
                ),
                testConfig(),
            )
        assertEquals("a\n\nc", state.text)

        state.setSelection(1, 1)
        state.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(2, 2), state.selection)
        state.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(4, 4), state.selection)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(3, 3), state.selection)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(2, 2), state.selection)
        state.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), state.selection)

        state.setSelection(EditorSelection(anchor = 3, focus = 1))
        state.moveToAdjacentParagraph(up = true, extendSelection = true)
        assertEquals(EditorSelection(anchor = 1, focus = 0), state.selection)

        state.setSelection(EditorSelection(anchor = 1, focus = 1))
        state.moveToAdjacentParagraph(up = false, extendSelection = true)
        assertEquals(EditorSelection(anchor = 1, focus = 2), state.selection)
        state.moveToAdjacentParagraph(up = false, extendSelection = true)
        assertEquals(EditorSelection(anchor = 1, focus = 4), state.selection)
        assertFalse(state.canUndo)

        val blank = TiptapEditorState(testDocument(testParagraph("", blockId = "blank")), testConfig())
        blank.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), blank.selection)
        blank.moveToAdjacentParagraph(up = false, extendSelection = true)
        assertEquals(EditorSelection(0, 0), blank.selection)
    }

    @Test
    fun treatsHardBreaksAndCodeBlockNewlinesAsParagraphSeparators() {
        val code =
            TiptapEditorState(
                testDocument(TiptapCodeBlock(blockId = "code", language = "kotlin", text = "ab\ncd\nef")),
                testConfig(),
            )
        assertEquals("ab\ncd\nef", code.text)
        code.setSelection(4, 4)
        code.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(3, 3), code.selection)
        code.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), code.selection)
        code.setSelection(4, 4)
        code.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(5, 5), code.selection)
        code.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(8, 8), code.selection)

        val hardBreak =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("ab"),
                                TiptapHardBreak(),
                                TiptapText("cd"),
                            ),
                    ),
                ),
                testConfig(),
            )
        assertEquals("ab\ncd", hardBreak.text)
        hardBreak.setSelection(1, 1)
        hardBreak.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(2, 2), hardBreak.selection)
        hardBreak.moveToAdjacentParagraph(up = false)
        assertEquals(EditorSelection(5, 5), hardBreak.selection)
        hardBreak.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(3, 3), hardBreak.selection)
        hardBreak.moveToAdjacentParagraph(up = true)
        assertEquals(EditorSelection(0, 0), hardBreak.selection)
        assertFalse(hardBreak.canUndo)
    }

    @Test
    fun listItemIndentAndOutdentPredicatesFollowSelectedItems() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("one", blockId = "p1"))),
                                TiptapListItem(listOf(testParagraph("two", blockId = "p2"))),
                            ),
                    ),
                    testParagraph("plain", blockId = "p3"),
                ),
                testConfig(),
            )

        state.setSelection(1, 1)
        assertFalse(state.canIndentListItem())
        assertTrue(state.canOutdentListItem())

        state.setSelection(5, 5)
        assertTrue(state.canIndentListItem())
        assertTrue(state.canOutdentListItem())

        state.setSelection(9, 9)
        assertFalse(state.canIndentListItem())
        assertFalse(state.canOutdentListItem())

        state.setSelection(1, 5)
        assertFalse(state.canIndentListItem())
        assertTrue(state.canOutdentListItem())

        state.setSelection(1, 9)
        assertFalse(state.canIndentListItem())
        assertFalse(state.canOutdentListItem())

        val taskState =
            TiptapEditorState(
                testDocument(
                    TiptapTaskList(
                        blockId = "tasks",
                        items =
                            listOf(
                                TiptapTaskItem(checked = false, content = listOf(testParagraph("first", blockId = "t1"))),
                                TiptapTaskItem(checked = true, content = listOf(testParagraph("second", blockId = "t2"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        taskState.setSelection(0, 0)
        assertFalse(taskState.canIndentListItem())
        assertTrue(taskState.canOutdentListItem())
        taskState.setSelection(6, 6)
        assertTrue(taskState.canIndentListItem())
        assertTrue(taskState.canOutdentListItem())
    }
}
