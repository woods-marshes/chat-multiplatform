package com.github.woodsmarshes.chat.core.document.editor.ui

internal actual fun isMacOsShortcutPlatform(): Boolean = System.getProperty("os.name").orEmpty().contains("Mac", ignoreCase = true)
