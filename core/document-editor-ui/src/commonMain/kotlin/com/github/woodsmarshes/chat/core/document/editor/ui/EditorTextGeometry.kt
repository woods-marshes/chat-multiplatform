package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.TextLayoutResult

/**
 * Bridges external pointer gestures (such as the quick-bar move-cursor handle) to editor text
 * coordinates.
 *
 * [TiptapNativeEditor] populates this holder whenever its text layout or placement changes;
 * callers only read it from pointer gesture callbacks on the UI thread.
 */
@Stable
class EditorTextGeometry {
    internal var editorCoordinates: LayoutCoordinates? = null
    internal var innerCoordinates: LayoutCoordinates? = null
    internal var layoutHolder: EditorLayoutHolder? = null
    internal var plan: EditorDisplayPlan? = null
    internal var scrollState: ScrollState? = null

    /**
     * Maps [rootPosition] (in window root coordinates) to the nearest raw editor offset.
     *
     * Returns null until the editor has been placed and laid out.
     */
    fun rawOffsetForRootPosition(rootPosition: Offset): Int? {
        val editor = editorCoordinates ?: return null
        val inner = innerCoordinates ?: return null
        val layout: TextLayoutResult = layoutHolder?.layout ?: return null
        val displayPlan = plan ?: return null
        if (!editor.isAttached || !inner.isAttached) return null
        val editorOrigin = editor.localToRoot(Offset.Zero)
        val textPosition =
            editorTextLayoutPositionOf(
                position = rootPosition - editorOrigin,
                editor = editor,
                innerTextField = inner,
                scroll = editorTextLayoutScrollOffset(scrollState?.value ?: 0),
            ) ?: return null
        val textLength = layout.layoutInput.text.length
        if (textLength == 0) return 0
        val clamped =
            Offset(
                x = textPosition.x.coerceIn(0f, layout.size.width.toFloat()),
                y = textPosition.y.coerceIn(0f, layout.size.height.toFloat()),
            )
        val displayOffset = layout.getOffsetForPosition(clamped).coerceIn(0, textLength)
        return displayPlan.displayOffsetToRaw(displayOffset).coerceIn(0, displayPlan.rawText.length)
    }

    /**
     * Returns the caret's vertical bar bounds in root coordinates for [rawOffset].
     *
     * Returns null until the editor has been placed and laid out.
     */
    fun caretBoundsForRawOffset(rawOffset: Int): Rect? {
        val editor = editorCoordinates ?: return null
        val inner = innerCoordinates ?: return null
        val layout: TextLayoutResult = layoutHolder?.layout ?: return null
        val displayPlan = plan ?: return null
        if (!editor.isAttached || !inner.isAttached) return null
        val textLength = layout.layoutInput.text.length
        if (textLength == 0) return null
        val displayOffset =
            displayPlan
                .rawOffsetToDisplay(rawOffset.coerceIn(0, displayPlan.rawText.length))
                .coerceIn(0, textLength)
        val line = layout.getLineForOffset(displayOffset)
        val x = layout.getHorizontalPosition(displayOffset, usePrimaryDirection = true)
        val top = inner.localToRoot(Offset(x, layout.getLineTop(line))).y
        val bottom = inner.localToRoot(Offset(x, layout.getLineBottom(line))).y
        val rootX = inner.localToRoot(Offset(x, 0f)).x
        return Rect(left = rootX, top = minOf(top, bottom), right = rootX, bottom = maxOf(top, bottom))
    }

    /** Returns the editor box bounds in root coordinates. */
    fun boundsInRoot(): Rect? {
        val editor = editorCoordinates ?: return null
        if (!editor.isAttached) return null
        val origin = editor.localToRoot(Offset.Zero)
        return Rect(
            left = origin.x,
            top = origin.y,
            right = origin.x + editor.size.width,
            bottom = origin.y + editor.size.height,
        )
    }
}
