package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ArticleHistoryOverlayUiTest {
    @Test
    fun confirmOverlayIgnoresCardTapsAndInvokesButtons() =
        runComposeUiTest {
            var confirmed = 0
            var dismissed = 0
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(themeBrand = ThemeBrand.MATERIAL3),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.size(600.dp, 520.dp)) {
                            ArticleConfirmOverlay(
                                title = "确认恢复",
                                message = "说明文字",
                                confirmLabel = "恢复",
                                busy = false,
                                error = "一个错误",
                                onConfirm = { confirmed++ },
                                onDismiss = { dismissed++ },
                            )
                        }
                    }
                }
            }

            onNodeWithText("说明文字").performClick()
            assertEquals(0, dismissed)
            assertEquals(0, confirmed)

            onNodeWithText("恢复").performClick()
            assertEquals(1, confirmed)
            assertEquals(0, dismissed)

            onNodeWithText(ZhStrings.cancel).performClick()
            assertEquals(1, dismissed)
        }

    @Test
    fun busyConfirmOverlayDisablesBothActions() =
        runComposeUiTest {
            val busy = mutableStateOf(false)
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(themeBrand = ThemeBrand.MATERIAL3),
                ) {
                    MaterialTheme {
                        Box(modifier = Modifier.size(600.dp, 520.dp)) {
                            ArticleConfirmOverlay(
                                title = "确认恢复",
                                message = "说明文字",
                                confirmLabel = "恢复",
                                busy = busy.value,
                                error = null,
                                onConfirm = {},
                                onDismiss = {},
                            )
                        }
                    }
                }
            }

            runOnIdle { busy.value = true }
            waitForIdle()
            onNodeWithText(ZhStrings.cancel).assertIsNotEnabled()
            onAllNodes(isNotEnabled()).assertCountEquals(2)
        }
}
