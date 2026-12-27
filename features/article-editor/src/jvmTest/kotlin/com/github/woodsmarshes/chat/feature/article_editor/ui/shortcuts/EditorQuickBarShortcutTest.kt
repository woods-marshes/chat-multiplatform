package com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapNativeEditor
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class EditorQuickBarShortcutTest {
    @Test
    fun altDigitInvokesMatchingItemOnlyWithoutCtrlOrShift() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("Hi")))),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val triggered = mutableListOf<String>()
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        onShortcutKeyEvent = { event ->
                            handleEditorQuickBarKeyEvent(
                                event = event,
                                items = defaultEditorQuickBarItems(),
                                compositionActive = false,
                                onExecute = { triggered += it.id },
                            )
                        },
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            field.performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.One) }
            }
            waitForIdle()
            assertEquals(listOf("default-dash"), triggered)
            assertEquals("Hi", binding.state.text.toString())

            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) {
                    withKeyDown(Key.AltLeft) { pressKey(Key.One) }
                }
            }
            waitForIdle()
            assertEquals(listOf("default-dash"), triggered)
            assertEquals(
                1,
                engine.snapshot.document.presentation.lines
                    .first()
                    .headingLevel,
            )

            field.performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.Zero) }
            }
            waitForIdle()
            assertEquals(listOf("default-dash", "default-redo"), triggered)
        }
}
