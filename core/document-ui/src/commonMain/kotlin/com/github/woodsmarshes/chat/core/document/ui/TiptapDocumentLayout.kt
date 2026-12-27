package com.github.woodsmarshes.chat.core.document.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared column metrics for native article reading and editing.
 *
 * The comfortable width matches the web editor's `46rem` shell, and the padding mirrors its
 * `clamp(1rem, 4vw, 2.6rem)` rhythm so native and web reading columns feel alike.
 */
object TiptapDocumentLayout {
    val ComfortableMaxWidth: Dp = 736.dp
    val WideMaxWidth: Dp = 960.dp

    fun horizontalPadding(containerWidth: Dp): Dp = (containerWidth * 0.04f).coerceIn(minimumHorizontalPadding, maximumHorizontalPadding)

    private val minimumHorizontalPadding: Dp = 20.dp
    private val maximumHorizontalPadding: Dp = 40.dp
}
