package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

internal actual fun articleWorkspaceDialogProperties(): DialogProperties =
    DialogProperties(
        dismissOnBackPress = true,
        dismissOnClickOutside = false,
        usePlatformDefaultWidth = false,
    )

@Composable
internal actual fun WorkspaceDialogSystemBars() = Unit
