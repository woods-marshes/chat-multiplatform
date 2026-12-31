package com.github.woodsmarshes.chat.core.ui.components.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchQueryDispatchTest {
    @Test
    fun belowMinimumQueriesAreReportedAsEmpty() {
        assertEquals("", normalizeSearchQuery(" a ", minQueryLength = 2))
        assertEquals("ab", normalizeSearchQuery(" ab ", minQueryLength = 2))
    }

    @Test
    fun debounceAndSubmitCannotEmitSameQueryTwice() {
        val dispatcher = SearchQueryDispatcher()
        assertTrue(dispatcher.markEmitted("ab"))
        assertFalse(dispatcher.markEmitted("ab"))
        assertTrue(dispatcher.markEmitted(""))
        assertFalse(dispatcher.markEmitted(""))
    }
}
