package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TiptapEditorPresentationTest {
    @Test
    fun projectsQuotesListsAtomsAndInlineRunsInDocumentOrder() {
        val document =
            testDocument(
                TiptapParagraph(blockId = "p", content = listOf(TiptapText("hello", listOf(TiptapMark.Bold)))),
                TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                TiptapBlockquote(
                    blockId = "q",
                    content =
                        listOf(
                            TiptapBulletList(
                                blockId = "bullets",
                                items =
                                    listOf(
                                        TiptapListItem(
                                            listOf(
                                                TiptapParagraph(
                                                    blockId = "b1",
                                                    content =
                                                        listOf(
                                                            TiptapText("first"),
                                                            TiptapHardBreak(),
                                                            TiptapText("line"),
                                                        ),
                                                ),
                                            ),
                                        ),
                                        TiptapListItem(
                                            listOf(
                                                TiptapParagraph(
                                                    blockId = "b2",
                                                    content = listOf(TiptapText("second", listOf(TiptapMark.Italic))),
                                                ),
                                                TiptapOrderedList(
                                                    blockId = "nested",
                                                    start = 3,
                                                    type = "lower-alpha",
                                                    items =
                                                        listOf(
                                                            TiptapListItem(
                                                                listOf(
                                                                    TiptapParagraph(blockId = "n1", content = listOf(TiptapText("nested"))),
                                                                ),
                                                            ),
                                                        ),
                                                ),
                                            ),
                                        ),
                                    ),
                            ),
                            TiptapTaskList(
                                blockId = "tasks",
                                items =
                                    listOf(
                                        TiptapTaskItem(
                                            checked = true,
                                            content = listOf(TiptapParagraph(blockId = "t1", content = listOf(TiptapText("done")))),
                                        ),
                                    ),
                            ),
                            TiptapCodeBlock(blockId = "code", language = "kotlin", text = "fun main() {}\n"),
                        ),
                ),
                TiptapHorizontalRule(blockId = "hr"),
                TiptapHeading(blockId = "h", level = 2, content = listOf(TiptapText("End"))),
            )
        val state = TiptapEditorState(document, testConfig())
        val presentation = state.presentation
        assertEquals(7, presentation.lines.size)
        assertEquals(
            listOf("p", "b1", "b2", "n1", "t1", "code", "h"),
            presentation.lines.map { it.blockId },
        )

        val first = presentation.lines[0]
        assertEquals(0, first.quoteDepth)
        assertNull(first.listMarker)
        assertEquals(listOf(EditorInlineRun(0, 5, listOf(TiptapMark.Bold))), first.runs)

        val b1 = presentation.lines[1]
        assertEquals(1, b1.quoteDepth)
        assertEquals(0, b1.listDepth)
        assertEquals(EditorListKind.BULLET, b1.listKind)
        assertEquals("\u2022", b1.listMarker)
        assertEquals(listOf(EditorInlineRun(0, 10, emptyList())), b1.runs)
        assertTrue(b1.text.contains('\n'))

        val b2 = presentation.lines[2]
        assertEquals(0, b2.listDepth)
        assertEquals(listOf(EditorInlineRun(0, 6, listOf(TiptapMark.Italic))), b2.runs)

        val nested = presentation.lines[3]
        assertEquals(1, nested.listDepth)
        assertEquals(EditorListKind.ORDERED, nested.listKind)
        assertEquals("c.", nested.listMarker)

        val task = presentation.lines[4]
        assertEquals(EditorListKind.TASK, task.listKind)
        assertEquals(true, task.taskChecked)
        assertNull(task.listMarker)
        assertEquals(0, task.listDepth)

        val code = presentation.lines[5]
        assertTrue(code.runs.isEmpty())
        assertEquals("kotlin", code.codeLanguage)

        val heading = presentation.lines[6]
        assertEquals(2, heading.headingLevel)
        assertEquals(0, heading.quoteDepth)

        assertEquals(listOf("img" to 1, "hr" to 6), presentation.atoms.map { it.block.blockId to it.boundary })
        assertEquals(0, presentation.atoms[0].quoteDepth)
        assertEquals(null, presentation.atoms[0].listDepth)
    }

    @Test
    fun blockquotePresentationRecordsNestedSiblingAndAtomRanges() {
        val document =
            testDocument(
                TiptapParagraph(blockId = "before", content = listOf(TiptapText("before"))),
                TiptapBlockquote(
                    blockId = "outer",
                    content =
                        listOf(
                            TiptapParagraph(blockId = "p1", content = listOf(TiptapText("one"))),
                            TiptapBlockquote(
                                blockId = "inner",
                                content =
                                    listOf(
                                        TiptapParagraph(blockId = "p2", content = listOf(TiptapText("two"))),
                                        TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                                        TiptapParagraph(blockId = "p3", content = listOf(TiptapText("three"))),
                                    ),
                            ),
                            TiptapParagraph(blockId = "p4", content = listOf(TiptapText("four"))),
                        ),
                ),
                TiptapBlockquote(
                    blockId = "next",
                    content = listOf(TiptapParagraph(blockId = "p5", content = listOf(TiptapText("five")))),
                ),
            )
        val presentation = TiptapEditorState(document, testConfig()).presentation

        assertEquals(listOf("before", "p1", "p2", "p3", "p4", "p5"), presentation.lines.map { it.blockId })
        assertEquals(
            listOf(
                EditorBlockquotePresentation("outer", 1, 1, 5, 0, 1),
                EditorBlockquotePresentation("inner", 2, 2, 4, 0, 1),
                EditorBlockquotePresentation("next", 1, 5, 6, 1, 1),
            ),
            presentation.quotes,
        )
    }
}
