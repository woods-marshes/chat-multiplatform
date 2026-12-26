package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class EditorCursorHeightTest {
    @Test
    fun wrappedHeadingKeepsUniformCursorHeightAcrossVisualLines() =
        runComposeUiTest {
            val engine =
                TiptapEditorState(
                    TiptapDocument(
                        listOf(
                            TiptapHeading(
                                blockId = "heading",
                                level = 1,
                                content =
                                    listOf(
                                        TiptapText(
                                            "你是知道的，玩笑归玩笑，这句话很长需要换行才能放下后面的文字内容，继续写一些字",
                                        ),
                                    ),
                            ),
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
                        modifier = Modifier.width(320.dp),
                        style = testEditorDocumentStyle(),
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()
            val currentLayout = assertNotNull(layout)
            val textLength = currentLayout.layoutInput.text.length
            assertTrue(currentLayout.lineCount >= 3, "Expected the heading to wrap into multiple lines")

            val cursorHeights =
                (0 until currentLayout.lineCount).flatMap { line ->
                    val start = currentLayout.getLineStart(line)
                    val end = currentLayout.getLineEnd(line)
                    val mid = ((start + end) / 2).coerceIn(0, textLength)
                    listOf(start, mid).map { offset ->
                        currentLayout.getCursorRect(offset.coerceIn(0, textLength)).height
                    }
                }
            val reference = cursorHeights.max()
            assertTrue(
                cursorHeights.all { abs(it - reference) < 0.5f },
                "Cursor height must stay uniform on the first and later visual lines: $cursorHeights",
            )
            for (line in 1 until currentLayout.lineCount) {
                assertTrue(
                    currentLayout.getLineTop(line) <= currentLayout.getLineBottom(line - 1) + 1f,
                    "Heading visual lines must stay contiguous: " +
                        "previous bottom=${currentLayout.getLineBottom(line - 1)} " +
                        "next top=${currentLayout.getLineTop(line)}",
                )
            }
        }

    @Test
    fun taskCheckboxCentersWithinFirstLine() =
        runComposeUiTest {
            val baseStyle = testEditorDocumentStyle()
            val body = baseStyle.body.copy(lineHeight = 32.sp)
            val style = baseStyle.copy(body = body, list = baseStyle.list.copy(markerStyle = body))
            val engine =
                TiptapEditorState(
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
                                                        blockId = "task",
                                                        content = listOf(TiptapText("Task one")),
                                                    ),
                                                ),
                                        ),
                                    ),
                            ),
                        ),
                    ),
                )
            val binding = TiptapEditorBinding(engine)
            var layout: TextLayoutResult? = null
            var density = Density(1f)
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    LaunchedEffect(binding) { binding.observeStateChanges() }
                    TiptapNativeEditor(
                        binding = binding,
                        modifier = Modifier.width(320.dp),
                        style = style,
                        onTextLayout = { layout = it },
                    )
                }
            }
            waitForIdle()

            val currentLayout = assertNotNull(layout)
            val plan = buildEditorDisplayPlan(engine.document.presentation, engine.text, style, density, emptyMap())
            val checkbox =
                collectEditorDecorationGeometry(plan, currentLayout, style, density).checkboxes.single()
            val taskLine = plan.lines.single()
            val textLength = currentLayout.layoutInput.text.length
            val visualLine =
                currentLayout.getLineForOffset(taskLine.displayStart.coerceIn(0, (textLength - 1).coerceAtLeast(0)))
            val lineCenter = (currentLayout.getLineTop(visualLine) + currentLayout.getLineBottom(visualLine)) / 2f
            val checkboxCenter = checkbox.top + checkbox.size / 2f
            assertTrue(
                abs(checkboxCenter - lineCenter) <= 1f,
                "Checkbox center=$checkboxCenter must align with first line center=$lineCenter",
            )
        }
}
