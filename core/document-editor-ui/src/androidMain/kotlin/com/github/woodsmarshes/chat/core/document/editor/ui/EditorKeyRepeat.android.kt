package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.input.key.KeyEvent

actual fun isAutoRepeatKeyEvent(event: KeyEvent): Boolean = event.nativeKeyEvent.repeatCount > 0
