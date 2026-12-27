package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
