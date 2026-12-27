package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.text.TextRange
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TiptapEditorBindingInputTest {
    private fun twoParagraphEngine(): TiptapEditorState =
        TiptapEditorState(
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Hello"))),
                    TiptapParagraph(blockId = "p2", content = listOf(TiptapText("World"))),
                ),
            ),
        )

    @Test
    fun protectedTrailingSpaceKeepsParagraphsAndUndoRestores() {
        val engine = twoParagraphEngine()
        val binding = TiptapEditorBinding(engine)
        binding.performCommand { setSelection(5, 5) }

        binding.state.edit {
            replace(5, 6, " ")
            selection = TextRange(6, 6)
            binding.applyUserInput(this)
        }

        assertEquals("Hello \nWorld", engine.text)
        assertEquals("Hello \nWorld", binding.state.text.toString())
        assertEquals(2, engine.document.lines.size)
        assertEquals(TextRange(6, 6), binding.state.selection)
        assertEquals(6, engine.selection.start)
        assertTrue(engine.hasPreview)

        binding.commitPendingPreview()
        assertEquals("Hello \nWorld", engine.text)
        assertEquals(2, engine.document.lines.size)

        binding.performCommand { undo() }
        assertEquals("Hello\nWorld", engine.text)
        assertEquals("Hello\nWorld", binding.state.text.toString())
        assertEquals(2, engine.document.lines.size)
        assertEquals(TextRange(5, 5), binding.state.selection)
    }

    @Test
    fun bareNewlineDeletionIsIgnoredWithoutOpeningPreview() {
        val engine = twoParagraphEngine()
        val binding = TiptapEditorBinding(engine)
        binding.performCommand { setSelection(6, 6) }

        binding.state.edit {
            replace(5, 6, "")
            selection = TextRange(5, 5)
            binding.applyUserInput(this)
        }

        assertEquals("Hello\nWorld", engine.text)
        assertEquals("Hello\nWorld", binding.state.text.toString())
        assertEquals(2, engine.document.lines.size)
        assertEquals(TextRange(5, 5), binding.state.selection)
        assertEquals(5, engine.selection.start)
        assertFalse(engine.hasPreview)
    }

    @Test
    fun imeCommitSteppingPastNewlineMaterializesSpaceInEngine() {
        val engine =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(blockId = "p1", content = listOf(TiptapText("abcd"))),
                        TiptapParagraph(blockId = "p2", content = listOf(TiptapText("ef"))),
                    ),
                ),
            )
        val binding = TiptapEditorBinding(engine)
        binding.performCommand { setSelection(4, 4) }

        binding.state.edit {
            replace(0, 4, "abc")
            selection = TextRange(4, 4)
            binding.applyUserInput(this)
        }

        assertEquals("abc \nef", engine.text)
        assertEquals("abc \nef", binding.state.text.toString())
        assertEquals(2, engine.document.lines.size)
        assertEquals(TextRange(4, 4), binding.state.selection)
        assertEquals(4, engine.selection.start)
    }

    @Test
    fun suppressedShortcutCharacterIsDroppedOnceAndNormalTypingStillWorks() {
        val engine = twoParagraphEngine()
        val binding = TiptapEditorBinding(engine)
        binding.performCommand { setSelection(5, 5) }

        binding.suppressNextTypedCharacter('1')
        binding.state.edit {
            replace(5, 5, "1")
            selection = TextRange(6, 6)
            binding.applyUserInput(this)
        }

        assertEquals("Hello\nWorld", engine.text)
        assertEquals("Hello\nWorld", binding.state.text.toString())
        assertEquals(TextRange(5, 5), binding.state.selection)
        assertFalse(engine.hasPreview)

        binding.state.edit {
            replace(5, 5, "1")
            selection = TextRange(6, 6)
            binding.applyUserInput(this)
        }

        assertEquals("Hello1\nWorld", engine.text)
        assertEquals("Hello1\nWorld", binding.state.text.toString())
        assertEquals(TextRange(6, 6), binding.state.selection)
    }

    @Test
    fun pairedDelimiterCompletionStillRunsThroughBufferReconcile() {
        val engine = TiptapEditorState(TiptapDocument.blank())
        val binding = TiptapEditorBinding(engine)

        binding.state.edit {
            replace(0, 0, "\"")
            selection = TextRange(1, 1)
            binding.applyUserInput(this)
        }

        assertEquals("\"\"", engine.text)
        assertEquals("\"\"", binding.state.text.toString())
        assertEquals(TextRange(1, 1), binding.state.selection)
        assertEquals(1, engine.selection.start)
        assertTrue(engine.hasPreview)
    }
}
