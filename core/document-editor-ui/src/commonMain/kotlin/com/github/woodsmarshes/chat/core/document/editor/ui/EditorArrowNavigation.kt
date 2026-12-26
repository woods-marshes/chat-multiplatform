package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextLayoutResult
import com.github.woodsmarshes.chat.core.document.editor.EditorMovement
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection

private enum class EditorArrowDirection {
    LEFT,
    RIGHT,
    UP,
    DOWN,
}

private data class EditableVisualLine(
    val visualLine: Int,
    val displayLine: EditorDisplayLine,
)

/**
 * Remembers the preferred horizontal caret offset while repeated Up/Down presses traverse shorter
 * or longer visual lines. Any non-vertical navigation or pointer interaction resets the goal.
 */
internal class EditorVerticalGoal {
    private var focus: Int = -1
    private var x: Float? = null

    fun desiredXFor(
        rawFocus: Int,
        currentX: Float,
    ): Float {
        val desired = x
        if (focus == rawFocus && desired != null) return desired
        focus = rawFocus
        x = currentX
        return currentX
    }

    fun movedTo(rawFocus: Int) {
        focus = rawFocus
    }

    fun reset() {
        focus = -1
        x = null
    }
}

/**
 * Handles plain and Shift+arrow navigation on raw document offsets.
 *
 * Native BasicTextField arrow handling operates on the transformed display text, where paragraph
 * separators become virtual line characters. Those characters trap Up/Down at paragraph starts,
 * trap Left/Right at paragraph boundaries, and let unconsumed boundary keys escape focus to
 * surrounding toolbar controls. Always consume plain arrow events; Ctrl/Alt combinations remain
 * available to paragraph-navigation shortcuts.
 */
internal fun handleEditorArrowKeyEvent(
    binding: TiptapEditorBinding,
    event: KeyEvent,
    plan: EditorDisplayPlan?,
    layout: TextLayoutResult?,
    verticalGoal: EditorVerticalGoal? = null,
): Boolean {
    if (event.isAltPressed) return false
    val direction =
        when (event.key) {
            Key.DirectionLeft,
            Key.NumPadDirectionLeft,
            -> EditorArrowDirection.LEFT

            Key.DirectionRight,
            Key.NumPadDirectionRight,
            -> EditorArrowDirection.RIGHT

            Key.DirectionUp,
            Key.NumPadDirectionUp,
            -> EditorArrowDirection.UP

            Key.DirectionDown,
            Key.NumPadDirectionDown,
            -> EditorArrowDirection.DOWN

            else -> return false
        }
    val extendSelection = event.isShiftPressed
    if (event.isCtrlPressed || event.isMetaPressed) {
        if (direction != EditorArrowDirection.LEFT && direction != EditorArrowDirection.RIGHT) return false
        if (event.type != KeyEventType.KeyDown) return true
        verticalGoal?.reset()
        val movement =
            if (direction == EditorArrowDirection.LEFT) {
                EditorMovement.WORD_LEFT
            } else {
                EditorMovement.WORD_RIGHT
            }
        binding.performCommand { moveCursor(movement, extendSelection = extendSelection) }
        return true
    }
    if (event.type != KeyEventType.KeyDown) return true
    when (direction) {
        EditorArrowDirection.LEFT -> {
            verticalGoal?.reset()
            binding.performCommand { moveCursor(EditorMovement.LEFT, extendSelection = extendSelection) }
            return true
        }

        EditorArrowDirection.RIGHT -> {
            verticalGoal?.reset()
            binding.performCommand { moveCursor(EditorMovement.RIGHT, extendSelection = extendSelection) }
            return true
        }

        EditorArrowDirection.UP,
        EditorArrowDirection.DOWN,
        -> {
            if (plan == null || layout == null) return true
            moveEditorCaretVertically(
                binding = binding,
                plan = plan,
                layout = layout,
                up = direction == EditorArrowDirection.UP,
                extendSelection = extendSelection,
                verticalGoal = verticalGoal,
            )
            return true
        }
    }
}

private fun moveEditorCaretVertically(
    binding: TiptapEditorBinding,
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
    up: Boolean,
    extendSelection: Boolean,
    verticalGoal: EditorVerticalGoal?,
) {
    val range = binding.state.selection
    if (!extendSelection && range.start != range.end) {
        verticalGoal?.reset()
        val collapsed = if (up) minOf(range.start, range.end) else maxOf(range.start, range.end)
        binding.performCommand { setSelection(EditorSelection(collapsed, collapsed)) }
        return
    }
    val focus = range.end
    val anchor = range.start
    val target = verticalTargetOffset(plan, layout, focus, up, verticalGoal) ?: return
    verticalGoal?.movedTo(target)
    val selection =
        if (extendSelection) {
            EditorSelection(anchor = anchor, focus = target)
        } else {
            EditorSelection(target, target)
        }
    binding.performCommand { setSelection(selection) }
}

internal fun verticalTargetOffset(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
    rawFocus: Int,
    up: Boolean,
    verticalGoal: EditorVerticalGoal? = null,
): Int? {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return null
    val editableLines = editableVisualLines(plan, layout)
    if (editableLines.isEmpty()) return null

    val displayFocus = plan.rawOffsetToDisplay(rawFocus).coerceIn(0, textLength)
    val currentVisualLine = layout.getLineForOffset(displayFocus)
    val currentIndex = editableLines.indexOfFirst { it.visualLine == currentVisualLine }
    if (currentIndex < 0) return null

    val targetIndex = if (up) currentIndex - 1 else currentIndex + 1
    if (targetIndex !in editableLines.indices) {
        // Clamping to the document edge moves the caret horizontally, so drop the old goal column.
        verticalGoal?.reset()
        val currentBlock = editableLines[currentIndex].displayLine
        return if (up) currentBlock.rawStart else currentBlock.rawEnd
    }

    val currentX = layout.getCursorRect(displayFocus).center.x
    val desiredX = verticalGoal?.desiredXFor(rawFocus, currentX) ?: currentX
    val targetLine = editableLines[targetIndex]
    val targetDisplayOffset = displayOffsetOnVisualLine(layout, targetLine, desiredX)
    return plan
        .displayOffsetToRaw(targetDisplayOffset)
        .coerceIn(targetLine.displayLine.rawStart, targetLine.displayLine.rawEnd)
}

private fun editableVisualLines(
    plan: EditorDisplayPlan,
    layout: TextLayoutResult,
): List<EditableVisualLine> {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0 || plan.lines.isEmpty()) return emptyList()
    val result = ArrayList<EditableVisualLine>()
    var lastVisual = -1
    for (line in plan.lines) {
        val displayStart = line.displayStart.coerceIn(0, textLength)
        val displayEnd = line.displayEnd.coerceIn(displayStart, textLength)
        val firstVisual = layout.getLineForOffset(displayStart)
        val contentEndOffset = (displayEnd - 1).coerceAtLeast(displayStart).coerceIn(0, textLength)
        val boundaryEndOffset = displayEnd.coerceIn(0, textLength)
        val lastVisualLine =
            maxOf(
                layout.getLineForOffset(contentEndOffset),
                layout.getLineForOffset(boundaryEndOffset),
            )
        for (visual in firstVisual..lastVisualLine) {
            if (visual <= lastVisual) continue
            result += EditableVisualLine(visualLine = visual, displayLine = line)
            lastVisual = visual
        }
    }
    return result
}

private fun displayOffsetOnVisualLine(
    layout: TextLayoutResult,
    target: EditableVisualLine,
    desiredX: Float,
): Int {
    val block = target.displayLine
    val visualLine = target.visualLine
    val lineStart = layout.getLineStart(visualLine)
    val lineEnd = layout.getLineEnd(visualLine, visibleEnd = false)
    val editableStart = maxOf(lineStart, block.displayStart)
    val editableEnd = minOf(lineEnd, block.displayEnd).coerceAtLeast(editableStart)
    var maxOffset = editableEnd
    while (maxOffset > editableStart && layout.getLineForOffset(maxOffset) != visualLine) {
        maxOffset--
    }
    val lineCenterY = (layout.getLineTop(visualLine) + layout.getLineBottom(visualLine)) / 2f
    val offset =
        layout
            .getOffsetForPosition(Offset(desiredX, lineCenterY))
            .coerceIn(editableStart, maxOffset)
    if (layout.getLineForOffset(offset) == visualLine) return offset
    for (candidate in offset downTo editableStart) {
        if (layout.getLineForOffset(candidate) == visualLine) return candidate
    }
    for (candidate in offset..maxOffset) {
        if (layout.getLineForOffset(candidate) == visualLine) return candidate
    }
    return maxOffset
}
