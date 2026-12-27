package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorContentWidth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EditorContentLayoutTest {
    @Test
    fun comfortableModeUsesWebColumnWidthAndClampedPadding() {
        val wide = editorContentColumnLayout(EditorContentWidth.COMFORTABLE, 2400.dp)
        assertEquals(736.dp, wide.maxWidth)
        assertEquals(40.dp, wide.horizontalPadding)

        val medium = editorContentColumnLayout(EditorContentWidth.COMFORTABLE, 600.dp)
        assertEquals(24.dp, medium.horizontalPadding)

        val narrow = editorContentColumnLayout(EditorContentWidth.COMFORTABLE, 400.dp)
        assertEquals(736.dp, narrow.maxWidth)
        assertEquals(20.dp, narrow.horizontalPadding)
    }

    @Test
    fun wideModeCapsAt960AndFullModeUsesLegacyPadding() {
        val wide = editorContentColumnLayout(EditorContentWidth.WIDE, 1400.dp)
        assertEquals(960.dp, wide.maxWidth)
        assertEquals(40.dp, wide.horizontalPadding)

        val full = editorContentColumnLayout(EditorContentWidth.FULL, 1400.dp)
        assertNull(full.maxWidth)
        assertEquals(24.dp, full.horizontalPadding)
    }
}
