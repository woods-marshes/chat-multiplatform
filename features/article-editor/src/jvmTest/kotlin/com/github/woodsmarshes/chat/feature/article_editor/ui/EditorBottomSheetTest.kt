package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorBottomSheetTest {
    @Test
    fun hiddenSheetComposesNoContent() =
        runComposeUiTest {
            var contentComposed = false
            setContent {
                MaterialTheme {
                    EditorInlineBottomSheet(show = false, onDismissRequest = {}) {
                        contentComposed = true
                        Text("Sheet content")
                    }
                }
            }
            waitForIdle()
            assertFalse(contentComposed)
            onNodeWithText("Sheet content").assertDoesNotExist()
        }

    @Test
    fun shownSheetRendersAndDismissFinishedFiresOncePerCycle() =
        runComposeUiTest {
            var show by mutableStateOf(true)
            var contentMounted = false
            var contentMountedAtFinish = true
            var finished = 0
            val mountedChanges = mutableListOf<Boolean>()
            setContent {
                MaterialTheme {
                    EditorInlineBottomSheet(
                        show = show,
                        onDismissRequest = {},
                        title = "Sheet title",
                        onDismissFinished = {
                            finished++
                            contentMountedAtFinish = contentMounted
                        },
                        onMountedChanged = { mountedChanges += it },
                    ) {
                        DisposableEffect(Unit) {
                            contentMounted = true
                            onDispose { contentMounted = false }
                        }
                        Text("Sheet content")
                    }
                }
            }
            waitForIdle()
            onNodeWithText("Sheet title").assertExists()
            onNodeWithText("Sheet content").assertExists()
            assertTrue(contentMounted)
            assertEquals(0, finished)
            assertEquals(listOf(true), mountedChanges)

            show = false
            waitForIdle()
            onNodeWithText("Sheet content").assertDoesNotExist()
            assertEquals(1, finished)
            assertFalse(contentMountedAtFinish)
            assertEquals(listOf(true, false), mountedChanges)

            show = true
            waitForIdle()
            onNodeWithText("Sheet content").assertExists()
            assertEquals(1, finished)
            assertEquals(listOf(true, false, true), mountedChanges)

            show = false
            waitForIdle()
            onNodeWithText("Sheet content").assertDoesNotExist()
            assertEquals(2, finished)
            assertEquals(listOf(true, false, true, false), mountedChanges)
        }

    @Test
    fun leavingCompositionWhileShownDoesNotFinish() =
        runComposeUiTest {
            var visible by mutableStateOf(true)
            var finished = 0
            setContent {
                MaterialTheme {
                    if (visible) {
                        EditorInlineBottomSheet(
                            show = true,
                            onDismissRequest = {},
                            onDismissFinished = { finished++ },
                        ) {
                            Text("Sheet content")
                        }
                    }
                }
            }
            waitForIdle()
            onNodeWithText("Sheet content").assertExists()
            visible = false
            waitForIdle()
            onNodeWithText("Sheet content").assertDoesNotExist()
            assertEquals(0, finished)
        }
}
