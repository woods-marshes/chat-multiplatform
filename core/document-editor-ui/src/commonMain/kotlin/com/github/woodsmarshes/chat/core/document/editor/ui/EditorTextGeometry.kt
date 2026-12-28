package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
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
}
