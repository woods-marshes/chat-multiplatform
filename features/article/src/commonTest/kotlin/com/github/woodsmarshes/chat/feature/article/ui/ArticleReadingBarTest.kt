package com.github.woodsmarshes.chat.feature.article.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArticleReadingBarTest {
    @Test
    fun showsAtTopEndAndWhenScrollingUp() {
        assertTrue(readingBarVisible(previous = null, lastY = 0, y = 0, atEnd = false))
        assertTrue(readingBarVisible(previous = false, lastY = 100, y = 2, atEnd = false))
        assertTrue(readingBarVisible(previous = false, lastY = 100, y = 95, atEnd = false))
        assertTrue(readingBarVisible(previous = false, lastY = 100, y = 200, atEnd = true))
    }

    @Test
    fun hidesOnScrollDownAndKeepsPreviousStateWithinThreshold() {
        assertFalse(readingBarVisible(previous = true, lastY = 100, y = 103, atEnd = false))
        assertFalse(readingBarVisible(previous = false, lastY = 100, y = 101, atEnd = false))
        assertTrue(readingBarVisible(previous = true, lastY = 100, y = 101, atEnd = false))
    }
}
