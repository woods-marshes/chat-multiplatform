package com.github.woodsmarshes.chat.feature.articleeditor.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class ArticleWorkspaceBackDispatcherTest {
    @Test
    fun dispatchesToInnerHandlerBeforeFallback() {
        val dispatcher = ArticleWorkspaceBackDispatcher()
        var inner = 0
        var fallback = 0
        dispatcher.onBack = { inner++ }
        dispatcher.dispatch { fallback++ }
        assertEquals(1, inner)
        assertEquals(0, fallback)

        dispatcher.onBack = null
        dispatcher.dispatch { fallback++ }
        assertEquals(1, inner)
        assertEquals(1, fallback)
    }

    @Test
    fun ignoresBackWhileBusy() {
        val dispatcher = ArticleWorkspaceBackDispatcher()
        var inner = 0
        var fallback = 0
        dispatcher.onBack = { inner++ }
        dispatcher.isBusy = true
        dispatcher.dispatch { fallback++ }
        assertEquals(0, inner)
        assertEquals(0, fallback)

        dispatcher.isBusy = false
        dispatcher.dispatch { fallback++ }
        assertEquals(1, inner)
        assertEquals(0, fallback)
    }
}
