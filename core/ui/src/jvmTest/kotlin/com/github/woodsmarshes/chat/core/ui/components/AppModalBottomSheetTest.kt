package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.defaultTextStyles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

@OptIn(ExperimentalTestApi::class)
class AppModalBottomSheetTest {
    @Test
    fun hiddenSheetComposesNoContent() =
        runComposeUiTest {
            var contentComposed = false
            setContent {
                Material3TestTheme {
                    AppModalBottomSheet(
                        show = false,
                        onDismissRequest = {},
                    ) {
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
    fun material3SheetShowsDismissesAndFinishesOncePerCycle() =
        runComposeUiTest {
            var show by mutableStateOf(true)
            var contentMounted = false
            var contentMountedAtFinish = true
            var dismissRequests = 0
            var finished = 0
            setContent {
                Material3TestTheme {
                    AppModalBottomSheet(
                        show = show,
                        onDismissRequest = { dismissRequests++ },
                        title = "Sheet title",
                        onDismissFinished = {
                            finished++
                            contentMountedAtFinish = contentMounted
                        },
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

            show = false
            waitForIdle()
            onNodeWithText("Sheet content").assertDoesNotExist()
            assertEquals(1, finished)
            assertFalse(contentMountedAtFinish)
            assertEquals(0, dismissRequests)

            show = true
            waitForIdle()
            onNodeWithText("Sheet content").assertExists()
            assertEquals(1, finished)

            show = false
            waitForIdle()
            onNodeWithText("Sheet content").assertDoesNotExist()
            assertEquals(2, finished)
            assertEquals(0, dismissRequests)
        }

    @Test
    fun leavingCompositionWhileShownDoesNotFinish() =
        runComposeUiTest {
            var visible by mutableStateOf(true)
            var finished = 0
            setContent {
                Material3TestTheme {
                    if (visible) {
                        AppModalBottomSheet(
                            show = true,
                            onDismissRequest = {},
                            title = "Sheet title",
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

    @Test
    fun togglingShowTrueThenFalseBeforeShowingDoesNotFinish() =
        runComposeUiTest {
            var show by mutableStateOf(false)
            var finished = 0
            setContent {
                Material3TestTheme {
                    AppModalBottomSheet(
                        show = show,
                        onDismissRequest = {},
                        onDismissFinished = { finished++ },
                    ) {
                        Text("Sheet content")
                    }
                }
            }
            waitForIdle()

            show = true
            show = false
            waitForIdle()
            onNodeWithText("Sheet content").assertDoesNotExist()
            assertEquals(0, finished)
        }

    @Test
    fun miuixSheetShowsAndFinishesOnDismiss() =
        runComposeUiTest {
            var show by mutableStateOf(true)
            var finished = 0
            setContent {
                MiuixTestTheme {
                    AppModalBottomSheet(
                        show = show,
                        onDismissRequest = {},
                        title = "Miuix sheet",
                        onDismissFinished = { finished++ },
                    ) {
                        Text("Miuix content")
                    }
                }
            }
            waitForIdle()

            onNodeWithText("Miuix sheet").assertExists()
            onNodeWithText("Miuix content").assertExists()
            assertEquals(0, finished)

            show = false
            waitForIdle()
            onNodeWithText("Miuix content").assertDoesNotExist()
            assertEquals(1, finished)

            show = true
            waitForIdle()
            onNodeWithText("Miuix content").assertExists()
            assertEquals(1, finished)

            show = false
            waitForIdle()
            onNodeWithText("Miuix content").assertDoesNotExist()
            assertEquals(2, finished)
        }
}

@Composable
private fun Material3TestTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
    ) {
        MaterialTheme(content = content)
    }
}

@Composable
private fun MiuixTestTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalThemeConfig provides ThemeConfig(ThemeBrand.MIUIX, DarkThemeConfig.LIGHT),
    ) {
        MiuixTheme(
            colors = miuixLightColorScheme(),
            textStyles = defaultTextStyles(),
            content = content,
        )
    }
}
