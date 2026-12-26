package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorPointerGeometryTest {
    private fun tracker(): EditorTapGestureTracker = EditorTapGestureTracker(touchSlop = 8f, longPressTimeoutMillis = 500L)

    private fun EditorTapGestureTracker.beginPrimary(
        downRoot: Offset? = Offset(0f, 0f),
        downLocal: Offset = Offset(10f, 10f),
        uptimeMillis: Long = 100L,
    ): Boolean =
        begin(
            primaryPress = true,
            shiftPressed = false,
            stoppedByScroll = false,
            downInRoot = downRoot,
            downLocal = downLocal,
            uptimeMillis = uptimeMillis,
        )

    @Test
    fun primaryTapWithinSlopPasses() {
        val tracker = tracker()
        assertTrue(tracker.beginPrimary())
        assertTrue(tracker.canIntercept)
        assertTrue(tracker.isTapCandidateSoFar)
        tracker.move(positionInRoot = Offset(1f, 0f), positionLocal = Offset(11f, 10f))
        assertTrue(tracker.isTapCandidateSoFar)
        assertTrue(
            tracker.finish(
                upInRoot = Offset(1f, 0f),
                upLocal = Offset(11f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 400L,
            ),
        )
    }

    @Test
    fun movementJustBelowSlopPassesAndAtSlopFails() {
        val below = tracker()
        below.beginPrimary()
        below.move(positionInRoot = Offset(0f, 7.99f), positionLocal = Offset(10f, 10f))
        assertTrue(below.isTapCandidateSoFar)
        assertTrue(
            below.finish(
                upInRoot = Offset(0f, 7.99f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 200L,
            ),
        )

        val atSlop = tracker()
        atSlop.beginPrimary()
        atSlop.move(positionInRoot = Offset(0f, 8f), positionLocal = Offset(10f, 10f))
        assertFalse(atSlop.isTapCandidateSoFar)
        assertFalse(
            atSlop.finish(
                upInRoot = Offset(0f, 8f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 200L,
            ),
        )
    }

    @Test
    fun rootDisplacementBeyondSlopFailsEvenWhenLocalStaysStill() {
        val tracker = tracker()
        tracker.beginPrimary()
        tracker.move(positionInRoot = Offset(20f, 0f), positionLocal = Offset(10f, 10f))
        assertFalse(tracker.isTapCandidateSoFar)
        assertFalse(
            tracker.finish(
                upInRoot = Offset(20f, 0f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 200L,
            ),
        )
    }

    @Test
    fun downRejectionsMakeCanInterceptFalse() {
        val nonPrimary = tracker()
        assertFalse(
            nonPrimary.begin(
                primaryPress = false,
                shiftPressed = false,
                stoppedByScroll = false,
                downInRoot = Offset.Zero,
                downLocal = Offset.Zero,
                uptimeMillis = 0L,
            ),
        )
        assertFalse(nonPrimary.canIntercept)
        assertFalse(nonPrimary.isTapCandidateSoFar)

        val shift = tracker()
        assertFalse(
            shift.begin(
                primaryPress = true,
                shiftPressed = true,
                stoppedByScroll = false,
                downInRoot = Offset.Zero,
                downLocal = Offset.Zero,
                uptimeMillis = 0L,
            ),
        )
        assertFalse(shift.canIntercept)

        val scrolling = tracker()
        assertFalse(
            scrolling.begin(
                primaryPress = true,
                shiftPressed = false,
                stoppedByScroll = true,
                downInRoot = Offset.Zero,
                downLocal = Offset.Zero,
                uptimeMillis = 0L,
            ),
        )
        assertFalse(scrolling.canIntercept)
        assertFalse(
            scrolling.finish(
                upInRoot = Offset.Zero,
                upLocal = Offset.Zero,
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 10L,
            ),
        )
    }

    @Test
    fun finishRejectsConsumedOutsideLongPressAndUpMoved() {
        val consumed = tracker()
        consumed.beginPrimary()
        assertFalse(
            consumed.finish(
                upInRoot = Offset(0f, 0f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = true,
                upUptimeMillis = 200L,
            ),
        )

        val outside = tracker()
        outside.beginPrimary()
        assertFalse(
            outside.finish(
                upInRoot = Offset(0f, 0f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = false,
                upConsumed = false,
                upUptimeMillis = 200L,
            ),
        )

        val longPress = tracker()
        longPress.beginPrimary(uptimeMillis = 100L)
        assertFalse(
            longPress.finish(
                upInRoot = Offset(0f, 0f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 600L,
            ),
        )

        val upMoved = tracker()
        upMoved.beginPrimary()
        assertFalse(
            upMoved.finish(
                upInRoot = Offset(0f, 0f),
                upLocal = Offset(30f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 200L,
            ),
        )
    }

    @Test
    fun cancelPreventsTapAndBeginResetsState() {
        val tracker = tracker()
        tracker.beginPrimary(uptimeMillis = 100L)
        tracker.cancel()
        assertFalse(tracker.isTapCandidateSoFar)
        assertFalse(
            tracker.finish(
                upInRoot = Offset(0f, 0f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 200L,
            ),
        )

        tracker.move(positionInRoot = Offset(50f, 0f), positionLocal = Offset(60f, 10f))
        assertTrue(tracker.beginPrimary(uptimeMillis = 700L))
        assertTrue(tracker.isTapCandidateSoFar)
        assertTrue(
            tracker.finish(
                upInRoot = Offset(0f, 0f),
                upLocal = Offset(10f, 10f),
                upInsideTarget = true,
                upConsumed = false,
                upUptimeMillis = 800L,
            ),
        )
    }

    @Test
    fun scrollOffsetMappingHandlesVerticalAndHorizontalDirections() {
        assertEquals(Offset(0f, 25f), editorTextLayoutScrollOffset(25))
        assertEquals(Offset(0f, 25f), editorTextLayoutScrollOffset(25, maxScroll = 100))
        assertEquals(Offset(25f, 0f), editorTextLayoutScrollOffset(25, horizontal = true))
        assertEquals(
            Offset(25f, 0f),
            editorTextLayoutScrollOffset(
                scrollValue = 25,
                maxScroll = 100,
                horizontal = true,
                layoutDirection = LayoutDirection.Ltr,
            ),
        )
        assertEquals(
            Offset(75f, 0f),
            editorTextLayoutScrollOffset(
                scrollValue = 25,
                maxScroll = 100,
                horizontal = true,
                layoutDirection = LayoutDirection.Rtl,
            ),
        )
    }

    @Test
    fun layoutPositionRequiresBothAttachedCoordinates() {
        assertNull(
            editorTextLayoutPositionOf(
                position = Offset(1f, 2f),
                editor = null,
                innerTextField = null,
                scroll = Offset.Zero,
            ),
        )
        assertNull(
            editorTextLayoutPositionOf(
                position = Offset(1f, 2f),
                editor = null,
                innerTextField = null,
                scroll = Offset(0f, 10f),
            ),
        )
    }
}
