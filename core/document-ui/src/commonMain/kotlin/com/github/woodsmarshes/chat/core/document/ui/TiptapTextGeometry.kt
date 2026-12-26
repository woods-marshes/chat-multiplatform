package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect

/** Leaf affinity for a caret that sits on a boundary between flattened-text leaves. */
enum class TiptapTextAnchorAffinity {
    /** Prefer the following leaf, for example the start of a selection. */
    Leading,

    /** Prefer the preceding leaf, for example the end of a selection. */
    Trailing,
}

/**
 * Presentation-only request for a caret rectangle in a top-level block's flattened text.
 *
 * [tag] is echoed back through [TiptapTextAnchorRect] and should be unique within one block.
 * Anchors never alter text offsets, quotes or selection projection.
 */
@Immutable
data class TiptapTextAnchor(
    val blockIndex: Int,
    val offset: Int,
    val tag: String,
    val affinity: TiptapTextAnchorAffinity = TiptapTextAnchorAffinity.Trailing,
)

/** Caret rectangle measured for [TiptapTextAnchor.tag] in Compose root coordinates. */
@Immutable
data class TiptapTextAnchorRect(
    val tag: String,
    val rect: Rect,
)
