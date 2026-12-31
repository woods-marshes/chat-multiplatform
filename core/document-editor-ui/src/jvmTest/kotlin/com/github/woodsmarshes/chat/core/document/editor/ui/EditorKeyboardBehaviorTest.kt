package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.canIndentListItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorKeyboardBehaviorTest {
    @Test
    fun paragraphNavigationShortcutsMoveAndExtendSelection() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("First"))),
                            TiptapParagraph(blockId = "p2", content = listOf(TiptapText("Second"))),
                            TiptapParagraph(blockId = "p3", content = listOf(TiptapText("Third"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()

            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.DirectionDown) }
            }
            waitForIdle()
            assertEquals(TextRange(5, 5), binding.state.selection)
            assertEquals(5, engine.selection.start)

            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.DirectionDown) }
            }
            waitForIdle()
            assertEquals(TextRange(12, 12), binding.state.selection)

            field.performKeyInput {
                withKeyDown(Key.AltLeft) { pressKey(Key.DirectionUp) }
            }
            waitForIdle()
            assertEquals(TextRange(6, 6), binding.state.selection)

            binding.performCommand { setSelection(2, 2) }
            waitForIdle()
            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) {
                    withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionDown) }
                }
            }
            waitForIdle()
            assertEquals(TextRange(2, 5), binding.state.selection)
            assertEquals(2, engine.selection.anchor)
            assertEquals(5, engine.selection.focus)
        }

    @Test
    fun paragraphNavigationCrossesCodeBlockLineFeeds() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "intro", content = listOf(TiptapText("Intro"))),
                            TiptapCodeBlock(
                                blockId = "code",
                                language = "kotlin",
                                text = "fun a()\nfun b()",
                            ),
                            TiptapParagraph(blockId = "outro", content = listOf(TiptapText("Outro"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            assertEquals("Intro\nfun a()\nfun b()\nOutro", engine.text)

            val expected = listOf(5, 13, 21)
            for (offset in expected) {
                field.performKeyInput {
                    withKeyDown(Key.CtrlLeft) { pressKey(Key.DirectionDown) }
                }
                waitForIdle()
                assertEquals(TextRange(offset, offset), binding.state.selection)
            }
        }

    @Test
    fun readOnlyAllowsParagraphNavigationButBlocksEditingShortcuts() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("Hello"))),
                            TiptapParagraph(blockId = "p2", content = listOf(TiptapText("World"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                        readOnly = true,
                    )
                }
            }
            waitForIdle()
            val field =
                onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            field.performTouchInput { click(center) }
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()

            field.performKeyInput { pressKey(Key.Enter) }
            field.performKeyInput { pressKey(Key.Backspace) }
            field.performKeyInput { pressKey(Key.Delete) }
            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.B) }
            }
            waitForIdle()
            assertEquals("Hello\nWorld", engine.text)
            assertEquals("Hello\nWorld", binding.state.text.toString())

            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.DirectionDown) }
            }
            waitForIdle()
            assertEquals(TextRange(5, 5), binding.state.selection)
            assertEquals(5, engine.selection.start)
        }

    @Test
    fun listTabIndentsOnlyWhenPossibleAndShiftTabOutdents() =
        runComposeUiTest {
            val list =
                TiptapBulletList(
                    blockId = "list",
                    items =
                        listOf(
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "p1",
                                        content = listOf(TiptapText("one")),
                                    ),
                                ),
                            ),
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "p2",
                                        content = listOf(TiptapText("two")),
                                    ),
                                ),
                            ),
                        ),
                )
            val engine = TiptapEditorState(TiptapDocument(listOf(list)))
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            binding.performCommand { setSelection(1, 1) }
            waitForIdle()
            assertFalse(engine.canIndentListItem())

            field.performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
            val unchanged = engine.tiptapDocument.blocks.single() as TiptapBulletList
            assertEquals(2, unchanged.items.size)
            assertTrue(unchanged.items.none { block -> block.content.any { it is TiptapBulletList } })

            field.performClick()
            binding.performCommand { setSelection(5, 5) }
            waitForIdle()
            assertTrue(engine.canIndentListItem())
            field.performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
            val indented = engine.tiptapDocument.blocks.single() as TiptapBulletList
            assertEquals(1, indented.items.size)
            assertTrue(
                indented.items
                    .single()
                    .content
                    .any { it is TiptapBulletList },
            )

            field.performKeyInput {
                withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) }
            }
            waitForIdle()
            val restored = engine.tiptapDocument.blocks.single() as TiptapBulletList
            assertEquals(2, restored.items.size)
        }

    @Test
    fun codeBlockTabStillInsertsSpaces() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapCodeBlock(blockId = "code", language = "kotlin", text = "abc"),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            binding.performCommand { setSelection(1, 1) }
            waitForIdle()
            field.performKeyInput { pressKey(Key.Tab) }
            waitForIdle()
            assertEquals("a  bc", engine.text)
            assertEquals("a  bc", binding.state.text.toString())

            field.performKeyInput {
                withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) }
            }
            waitForIdle()
            assertEquals("a  bc", engine.text)
        }

    @Test
    fun repeatedBackspaceAndDeleteApplyEveryKeyDown() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(blockId = "p", content = listOf(TiptapText("abcdef")))),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            binding.performCommand { setSelection(6, 6) }
            waitForIdle()

            field.performKeyInput {
                pressKey(Key.Backspace)
                pressKey(Key.Backspace)
                pressKey(Key.Backspace)
            }
            waitForIdle()
            assertEquals("abc", engine.text)
            assertEquals("abc", binding.state.text.toString())
            assertEquals(TextRange(3, 3), binding.state.selection)

            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            field.performKeyInput {
                pressKey(Key.Delete)
                pressKey(Key.Delete)
            }
            waitForIdle()
            assertEquals("c", engine.text)
            assertEquals("c", binding.state.text.toString())
            assertEquals(TextRange(0, 0), binding.state.selection)
        }
}
