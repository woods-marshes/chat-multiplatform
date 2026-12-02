package com.github.woodsmarshes.chat.feature.articleeditor.ui

import kotlin.test.Test
import kotlin.test.assertTrue

class TiptapEditorWebViewJvmTest {
    @Test
    fun desktopEditorBytecodeCanBeLoaded() {
        // Compilation alone does not catch malformed bytecode in a lazily loaded screen.
        val editor = Class.forName("com.github.woodsmarshes.chat.feature.articleeditor.ui.TiptapEditorWebViewKt")
        assertTrue(editor.declaredMethods.any { it.name == "TiptapEditorWebView" })
    }
}
