package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import com.github.woodsmarshes.chat.core.document.editor.EditorLineType
import com.github.woodsmarshes.chat.core.document.editor.EditorOrigin
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorTransaction
import com.github.woodsmarshes.chat.core.document.editor.insertText
import com.github.woodsmarshes.chat.core.document.editor.setHeading
import com.github.woodsmarshes.chat.core.document.editor.toggleBold
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TiptapNativeEditorTest {
    private fun paragraphDocument(): TiptapDocument =
        TiptapDocument(
            listOf(
                TiptapParagraph(
                    content = listOf(TiptapText("Hello", listOf(TiptapMark.Bold))),
                ),
                TiptapParagraph(
                    content = listOf(TiptapText("World")),
                ),
            ),
        )

    @Test
    fun rendersVirtualBlockLinesStylesAndSyncsTypingToEngine() =
        runComposeUiTest {
            val engine = TiptapEditorState(paragraphDocument())
            val binding = TiptapEditorBinding(engine)
            val transactions = mutableListOf<TiptapEditorTransaction>()
            engine.subscribe { transactions += it }
            var layout: TextLayoutResult? = null
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()

            val rendered = binding.state.text.toString()
            assertEquals("Hello\nWorld", rendered)
            assertEquals("Hello\nWorld", engine.text)
            val layoutResult = assertNotNull(layout)
            assertEquals("Hello\u200B\u200BWorld", layoutResult.layoutInput.text.text)
            assertEquals(
                3,
                layoutResult.lineCount,
                "lineCount=${layoutResult.lineCount} size=${layoutResult.size} constraints=${layoutResult.layoutInput.constraints} " +
                    "lines=${(0 until layoutResult.lineCount).map { layoutResult.getLineStart(it) to layoutResult.getLineEnd(it) }}",
            )
            assertTrue(
                layoutResult.layoutInput.text.spanStyles.any {
                    it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 5
                },
                "Expected bold span over Hello: ${layoutResult.layoutInput.text.spanStyles}",
            )

            val field = onNode(hasSetTextAction())
            field.performClick()
            binding.performCommand { setSelection(5, 5) }
            waitForIdle()
            field.performTextInput("!")
            waitForIdle()
            assertEquals("Hello!\nWorld", binding.state.text.toString())
            assertEquals("Hello!\nWorld", engine.text)
            assertEquals(
                "Hello!\u200B\u200BWorld",
                assertNotNull(layout).layoutInput.text.text,
            )
            assertEquals(1, transactions.count { it.origin == EditorOrigin.LOCAL && it.documentChanged })
            assertTrue(engine.canUndo)

            field.performTextInput("\nNext")
            waitForIdle()
            assertEquals("Hello!\nNext\nWorld", engine.text)
            assertEquals(3, engine.document.lines.size)
            assertEquals("Hello!\nNext\nWorld", binding.state.text.toString())
        }

    @Test
    fun typingMarkdownHeadingRuleThroughTextFieldRewritesBufferAndUndoRestoresLiteral() =
        runComposeUiTest {
            val engine = TiptapEditorState(TiptapDocument.blank())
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
            field.performTextInput("#")
            waitForIdle()
            field.performTextInput(" ")
            waitForIdle()
            val heading = engine.tiptapDocument.blocks.first() as? TiptapHeading
            assertNotNull(heading)
            assertEquals(1, heading.level)
            assertEquals("", binding.state.text.toString())
            binding.performCommand { undo() }
            waitForIdle()
            assertEquals("# ", binding.state.text.toString())
            assertEquals("# ", engine.text)
            val restored = engine.tiptapDocument.blocks.first() as? TiptapParagraph
            assertNotNull(restored)
        }

    @Test
    fun typingPairDelimitersInsertsPairAndSkipsOverCloser() =
        runComposeUiTest {
            val engine = TiptapEditorState(TiptapDocument.blank())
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
            field.performTextInput("\"")
            waitForIdle()
            assertEquals("\"\"", binding.state.text.toString())
            assertEquals(1, binding.state.selection.start)
            field.performTextInput("\"")
            waitForIdle()
            assertEquals("\"\"", binding.state.text.toString())
            assertEquals(2, binding.state.selection.start)
        }

    @Test
    fun clickingLastCodeLineKeepsCaretInCodeBlock() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(
                                blockId = "p1",
                                content = listOf(TiptapText("before")),
                            ),
                            TiptapCodeBlock(
                                blockId = "code",
                                language = "kotlin",
                                text = "fun greet(name: String): String {\n    return \"hi, \$name\"\n}",
                            ),
                            TiptapImage(
                                blockId = "image",
                                src = "https://example.com/a.png",
                                alt = "pic",
                            ),
                            TiptapHorizontalRule(blockId = "hr"),
                            TiptapParagraph(
                                blockId = "after",
                                content = listOf(TiptapText("after")),
                            ),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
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
            val plan =
                buildEditorDisplayPlan(
                    presentation = engine.document.presentation,
                    rawText = engine.text,
                    style = style,
                    density = density,
                    imageHeightsPx = emptyMap(),
                )
            val codeLine = plan.lines.single { it.presentation.kind == EditorLineType.CODE_BLOCK }
            val rawLastLineStart = codeLine.rawStart + codeLine.presentation.text.lastIndexOf('\n') + 1
            val displayLastLineStart = plan.rawOffsetToDisplay(rawLastLineStart)
            val currentLayout = assertNotNull(layout)
            val visualLine = currentLayout.getLineForOffset(displayLastLineStart)
            val lineMidY = (currentLayout.getLineTop(visualLine) + currentLayout.getLineBottom(visualLine)) / 2f
            val field = onNode(hasSetTextAction())
            val clickPositions =
                listOf(
                    currentLayout.getBoundingBox(displayLastLineStart).center,
                    Offset(currentLayout.getLineLeft(visualLine) + 80f, lineMidY),
                )
            for (clickAt in clickPositions) {
                binding.performCommand { setSelection(0, 0) }
                waitForIdle()
                field.performTouchInput { click(clickAt) }
                waitForIdle()
                val selectedRaw = binding.state.selection.start
                assertTrue(
                    selectedRaw in codeLine.rawStart..codeLine.rawEnd,
                    "Expected caret in code block raw ${codeLine.rawStart}..${codeLine.rawEnd}, " +
                        "got $selectedRaw (clickAt=$clickAt, visualLine=$visualLine, displayStart=$displayLastLineStart)",
                )
                val selectedDisplay = plan.rawOffsetToDisplay(selectedRaw)
                assertEquals(
                    visualLine,
                    currentLayout.getLineForOffset(selectedDisplay),
                    "caret visual line raw=$selectedRaw display=$selectedDisplay",
                )
            }
        }

    @Test
    fun clickingParagraphLineEndKeepsCaretOnSameVisualLine() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(
                                blockId = "p1",
                                content = listOf(TiptapText("First line")),
                            ),
                            TiptapParagraph(
                                blockId = "p2",
                                content = listOf(TiptapText("Second line")),
                            ),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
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
            val plan =
                buildEditorDisplayPlan(
                    presentation = engine.document.presentation,
                    rawText = engine.text,
                    style = style,
                    density = density,
                    imageHeightsPx = emptyMap(),
                )
            val firstLine = plan.lines.first()
            val displayLine = plan.rawOffsetToDisplay(firstLine.rawEnd)
            val currentLayout = assertNotNull(layout)
            val visualLine = currentLayout.getLineForOffset(displayLine)
            val clickAt =
                Offset(
                    currentLayout.getLineRight(visualLine) + 40f,
                    (currentLayout.getLineTop(visualLine) + currentLayout.getLineBottom(visualLine)) / 2f,
                )
            onNode(hasSetTextAction()).performTouchInput { click(clickAt) }
            waitForIdle()
            val selectedRaw = binding.state.selection.start
            assertEquals(firstLine.rawEnd, selectedRaw)
            val selectedDisplay = plan.rawOffsetToDisplay(selectedRaw)
            assertEquals(
                visualLine,
                currentLayout.getLineForOffset(selectedDisplay),
                "caret visual line raw=$selectedRaw display=$selectedDisplay",
            )
            assertTrue(selectedDisplay in firstLine.displayStart..(firstLine.displayEnd + 1))
        }

    @Test
    fun multilineHeadingResolvesEmLineHeightWithoutOverlap() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(
                                blockId = "heading",
                                content =
                                    listOf(
                                        TiptapText("First line"),
                                        TiptapHardBreak(),
                                        TiptapText("Second line"),
                                    ),
                            ),
                            TiptapParagraph(
                                blockId = "body",
                                content = listOf(TiptapText("Body")),
                            ),
                        ),
                    ),
                )
            engine.setSelection(1, 1)
            engine.setHeading(1)
            val binding = TiptapEditorBinding(engine)
            var capturedStyle: com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle? = null
            var layout: TextLayoutResult? = null
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    val style =
                        com.github.woodsmarshes.chat.core.document.ui
                            .rememberTiptapDocumentStyle()
                    capturedStyle = style
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(800.dp),
                        style = style,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val style = assertNotNull(capturedStyle)
            val h1 = style.heading(1)
            assertTrue(h1.lineHeight.isEm, "Expected Material heading style to use em line height")
            val plan =
                buildEditorDisplayPlan(
                    presentation = engine.document.presentation,
                    rawText = engine.text,
                    style = style,
                    density = density,
                    imageHeightsPx = emptyMap(),
                )
            val headingParagraph = plan.paragraphStyles.first()
            val expectedLineHeight = h1.fontSize.value * h1.lineHeight.value
            assertTrue(headingParagraph.style.lineHeight.isSp, "Heading line height must resolve to sp")
            assertEquals(expectedLineHeight, headingParagraph.style.lineHeight.value, 0.01f)
            val result = assertNotNull(layout)
            val firstLine = result.getLineForOffset(0)
            val secondLine = result.getLineForOffset(plan.rawOffsetToDisplay(11))
            assertEquals(firstLine + 1, secondLine)
            assertTrue(
                result.getLineTop(secondLine) >= result.getLineBottom(firstLine) - 1f,
                "Heading lines overlap: first bottom=${result.getLineBottom(firstLine)} " +
                    "second top=${result.getLineTop(secondLine)}",
            )
        }

    @Test
    fun keyboardEndAndArrowKeysRespectLineAnchors() =
        runComposeUiTest {
            val engine = TiptapEditorState(paragraphDocument())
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
            binding.performCommand { setSelection(2, 2) }
            waitForIdle()
            field.performKeyInput { pressKey(Key.MoveEnd) }
            waitForIdle()
            assertEquals(5, binding.state.selection.start)
            assertEquals(5, binding.state.selection.end)
            assertEquals(5, engine.selection.start)
            field.performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()
            assertEquals(6, engine.selection.start)
            field.performKeyInput { pressKey(Key.DirectionLeft) }
            waitForIdle()
            assertEquals(5, engine.selection.start)
        }

    @Test
    fun clickingAndEndOnEmptyParagraphStayOnEmptyLine() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("A"))),
                            TiptapParagraph(blockId = "p2", content = emptyList()),
                            TiptapParagraph(blockId = "p3", content = listOf(TiptapText("B"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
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
            val plan = buildEditorDisplayPlan(engine.document.presentation, engine.text, style, density, emptyMap())
            val emptyLine = plan.lines[1]
            val emptyRaw = emptyLine.rawStart
            val display = plan.rawOffsetToDisplay(emptyRaw)
            val currentLayout = assertNotNull(layout)
            val visualLine = currentLayout.getLineForOffset(display)
            val clickAt = Offset(50f, (currentLayout.getLineTop(visualLine) + currentLayout.getLineBottom(visualLine)) / 2f)
            val field = onNode(hasSetTextAction())
            field.performTouchInput { click(clickAt) }
            waitForIdle()
            assertEquals(emptyRaw, binding.state.selection.start)
            field.performClick()
            waitForIdle()
            binding.performCommand { setSelection(emptyRaw, emptyRaw) }
            waitForIdle()
            field.performKeyInput { pressKey(Key.MoveEnd) }
            waitForIdle()
            assertEquals(emptyRaw, binding.state.selection.start)
        }

    @Test
    fun typingClosingDelimiterSkipsOnlyMatchingNextCloser() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(TiptapParagraph(content = listOf(TiptapText("]")))),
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
            waitForIdle()
            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            field.performTextInput(")")
            waitForIdle()
            assertEquals(")]", engine.text)
            assertEquals(")]", binding.state.text.toString())
            assertEquals(1, binding.state.selection.start)
        }

    @Test
    fun rendersLeadingAndTrailingAtomicBlocksWithoutHidingDocumentEndCaret() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapHorizontalRule(blockId = "lead"),
                            TiptapParagraph(blockId = "p", content = listOf(TiptapText("body"))),
                            TiptapHorizontalRule(blockId = "tail"),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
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
            assertEquals("\u200Bbody\u200B\u200B", result.layoutInput.text.text)
            assertEquals(3, result.lineCount)
            val plan =
                buildEditorDisplayPlan(
                    presentation = engine.document.presentation,
                    rawText = engine.text,
                    style = style,
                    density = density,
                    imageHeightsPx = emptyMap(),
                )
            assertEquals(1, result.getLineForOffset(plan.rawOffsetToDisplay(engine.length)))
            assertEquals(1, result.getLineForOffset(plan.rawOffsetToDisplay(0)))
            assertEquals(0, result.getLineForOffset(0))
        }

    @Test
    fun richClipboardShortcutsRoundTripThroughInjectedClipboard() =
        runComposeUiTest {
            var clipboardContent: EditorClipboardContent? = null
            val clipboard =
                object : EditorClipboard {
                    override suspend fun read(): EditorClipboardContent? = clipboardContent

                    override suspend fun write(content: EditorClipboardContent) {
                        clipboardContent = content
                    }
                }
            val engine = TiptapEditorState(paragraphDocument())
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                        clipboard = clipboard,
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            field.performClick()
            waitForIdle()
            binding.performCommand { setSelection(0, 5) }
            waitForIdle()
            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.C) }
            }
            waitForIdle()
            val copied = assertNotNull(clipboardContent)
            assertEquals("Hello", copied.plainText)
            assertTrue(copied.html.orEmpty().contains("<strong>Hello</strong>"))
            assertTrue(copied.tiptapJson.orEmpty().contains("\"type\":\"doc\""))

            binding.performCommand { setSelection(0, 0) }
            waitForIdle()
            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.V) }
            }
            waitForIdle()
            assertEquals("HelloHello\nWorld", engine.text)
            assertEquals("HelloHello\nWorld", binding.state.text.toString())
            assertEquals(5, binding.state.selection.start)

            binding.performCommand { setSelection(0, 5) }
            waitForIdle()
            field.performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.X) }
            }
            waitForIdle()
            assertEquals("Hello\nWorld", engine.text)
            assertEquals("Hello\nWorld", binding.state.text.toString())
        }

    @Test
    fun scrollbarAppearsAndDraggingScrollsTheViewport() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        (1..30).map { index ->
                            TiptapParagraph(content = listOf(TiptapText("Line $index")))
                        },
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            var scrollState: ScrollState? = null
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    val state = rememberScrollState()
                    scrollState = state
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp).height(200.dp),
                        style = testEditorDocumentStyle(),
                        scrollState = state,
                    )
                }
            }
            waitForIdle()
            val state = assertNotNull(scrollState)
            assertTrue(state.maxValue > 0)
            val scrollbar = onNodeWithContentDescription("Editor scrollbar")
            scrollbar.performTouchInput {
                down(center)
                moveBy(Offset(0f, 80f))
                up()
            }
            waitForIdle()
            assertTrue(state.value > 0, "Dragging the scrollbar must scroll the editor")
        }

    @Test
    fun editorInsideParentVerticalScrollLeavesOuterScrollInControl() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        (1..30).map { index ->
                            TiptapParagraph(content = listOf(TiptapText("Line $index")))
                        },
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val outer = ScrollState(0)
            val inner = ScrollState(0)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    Box(
                        modifier =
                            Modifier
                                .width(420.dp)
                                .height(200.dp)
                                .verticalScroll(outer),
                    ) {
                        TiptapNativeEditor(
                            binding = binding,
                            modifier = Modifier.fillMaxWidth(),
                            style = testEditorDocumentStyle(),
                            scrollState = inner,
                        )
                    }
                }
            }
            waitForIdle()
            assertTrue(outer.maxValue > 0, "Expected the parent scroll container to own the content height")
            assertEquals(0, inner.maxValue, "The editor should not keep an internal scroll range when unconstrained")
            runOnIdle { outer.dispatchRawDelta(120f) }
            waitForIdle()
            assertTrue(outer.value > 0, "Expected parent scroll state to move")
        }

    @Test
    fun rendersRemoteCursorsOverSelectionAndDocumentEnd() =
        runComposeUiTest {
            val engine = TiptapEditorState(paragraphDocument())
            val binding = TiptapEditorBinding(engine)
            setContent {
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp),
                        style = testEditorDocumentStyle(),
                        remoteCursors =
                            listOf(
                                EditorRemoteCursor("1", "Alice", Color.Red, anchor = 0, head = 5),
                                EditorRemoteCursor("2", "Bob", Color.Blue, anchor = engine.length, head = engine.length),
                            ),
                    )
                }
            }
            waitForIdle()
            assertEquals("Hello\nWorld", binding.state.text.toString())
        }

    @Test
    fun blockquoteBarsSpanWholeContainersIncludingNestedQuotes() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "intro", content = listOf(TiptapText("Intro"))),
                            TiptapBlockquote(
                                blockId = "outer",
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "q1",
                                            content =
                                                listOf(
                                                    TiptapText(
                                                        "First quoted paragraph with enough words to wrap across " +
                                                            "multiple visual lines in a narrow editor window",
                                                    ),
                                                ),
                                        ),
                                        TiptapParagraph(blockId = "q2", content = listOf(TiptapText("Second quoted paragraph"))),
                                        TiptapBlockquote(
                                            blockId = "inner",
                                            content =
                                                listOf(
                                                    TiptapParagraph(blockId = "n1", content = listOf(TiptapText("Inner one"))),
                                                    TiptapParagraph(blockId = "n2", content = listOf(TiptapText("Inner two"))),
                                                ),
                                        ),
                                        TiptapParagraph(blockId = "q3", content = listOf(TiptapText("Outer last"))),
                                    ),
                            ),
                            TiptapParagraph(blockId = "outro", content = listOf(TiptapText("Outro"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
            var layout: TextLayoutResult? = null
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(240.dp),
                        style = style,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()

            val currentLayout = assertNotNull(layout)
            val plan = buildEditorDisplayPlan(engine.document.presentation, engine.text, style, density, emptyMap())
            assertEquals(listOf("outer", "inner"), plan.quotes.map { it.blockId })
            val bars = collectEditorQuoteBars(plan, currentLayout)
            assertEquals(2, bars.size)
            assertEquals(listOf(1, 2), bars.map { it.depth })
            val outerQuote = plan.quotes[0]
            val innerQuote = plan.quotes[1]
            assertEquals(
                currentLayout.getLineTop(currentLayout.getLineForOffset(outerQuote.startOffset)),
                bars[0].top,
            )
            assertEquals(
                currentLayout.getLineBottom(currentLayout.getLineForOffset(outerQuote.endOffset - 1)),
                bars[0].bottom,
            )
            assertEquals(
                currentLayout.getLineTop(currentLayout.getLineForOffset(innerQuote.startOffset)),
                bars[1].top,
            )
            assertEquals(
                currentLayout.getLineBottom(currentLayout.getLineForOffset(innerQuote.endOffset - 1)),
                bars[1].bottom,
            )
            assertTrue(bars[1].top > bars[0].top && bars[1].bottom < bars[0].bottom)
        }

    @Test
    fun codeBlockHeaderCopyButtonCopiesCodeText() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapCodeBlock(
                                blockId = "code",
                                language = "kotlin",
                                text = "val a = 1\nval b = 2",
                            ),
                            TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            var written: String? = null
            val clipboard =
                object : EditorClipboard {
                    override suspend fun read(): EditorClipboardContent? = null

                    override suspend fun write(content: EditorClipboardContent) {
                        written = content.plainText
                    }
                }
            val style = testEditorDocumentStyle()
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
                        clipboard = clipboard,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val layoutResult = assertNotNull(layout)
            val plan =
                buildEditorDisplayPlan(
                    presentation = engine.document.presentation,
                    rawText = engine.text,
                    style = style,
                    density = density,
                    imageHeightsPx = emptyMap(),
                )
            val chrome = plan.codeBlocks.single()
            assertEquals("kotlin", chrome.language)
            assertNotNull(chrome.topAreaOffset)
            assertNotNull(chrome.bottomPaddingOffset)
            assertTrue(layoutResult.lineCount >= 5, "expected header, code lines, padding and after line")
            val geometry = collectEditorDecorationGeometry(plan, layoutResult, style, density)
            val target = geometry.codeCopyButtons.single()
            assertEquals("code", target.blockId)
            assertEquals("val a = 1\nval b = 2", target.text)
            onNode(hasSetTextAction()).performTouchInput { click(target.rect.center) }
            waitForIdle()
            assertEquals("val a = 1\nval b = 2", written)
        }

    @Test
    fun typingAfterToolbarBoldToggleKeepsStoredMarks() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapParagraph(blockId = "p", content = listOf(TiptapText("ab"))),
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
            binding.performCommand {
                setSelection(1, 1)
                toggleBold()
            }
            waitForIdle()
            assertTrue(TiptapMark.Bold in engine.activeMarks, "toolbar toggle should stage bold: ${engine.activeMarks}")

            field.performTextInput("X")
            waitForIdle()

            assertEquals("aXb", engine.text)
            val paragraph = engine.tiptapDocument.blocks.single() as TiptapParagraph
            val typed = paragraph.content.filterIsInstance<TiptapText>().first { "X" in it.text }
            assertEquals(listOf(TiptapMark.Bold), typed.marks, "typed text must inherit staged bold mark")
        }

    @Test
    fun engineCommandsMirrorIntoTextFieldState() =
        runComposeUiTest {
            val engine = TiptapEditorState(TiptapDocument(listOf(TiptapParagraph())))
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
            binding.performCommand {
                setSelection(0, 0)
                insertText("abc")
            }
            waitForIdle()
            assertEquals("abc", engine.text)
            assertEquals("abc", binding.state.text.toString())
            assertEquals(3, binding.state.selection.start)

            binding.performCommand { setSelection(1, 1) }
            binding.performCommand { toggleBold() }
            binding.performCommand { insertText("X") }
            waitForIdle()
            assertEquals("aXbc", engine.text)
            assertEquals("aXbc", binding.state.text.toString())
            assertTrue(engine.tiptapDocument.blocks.isNotEmpty())
            assertEquals(
                listOf(TiptapMark.Bold),
                (engine.tiptapDocument.blocks.first() as TiptapParagraph)
                    .content
                    .filterIsInstance<TiptapText>()
                    .first { it.text == "X" }
                    .marks,
            )

            binding.performCommand { undo() }
            waitForIdle()
            assertEquals("abc", engine.text)
            assertEquals("abc", binding.state.text.toString())
        }
}
