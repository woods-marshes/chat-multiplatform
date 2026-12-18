package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Composable

@Composable
internal expect fun ReaderCommentsSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
)
