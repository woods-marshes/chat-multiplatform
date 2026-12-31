package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable

/** IME geometry used to hand the keyboard over to an in-window bottom sheet. */
internal data class EditorImeHandoffState(
    val imeActive: Boolean,
    val targetVisible: Boolean,
)

@Composable
internal expect fun rememberEditorImeHandoffState(): EditorImeHandoffState
