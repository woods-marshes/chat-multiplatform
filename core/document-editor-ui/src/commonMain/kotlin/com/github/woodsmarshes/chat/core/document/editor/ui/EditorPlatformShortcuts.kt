package com.github.woodsmarshes.chat.core.document.editor.ui

internal expect fun isMacOsShortcutPlatform(): Boolean

internal fun formatEditorShortcut(
    key: String,
    shift: Boolean,
    alt: Boolean,
    isMac: Boolean,
): String =
    if (isMac) {
        buildString {
            append('⌘')
            if (shift) append('⇧')
            if (alt) append('⌥')
            append(key)
        }
    } else {
        buildList {
            add("Ctrl")
            if (alt) add("Alt")
            if (shift) add("Shift")
            add(key)
        }.joinToString("+")
    }

internal fun editorShortcut(
    key: String,
    shift: Boolean = false,
    alt: Boolean = false,
): String = formatEditorShortcut(key = key, shift = shift, alt = alt, isMac = isMacOsShortcutPlatform())
