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
            onNodeWithContentDescription("隐藏格式栏")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已显示"))
                .performClick()
            waitForIdle()
            assertFalse(config.showFormatToolbar)

            onNodeWithContentDescription("显示格式栏")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "已隐藏"))
                .performClick()
            waitForIdle()
            assertTrue(config.showFormatToolbar)

            onNodeWithContentDescription("隐藏快捷栏，隐藏后 Alt+数字仍可用").performClick()
            waitForIdle()
            assertFalse(config.showQuickBar)
            onNodeWithContentDescription("显示快捷栏，Alt+数字仍可用").assertExists()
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
            onNodeWithContentDescription("显示设置").performClick()
            waitForIdle()
            onNodeWithText("隐藏格式栏").performClick()
            waitForIdle()
            assertFalse(config.showFormatToolbar)
            assertEquals(1, restoredFocusCount)

            onNodeWithContentDescription("显示设置").performClick()
            waitForIdle()
            onNodeWithText("显示快捷栏").performClick()
            waitForIdle()
            assertTrue(config.showQuickBar)
            assertEquals(2, restoredFocusCount)

            onNodeWithContentDescription("显示设置").performClick()
            waitForIdle()
            onNodeWithText("隐藏后 Alt+数字仍可用").assertExists()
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
            onNodeWithContentDescription("页面宽度：舒适")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "当前：舒适"))
                .performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.WIDE, config.contentWidth)
            assertTrue(config.showFormatToolbar)
            assertTrue(config.showQuickBar)

            onNodeWithContentDescription("页面宽度：宽屏")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "当前：宽屏"))
                .performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.FULL, config.contentWidth)

            onNodeWithContentDescription("页面宽度：铺满").performClick()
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
            onNodeWithContentDescription("显示设置").performClick()
            waitForIdle()
            onNodeWithText("页面宽度").assertExists()
            onNodeWithText("宽屏").performClick()
            waitForIdle()
            assertEquals(EditorContentWidth.WIDE, config.contentWidth)
            assertTrue(config.showFormatToolbar)
            assertTrue(config.showQuickBar)
            assertEquals(1, restoredFocusCount)

            onNodeWithContentDescription("显示设置").performClick()
            waitForIdle()
            onNodeWithText("铺满").performClick()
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
            onNodeWithContentDescription("显示设置").performClick()
            waitForIdle()
            onNodeWithText("隐藏格式栏").assertDoesNotExist()
            onNodeWithText("隐藏快捷栏").performClick()
            waitForIdle()
            assertFalse(config.showQuickBar)
            assertTrue(config.showFormatToolbar)
        }
}
