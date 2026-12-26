package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorInputPlanTest {
    private fun applyEdit(
        original: String,
        edit: EditorTextEdit,
    ): String = original.replaceRange(edit.start, edit.endExclusive, edit.replacement)

    @Test
    fun smallestEditSelectsRepeatedCharacterWindowByCaret() {
        assertEquals(
            EditorTextEdit(start = 1, endExclusive = 1, replacement = "a"),
            smallestEditorTextEdit("aa", "aaa", caret = 2),
        )
        assertEquals(
            EditorTextEdit(start = 2, endExclusive = 2, replacement = "a"),
            smallestEditorTextEdit("aa", "aaa", caret = 3),
        )
        assertEquals(
            EditorTextEdit(start = 0, endExclusive = 0, replacement = "a"),
            smallestEditorTextEdit("aa", "aaa", caret = 1),
        )
        assertEquals(
            EditorTextEdit(start = 1, endExclusive = 2, replacement = ""),
            smallestEditorTextEdit("aaa", "aa", caret = 1),
        )
        val deletion = assertNotNull(smallestEditorTextEdit("Hello\nWorld", "HelloWorld", caret = 5))
        assertEquals(EditorTextEdit(5, 6, ""), deletion)
        assertEquals("HelloWorld", applyEdit("Hello\nWorld", deletion))
        val replacement = assertNotNull(smallestEditorTextEdit("Hello\nWorld", "Hello World", caret = 6))
        assertEquals(EditorTextEdit(5, 6, " "), replacement)
        assertEquals("Hello World", applyEdit("Hello\nWorld", replacement))
    }

    @Test
    fun smallestEditReturnsNullForEqualContent() {
        assertNull(smallestEditorTextEdit("same", "same", caret = 2))
        assertNull(smallestEditorTextEdit("abc", StringBuilder("abc"), caret = 1))
    }

    @Test
    fun selectionOnlyChangeUpdatesClampedSelection() {
        val plan = planEditorInput("abc", "abc", TextRange(1, 1), TextRange(9, 1), rawReplacement = null)
        assertEquals("abc", plan.targetText)
        assertEquals(TextRange(3, 1), plan.targetSelection)
        assertTrue(plan.targetSelection.reversed)
        assertNull(plan.edit)
        assertFalse(plan.reverted)
    }

    @Test
    fun trailingSpaceReplacingNewlineKeepsParagraphSeparator() {
        val plan =
            planEditorInput(
                currentText = "Hello\nWorld",
                proposedText = "Hello World",
                originalSelection = TextRange(5, 5),
                proposedSelection = TextRange(6, 6),
                rawReplacement = " ",
            )
        assertEquals("Hello \nWorld", plan.targetText)
        assertEquals(TextRange(6, 6), plan.targetSelection)
        assertEquals(EditorTextEdit(5, 5, " "), plan.edit)
        assertFalse(plan.reverted)
        assertEquals("Hello \nWorld", applyEdit("Hello\nWorld", assertNotNull(plan.edit)))
    }

    @Test
    fun multiCharacterTrailingSpaceReplacementKeepsSeparator() {
        val plan =
            planEditorInput(
                currentText = "ab\ncd",
                proposedText = "abX cd",
                originalSelection = TextRange(2, 2),
                proposedSelection = TextRange(5, 5),
                rawReplacement = "X ",
            )
        assertEquals("abX \ncd", plan.targetText)
        assertEquals(TextRange(5, 5), plan.targetSelection)
        assertEquals(EditorTextEdit(2, 2, "X "), plan.edit)
        assertEquals("abX \ncd", applyEdit("ab\ncd", assertNotNull(plan.edit)))
    }

    @Test
    fun deletingBareNewlineIsReverted() {
        for (rawReplacement in listOf("", null)) {
            val plan =
                planEditorInput(
                    currentText = "Hello\nWorld",
                    proposedText = "HelloWorld",
                    originalSelection = TextRange(6, 6),
                    proposedSelection = TextRange(5, 5),
                    rawReplacement = rawReplacement,
                )
            assertEquals("Hello\nWorld", plan.targetText)
            assertEquals(TextRange(5, 5), plan.targetSelection)
            assertNull(plan.edit)
            assertTrue(plan.reverted)
        }
    }

    @Test
    fun revertedNewlineDeleteClampsProposedSelection() {
        val plan =
            planEditorInput(
                currentText = "Hello\nWorld",
                proposedText = "HelloWorld",
                originalSelection = TextRange(6, 6),
                proposedSelection = TextRange(99, 2),
                rawReplacement = "",
            )
        assertTrue(plan.reverted)
        assertEquals("Hello\nWorld", plan.targetText)
        assertEquals(TextRange(11, 2), plan.targetSelection)
    }

    @Test
    fun imeCommitSteppingPastNewlineMaterializesSpace() {
        val deletionPlan =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abc\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(4, 4),
                rawReplacement = "abc",
            )
        assertEquals("abc \nef", deletionPlan.targetText)
        assertEquals(TextRange(4, 4), deletionPlan.targetSelection)
        assertEquals(EditorTextEdit(3, 4, " "), deletionPlan.edit)
        assertEquals("abc \nef", applyEdit("abcd\nef", assertNotNull(deletionPlan.edit)))

        val replacementPlan =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abce\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(5, 5),
                rawReplacement = "abce",
            )
        assertEquals("abce \nef", replacementPlan.targetText)
        assertEquals(TextRange(5, 5), replacementPlan.targetSelection)
        assertEquals(EditorTextEdit(3, 4, "e "), replacementPlan.edit)
        assertEquals("abce \nef", applyEdit("abcd\nef", assertNotNull(replacementPlan.edit)))
    }

    @Test
    fun imeMaterializationRequiresNonEmptyReplacementWithoutNewline() {
        val pureDeletion =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abc\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(4, 4),
                rawReplacement = "",
            )
        assertEquals("abc\nef", pureDeletion.targetText)
        assertEquals(TextRange(4, 4), pureDeletion.targetSelection)
        assertEquals(EditorTextEdit(3, 4, ""), pureDeletion.edit)
        assertFalse(pureDeletion.reverted)

        val emptyRawOverride =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abce\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(5, 5),
                rawReplacement = "",
            )
        assertEquals("abce\nef", emptyRawOverride.targetText)

        val newlineRaw =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abce\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(5, 5),
                rawReplacement = "abce\nef",
            )
        assertEquals("abce\nef", newlineRaw.targetText)

        val nullRawFallback =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abce\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(5, 5),
                rawReplacement = null,
            )
        assertEquals("abce \nef", nullRawFallback.targetText)

        val nullRawDeletion =
            planEditorInput(
                currentText = "abcd\nef",
                proposedText = "abc\nef",
                originalSelection = TextRange(4, 4),
                proposedSelection = TextRange(4, 4),
                rawReplacement = null,
            )
        assertEquals("abc\nef", nullRawDeletion.targetText)
    }

    @Test
    fun planClampsSelectionAndPreservesDirection() {
        val plan =
            planEditorInput(
                currentText = "abc",
                proposedText = "abXc",
                originalSelection = TextRange(1, 1),
                proposedSelection = TextRange(99, 1),
                rawReplacement = "X",
            )
        assertEquals("abXc", plan.targetText)
        assertEquals(TextRange(4, 1), plan.targetSelection)
        assertEquals(EditorTextEdit(2, 2, "X"), plan.edit)
    }
}
