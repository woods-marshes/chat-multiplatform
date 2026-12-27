package com.github.woodsmarshes.chat.core.document.editor.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TiptapLinkEditorHrefTest {
    @Test
    fun safeLinkValidationMatchesDocumentSchemes() {
        assertTrue(isSafeEditorLinkHref("https://example.com/path"))
        assertTrue(isSafeEditorLinkHref("http://example.com"))
        assertTrue(isSafeEditorLinkHref("mailto:alice@example.com"))
        assertTrue(isSafeEditorLinkHref("tel:+123456"))
        assertTrue(isSafeEditorLinkHref("/relative/path"))
        assertTrue(isSafeEditorLinkHref("guide/intro"))
        assertTrue(isSafeEditorLinkHref("example.com/path"))
        assertFalse(isSafeEditorLinkHref(""))
        assertFalse(isSafeEditorLinkHref("   "))
        assertFalse(isSafeEditorLinkHref("javascript:alert(1)"))
        assertFalse(isSafeEditorLinkHref("data:text/html,hi"))
    }

    @Test
    fun openableLinkRequiresExternalScheme() {
        assertTrue(isOpenableEditorLinkHref("https://example.com"))
        assertTrue(isOpenableEditorLinkHref("http://example.com"))
        assertTrue(isOpenableEditorLinkHref("mailto:alice@example.com"))
        assertTrue(isOpenableEditorLinkHref("tel:+123456"))
        assertFalse(isOpenableEditorLinkHref("/relative/path"))
        assertFalse(isOpenableEditorLinkHref("guide/intro"))
        assertFalse(isOpenableEditorLinkHref("javascript:alert(1)"))
        assertFalse(isOpenableEditorLinkHref(""))
    }
}
