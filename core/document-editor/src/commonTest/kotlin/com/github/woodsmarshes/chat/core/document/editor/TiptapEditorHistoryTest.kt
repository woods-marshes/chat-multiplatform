package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TiptapEditorHistoryTest {
    @Test
    fun typingCoalescesWithinWindowAndSplitsAfterIdle() {
        val clock = TestClock(nowMs = 1_000L)
        val state =
            TiptapEditorState(
                testDocument(testParagraph(blockId = "p")),
                testConfig(clock = clock),
            )

        state.insertText("a")
        clock.advanceBy(100)
        state.insertText("b")
        clock.advanceBy(600)
        state.insertText("c")

        assertEquals("abc", state.text)
        assertTrue(state.undo())
        assertEquals("ab", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)
        assertTrue(state.undo())
        assertEquals("", state.text)
        assertEquals(EditorSelection(0, 0), state.selection)
        assertFalse(state.undo())

        assertTrue(state.redo())
        assertEquals("ab", state.text)
        assertTrue(state.redo())
        assertEquals("abc", state.text)
        assertFalse(state.redo())
    }

    @Test
    fun selectionJumpSealsCoalescingButIdenticalSelectionDoesNot() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph(blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.insertText("a")
        state.setSelection(1, 1)
        state.insertText("b")
        state.setSelection(0, 0)
        state.insertText("x")
        assertEquals("xab", state.text)

        assertTrue(state.undo())
        assertEquals("ab", state.text)
        assertEquals(EditorSelection(0, 0), state.selection)
        assertTrue(state.undo())
        assertEquals("", state.text)
    }

    @Test
    fun deletionCoalescesPerDirection() {
        val backwardState =
            TiptapEditorState(
                testDocument(testParagraph("abcd", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        backwardState.setSelection(4, 4)
        backwardState.deleteBackward()
        backwardState.deleteBackward()
        assertEquals("ab", backwardState.text)
        assertTrue(backwardState.undo())
        assertEquals("abcd", backwardState.text)
        assertEquals(EditorSelection(4, 4), backwardState.selection)

        val forwardState =
            TiptapEditorState(
                testDocument(testParagraph("abcd", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        forwardState.setSelection(0, 0)
        forwardState.deleteForward()
        forwardState.deleteForward()
        assertEquals("cd", forwardState.text)
        assertTrue(forwardState.undo())
        assertEquals("abcd", forwardState.text)
        assertEquals(EditorSelection(0, 0), forwardState.selection)

        // Alternating direction seals the previous group.
        val mixedState =
            TiptapEditorState(
                testDocument(testParagraph("abcd", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        mixedState.setSelection(2, 2)
        mixedState.deleteBackward()
        mixedState.deleteForward()
        assertEquals("ad", mixedState.text)
        assertTrue(mixedState.undo())
        assertEquals("acd", mixedState.text)
        assertTrue(mixedState.undo())
        assertEquals("abcd", mixedState.text)
    }

    @Test
    fun storedMarkChangesSealTypingAndUndoRestoresStagedMarks() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph(blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.insertText("a")
        state.toggleBold()
        assertEquals(listOf(TiptapMark.Bold), state.storedMarks)
        state.insertText("b")
        assertEquals("ab", state.text)

        assertTrue(state.undo())
        assertEquals("a", state.text)
        assertEquals(listOf(TiptapMark.Bold), state.storedMarks)
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)

        assertTrue(state.undo())
        assertEquals("", state.text)
        assertEquals(null, state.storedMarks)
        assertFalse(state.undo())
    }

    @Test
    fun transactionGroupsMultipleEditsIntoOneUndoAndOneNotification() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("a", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(1, 1)
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        val revisionBefore = state.revision

        state.transaction("batch") {
            insertText("x")
            insertText("y")
            insertLineBreak()
            insertText("z")
        }

        assertEquals("axy\nz", state.text)
        assertEquals(1, transactions.size)
        val transaction = transactions.single()
        assertEquals("batch", transaction.label)
        assertEquals(EditorTrigger.TRANSACTION, transaction.trigger)
        assertEquals(EditorOrigin.LOCAL, transaction.origin)
        assertTrue(transaction.documentChanged)
        assertEquals(revisionBefore + 1, transaction.revision)
        assertEquals("a", transaction.before.document.text)
        assertEquals("axy\nz", transaction.after.document.text)
        assertEquals(EditorSelection(1, 1), transaction.before.selection)
        assertEquals(EditorSelection(state.text.length, state.text.length), transaction.after.selection)

        assertTrue(state.undo())
        assertEquals("a", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)
        assertTrue(state.redo())
        assertEquals("axy\nz", state.text)
    }

    @Test
    fun failedTransactionRollsBackContentSelectionHistoryAndEvents() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("a", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(1, 1)
        var notifications = 0
        state.subscribe { notifications++ }
        val revisionBefore = state.revision

        assertFailsWith<IllegalStateException> {
            state.transaction {
                insertText("BAD")
                deleteBackward()
                error("boom")
            }
        }

        assertEquals("a", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)
        assertEquals(revisionBefore, state.revision)
        assertEquals(0, notifications)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)

        state.insertText("b")
        assertEquals("ab", state.text)
        assertTrue(state.canUndo)
    }

    @Test
    fun nestedTransactionsJoinOuterTransaction() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph(blockId = "p")),
                testConfig(clock = TestClock()),
            )
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }

        state.transaction("outer") {
            insertText("x")
            transaction("inner") {
                insertText("y")
            }
            insertLineBreak()
        }

        assertEquals("xy\n", state.text)
        assertEquals(1, transactions.size)
        assertEquals("outer", transactions.single().label)
        assertTrue(state.undo())
        assertEquals("", state.text)
        assertFalse(state.undo())
    }

    @Test
    fun historyLimitDropsOldestGroupsAndNewEditClearsRedo() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph(blockId = "p")),
                testConfig(historyLimit = 2, clock = TestClock()),
            )
        state.transaction { insertText("a") }
        state.transaction { insertText("b") }
        state.transaction { insertText("c") }
        assertEquals("abc", state.text)

        assertTrue(state.undo())
        assertEquals("ab", state.text)
        assertTrue(state.undo())
        assertEquals("a", state.text)
        assertFalse(state.undo())
        assertTrue(state.canRedo)

        assertTrue(state.redo())
        assertEquals("ab", state.text)
        state.insertText("d")
        assertEquals("abd", state.text)
        assertFalse(state.canRedo)
        assertTrue(state.canUndo)
    }

    @Test
    fun zeroHistoryLimitDisablesUndoButKeepsDocumentEdits() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph(blockId = "p")),
                testConfig(historyLimit = 0, clock = TestClock()),
            )
        state.insertText("a")
        state.setSelection(1, 1)
        state.insertText("b")
        assertEquals("ab", state.text)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        assertFalse(state.undo())
        assertFalse(state.redo())
    }

    @Test
    fun listenerReceivesOrderedTransactionsAndDisposeStopsDelivery() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("ab", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        val transactions = mutableListOf<TiptapEditorTransaction>()
        val subscription = state.subscribe { transactions += it }

        state.setSelection(0, 1)
        state.toggleBold()
        state.insertText("X")
        state.undo()
        state.redo()

        assertEquals(5, transactions.size)
        assertEquals(EditorTrigger.SELECTION, transactions[0].trigger)
        assertFalse(transactions[0].documentChanged)
        assertEquals(EditorOrigin.LOCAL, transactions[0].origin)
        assertEquals(EditorTrigger.FORMAT, transactions[1].trigger)
        assertTrue(transactions[1].documentChanged)
        assertEquals(EditorTrigger.TEXT_INPUT, transactions[2].trigger)
        assertEquals(EditorOrigin.UNDO, transactions[3].origin)
        assertEquals(EditorTrigger.HISTORY, transactions[3].trigger)
        assertEquals(EditorOrigin.REDO, transactions[4].origin)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), transactions.map { it.revision })
        assertTrue(transactions.zipWithNext().all { (first, second) -> second.before.revision == first.after.revision })

        subscription.dispose()
        state.setSelection(0, 0)
        state.insertText("Z")
        assertEquals(5, transactions.size)
    }

    @Test
    fun remoteReplacementPreservesUndoClearsRedoAndClampsSelection() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("local", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        state.setSelection(5, 5)
        state.insertText("!")
        state.transaction { insertText("?") }
        assertEquals("local!?", state.text)
        assertTrue(state.undo())
        assertEquals("local!", state.text)
        assertTrue(state.canUndo)
        assertTrue(state.canRedo)

        state.replaceDocument(
            document = testDocument(testParagraph("remote", blockId = "remote-p")),
            selection = EditorSelection(4, 4),
            origin = EditorOrigin.REMOTE,
            recordHistory = false,
        )

        assertEquals("remote", state.text)
        assertEquals(EditorSelection(4, 4), state.selection)
        assertTrue(transactions.last().documentChanged)
        assertEquals(EditorOrigin.REMOTE, transactions.last().origin)
        assertEquals(EditorTrigger.REMOTE, transactions.last().trigger)
        assertFalse(state.canRedo)
        assertTrue(state.canUndo)
        assertTrue(state.undo())
        assertEquals("local", state.text)
        assertEquals(EditorSelection(5, 5), state.selection)

        // Selection is preserved and clamped when the caller does not pass one.
        val second =
            TiptapEditorState(
                testDocument(testParagraph("abcdef", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        second.setSelection(5, 5)
        second.replaceDocument(
            document = testDocument(testParagraph("xy", blockId = "xy")),
            selection = null,
        )
        assertEquals("xy", second.text)
        assertEquals(EditorSelection(2, 2), second.selection)
        assertEquals(null, second.storedMarks)
    }

    @Test
    fun remoteReplacementCanBeRecordedAsUndoGroup() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("one", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(3, 3)
        state.insertText("x")
        assertEquals("onex", state.text)

        state.replaceDocument(
            document = testDocument(testParagraph("remote", blockId = "r")),
            origin = EditorOrigin.REMOTE,
            recordHistory = true,
        )
        assertEquals("remote", state.text)
        assertTrue(state.undo())
        assertEquals("onex", state.text)
        assertTrue(state.redo())
        assertEquals("remote", state.text)
    }

    @Test
    fun loadClearsHistoryAndAssignsMissingBlockIds() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("a", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(1, 1)
        state.insertText("b")
        assertTrue(state.canUndo)
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        val revisionBefore = state.revision

        state.load(
            document = testDocument(testParagraph("fresh")),
            selection = EditorSelection(99, 99),
        )

        assertEquals("fresh", state.text)
        assertEquals(EditorSelection(5, 5), state.selection)
        assertFalse(state.canUndo)
        assertFalse(state.canRedo)
        assertEquals(revisionBefore + 1, state.revision)
        val transaction = transactions.single()
        assertEquals(EditorOrigin.PROGRAMMATIC, transaction.origin)
        assertEquals(EditorTrigger.REPLACE, transaction.trigger)
        assertTrue(transaction.documentChanged)
        val blockId =
            state.document.lines
                .single()
                .blockId
        assertNotNull(blockId)
        assertTrue(blockId.isNotBlank())
    }

    @Test
    fun selectionChangesNeverCreateUndoEntries() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("abc", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(0, 3)
        state.moveCursor(EditorMovement.LEFT)
        state.selectAll()
        assertEquals(EditorSelection(0, 3), state.selection)
        assertFalse(state.canUndo)
        assertFalse(state.undo())

        val source = state.tiptapDocument
        assertEquals(listOf(TiptapParagraph("p", null, listOf(TiptapText("abc")))), source.blocks)
    }

    @Test
    fun historyCoalescesTypingOnlyWhenAddedLengthMatchesCaretDelta() {
        fun snapshot(
            text: String,
            caret: Int,
        ): TiptapEditorSnapshot {
            val document =
                TiptapEditorDocument.fromBlocks(
                    testDocument(testParagraph(text, blockId = "p")).blocks,
                )
            return TiptapEditorSnapshot(
                document = document,
                selection = EditorSelection(caret, caret),
                storedMarks = null,
                revision = 0L,
            )
        }

        val history = EditorHistory(limit = 10, coalesceWindowMs = 500L)
        val empty = snapshot("", 0)
        val a = snapshot("a", 1)
        val ab = snapshot("ab", 2)

        history.record(empty, a, EditorHistoryContext.Typing(0, 1, addedLength = 1), nowMs = 0)
        history.record(a, ab, EditorHistoryContext.Typing(1, 2, addedLength = 1), nowMs = 50)
        assertEquals("", history.undo()?.document?.text)
        assertEquals("ab", history.redo()?.document?.text)

        history.clear()
        history.record(empty, a, EditorHistoryContext.Typing(0, 1, addedLength = 1), nowMs = 0)
        history.record(a, ab, EditorHistoryContext.Typing(1, 2, addedLength = 2), nowMs = 50)
        assertEquals("a", history.undo()?.document?.text)
        assertEquals("", history.undo()?.document?.text)

        val abZero = snapshot("ab", 1)
        val abc = snapshot("abc", 2)
        history.clear()
        history.record(empty, a, EditorHistoryContext.Typing(0, 1, addedLength = 1), nowMs = 0)
        history.record(a, abZero, EditorHistoryContext.Typing(1, 1, addedLength = 0), nowMs = 50)
        history.record(abZero, abc, EditorHistoryContext.Typing(1, 2, addedLength = 1), nowMs = 100)
        assertEquals("ab", history.undo()?.document?.text)
        assertEquals("a", history.undo()?.document?.text)
        assertEquals("", history.undo()?.document?.text)
    }

    @Test
    fun previewSameLengthReplacementStartsNewUndoGroup() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("abc", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(3, 3)
        state.insertText("d")
        assertEquals("abcd", state.text)

        state.beginPreview()
        state.setSelection(0, 4)
        state.insertText("wxyz")
        assertTrue(state.commitPreview(EditorTrigger.TEXT_INPUT))
        assertEquals("wxyz", state.text)
        assertEquals(EditorSelection(4, 4), state.selection)

        assertTrue(state.undo())
        assertEquals("abcd", state.text)
        assertTrue(state.undo())
        assertEquals("abc", state.text)
        assertFalse(state.undo())
    }

    @Test
    fun selectionJumpSealsTypingWithoutCreatingUndoEntries() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("abcd", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(0, 0)
        state.insertText("X")
        state.setSelection(5, 5)
        state.insertText("Y")
        assertEquals("XabcdY", state.text)

        assertTrue(state.undo())
        assertEquals("Xabcd", state.text)
        assertEquals(EditorSelection(5, 5), state.selection)
        assertTrue(state.undo())
        assertEquals("abcd", state.text)
        assertEquals(EditorSelection(0, 0), state.selection)
        assertFalse(state.undo())
        assertTrue(state.canRedo)
    }

    @Test
    fun groupRecordsMultipleEditsAsOneUndoEntryAndRedoRestoresThem() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("start", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(5, 5)
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        val revisionBefore = state.revision

        state.group("structural-batch") {
            insertText(" +")
            insertLineBreak()
            insertText("next")
        }

        assertEquals("start +\nnext", state.text)
        assertEquals(1, transactions.size)
        val transaction = transactions.single()
        assertEquals("structural-batch", transaction.label)
        assertEquals(EditorTrigger.TRANSACTION, transaction.trigger)
        assertEquals(revisionBefore + 1, transaction.revision)
        assertTrue(transaction.documentChanged)

        assertTrue(state.undo())
        assertEquals("start", state.text)
        assertFalse(state.canUndo)
        assertTrue(state.redo())
        assertEquals("start +\nnext", state.text)
        assertFalse(state.canRedo)
    }

    @Test
    fun groupRecordsMultipleStructuralCommandsAsOneUndoEntry() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("title", blockId = "p")),
                testConfig(clock = TestClock()),
            )
        state.setSelection(0, 5)

        state.group("heading-bold") {
            setHeading(2)
            toggleBold()
        }

        val heading = assertIs<TiptapHeading>(state.tiptapDocument.blocks.single())
        assertEquals(2, heading.level)
        assertEquals(listOf(TiptapMark.Bold), (heading.content.single() as TiptapText).marks)

        assertTrue(state.undo())
        val restored = assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
        assertEquals("title", restored.content.single().let { (it as TiptapText).text })
        assertTrue((restored.content.single() as TiptapText).marks.isEmpty())
        assertFalse(state.canUndo)
        assertTrue(state.redo())
        assertEquals(2, assertIs<TiptapHeading>(state.tiptapDocument.blocks.single()).level)
    }
}
