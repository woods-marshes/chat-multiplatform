package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorCodeHighlightTest {
    @Test
    fun codeBlockTokensUseConfiguredHighlightColors() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapCodeBlock(
                                blockId = "code",
                                language = "kotlin",
                                text = "val answer = 42",
                            ),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val baseStyle = testEditorDocumentStyle()
            val keywordColor = Color(0xFF123456)
            val style =
                baseStyle.copy(
                    codeBlock =
                        baseStyle.codeBlock.copy(
                            highlightColors =
                                baseStyle.codeBlock.highlightColors.copy(keyword = keywordColor),
                        ),
                )
            var layout: TextLayoutResult? = null
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = style,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val result = assertNotNull(layout)
            assertTrue(
                result.layoutInput.text.spanStyles
                    .any { it.item.color == keywordColor },
                "Expected keyword highlight color in ${result.layoutInput.text.spanStyles}",
            )
        }
}
