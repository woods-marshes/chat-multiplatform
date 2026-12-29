package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs

internal const val CURSOR_DRAG_MAX_VERTICAL_GAIN = 2.5f

/**
 * Converts finger speed in dp/s into the vertical movement multiplier of the touchpad cursor.
 *
 * Slow drags move roughly 1:1 while faster drags accelerate up to
 * [CURSOR_DRAG_MAX_VERTICAL_GAIN]x, matching the ergonomics of Pure Writer's move-cursor pad.
 */
internal fun cursorDragVerticalGain(speedDpPerSec: Float): Float =
    (0.2f + speedDpPerSec.coerceAtLeast(0f) * 0.04f).coerceIn(1f, CURSOR_DRAG_MAX_VERTICAL_GAIN)

/** Updates the smoothed vertical finger speed (dp/s) used for cursor drag acceleration. */
internal fun updateCursorDragVerticalSpeed(
    previousSpeedDpPerSec: Float,
    deltaYPx: Float,
    elapsedSeconds: Float,
    density: Float,
): Float {
    if (density <= 0f || elapsedSeconds <= 0f) return previousSpeedDpPerSec
    val speedDpPerSec = abs(deltaYPx) / density / elapsedSeconds
    return if (previousSpeedDpPerSec == 0f) {
        speedDpPerSec
    } else {
        previousSpeedDpPerSec * 0.65f + speedDpPerSec * 0.35f
    }
}

internal data class CursorDragMoveResult(
    val virtualRoot: Offset,
    val scrollDelta: Float,
)

/**
 * Advances the virtual cursor for a finger delta, clamping it to the editor bounds and the
 * top/bottom edge limits. Any movement beyond the edge limits is returned as [scrollDelta] so
 * the editor scrolls only after the cursor reaches a limit.
 */
internal fun moveCursorDragVirtualRoot(
    currentRoot: Offset,
    fingerDelta: Offset,
    verticalGain: Float,
    minX: Float?,
    maxX: Float?,
    topLimit: Float,
    bottomLimit: Float,
): CursorDragMoveResult {
    var next = currentRoot + Offset(fingerDelta.x, fingerDelta.y * verticalGain)
    if (minX != null && next.x < minX) next = next.copy(x = minX)
    if (maxX != null && next.x > maxX) next = next.copy(x = maxX)
    val clampedBottom = bottomLimit.coerceAtLeast(topLimit + 1f)
    var scrollDelta = 0f
    if (next.y < topLimit) {
        scrollDelta -= topLimit - next.y
        next = next.copy(y = topLimit)
    } else if (next.y > clampedBottom) {
        scrollDelta += next.y - clampedBottom
        next = next.copy(y = clampedBottom)
    }
    return CursorDragMoveResult(next, scrollDelta)
}
