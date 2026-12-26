package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OutputTransformationPrototypeTest {
    @Test
    fun virtualBlockLineForNewlineKeepsRawTextAndReportsDisplayLayout() =
        runComposeUiTest {
            val state = TextFieldState(initialText = "A\nB")
            var displayedText = ""
            var lineCount = 0
            setContent {
                MaterialTheme {
                    PrototypeEditor(
                        state = state,
                        onLayout = { text, lines ->
                            displayedText = text
                            lineCount = lines
                        },
                    )
                }
            }
            waitForIdle()
            assertTrue(displayedText.contains('\n'), "Expected transformed layout text, got '$displayedText'")
            assertEquals(3, lineCount, "Expected a virtual block line between A and B; displayed='$displayedText'")
            assertEquals("A\nB", state.text.toString(), "Raw field text must stay canonical")

            onNodeWithText("A\nB").assertIsDisplayed()
            state.edit { placeCursorAtEnd() }
            onNodeWithText("A\nB").performTextInput("Z")
            waitForIdle()
            assertEquals("A\nBZ", state.text.toString())
        }

    @Composable
    private fun PrototypeEditor(
        state: TextFieldState,
        onLayout: (String, Int) -> Unit,
    ) {
        val transformation =
            remember {
                OutputTransformation {
                    val raw = asCharSequence().toString()
                    val newline = raw.indexOf('\n')
                    if (newline >= 0) {
                        replace(newline, newline + 1, "\n\u200B\n")
                    }
                }
            }
        BasicTextField(
            state = state,
            modifier = Modifier.width(320.dp),
            textStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Color.Black),
            outputTransformation = transformation,
            lineLimits = TextFieldLineLimits.MultiLine(),
            onTextLayout = { resultProvider ->
                val result = resultProvider() ?: return@BasicTextField
                onLayout(result.layoutInput.text.text, result.lineCount)
            },
        )
    }
}
