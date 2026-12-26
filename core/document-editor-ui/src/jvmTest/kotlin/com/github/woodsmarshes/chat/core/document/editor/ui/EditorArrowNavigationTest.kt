package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorArrowNavigationTest {
    private fun threeParagraphs(): TiptapDocument =
        TiptapDocument(
            listOf(
                TiptapParagraph(blockId = "p1", content = listOf(TiptapText("First"))),
                TiptapParagraph(blockId = "p2", content = listOf(TiptapText("Second"))),
                TiptapParagraph(blockId = "p3", content = listOf(TiptapText("Third"))),
            ),
        )

    private fun ComposeUiTest.editorNode() = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))

    private fun ComposeUiTest.assertEditorFocused() {
        val config = editorNode().fetchSemanticsNode().config
        assertTrue(
            config.contains(SemanticsProperties.Focused) && config[SemanticsProperties.Focused],
            "Editor must retain focus after arrow navigation",
        )
    }

    @Test
    fun plainArrowsCrossParagraphsAndNeverEscapeToSurroundingControls() =
        runComposeUiTest {
            val engine = TiptapEditorState(threeParagraphs())
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    Column(modifier = Modifier.width(420.dp)) {
                        Button(onClick = {}) { Text("Top toolbar") }
                        LaunchedEffect(binding) { binding.observeStateChanges() }
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.width(420.dp),
                            style = testEditorDocumentStyle(),
                        )
                        Button(onClick = {}) { Text("Bottom toolbar") }
                    }
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            waitForIdle()

            // Right/Left cross paragraph separators instead of sticking on virtual anchor chars.
            binding.performCommand { setSelection(5, 5) }
            waitForIdle()
            pressArrow(Key.DirectionRight)
            assertEquals(6, binding.state.selection.start)
            pressArrow(Key.DirectionLeft)
            assertEquals(5, binding.state.selection.start)
            binding.performCommand { setSelection(6, 6) }
            waitForIdle()
            pressArrow(Key.DirectionLeft)
            assertEquals(5, binding.state.selection.start)

            // Up/Down skip the virtual spacer line between blocks and preserve the horizontal slot.
            binding.performCommand { setSelection(6, 6) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(0, binding.state.selection.start)
            binding.performCommand { setSelection(8, 8) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(3, binding.state.selection.start)
            binding.performCommand { setSelection(8, 8) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(15, binding.state.selection.start)
            binding.performCommand { setSelection(13, 13) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(6, binding.state.selection.start)
            binding.performCommand { setSelection(6, 6) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(13, binding.state.selection.start)

            // Word navigation also uses raw offsets instead of virtual display characters.
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            pressCtrlArrow(Key.DirectionRight)
            assertEquals(5, binding.state.selection.start)
            binding.performCommand { setSelection(12, 12) }
            waitForIdle()
            pressCtrlArrow(Key.DirectionLeft)
            assertEquals(6, binding.state.selection.start)

            // Repeated Up/Down must never stall on a spacer line.
            binding.performCommand { setSelection(13, 13) }
            waitForIdle()
            val repeatedUp = mutableListOf<Int>()
            repeat(3) {
                pressArrow(Key.DirectionUp)
                repeatedUp += binding.state.selection.start
            }
            assertEquals(listOf(6, 0, 0), repeatedUp)

            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            val repeatedDown = mutableListOf<Int>()
            repeat(4) {
                pressArrow(Key.DirectionDown)
                repeatedDown += binding.state.selection.start
            }
            assertEquals(listOf(6, 13, 18, 18), repeatedDown)

            // Boundary arrows are consumed: focus stays in the editor instead of moving to toolbar.
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            pressArrow(Key.DirectionLeft)
            assertEquals(0, binding.state.selection.start)
            assertEditorFocused()

            binding.performCommand { setSelection(18, 18) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            pressArrow(Key.DirectionRight)
            assertEquals(18, binding.state.selection.start)
            assertEditorFocused()
        }

    @Test
    fun plainArrowsTraverseWrappedLinesAndAdjacentParagraphsInOrder() =
        runComposeUiTest {
            val paragraphText = "你是知道的玩笑归玩笑这句话很长需要换行才能放下后面的文字内容继续写一些字再多写一点"
            val nextText = "Next"
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText(paragraphText))),
                            TiptapParagraph(blockId = "p2", content = listOf(TiptapText(nextText))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            var layout: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(200.dp).height(700.dp),
                        style = testEditorDocumentStyle(),
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val currentLayout = assertNotNull(layout)
            val lineStarts =
                (0 until currentLayout.lineCount)
                    .map(currentLayout::getLineStart)
                    .filter { it < paragraphText.length }
            assertTrue(lineStarts.size >= 3, "Expected wrapped paragraph lines, got starts=$lineStarts")
            val nextStart = paragraphText.length + 1
            val documentEnd = nextStart + nextText.length
            val field = onNode(hasSetTextAction())
            field.performClick()
            waitForIdle()

            val column = minOf(3, lineStarts[1] - lineStarts[0] - 1)
            binding.performCommand { setSelection(lineStarts[1] + column, lineStarts[1] + column) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(lineStarts[0] + column, binding.state.selection.start)

            binding.performCommand { setSelection(lineStarts[0] + column, lineStarts[0] + column) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(lineStarts[1] + column, binding.state.selection.start)

            binding.performCommand { setSelection(lineStarts[1] + column, lineStarts[1] + column) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(lineStarts[2] + column, binding.state.selection.start)

            binding.performCommand { setSelection(lineStarts[2] + column, lineStarts[2] + column) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(lineStarts[1] + column, binding.state.selection.start)

            binding.performCommand { setSelection(lineStarts.last(), lineStarts.last()) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(nextStart, binding.state.selection.start)

            binding.performCommand { setSelection(nextStart, nextStart) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(lineStarts.last(), binding.state.selection.start)

            binding.performCommand { setSelection(nextStart, nextStart) }
            waitForIdle()
            val repeatedUp = mutableListOf<Int>()
            repeat(lineStarts.size + 2) {
                pressArrow(Key.DirectionUp)
                repeatedUp += binding.state.selection.start
            }
            assertEquals(lineStarts.reversed() + listOf(0, 0), repeatedUp)

            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            val repeatedDown = mutableListOf<Int>()
            repeat(lineStarts.size + 2) {
                pressArrow(Key.DirectionDown)
                repeatedDown += binding.state.selection.start
            }
            assertEquals(lineStarts.drop(1) + listOf(nextStart, documentEnd, documentEnd), repeatedDown)
        }

    @Test
    fun plainArrowsCrossEmptyLinesHardBreaksAndSkipAtomVirtualLines() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("First"))),
                            TiptapParagraph(blockId = "empty", content = emptyList()),
                            TiptapParagraph(
                                blockId = "hard",
                                content =
                                    listOf(
                                        TiptapText("HardA"),
                                        TiptapHardBreak(),
                                        TiptapText("HardB"),
                                    ),
                            ),
                            TiptapImage(blockId = "image", src = "https://example.com/a.png"),
                            TiptapCodeBlock(blockId = "code", language = "kotlin", text = "fun a()\nfun b()"),
                            TiptapParagraph(blockId = "outro", content = listOf(TiptapText("Outro"))),
                        ),
                    ),
                )
            assertEquals("First\n\nHardA\nHardB\nfun a()\nfun b()\nOutro", engine.text)
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(300.dp).height(800.dp),
                        style = testEditorDocumentStyle(),
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            waitForIdle()

            // Empty paragraph is one navigable visual line.
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(6, binding.state.selection.start)
            pressArrow(Key.DirectionDown)
            assertEquals(7, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertEquals(6, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertEquals(0, binding.state.selection.start)

            // Hard break lines are separate visual lines inside the same paragraph block.
            binding.performCommand { setSelection(7, 7) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(13, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertEquals(7, binding.state.selection.start)

            // Down skips the image atom and code-block top chrome to reach the first code line.
            pressArrow(Key.DirectionDown)
            assertEquals(13, binding.state.selection.start)
            pressArrow(Key.DirectionDown)
            assertEquals(19, binding.state.selection.start)
            pressArrow(Key.DirectionDown)
            assertEquals(27, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertEquals(19, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            val backInHardBreak = binding.state.selection.start
            assertTrue(backInHardBreak in 13..18, "Expected HardB caret, got $backInHardBreak")

            // Up from the last paragraph crosses code-block bottom chrome into the second code line.
            binding.performCommand { setSelection(35, 35) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(27, binding.state.selection.start)
            pressArrow(Key.DirectionDown)
            val inOutro = binding.state.selection.start
            assertTrue(inOutro in 35..40, "Expected Outro caret, got $inOutro")
            pressArrow(Key.DirectionDown)
            assertEquals(40, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertTrue(
                binding.state.selection.start in 27..34,
                "Expected second code line caret, got ${binding.state.selection.start}",
            )
        }

    @Test
    fun shiftArrowsExtendSelectionAndPlainArrowsCollapseIt() =
        runComposeUiTest {
            val engine = TiptapEditorState(threeParagraphs())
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
            waitForIdle()

            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            pressShiftArrow(Key.DirectionDown)
            assertEquals(EditorSelection(anchor = 0, focus = 6), engine.selection)
            pressShiftArrow(Key.DirectionDown)
            assertEquals(EditorSelection(anchor = 0, focus = 13), engine.selection)
            pressShiftArrow(Key.DirectionUp)
            assertEquals(EditorSelection(anchor = 0, focus = 6), engine.selection)
            pressShiftArrow(Key.DirectionLeft)
            assertEquals(EditorSelection(anchor = 0, focus = 5), engine.selection)

            // Plain Up/Down collapse a selection to the corresponding edge before continuing.
            binding.performCommand { setSelection(0, 13) }
            waitForIdle()
            pressArrow(Key.DirectionUp)
            assertEquals(0, binding.state.selection.start)
            assertEquals(0, binding.state.selection.end)
            binding.performCommand { setSelection(0, 13) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(13, binding.state.selection.start)

            // Reversed selections keep anchor/start fixed and extend/move the focus/end.
            binding.performCommand { setSelection(EditorSelection(anchor = 5, focus = 0)) }
            waitForIdle()
            assertEquals(5 to 0, binding.state.selection.start to binding.state.selection.end)
            pressShiftArrow(Key.DirectionRight)
            assertEquals(EditorSelection(anchor = 5, focus = 1), engine.selection)
            pressShiftArrow(Key.DirectionDown)
            assertEquals(5, engine.selection.anchor)
            assertTrue(engine.selection.focus > 0, "Reversed Shift+Down must move the focus end")
            assertEquals(5, binding.state.selection.start)
            assertTrue(binding.state.selection.end > 5)
        }

    @Test
    fun repeatedUpDownPreservesPreferredColumnAcrossShortLines() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("LongWord"))),
                            TiptapParagraph(blockId = "p2", content = listOf(TiptapText("A"))),
                            TiptapParagraph(blockId = "p3", content = listOf(TiptapText("LongWord"))),
                        ),
                    ),
                )
            assertEquals("LongWord\nA\nLongWord", engine.text)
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
            waitForIdle()

            binding.performCommand { setSelection(5, 5) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertTrue(binding.state.selection.start in 9..10, "Expected short line caret, got ${binding.state.selection.start}")
            pressArrow(Key.DirectionDown)
            assertEquals(16, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertTrue(binding.state.selection.start in 9..10)
            pressArrow(Key.DirectionUp)
            assertEquals(5, binding.state.selection.start)
        }

    @Test
    fun readOnlyEditorStillNavigatesWithArrowsAndRetainsFocus() =
        runComposeUiTest {
            val engine = TiptapEditorState(threeParagraphs())
            val originalText = engine.text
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
            val field = editorNode()
            field.performTouchInput { click(center) }
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            pressArrow(Key.DirectionDown)
            assertEquals(6, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertEquals(0, binding.state.selection.start)
            pressArrow(Key.DirectionUp)
            assertEquals(0, binding.state.selection.start)
            assertEditorFocused()
            assertEquals(originalText, engine.text)
            assertEquals(originalText, binding.state.text.toString())
        }

    private fun ComposeUiTest.pressArrow(key: Key) {
        editorNode().performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun ComposeUiTest.pressShiftArrow(key: Key) {
        editorNode().performKeyInput {
            withKeyDown(Key.ShiftLeft) { pressKey(key) }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.pressCtrlArrow(key: Key) {
        editorNode().performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(key) }
        }
        waitForIdle()
    }
}
