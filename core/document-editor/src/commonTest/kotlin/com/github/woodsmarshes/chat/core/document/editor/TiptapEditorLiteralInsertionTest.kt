package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TiptapEditorLiteralInsertionTest {
    @Test
    fun literalInsertionSkipsInputRulesAndPlacesCaretAtOffset() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p", content = listOf(TiptapText("Hello world"))),
                    ),
                ),
            )
        state.setSelection(5, 5)

        state.insertLiteralText("“”", caretOffset = 1)

        assertEquals("Hello“” world", state.text)
        assertEquals(EditorSelection(6, 6), state.selection)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
        state.undo()
        assertEquals("Hello world", state.text)
    }

    @Test
    fun multilineLiteralInsertionReplacesSelectionAsOneUndoGroup() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p", content = listOf(TiptapText("# not a heading"))),
                    ),
                ),
            )
        state.setSelection(2, 16)

        state.insertLiteralText("a\nb", caretOffset = 2)

        assertEquals("# a\nb", state.text)
        assertEquals(EditorSelection(4, 4), state.selection)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks.first())
        assertEquals(2, state.tiptapDocument.blocks.size)
        state.undo()
        assertEquals("# not a heading", state.text)
    }

    @Test
    fun headingLikeLiteralTextDoesNotBecomeAHeading() {
        val state = TiptapEditorState(TiptapDocument(listOf(TiptapParagraph(blockId = "p"))))
        state.insertLiteralText("# plain text")
        assertEquals("# plain text", state.text)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
    }
}
