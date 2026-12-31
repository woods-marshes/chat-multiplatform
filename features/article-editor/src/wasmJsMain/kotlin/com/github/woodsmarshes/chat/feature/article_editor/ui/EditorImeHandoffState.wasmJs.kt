package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberEditorImeHandoffState(): EditorImeHandoffState = EditorImeHandoffState(imeActive = false, targetVisible = false)
