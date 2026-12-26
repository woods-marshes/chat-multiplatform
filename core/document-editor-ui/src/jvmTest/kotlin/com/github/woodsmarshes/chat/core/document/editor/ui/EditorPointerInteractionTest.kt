package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.EditorClipboardContent
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlinx.coroutines.runBlocking
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorPointerInteractionTest {
    private val codeText = "val a = 1\nval b = 2"

    private fun taskAndCodeDocument(): TiptapDocument =
        TiptapDocument(
            listOf(
                TiptapTaskList(
                    blockId = "tasks",
                    items =
                        listOf(
                            TiptapTaskItem(
                                checked = false,
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "t1",
                                            content = listOf(TiptapText("Task one")),
                                        ),
                                    ),
                            ),
                            TiptapTaskItem(
                                checked = true,
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "t2",
                                            content = listOf(TiptapText("Task two")),
                                        ),
                                    ),
                            ),
                        ),
                ),
                TiptapCodeBlock(blockId = "code", language = "kotlin", text = codeText),
                TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
            ),
        )

    private class RecordingClipboard {
        var written: String? = null
        val clipboard: EditorClipboard =
            object : EditorClipboard {
                override suspend fun read(): EditorClipboardContent? = null

                override suspend fun write(content: EditorClipboardContent) {
                    written = content.plainText
                }
            }
    }

    @Test
    fun checkboxClickTogglesAndDragDoesNot() =
        runComposeUiTest {
            val engine = TiptapEditorState(taskAndCodeDocument())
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
            val field = onNode(hasSetTextAction())
            val firstCheckbox =
                collectEditorDecorationGeometry(
                    plan =
                        buildEditorDisplayPlan(
                            engine.document.presentation,
                            engine.text,
                            style,
                            density,
                            emptyMap(),
                        ),
                    layout = assertNotNull(layout),
                    style = style,
                    density = density,
                ).checkboxes.first()
            val firstCenter =
                Offset(
                    firstCheckbox.left + firstCheckbox.size / 2f,
                    firstCheckbox.top + firstCheckbox.size / 2f,
                )
            field.performTouchInput { click(firstCenter) }
            waitForIdle()
            val taskList = engine.tiptapDocument.blocks.first() as TiptapTaskList
            assertTrue(taskList.items[0].checked)

            val secondCheckbox =
                collectEditorDecorationGeometry(
                    plan =
                        buildEditorDisplayPlan(
                            engine.document.presentation,
                            engine.text,
                            style,
                            density,
                            emptyMap(),
                        ),
                    layout = assertNotNull(layout),
                    style = style,
                    density = density,
                ).checkboxes[1]
            val secondCenter =
                Offset(
                    secondCheckbox.left + secondCheckbox.size / 2f,
                    secondCheckbox.top + secondCheckbox.size / 2f,
                )
            field.performTouchInput {
                down(secondCenter)
                moveBy(Offset(0f, 40f))
                up()
            }
            waitForIdle()
            val afterDrag = engine.tiptapDocument.blocks.first() as TiptapTaskList
            assertTrue(afterDrag.items[1].checked, "Dragging across a checkbox must not toggle it")
        }

    @Test
    fun checkboxClickInReadOnlyModeDoesNotToggle() =
        runComposeUiTest {
            val engine = TiptapEditorState(taskAndCodeDocument())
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
                        readOnly = true,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val checkbox =
                collectEditorDecorationGeometry(
                    plan =
                        buildEditorDisplayPlan(
                            engine.document.presentation,
                            engine.text,
                            style,
                            density,
                            emptyMap(),
                        ),
                    layout = assertNotNull(layout),
                    style = style,
                    density = density,
                ).checkboxes.first()
            onRoot().performTouchInput {
                click(
                    Offset(
                        checkbox.left + checkbox.size / 2f,
                        checkbox.top + checkbox.size / 2f,
                    ),
                )
            }
            waitForIdle()
            val taskList = engine.tiptapDocument.blocks.first() as TiptapTaskList
            assertFalse(taskList.items[0].checked, "Read-only mode must ignore checkbox clicks")
        }

    @Test
    fun copyClickCopiesAndDragDoesNot() =
        runComposeUiTest {
            val engine = TiptapEditorState(taskAndCodeDocument())
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
            val recording = RecordingClipboard()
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
                        clipboard = recording.clipboard,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val field = onNode(hasSetTextAction())
            val copyTarget =
                collectEditorDecorationGeometry(
                    plan =
                        buildEditorDisplayPlan(
                            engine.document.presentation,
                            engine.text,
                            style,
                            density,
                            emptyMap(),
                        ),
                    layout = assertNotNull(layout),
                    style = style,
                    density = density,
                ).codeCopyButtons.single()
            field.performTouchInput { click(copyTarget.rect.center) }
            waitForIdle()
            assertEquals(codeText, recording.written)

            recording.written = null
            field.performTouchInput {
                down(copyTarget.rect.center)
                moveBy(Offset(0f, 40f))
                up()
            }
            waitForIdle()
            assertNull(recording.written, "Dragging across the copy button must not copy")
        }

    @Test
    fun scrolledEditorStillHitsCheckboxAndCopyButton() =
        runComposeUiTest {
            val intro =
                (1..18).map { index ->
                    TiptapParagraph(
                        blockId = "intro$index",
                        content = listOf(TiptapText("Intro paragraph $index")),
                    )
                }
            val document =
                TiptapDocument(
                    intro +
                        listOf(
                            TiptapTaskList(
                                blockId = "tasks",
                                items =
                                    listOf(
                                        TiptapTaskItem(
                                            checked = false,
                                            content =
                                                listOf(
                                                    TiptapParagraph(
                                                        blockId = "t1",
                                                        content = listOf(TiptapText("Task one")),
                                                    ),
                                                ),
                                        ),
                                    ),
                            ),
                            TiptapCodeBlock(blockId = "code", language = "kotlin", text = codeText),
                        ),
                )
            val engine = TiptapEditorState(document)
            val binding = TiptapEditorBinding(engine)
            val style = testEditorDocumentStyle()
            val recording = RecordingClipboard()
            val scrollState = ScrollState(0)
            var layout: TextLayoutResult? = null
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(420.dp).height(260.dp),
                        style = style,
                        scrollState = scrollState,
                        clipboard = recording.clipboard,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            assertTrue(scrollState.maxValue > 0, "Expected scrollable editor content")
            val geometry =
                collectEditorDecorationGeometry(
                    plan =
                        buildEditorDisplayPlan(
                            engine.document.presentation,
                            engine.text,
                            style,
                            density,
                            emptyMap(),
                        ),
                    layout = assertNotNull(layout),
                    style = style,
                    density = density,
                )
            val checkbox = geometry.checkboxes.single()
            val checkboxCenter =
                Offset(
                    checkbox.left + checkbox.size / 2f,
                    checkbox.top + checkbox.size / 2f,
                )
            val copyCenter =
                geometry.codeCopyButtons
                    .single()
                    .rect.center
            val targetScroll = (checkboxCenter.y - 50f).roundToInt().coerceIn(0, scrollState.maxValue)
            runBlocking { scrollState.scrollTo(targetScroll) }
            waitForIdle()
            assertTrue(scrollState.value > 0)

            val field = onNode(hasSetTextAction())
            val checkboxViewport =
                Offset(checkboxCenter.x, checkboxCenter.y - scrollState.value)
            field.performTouchInput { click(checkboxViewport) }
            waitForIdle()
            val taskList =
                engine.tiptapDocument.blocks
                    .filterIsInstance<TiptapTaskList>()
                    .single()
            assertTrue(taskList.items.single().checked)

            val copyViewport = Offset(copyCenter.x, copyCenter.y - scrollState.value)
            field.performTouchInput { click(copyViewport) }
            waitForIdle()
            assertEquals(codeText, recording.written)
        }
}
