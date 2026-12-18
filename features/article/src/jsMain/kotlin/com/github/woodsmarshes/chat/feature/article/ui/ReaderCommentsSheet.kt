package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Composable
import com.github.woodsmarshes.chat.core.ui.components.AppModalBottomSheet

@Composable
internal actual fun ReaderCommentsSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    AppModalBottomSheet(show = show, onDismissRequest = onDismissRequest) { content() }
}
