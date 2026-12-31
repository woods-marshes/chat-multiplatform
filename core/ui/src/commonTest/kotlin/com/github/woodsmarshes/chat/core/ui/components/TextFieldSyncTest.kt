package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextFieldSyncTest {
    @Test
    fun growingFromEmptyPlacesCaretAtEnd() {
        assertEquals(
            TextRange(5),
            selectionForExternalText(
                oldText = "",
                selection = TextRange(0),
                newText = "hello",
            ),
        )
    }

    @Test
    fun externalTrimClampsCaretToNewEnd() {
        assertEquals(
            TextRange(3),
            selectionForExternalText(
                oldText = "abc ",
                selection = TextRange(4),
                newText = "abc",
            ),
        )
    }

    @Test
    fun midTextSelectionIsPreservedWhenItFits() {
        assertEquals(
            TextRange(2, 4),
            selectionForExternalText(
                oldText = "hello world",
                selection = TextRange(2, 4),
                newText = "hello word",
            ),
        )
    }

    @Test
    fun outOfRangeSelectionIsClamped() {
        assertEquals(
            TextRange(2, 2),
            selectionForExternalText(
                oldText = "hello",
                selection = TextRange(4, 5),
                newText = "hi",
            ),
        )
    }

    @Test
    fun initialAndExternalTextAreNotReportedAsLocalEdits() {
        val tracker = TextFieldSyncTracker(initialText = "A")

        assertFalse(tracker.onInternalTextChanged("A"))
        assertTrue(tracker.shouldApplyParentText("B", currentText = "A"))
        assertFalse(tracker.onInternalTextChanged("B"))
    }

    @Test
    fun delayedEchoOfOlderLocalEditDoesNotRollBackTyping() {
        val tracker = TextFieldSyncTracker(initialText = "A")

        assertTrue(tracker.onInternalTextChanged("AB"))
        assertTrue(tracker.onInternalTextChanged("ABC"))
        assertFalse(tracker.shouldApplyParentText("AB", currentText = "ABC"))
        assertFalse(tracker.shouldApplyParentText("ABC", currentText = "ABC"))
    }

    @Test
    fun olderEchoIsIgnoredOnlyWhileNewerLocalTextRemains() {
        val tracker = TextFieldSyncTracker(initialText = "")
        assertTrue(tracker.onInternalTextChanged("new"))

        assertFalse(tracker.shouldApplyParentText("new", currentText = "new"))
        assertTrue(tracker.shouldApplyParentText("external", currentText = "new"))
    }
}
