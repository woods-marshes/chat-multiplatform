package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TiptapEditorPreviewTest {
    @Test
    fun previewEditsDoNotEmitOrRecordHistoryUntilCommitted() {
        val clock = TestClock()
        val state = TiptapEditorState(testDocument(testParagraph("abc", blockId = "p")), testConfig(clock = clock))
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        state.setSelection(EditorSelection(3, 3))
        transactions.clear()

        state.beginPreview()
        assertTrue(state.hasPreview)
        state.setSelection(EditorSelection(1, 3))
        state.insertText("X")
        state.insertText("Y")
        assertEquals("aXY", state.text)
        assertTrue(transactions.isEmpty(), "Preview must not emit transactions")
        assertFalse(state.canUndo)

        val committed = state.commitPreview(EditorTrigger.TEXT_INPUT, "ime")
        assertTrue(committed)
        assertFalse(state.hasPreview)
        assertEquals(1, transactions.size)
        val transaction = transactions.single()
        assertEquals("ime", transaction.label)
        assertEquals("abc", transaction.before.document.text)
        assertEquals("aXY", transaction.after.document.text)
        assertTrue(transaction.documentChanged)
        assertTrue(state.canUndo)

        assertTrue(state.undo())
        assertEquals("abc", state.text)
        assertTrue(state.redo())
        assertEquals("aXY", state.text)
    }

    @Test
    fun cancelPreviewRestoresSnapshotWithoutHistoryOrTransactions() {
        val state = TiptapEditorState(testDocument(testParagraph("hi", blockId = "p")), testConfig())
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        state.setSelection(EditorSelection(2, 2))
        transactions.clear()

        state.beginPreview()
        state.insertText(" there")
        assertEquals("hi there", state.text)
        assertTrue(state.cancelPreview())
        assertFalse(state.hasPreview)
        assertEquals("hi", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)
        assertTrue(transactions.isEmpty())
        assertFalse(state.canUndo)
    }

    @Test
    fun previewThatRestoresOriginalDocumentEmitsNothing() {
        val state = TiptapEditorState(testDocument(testParagraph("hello", blockId = "p")), testConfig())
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        state.setSelection(EditorSelection(5, 5))
        transactions.clear()

        state.beginPreview()
        state.insertText("ni")
        state.setSelection(EditorSelection(5, 7))
        state.deleteSelection()
        assertFalse(state.commitPreview(EditorTrigger.TEXT_INPUT))
        assertEquals("hello", state.text)
        assertTrue(transactions.isEmpty())
        assertFalse(state.canUndo)
    }

    @Test
    fun consecutiveTypingPreviewsCoalesceForUndo() {
        val clock = TestClock()
        val state = TiptapEditorState(testDocument(testParagraph("", blockId = "p")), testConfig(clock = clock))
        state.setSelection(EditorSelection(0, 0))

        state.beginPreview()
        state.insertText("a")
        state.commitPreview(EditorTrigger.TEXT_INPUT)
        clock.advanceBy(50)

        state.beginPreview()
        state.insertText("b")
        state.commitPreview(EditorTrigger.TEXT_INPUT)
        clock.advanceBy(50)

        state.beginPreview()
        state.insertText("c")
        state.commitPreview(EditorTrigger.TEXT_INPUT)
        assertEquals("abc", state.text)

        assertTrue(state.undo())
        assertEquals("", state.text)
        assertFalse(state.canUndo)
    }

    @Test
    fun previewBlocksHistoryOperations() {
        val state = TiptapEditorState(testDocument(testParagraph("x", blockId = "p")), testConfig())
        state.beginPreview()
        assertFailsWith<TiptapEditorException> { state.undo() }
        assertFailsWith<TiptapEditorException> { state.redo() }
        state.cancelPreview()
        assertFalse(state.hasPreview)
    }
}
