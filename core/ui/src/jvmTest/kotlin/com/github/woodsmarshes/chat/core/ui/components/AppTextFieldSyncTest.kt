package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppTextFieldSyncTest {
    @Test
    fun staleParentEchoDoesNotOverwriteNewerTyping() =
        runComposeUiTest {
            var value by mutableStateOf("A")
            val reported = mutableListOf<String>()
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(ThemeBrand.MATERIAL3, DarkThemeConfig.LIGHT),
                ) {
                    MaterialTheme {
                        AppTextField(
                            value = value,
                            onValueChange = {
                                reported += it
                                value = it
                            },
                            label = "Name",
                        )
                    }
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performTextInput("B")
            waitForIdle()
            field.performTextInput("C")
            waitForIdle()
            assertEquals(listOf("AB", "ABC"), reported)

            // Simulate an older parent emission arriving after newer typing.
            value = "AB"
            waitForIdle()
            field.assertTextContains("ABC")
            assertEquals(listOf("AB", "ABC"), reported)

            value = "X"
            waitForIdle()
            field.assertTextContains("X")
        }
}
