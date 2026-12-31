package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.insertText
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertSame

@OptIn(ExperimentalTestApi::class)
class EditorOutputTransformationStabilityTest {
    @Test
    fun outputTransformationIdentityStaysStableAcrossDocumentEdits() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("ab")))),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
            var transformation: OutputTransformation? = null
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    val document = binding.document
                    val plan =
                        remember(document, style) {
                            buildEditorDisplayPlan(
                                presentation = document.presentation,
                                rawText = document.text,
                                style = style,
                                density = testEditorDensity,
                                imageHeightsPx = emptyMap(),
                            )
                        }
                    transformation =
                        rememberEditorOutputTransformation(
                            binding = binding,
                            plan = plan,
                            style = style,
                            density = testEditorDensity,
                            imageHeightsPx = emptyMap(),
                        )
                    Text(document.text)
                }
            }
            waitForIdle()
            val first = assertNotNull(transformation)

            binding.performCommand { insertText("c") }
            waitForIdle()
            assertSame(first, assertNotNull(transformation))
        }
}
