package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.input.key.KeyEvent

/** Returns true when [event] is an auto-repeat key-down produced by holding a key. */
internal expect fun isAutoRepeatKeyEvent(event: KeyEvent): Boolean
