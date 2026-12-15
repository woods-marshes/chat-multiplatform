package com.github.woodsmarshes.chat.core.ui.utils

import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard

internal expect fun plainTextClipEntry(text: String): ClipEntry

suspend fun Clipboard.setPlainText(text: String) {
    setClipEntry(plainTextClipEntry(text))
}
