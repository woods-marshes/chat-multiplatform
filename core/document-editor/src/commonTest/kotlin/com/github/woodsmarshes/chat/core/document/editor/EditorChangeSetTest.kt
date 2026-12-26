package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EditorChangeSetTest {
    @Test
    fun reportsTextMarksFormatContextInsertAndSelectionNoOpChanges() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(content = listOf(TiptapText("Hello"))),
                    ),
                ),
            )
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }

        state.setSelection(5, 5)
        assertTrue(transactions.last().changeSet.isEmpty)

        state.insertText("!")
        val textChange =
            transactions
                .last()
                .changeSet.changes
                .filterIsInstance<EditorChange.TextChanged>()
                .single()
        assertEquals("", textChange.removedText)
        assertEquals("!", textChange.insertedText)
        assertEquals(5, textChange.start)
        assertEquals(5, textChange.endExclusive)

        // Simulate deleting "!" back and then test mark changes on the unchanged text.
        state.deleteBackward()
        state.setSelection(0, 5)
        state.toggleBold()
        val markChange =
            transactions
                .last()
                .changeSet.changes
                .filterIsInstance<EditorChange.MarksChanged>()
                .single()
        assertEquals(0, markChange.start)
        assertEquals(5, markChange.endExclusive)
        assertTrue(markChange.beforeMarks.isEmpty())
        assertEquals(listOf(TiptapMark.Bold), markChange.afterMarks)

        state.setSelection(0, 0)
        state.setHeading(1)
        assertTrue(
            transactions
                .last()
                .changeSet.changes
                .any { it is EditorChange.BlockFormatChanged },
        )

        state.setSelection(0, 0)
        state.toggleBulletList()
        assertTrue(
            transactions
                .last()
                .changeSet.changes
                .any { it is EditorChange.BlockContextChanged },
        )

        state.setSelection(0, 0)
        state.insertLineBreak()
        val inserted =
            transactions
                .last()
                .changeSet.changes
                .filterIsInstance<EditorChange.BlockInserted>()
                .single()
        assertTrue(inserted.block is TiptapParagraph)
        assertEquals(1, inserted.lineIndex)
    }

    @Test
    fun reportsRemovedBlocksAndOrderChanges() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(content = listOf(TiptapText("A"))),
                        TiptapParagraph(content = listOf(TiptapText("B"))),
                    ),
                ),
            )
        val transactions = mutableListOf<TiptapEditorTransaction>()
        state.subscribe { transactions += it }
        state.setSelection(1, 3)
        state.deleteSelection()
        val changes = transactions.last().changeSet.changes
        assertTrue(changes.any { it is EditorChange.BlockRemoved })
        assertEquals(1, changes.count { it is EditorChange.BlockRemoved })
    }
}
