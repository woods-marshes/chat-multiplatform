package com.github.woodsmarshes.chat.feature.chat.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class ChatVisibleMessageIndexTest {
    @Test
    fun pendingUploadPlaceholdersShiftVisibleMessageIndices() {
        assertEquals(0, pagingIndexForVisibleMessage(itemIndex = 2, pendingUploadCount = 2))
        assertEquals(3, pagingIndexForVisibleMessage(itemIndex = 5, pendingUploadCount = 2))
        assertEquals(-1, pagingIndexForVisibleMessage(itemIndex = 1, pendingUploadCount = 2))
    }

    @Test
    fun withoutPendingUploadsTheLayoutIndexIsTheMessageIndex() {
        assertEquals(4, pagingIndexForVisibleMessage(itemIndex = 4, pendingUploadCount = 0))
    }
}
