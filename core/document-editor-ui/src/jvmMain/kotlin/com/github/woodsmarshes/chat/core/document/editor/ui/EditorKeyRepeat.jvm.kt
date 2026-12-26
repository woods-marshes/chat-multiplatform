package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.input.key.KeyEvent
import dev.nucleusframework.window.ExperimentalNucleusApi
import dev.nucleusframework.window.tao.isRepeat

@OptIn(ExperimentalNucleusApi::class)
internal actual fun isAutoRepeatKeyEvent(event: KeyEvent): Boolean = event.isRepeat
