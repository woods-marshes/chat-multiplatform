package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PureWriterQuickBarSheetTest {
    @Test
    fun editSheetSwitchesToFunctionTogglesIconOnlySavesMovesAndDeletes() =
        runComposeUiTest {
            var saved: EditorQuickBarItem? = null
            val moves = mutableListOf<Int>()
            var deleted = 0
            var dismissed = 0
            val initial = quickBarText("item-1", "——", "破折号")
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(themeBrand = ThemeBrand.MATERIAL3),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.width(420.dp)) {
                            PureWriterQuickBarItemDialog(
                                initial = initial,
                                canMoveLeft = true,
                                canMoveRight = false,
                                onDismiss = { dismissed++ },
                                onSave = { saved = it },
                                onMove = { moves += it },
                                onDelete = { deleted++ },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithText(ZhStrings.editorQuickBarDialogEdit).assertIsDisplayed()
            onNodeWithText(ZhStrings.editorQuickBarSheetSubtitle).assertIsDisplayed()

            onNodeWithContentDescription(ZhStrings.editorQuickBarDeleteCd)
                .assertIsDisplayed()
                .performClick()
            waitForIdle()
            assertEquals(1, deleted)

            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveLeftCd)
                .assertIsDisplayed()
                .performClick()
            waitForIdle()
            assertEquals(listOf(-1), moves)
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveRightCd).assertIsNotEnabled()

            onNodeWithContentDescription(ZhStrings.editorQuickBarSaveCd).performClick()
            waitForIdle()
            val savedText = assertNotNull(saved)
            assertEquals("item-1", savedText.id)
            assertEquals(EditorQuickBarItemKind.TEXT, savedText.kind)
            assertEquals("——", savedText.content)
            assertEquals("破折号", savedText.title)

            saved = null
            onNodeWithText(ZhStrings.editorQuickBarMoveCursor)
                .performScrollTo()
                .performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.editorQuickBarMoveCursorHint)
                .performScrollTo()
                .assertIsDisplayed()

            onNodeWithText(ZhStrings.editorQuickBarIconOnly)
                .performScrollTo()
                .performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorQuickBarSaveCd).performClick()
            waitForIdle()
            val savedFunction = assertNotNull(saved)
            assertEquals("item-1", savedFunction.id)
            assertEquals(EditorQuickBarItemKind.FUNCTION, savedFunction.kind)
            assertEquals(EditorQuickBarFunction.MOVE_CURSOR, savedFunction.function)
            assertTrue(savedFunction.iconOnly)
            assertEquals("", savedFunction.title)
            assertEquals(0, dismissed)
        }

    @Test
    fun sheetVisibilityAndDismissFinishedAreForwarded() =
        runComposeUiTest {
            var show by mutableStateOf(true)
            var finished = 0
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(themeBrand = ThemeBrand.MATERIAL3),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.width(420.dp)) {
                            PureWriterQuickBarItemDialog(
                                initial = quickBarText("item-1", "——", "破折号"),
                                show = show,
                                onDismiss = {},
                                onDismissFinished = { finished++ },
                                onSave = {},
                            )
                        }
                    }
                }
            }
            waitForIdle()
            onNodeWithText(ZhStrings.editorQuickBarDialogEdit).assertIsDisplayed()
            assertEquals(0, finished)

            show = false
            waitForIdle()
            onNodeWithText(ZhStrings.editorQuickBarDialogEdit).assertDoesNotExist()
            assertEquals(1, finished)

            show = true
            waitForIdle()
            onNodeWithText(ZhStrings.editorQuickBarDialogEdit).assertIsDisplayed()
            assertEquals(1, finished)
        }

    @Test
    fun newItemSheetHidesItemActionsAndRequiresTextBeforeSaving() =
        runComposeUiTest {
            var saved: EditorQuickBarItem? = null
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(themeBrand = ThemeBrand.MATERIAL3),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.width(420.dp)) {
                            PureWriterQuickBarItemDialog(
                                initial = null,
                                onDismiss = {},
                                onSave = { saved = it },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithText(ZhStrings.editorQuickBarDialogNew).assertIsDisplayed()
            onNodeWithContentDescription(ZhStrings.editorQuickBarDeleteCd).assertDoesNotExist()
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveLeftCd).assertDoesNotExist()
            onNodeWithContentDescription(ZhStrings.editorQuickBarMoveRightCd).assertDoesNotExist()
            onNodeWithContentDescription(ZhStrings.editorQuickBarSaveCd).assertIsNotEnabled()

            saved = null
            onNodeWithText(ZhStrings.editorQuickBarPaste)
                .performScrollTo()
                .performClick()
            waitForIdle()
            onNodeWithContentDescription(ZhStrings.editorQuickBarSaveCd)
                .assertIsDisplayed()
                .performClick()
            waitForIdle()
            val savedFunction = assertNotNull(saved)
            assertTrue(savedFunction.id.isNotBlank())
            assertEquals(EditorQuickBarItemKind.FUNCTION, savedFunction.kind)
            assertEquals(EditorQuickBarFunction.PASTE, savedFunction.function)
            assertFalse(savedFunction.iconOnly)
        }
}
