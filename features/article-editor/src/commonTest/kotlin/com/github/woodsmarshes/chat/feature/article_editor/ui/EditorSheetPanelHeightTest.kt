package com.github.woodsmarshes.chat.feature.articleeditor.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorSheetPanelHeightTest {
    @Test
    fun ignoresTransientTinyImeHeights() {
        assertEquals(
            735,
            resolveEditorSheetPanelHeight(
                currentImeHeightPx = 1,
                lastImeHeightPx = 1,
                fallbackPanelHeightPx = 735,
                minimumImeHeightPx = 214,
            ),
        )
    }

    @Test
    fun prefersVisibleKeyboardHeightThenLastKeyboardHeight() {
        assertEquals(
            900,
            resolveEditorSheetPanelHeight(
                currentImeHeightPx = 900,
                lastImeHeightPx = 800,
                fallbackPanelHeightPx = 735,
                minimumImeHeightPx = 214,
            ),
        )
        assertEquals(
            800,
            resolveEditorSheetPanelHeight(
                currentImeHeightPx = 0,
                lastImeHeightPx = 800,
                fallbackPanelHeightPx = 735,
                minimumImeHeightPx = 214,
            ),
        )
    }

    @Test
    fun keepsFullKeyboardHeightAcrossShrinkAnimation() {
        var last = 0
        listOf(900, 650, 420, 260, 190, 1, 0).forEach { height ->
            last =
                updatedLastImeHeightPx(
                    previousPx = last,
                    currentPx = height,
                    minimumImeHeightPx = 214,
                )
        }
        assertEquals(900, last)
    }

    @Test
    fun sheetOpenedWithoutKeyboardDoesNotSwapInTheQuickBar() {
        assertFalse(
            editorQuickBarShouldShow(
                keyboardVisible = false,
                editorPanelActive = true,
                handoffActive = false,
            ),
        )
        assertTrue(
            editorQuickBarShouldShow(
                keyboardVisible = false,
                editorPanelActive = true,
                handoffActive = true,
            ),
        )
        assertTrue(
            editorQuickBarShouldShow(
                keyboardVisible = true,
                editorPanelActive = false,
                handoffActive = false,
            ),
        )
    }

    @Test
    fun sheetInsetIsOnlyReservedForImeHandoff() {
        assertFalse(
            editorShouldReserveSheetInset(
                keyboardVisible = false,
                restoreImeAfterModal = false,
                awaitingEditorImeRestore = false,
            ),
        )
        assertTrue(
            editorShouldReserveSheetInset(
                keyboardVisible = false,
                restoreImeAfterModal = true,
                awaitingEditorImeRestore = false,
            ),
        )
        assertTrue(
            editorShouldReserveSheetInset(
                keyboardVisible = true,
                restoreImeAfterModal = false,
                awaitingEditorImeRestore = false,
            ),
        )
    }

    @Test
    fun caretAutoScrollPausesDuringSheetsAndImeHandoff() {
        assertFalse(
            editorCaretEnsureAllowed(
                keyboardVisible = true,
                bodyFocused = true,
                sheetActive = true,
                imeHandoffActive = false,
            ),
        )
        assertFalse(
            editorCaretEnsureAllowed(
                keyboardVisible = true,
                bodyFocused = true,
                sheetActive = false,
                imeHandoffActive = true,
            ),
        )
        assertTrue(
            editorCaretEnsureAllowed(
                keyboardVisible = true,
                bodyFocused = true,
                sheetActive = false,
                imeHandoffActive = false,
            ),
        )
    }

    @Test
    fun dismissingSheetDoesNotFollowTheRestoringKeyboard() {
        assertFalse(shouldApplyEditorSheetImePadding(show = false, handoffImeHiding = false))
        assertFalse(shouldApplyEditorSheetImePadding(show = true, handoffImeHiding = true))
        assertTrue(shouldApplyEditorSheetImePadding(show = true, handoffImeHiding = false))
    }

    @Test
    fun formatToolbarExpandsWhenEnabledAndKeyboardIsVisible() {
        assertTrue(editorFormatToolbarAutoExpand(keyboardVisible = true, showFormatToolbar = true))
        assertFalse(editorFormatToolbarAutoExpand(keyboardVisible = true, showFormatToolbar = false))
        assertFalse(editorFormatToolbarAutoExpand(keyboardVisible = false, showFormatToolbar = true))
    }

    @Test
    fun tapsAboveBodyEditorDoNotFocusBody() {
        assertFalse(bodyTapTargetsEditor(rootY = 200f, bodyBottom = 400f))
        assertFalse(bodyTapTargetsEditor(rootY = 400f, bodyBottom = 400f))
        assertTrue(bodyTapTargetsEditor(rootY = 900f, bodyBottom = 400f))
    }

    @Test
    fun formatToolbarDefaultsOffForImeDrivenChrome() {
        assertFalse(defaultFormatToolbarVisible(imeDrivenPlatform = true))
        assertTrue(defaultFormatToolbarVisible(imeDrivenPlatform = false))
    }

    @Test
    fun caretOnlyScrollsWhenTheQuickBarCoversTheLine() {
        assertEquals(
            120,
            editorCaretBottomScrollTarget(
                currentScrollPx = 120,
                maxScrollPx = 600,
                caretBottomPx = 960f,
                quickBarTopPx = 1000f,
                clearancePx = 20f,
            ),
        )
        assertEquals(
            164,
            editorCaretBottomScrollTarget(
                currentScrollPx = 120,
                maxScrollPx = 600,
                caretBottomPx = 1024f,
                quickBarTopPx = 1000f,
                clearancePx = 20f,
            ),
        )
        assertEquals(
            600,
            editorCaretBottomScrollTarget(
                currentScrollPx = 560,
                maxScrollPx = 600,
                caretBottomPx = 1100f,
                quickBarTopPx = 1000f,
                clearancePx = 20f,
            ),
        )
    }
}
