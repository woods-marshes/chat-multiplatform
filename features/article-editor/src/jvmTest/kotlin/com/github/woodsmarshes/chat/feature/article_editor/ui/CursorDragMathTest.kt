package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CursorDragMathTest {
    @Test
    fun verticalGainAcceleratesWithSpeedAndCapsAtTwoAndAHalf() {
        assertEquals(1f, cursorDragVerticalGain(0f), 0.0001f)
        assertEquals(1f, cursorDragVerticalGain(20f), 0.0001f)
        assertEquals(1.8f, cursorDragVerticalGain(40f), 0.0001f)
        assertEquals(2.5f, cursorDragVerticalGain(120f), 0.0001f)
        assertEquals(1f, cursorDragVerticalGain(-50f), 0.0001f)
    }

    @Test
    fun verticalSpeedUsesSmoothedExponentialAverage() {
        assertEquals(100f, updateCursorDragVerticalSpeed(0f, deltaYPx = 100f, elapsedSeconds = 1f, density = 1f))
        assertEquals(
            65f * 0.65f + 100f * 0.35f,
            updateCursorDragVerticalSpeed(65f, deltaYPx = -100f, elapsedSeconds = 1f, density = 1f),
            0.0001f,
        )
        assertEquals(50f, updateCursorDragVerticalSpeed(50f, deltaYPx = 10f, elapsedSeconds = 1f, density = 0f))
        assertEquals(50f, updateCursorDragVerticalSpeed(50f, deltaYPx = 10f, elapsedSeconds = 0f, density = 1f))
    }

    @Test
    fun virtualRootMovesWithGainAndClampsHorizontally() {
        val result =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 500f),
                fingerDelta = Offset(20f, -40f),
                verticalGain = 2f,
                minX = 40f,
                maxX = 300f,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(Offset(120f, 420f), result.virtualRoot)
        assertEquals(0f, result.scrollDelta)

        val clampedX =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(290f, 500f),
                fingerDelta = Offset(50f, 0f),
                verticalGain = 1f,
                minX = 40f,
                maxX = 300f,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(300f, clampedX.virtualRoot.x)
        assertEquals(0f, clampedX.scrollDelta)
    }

    @Test
    fun scrollingStartsOnlyAfterCrossingTopOrBottomLimit() {
        val top =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 210f),
                fingerDelta = Offset(0f, -60f),
                verticalGain = 2f,
                minX = null,
                maxX = null,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(200f, top.virtualRoot.y)
        assertEquals(-110f, top.scrollDelta, 0.0001f)

        val bottom =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 880f),
                fingerDelta = Offset(0f, 60f),
                verticalGain = 2f,
                minX = null,
                maxX = null,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(900f, bottom.virtualRoot.y)
        assertEquals(100f, bottom.scrollDelta, 0.0001f)

        val inside =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 500f),
                fingerDelta = Offset(0f, 10f),
                verticalGain = 1.5f,
                minX = null,
                maxX = null,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(515f, inside.virtualRoot.y, 0.0001f)
        assertEquals(0f, inside.scrollDelta)
        assertTrue(inside.virtualRoot.y > 500f)
    }
}
