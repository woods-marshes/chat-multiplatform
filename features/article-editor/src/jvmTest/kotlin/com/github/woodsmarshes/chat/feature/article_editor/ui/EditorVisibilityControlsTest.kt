package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorContentWidth
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarConfig
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.defaultEditorQuickBarConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorVisibilityControlsTest {
    @Test
    fun topBarButtonsToggleVisibilityAndExposeCurrentState() =
        runComposeUiTest {
            var config by mutableStateOf(defaultEditorQuickBarConfig())
            setContent {
                MaterialTheme {
                    EditorVisibilityButtons(
                        config = config,
                        showFormatToggle = true,
                        onConfigChange = { config = it },
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorVisibilityHideFormat)
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        ZhStrings.editorVisibilityStateShown,
                    ),
                ).performClick()
            waitForIdle()
            assertFalse(config.showFormatToolbar)

            onNodeWithContentDescription(ZhStrings.editorVisibilityShowFormat)
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        ZhStrings.editorVisibilityStateHidden,
                    ),
                ).performClick()
            waitForIdle()
            assertTrue(config.showFormatToolbar)

            onNodeWithContentDescription(
                ZhStrings.editorVisibilityCdWithHint(
                    ZhStrings.editorVisibilityActionHide(ZhStrings.editorVisibilityQuickBar),
                    ZhStrings.editorVisibilityQuickBarHintHidden,
                ),
            ).performClick()
            waitForIdle()
            assertFalse(config.showQuickBar)
            onNodeWithContentDescription(
                ZhStrings.editorVisibilityCdWithHint(
                    ZhStrings.editorVisibilityActionShow(ZhStrings.editorVisibilityQuickBar),
                    ZhStrings.editorVisibilityQuickBarHint,
                ),
            ).assertExists()
        }

    @Test
    fun compactStatusBarMenuTogglesBothBarsAndRestoresFocusAfterAction() =
        runComposeUiTest {
            var config by mutableStateOf(EditorQuickBarConfig(showQuickBar = false))
            var restoredFocusCount = 0
            setContent {
                MaterialTheme {
                    EditorVisibilityButtons(
                        config = config,
                        showFormatToggle = true,
                        onConfigChange = { config = it },
                        statusBar = true,
                        onAfterToggle = { restoredFocusCount++ },
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorVisibilitySettings).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorVisibilityHideFormat).performClick()
            waitForIdle()
            assertFalse(config.showFormatToolbar)
            assertEquals(1, restoredFocusCount)

            onNodeWithContentDescription(ZhStrings.editorVisibilitySettings).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorVisibilityShowQuickBar).performClick()
            waitForIdle()
            assertTrue(config.showQuickBar)
            assertEquals(2, restoredFocusCount)

            onNodeWithContentDescription(ZhStrings.editorVisibilitySettings).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorVisibilityQuickBarHintHidden).assertExists()
        }

    @Test
    fun compactChromeBreakpointSwitchesAt680Dp() {
        assertTrue(isCompactEditorChrome(windowWidthPx = 679, density = Density(1f)))
        assertFalse(isCompactEditorChrome(windowWidthPx = 680, density = Density(1f)))
        assertTrue(isCompactEditorChrome(windowWidthPx = 1359, density = Density(2f)))
        assertFalse(isCompactEditorChrome(windowWidthPx = 1360, density = Density(2f)))
    }

    @Test
    fun topBarWidthButtonCyclesModesWithoutChangingToolbarFlags() =
        runComposeUiTest {
            var config by mutableStateOf(defaultEditorQuickBarConfig())
            setContent {
                MaterialTheme {
                    EditorVisibilityButtons(
                        config = config,
                        showFormatToggle = true,
                        onConfigChange = { config = it },
                    )
                }
            }
            waitForIdle()
            val comfortable = EditorContentWidth.COMFORTABLE.label(ZhStrings)
            val wide = EditorContentWidth.WIDE.label(ZhStrings)
            val full = EditorContentWidth.FULL.label(ZhStrings)
            onNodeWithContentDescription(ZhStrings.editorVisibilityWidthCd(comfortable))
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        ZhStrings.editorVisibilityWidthState(comfortable),
                    ),
                ).performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.WIDE, config.contentWidth)
            assertTrue(config.showFormatToolbar)
            assertTrue(config.showQuickBar)

            onNodeWithContentDescription(ZhStrings.editorVisibilityWidthCd(wide))
                .assert(
                    SemanticsMatcher.expectValue(
                        SemanticsProperties.StateDescription,
                        ZhStrings.editorVisibilityWidthState(wide),
                    ),
                ).performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.FULL, config.contentWidth)

            onNodeWithContentDescription(ZhStrings.editorVisibilityWidthCd(full)).performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.COMFORTABLE, config.contentWidth)
        }

    @Test
    fun compactStatusBarMenuSelectsPageWidthAndRestoresFocus() =
        runComposeUiTest {
            var config by mutableStateOf(defaultEditorQuickBarConfig())
            var restoredFocusCount = 0
            setContent {
                MaterialTheme {
                    EditorVisibilityButtons(
                        config = config,
                        showFormatToggle = true,
                        onConfigChange = { config = it },
                        statusBar = true,
                        onAfterToggle = { restoredFocusCount++ },
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorVisibilitySettings).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorVisibilityWidthTitle).assertExists()
            onNodeWithText(EditorContentWidth.WIDE.label(ZhStrings)).performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.WIDE, config.contentWidth)
            assertTrue(config.showFormatToolbar)
            assertTrue(config.showQuickBar)
            assertEquals(1, restoredFocusCount)

            onNodeWithContentDescription(ZhStrings.editorVisibilitySettings).performClick()
            waitForIdle()
            onNodeWithText(EditorContentWidth.FULL.label(ZhStrings)).performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.FULL, config.contentWidth)
            assertEquals(2, restoredFocusCount)
        }

    @Test
    fun compactStatusBarHidesFormatToggleForReadOnlyReview() =
        runComposeUiTest {
            var config by mutableStateOf(defaultEditorQuickBarConfig())
            setContent {
                MaterialTheme {
                    EditorVisibilityButtons(
                        config = config,
                        showFormatToggle = false,
                        onConfigChange = { config = it },
                        statusBar = true,
                    )
                }
            }
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorVisibilitySettings).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorVisibilityHideFormat).assertDoesNotExist()
            onNodeWithText(ZhStrings.editorVisibilityHideQuickBar).performClick()
            waitForIdle()
            assertFalse(config.showQuickBar)
            assertTrue(config.showFormatToolbar)
        }
}
