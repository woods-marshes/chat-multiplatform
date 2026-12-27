package com.github.woodsmarshes.chat.core.document.editor.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class EditorShortcutDisplayTest {
    @Test
    fun windowsAndLinuxUseTextModifiers() {
        assertEquals("Ctrl+Z", formatEditorShortcut("Z", shift = false, alt = false, isMac = false))
        assertEquals("Ctrl+Shift+Z", formatEditorShortcut("Z", shift = true, alt = false, isMac = false))
        assertEquals("Ctrl+Alt+C", formatEditorShortcut("C", shift = false, alt = true, isMac = false))
        assertEquals("Ctrl+Alt+Shift+1", formatEditorShortcut("1", shift = true, alt = true, isMac = false))
    }

    @Test
    fun macOSUsesSymbolOnlyModifiers() {
        assertEquals("⌘Z", formatEditorShortcut("Z", shift = false, alt = false, isMac = true))
        assertEquals("⌘⇧Z", formatEditorShortcut("Z", shift = true, alt = false, isMac = true))
        assertEquals("⌘⌥C", formatEditorShortcut("C", shift = false, alt = true, isMac = true))
        assertEquals("⌘⌥8", formatEditorShortcut("8", shift = false, alt = true, isMac = true))
    }
}
