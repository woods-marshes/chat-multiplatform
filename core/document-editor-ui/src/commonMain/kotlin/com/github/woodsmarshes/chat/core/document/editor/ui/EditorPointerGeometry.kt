package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.LayoutDirection

/** Maps a pointer position in the editor box into text layout coordinates. */
internal fun editorTextLayoutPositionOf(
    position: Offset,
    editor: LayoutCoordinates?,
    innerTextField: LayoutCoordinates?,
    scroll: Offset,
): Offset? {
    if (editor == null || innerTextField == null) return null
    if (!editor.isAttached || !innerTextField.isAttached) return null
    return innerTextField.localPositionOf(editor, position) + scroll
}

/** Converts a scroll offset into the text layout coordinate space. */
internal fun editorTextLayoutScrollOffset(
    scrollValue: Int,
    maxScroll: Int = scrollValue,
    horizontal: Boolean = false,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
): Offset =
    when {
        !horizontal -> Offset(0f, scrollValue.toFloat())
        layoutDirection == LayoutDirection.Rtl -> Offset((maxScroll - scrollValue).toFloat(), 0f)
        else -> Offset(scrollValue.toFloat(), 0f)
    }

/**
 * Tracks one pointer gesture candidate for decoration taps.
 *
 * Down must be a primary, non-shift press that did not start during scrolling. Moves and the up
 * position must stay within [touchSlop], and the gesture must finish before [longPressTimeoutMillis].
 */
internal class EditorTapGestureTracker(
    val touchSlop: Float,
    val longPressTimeoutMillis: Long,
) {
    private var primaryPress = false
    private var shiftPressed = false
    private var stoppedByScroll = false
    private var cancelled = false
    private var moved = false
    private var downInRoot: Offset? = null
    private var downLocal: Offset = Offset.Zero
    private var downUptimeMillis = 0L

    /** Whether the down event itself is eligible to intercept pointer events. */
    val canIntercept: Boolean
        get() = primaryPress && !shiftPressed && !stoppedByScroll

    val isTapCandidateSoFar: Boolean
        get() = canIntercept && !moved && !cancelled

    fun begin(
        primaryPress: Boolean,
        shiftPressed: Boolean,
        stoppedByScroll: Boolean,
        downInRoot: Offset?,
        downLocal: Offset,
        uptimeMillis: Long,
    ): Boolean {
        this.primaryPress = primaryPress
        this.shiftPressed = shiftPressed
        this.stoppedByScroll = stoppedByScroll
        this.downInRoot = downInRoot
        this.downLocal = downLocal
        this.downUptimeMillis = uptimeMillis
        cancelled = false
        moved = false
        return canIntercept
    }

    fun move(
        positionInRoot: Offset?,
        positionLocal: Offset,
    ) {
        if (cancelled) return
        if (exceedsSlop(positionInRoot, positionLocal)) moved = true
    }

    fun cancel() {
        cancelled = true
    }

    fun finish(
        upInRoot: Offset?,
        upLocal: Offset,
        upInsideTarget: Boolean,
        upConsumed: Boolean,
        upUptimeMillis: Long,
    ): Boolean {
        if (!isTapCandidateSoFar) return false
        if (upConsumed || !upInsideTarget) return false
        if (upUptimeMillis - downUptimeMillis >= longPressTimeoutMillis) return false
        if (exceedsSlop(upInRoot, upLocal)) return false
        return true
    }

    private fun exceedsSlop(
        positionInRoot: Offset?,
        positionLocal: Offset,
    ): Boolean {
        val rootDown = downInRoot
        if (rootDown != null && positionInRoot != null) {
            if ((positionInRoot - rootDown).getDistance() >= touchSlop) return true
        }
        return (positionLocal - downLocal).getDistance() >= touchSlop
    }
}
