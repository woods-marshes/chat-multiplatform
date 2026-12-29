package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class EditorScrollbarPassiveTest {
    @Test
    fun passiveScrollbarExposesNoAccessibilityActions() =
        runComposeUiTest {
            setContent {
                MaterialTheme {
                    Box(modifier = Modifier.width(16.dp).height(400.dp)) {
                        EditorScrollbar(
                            scrollState = ScrollState(0),
                            viewportHeightPx = 400,
                            thumbColor = Color.Gray,
                            interactive = false,
                        )
                        EditorScrollbar(
                            scrollState = ScrollState(0),
                            viewportHeightPx = 400,
                            thumbColor = Color.Gray,
                            interactive = true,
                        )
                    }
                }
            }
            waitForIdle()

            onAllNodesWithContentDescription("Editor scrollbar").assertCountEquals(1)
        }
}
