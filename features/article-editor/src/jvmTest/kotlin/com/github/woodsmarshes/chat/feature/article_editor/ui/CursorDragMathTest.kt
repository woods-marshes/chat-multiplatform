package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CursorDragMathTest {
    @Test
    fun gainAcceleratesWithSpeedAndCapsAtTwoAndAHalf() {
        assertEquals(1f, cursorDragGain(0f), 0.0001f)
        assertEquals(1f, cursorDragGain(20f), 0.0001f)
        assertEquals(1.8f, cursorDragGain(40f), 0.0001f)
        assertEquals(2.5f, cursorDragGain(120f), 0.0001f)
        assertEquals(1f, cursorDragGain(-50f), 0.0001f)
    }

    @Test
    fun speedUsesSmoothedExponentialAverage() {
        assertEquals(100f, updateCursorDragSpeed(0f, fingerDelta = Offset(0f, 100f), elapsedSeconds = 1f, density = 1f))
        assertEquals(
            65f * 0.65f + 100f * 0.35f,
            updateCursorDragSpeed(65f, fingerDelta = Offset(0f, -100f), elapsedSeconds = 1f, density = 1f),
            0.0001f,
        )
        assertEquals(50f, updateCursorDragSpeed(50f, fingerDelta = Offset(0f, 10f), elapsedSeconds = 1f, density = 0f))
        assertEquals(50f, updateCursorDragSpeed(50f, fingerDelta = Offset(0f, 10f), elapsedSeconds = 0f, density = 1f))
    }

    @Test
    fun virtualRootMovesContinuouslyWithGainAndClampsHorizontally() {
        val result =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 500f),
                fingerDelta = Offset(20f, -40f),
                gain = 2f,
                minX = 40f,
                maxX = 300f,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(148f, result.virtualRoot.x, 0.001f)
        assertEquals(420f, result.virtualRoot.y, 0.001f)
        assertEquals(0f, result.scrollDelta)

        val fractional =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 500f),
                fingerDelta = Offset(0.75f, -1.25f),
                gain = 1f,
                minX = 40f,
                maxX = 300f,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(100.9f, fractional.virtualRoot.x, 0.001f)
        assertEquals(498.75f, fractional.virtualRoot.y, 0.001f)
        assertEquals(0f, fractional.scrollDelta)

        val clampedX =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(290f, 500f),
                fingerDelta = Offset(50f, 0f),
                gain = 1f,
                minX = 40f,
                maxX = 300f,
                topLimit = 200f,
                bottomLimit = 900f,
            )
        assertEquals(300f, clampedX.virtualRoot.x)
        assertEquals(0f, clampedX.scrollDelta)
    }

    @Test
    fun rightwardDragMovesFartherThanLeftwardDragWithoutChangingVerticalMotion() {
        val start = Offset(100f, 500f)
        val right =
            moveCursorDragVirtualRoot(
                currentRoot = start,
                fingerDelta = Offset(30f, 20f),
                gain = 1.5f,
                minX = 0f,
                maxX = 500f,
                topLimit = 0f,
                bottomLimit = 1000f,
            )
        val left =
            moveCursorDragVirtualRoot(
                currentRoot = start,
                fingerDelta = Offset(-30f, 20f),
                gain = 1.5f,
                minX = 0f,
                maxX = 500f,
                topLimit = 0f,
                bottomLimit = 1000f,
            )
        val vertical =
            moveCursorDragVirtualRoot(
                currentRoot = start,
                fingerDelta = Offset(0f, 20f),
                gain = 1.5f,
                minX = 0f,
                maxX = 500f,
                topLimit = 0f,
                bottomLimit = 1000f,
            )

        assertEquals(30f * CURSOR_DRAG_RIGHT_GAIN_MULTIPLIER * 1.5f, right.virtualRoot.x - start.x, 0.001f)
        assertEquals(-30f * 1.5f, left.virtualRoot.x - start.x, 0.001f)
        assertTrue(
            right.virtualRoot.x - start.x > start.x - left.virtualRoot.x,
            "rightward drag should travel farther than an equal leftward drag",
        )
        assertEquals(right.virtualRoot.y, left.virtualRoot.y, 0.0001f)
        assertEquals(vertical.virtualRoot.y, right.virtualRoot.y, 0.0001f)
        assertEquals(20f * 1.5f, right.virtualRoot.y - start.y, 0.001f)
        assertEquals(0f, vertical.virtualRoot.x - start.x, 0.0001f)
    }

    @Test
    fun scrollingStartsOnlyAfterCrossingTopOrBottomLimit() {
        val top =
            moveCursorDragVirtualRoot(
                currentRoot = Offset(100f, 210f),
                fingerDelta = Offset(0f, -60f),
                gain = 2f,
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
                gain = 2f,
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
                gain = 1.5f,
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
