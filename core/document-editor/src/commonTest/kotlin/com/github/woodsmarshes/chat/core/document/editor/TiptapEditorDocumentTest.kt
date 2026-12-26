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
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TiptapEditorDocumentTest {
    @Test
    fun blankDocumentAssignsBlockIdAndSingleEmptyLine() {
        val ids = TestBlockIds()
        val state = TiptapEditorState(config = testConfig(blockIds = ids))

        val line = state.document.lines.single()
        assertEquals("gen-1", line.blockId)
        assertEquals(EditorLineType.PARAGRAPH, line.type)
        assertEquals("", line.text)
        assertEquals(0, line.start)
        assertEquals(0, line.end)
        assertEquals(0, state.document.length)
        assertEquals("", state.text)
        assertEquals(EditorSelection.Zero, state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun missingAndDuplicateBlockIdsAreAssignedUniquely() {
        val ids = TestBlockIds(prefix = "new")
        val document =
            testDocument(
                TiptapParagraph(
                    blockId = "keep",
                    content = listOf(TiptapText("one")),
                ),
                TiptapHeading(blockId = "keep", level = 2, content = listOf(TiptapText("two"))),
                TiptapBlockquote(
                    content =
                        listOf(
                            TiptapParagraph(content = listOf(TiptapText("quoted"))),
                            TiptapBulletList(
                                items =
                                    listOf(
                                        TiptapListItem(
                                            listOf(TiptapParagraph(content = listOf(TiptapText("nested")))),
                                        ),
                                    ),
                            ),
                        ),
                ),
                TiptapTaskList(
                    items =
                        listOf(
                            TiptapTaskItem(
                                checked = true,
                                content = listOf(TiptapParagraph(content = listOf(TiptapText("task")))),
                            ),
                        ),
                ),
                TiptapImage(src = "https://example.com/image.png"),
                TiptapHorizontalRule(),
            )
        val state = TiptapEditorState(document, testConfig(blockIds = ids))

        val allBlockIds = mutableListOf<String>()

        fun collect(blocks: List<com.github.woodsmarshes.chat.core.document.TiptapBlock>) {
            for (block in blocks) {
                val id = assertNotNull(block.blockId)
                allBlockIds += id
                when (block) {
                    is TiptapBlockquote -> {
                        collect(block.content)
                    }

                    is TiptapBulletList -> {
                        block.items.forEach { collect(it.content) }
                    }

                    is com.github.woodsmarshes.chat.core.document.TiptapOrderedList -> {
                        block.items.forEach { collect(it.content) }
                    }

                    is TiptapTaskList -> {
                        block.items.forEach { collect(it.content) }
                    }

                    is TiptapParagraph,
                    is TiptapHeading,
                    is TiptapCodeBlock,
                    is TiptapImage,
                    is TiptapHorizontalRule,
                    -> {
                        Unit
                    }
                }
            }
        }
        collect(state.document.blocks)

        assertEquals("keep", allBlockIds.first())
        assertEquals(allBlockIds.size, allBlockIds.toSet().size)
        assertTrue(allBlockIds.all { it.isNotBlank() })
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun flatTextAndOffsetsFollowLeafLines() {
        val document =
            testDocument(
                TiptapParagraph(
                    blockId = "p",
                    content =
                        listOf(
                            TiptapText("ab"),
                            TiptapHardBreak(),
                            TiptapText("cd", listOf(TiptapMark.Bold)),
                        ),
                ),
                TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                TiptapCodeBlock(blockId = "code", language = "kotlin", text = "x\ny"),
                TiptapBulletList(
                    blockId = "list",
                    items =
                        listOf(
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "item-p",
                                        content = listOf(TiptapText("item")),
                                    ),
                                ),
                            ),
                        ),
                ),
            )
        val state = TiptapEditorState(document, testConfig())

        val lines = state.document.lines
        assertEquals(listOf("p", "code", "item-p"), lines.map { it.blockId })
        assertEquals("ab\ncd", lines[0].text)
        assertEquals(0, lines[0].start)
        assertEquals(5, lines[0].end)
        assertEquals("x\ny", lines[1].text)
        assertEquals(6, lines[1].start)
        assertEquals(9, lines[1].end)
        assertEquals("item", lines[2].text)
        assertEquals(10, lines[2].start)
        assertEquals(14, lines[2].end)
        assertEquals("ab\ncd\nx\ny\nitem", state.text)
        assertEquals(14, state.document.length)

        assertEquals(EditorPosition(0, 5), state.document.resolve(5))
        assertEquals(EditorPosition(1, 0), state.document.resolve(6))
        assertEquals(EditorPosition(1, 2), state.document.resolve(8))
        assertEquals(EditorPosition(1, 3), state.document.resolve(9))
        assertEquals(EditorPosition(2, 0), state.document.resolve(10))
        assertEquals(EditorPosition(2, 4), state.document.resolve(14))
        assertEquals(EditorPosition(2, 4), state.document.resolve(999))
        assertEquals(EditorPosition(0, 0), state.document.resolve(-5))

        assertEquals(EditorSelection(6, 6), state.document.selectionAt(1, 0))
        assertEquals(EditorSelection(6, 8), state.document.selectionBetween(1, 0, 1, 2))
        assertEquals("cd\nx", state.document.textIn(3, 7))
        assertEquals(lines[1], state.document.lineForBlockId("code"))
        assertNull(state.document.lineForBlockId("missing"))
        assertEquals(EditorLineType.HEADING, headingLine().type)
    }

    private fun headingLine(): TiptapEditorLine {
        val state =
            TiptapEditorState(
                testDocument(TiptapHeading(blockId = "h", level = 3, content = listOf(TiptapText("title")))),
                testConfig(),
            )
        val line = state.document.lines.single()
        assertEquals(3, line.headingLevel)
        assertEquals(EditorLineType.HEADING, line.type)
        return line
    }

    @Test
    fun editingPreservesStableBlockIdsAndCanonicalOutput() {
        val document =
            testDocument(
                TiptapParagraph(
                    blockId = "a",
                    textAlign = TiptapTextAlign.CENTER,
                    content = listOf(TiptapText("hello")),
                ),
                TiptapParagraph(blockId = "b", content = listOf(TiptapText("world"))),
            )
        val state = TiptapEditorState(document, testConfig())

        state.setSelection(5, 5)
        state.insertText(" there")
        assertEquals("hello there", state.document.lines[0].text)
        assertEquals("a", state.document.lines[0].blockId)
        assertEquals(TiptapTextAlign.CENTER, state.document.lines[0].textAlign)
        assertEquals("b", state.document.lines[1].blockId)
        assertEquals(EditorSelection(11, 11), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun documentWithNoEditableLeavesExposesZeroLength() {
        val state =
            TiptapEditorState(
                testDocument(TiptapImage(blockId = "img", src = "https://example.com/a.png")),
                testConfig(),
            )
        assertTrue(state.document.lines.isEmpty())
        assertEquals(0, state.document.length)
        assertEquals("", state.text)
        assertNull(state.document.resolve(0))
        assertNull(state.currentLine)
        assertNull(state.document.leafAtLineOrNull(0))
    }

    @Test
    fun invalidHeadingLevelAndNegativeSelectionAreRejected() {
        assertFailsWith<IllegalArgumentException> {
            TiptapHeading(level = 7)
        }
        assertFailsWith<TiptapEditorException> {
            EditorSelection(-1, 0)
        }
        assertFailsWith<TiptapEditorException> {
            TiptapEditorConfig(historyLimit = -1)
        }
    }

    private fun TiptapEditorDocument.leafAtLineOrNull(lineIndex: Int): TiptapEditorLine? = lines.getOrNull(lineIndex)
}
