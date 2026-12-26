package com.github.woodsmarshes.chat.core.document.editor.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EditorScrollbarTest {
    @Test
    fun thumbGeometryTracksScrollFractionAndMinimumSize() {
        val start = editorScrollbarGeometry(viewportHeightPx = 500, maxScroll = 500, scrollValue = 0, minThumbPx = 28f)
        assertEquals(250f, start?.thumbHeightPx)
        assertEquals(250f, start?.trackRangePx)
        assertEquals(0f, start?.thumbTopPx)

        val middle =
            editorScrollbarGeometry(viewportHeightPx = 500, maxScroll = 500, scrollValue = 250, minThumbPx = 28f)
        assertEquals(125f, middle?.thumbTopPx)

        val end = editorScrollbarGeometry(viewportHeightPx = 500, maxScroll = 500, scrollValue = 999, minThumbPx = 28f)
        assertEquals(250f, end?.thumbTopPx)

        val tiny =
            editorScrollbarGeometry(viewportHeightPx = 500, maxScroll = 20_000, scrollValue = 0, minThumbPx = 28f)
        assertEquals(28f, tiny?.thumbHeightPx)
    }

    @Test
    fun geometryIsNullWhenContentDoesNotScroll() {
        assertNull(editorScrollbarGeometry(viewportHeightPx = 0, maxScroll = 100, scrollValue = 0, minThumbPx = 28f))
        assertNull(editorScrollbarGeometry(viewportHeightPx = 500, maxScroll = 0, scrollValue = 0, minThumbPx = 28f))
        assertNull(
            editorScrollbarGeometry(
                viewportHeightPx = 500,
                maxScroll = Int.MAX_VALUE,
                scrollValue = 0,
                minThumbPx = 28f,
            ),
        )
    }
}
