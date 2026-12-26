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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TiptapEditorTextEditingTest {
    @Test
    fun typingInheritsCursorMarksAndMergesRuns() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("hello", listOf(TiptapMark.Bold)),
                                TiptapText(" world"),
                            ),
                    ),
                ),
                testConfig(),
            )

        state.setSelection(5, 5)
        state.insertText("!")
        assertEquals("hello! world", state.text)
        assertEquals(EditorSelection(6, 6), state.selection)
        val paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(
                TiptapText("hello!", listOf(TiptapMark.Bold)),
                TiptapText(" world"),
            ),
            paragraph.content,
        )

        state.setSelection(0, 0)
        state.insertText(">_")
        assertEquals(">_hello! world", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)
        val updated = state.tiptapDocument.blocks.single() as TiptapParagraph
        // The character after the caret was bold, so inserted text at offset 0 inherits bold.
        assertEquals(TiptapText(">_hello!", listOf(TiptapMark.Bold)), updated.content.first())
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun replacingSelectionInheritsCommonMarks() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("abcdef", blockId = "p"),
                    testParagraph("second", blockId = "p2"),
                ),
                testConfig(),
            )
        state.setSelection(0, 3)
        state.toggleBold()
        state.setSelection(0, 3)
        state.insertText("X")
        assertEquals("Xdef\nsecond", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)
        val paragraph = state.tiptapDocument.blocks[0] as TiptapParagraph
        assertEquals(listOf(TiptapText("X", listOf(TiptapMark.Bold)), TiptapText("def")), paragraph.content)
        assertEquals(
            listOf(TiptapText("second")),
            (state.tiptapDocument.blocks[1] as TiptapParagraph).content,
        )
    }

    @Test
    fun insertLineBreakSplitsParagraphsAndPreservesMarks() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        textAlign = TiptapTextAlign.RIGHT,
                        content = listOf(TiptapText("hello", listOf(TiptapMark.Italic)), TiptapText("world")),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(5, 5)
        state.insertLineBreak()

        assertEquals(2, state.document.lines.size)
        assertEquals("hello", state.document.lines[0].text)
        assertEquals("world", state.document.lines[1].text)
        assertEquals("hello\nworld", state.text)
        assertEquals(EditorSelection(6, 6), state.selection)
        val first = state.tiptapDocument.blocks[0] as TiptapParagraph
        val second = state.tiptapDocument.blocks[1] as TiptapParagraph
        assertEquals("p", first.blockId)
        assertEquals(listOf(TiptapText("hello", listOf(TiptapMark.Italic))), first.content)
        assertEquals(TiptapTextAlign.RIGHT, first.textAlign)
        assertTrue(second.blockId != first.blockId)
        assertEquals(TiptapTextAlign.RIGHT, second.textAlign)
        val world = (second.content.single() as TiptapText)
        assertEquals("world", world.text)
        assertEquals(emptyList(), world.marks)

        state.setSelection(6, 6)
        state.insertLineBreak()
        assertEquals(3, state.document.lines.size)
        assertEquals("", state.document.lines[1].text)
        assertEquals("hello\n\nworld", state.text)
        assertEquals(EditorSelection(7, 7), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun enterInHeadingStartsParagraph() {
        val state =
            TiptapEditorState(
                testDocument(TiptapHeading(blockId = "h", level = 2, content = listOf(TiptapText("Title")))),
                testConfig(),
            )
        state.setSelection(5, 5)
        state.insertLineBreak()
        val first = state.tiptapDocument.blocks[0]
        val second = state.tiptapDocument.blocks[1]
        assertIs<TiptapHeading>(first)
        assertIs<TiptapParagraph>(second)
        assertEquals("Title", state.document.lines[0].text)
        assertEquals("", state.document.lines[1].text)
    }

    @Test
    fun enterInCodeBlockInsertsNewlineCharacter() {
        val state =
            TiptapEditorState(
                testDocument(TiptapCodeBlock(blockId = "code", language = "kotlin", text = "ab")),
                testConfig(),
            )
        state.setSelection(1, 1)
        state.insertLineBreak()
        assertEquals("a\nb", state.text)
        assertEquals(1, state.document.lines.size)
        assertEquals(
            "code",
            state.document.lines
                .single()
                .blockId,
        )
        assertEquals(EditorSelection(2, 2), state.selection)
        assertEquals("a\nb", (state.tiptapDocument.blocks.single() as TiptapCodeBlock).text)
    }

    @Test
    fun enterInListCreatesNewListItemAndEmptyItemLiftsOut() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(TiptapParagraph(blockId = "item-1", content = listOf(TiptapText("one"))))),
                                TiptapListItem(listOf(TiptapParagraph(blockId = "item-2", content = listOf(TiptapText("two"))))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(3, 3)
        state.insertLineBreak()
        val list = state.tiptapDocument.blocks.single() as TiptapBulletList
        assertEquals(3, list.items.size)
        assertEquals(
            listOf("one"),
            list.items[0].content.map { (it as TiptapParagraph).content.joinToString("") { t -> (t as TiptapText).text } },
        )
        assertEquals("", (list.items[1].content.single() as TiptapParagraph).content.joinToString(""))
        assertEquals("two", (list.items[2].content.single() as TiptapParagraph).content.single().let { (it as TiptapText).text })
        assertEquals(EditorSelection(4, 4), state.selection)

        // Pressing Enter in the empty item lifts a new paragraph out after the list.
        state.insertLineBreak()
        assertEquals(2, state.tiptapDocument.blocks.size)
        val remainingList = state.tiptapDocument.blocks[0] as TiptapBulletList
        val lifted = state.tiptapDocument.blocks[1] as TiptapParagraph
        assertEquals(2, remainingList.items.size)
        assertEquals("", lifted.content.joinToString("") { (it as TiptapText).text })
        assertEquals(
            EditorSelection(
                state.document.lines
                    .last()
                    .start,
                state.document.lines
                    .last()
                    .start,
            ),
            state.selection,
        )
        assertEquals(listOf("one", "two", ""), state.document.lines.map { it.text })
    }

    @Test
    fun enterInTaskListCreatesUncheckedTaskItem() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapTaskList(
                        blockId = "tasks",
                        items =
                            listOf(
                                TiptapTaskItem(checked = true, content = listOf(testParagraph("done", blockId = "t1"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(4, 4)
        state.insertLineBreak()
        val list = state.tiptapDocument.blocks.single() as TiptapTaskList
        assertEquals(2, list.items.size)
        assertTrue(list.items[0].checked)
        assertEquals(false, list.items[1].checked)
        assertEquals("done", state.document.lines[0].text)
        assertEquals("", state.document.lines[1].text)
    }

    @Test
    fun backspaceAtStartInsideBlockquoteLiftsChildInsteadOfMergingAcrossContainer() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("ab", blockId = "p1"),
                    TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                    TiptapBlockquote(blockId = "q", content = listOf(testParagraph("cd", blockId = "p2"))),
                ),
                testConfig(),
            )
        // Caret at the start of "cd" inside the blockquote.
        state.setSelection(3, 3)
        state.deleteBackward()

        assertEquals("ab\ncd", state.text)
        assertEquals(3, state.tiptapDocument.blocks.size)
        assertEquals(listOf("p1", "img", "p2"), state.tiptapDocument.blocks.map { it.blockId })
        assertEquals(EditorSelection(3, 3), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)

        state.deleteBackward()
        assertEquals("abcd", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)
        state.deleteBackward()
        assertEquals("acd", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)
        state.deleteBackward()
        assertEquals("cd", state.text)
        assertEquals(EditorSelection(0, 0), state.selection)
        state.deleteBackward()
        assertEquals("cd", state.text)
    }

    @Test
    fun backspaceInsideBlockquoteSplitsContainerAroundLiftedChild() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBlockquote(
                        blockId = "q",
                        content =
                            listOf(
                                testParagraph("one", blockId = "p1"),
                                testParagraph("two", blockId = "p2"),
                                testParagraph("three", blockId = "p3"),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(4, 4)
        state.deleteBackward()
        val blocks = state.tiptapDocument.blocks
        assertEquals(3, blocks.size)
        val before = assertIs<TiptapBlockquote>(blocks[0])
        assertEquals("p1", before.content.single().blockId)
        assertEquals("p2", blocks[1].blockId)
        val after = assertIs<TiptapBlockquote>(blocks[2])
        assertEquals("p3", after.content.single().blockId)
        assertEquals(listOf("one", "two", "three"), state.document.lines.map { it.text })
        assertEquals(EditorSelection(4, 4), state.selection)
        assertTrue(after.blockId != before.blockId)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun backspaceAtStartOfParagraphAfterBlockquoteMergesIntoQuoteLastTextblock() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBlockquote(blockId = "q", content = listOf(testParagraph("one", blockId = "p1"))),
                    testParagraph("two", blockId = "p2"),
                ),
                testConfig(),
            )
        state.setSelection(4, 4)
        state.deleteBackward()
        val quote = assertIs<TiptapBlockquote>(state.tiptapDocument.blocks.single())
        val paragraph = assertIs<TiptapParagraph>(quote.content.single())
        assertEquals("onetwo", paragraph.content.single().let { (it as TiptapText).text })
        assertEquals(EditorSelection(6, 6), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun backspaceAtStartOfListItemLiftsItemOutOfList() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("one", blockId = "p1"))),
                                TiptapListItem(listOf(testParagraph("two", blockId = "p2"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(4, 4)
        state.deleteBackward()
        val blocks = state.tiptapDocument.blocks
        assertEquals(2, blocks.size)
        val list = assertIs<TiptapBulletList>(blocks[0])
        assertEquals(
            "p1",
            list.items
                .single()
                .content
                .single()
                .blockId,
        )
        assertEquals("p2", blocks[1].blockId)
        assertEquals(EditorSelection(4, 4), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun deleteAtEndOfListItemJoinsNextItem() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("one", blockId = "p1"))),
                                TiptapListItem(listOf(testParagraph("two", blockId = "p2"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(3, 3)
        state.deleteForward()
        val list = assertIs<TiptapBulletList>(state.tiptapDocument.blocks.single())
        val paragraph =
            assertIs<TiptapParagraph>(
                list.items
                    .single()
                    .content
                    .single(),
            )
        assertEquals("onetwo", paragraph.content.single().let { (it as TiptapText).text })
        assertEquals(EditorSelection(3, 3), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun deleteLeavesMultipartContainerStructureIntact() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("ab", blockId = "p1"),
                    TiptapBlockquote(
                        blockId = "q",
                        content =
                            listOf(
                                testParagraph("cd", blockId = "p2"),
                                testParagraph("ef", blockId = "p3"),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(2, 2)
        state.deleteForward()
        assertEquals("ab\ncd\nef", state.text)
        val quote = assertIs<TiptapBlockquote>(state.tiptapDocument.blocks[1])
        assertEquals(2, quote.content.size)
    }

    @Test
    fun deleteAtEndOfBlockquoteMergesNextParagraphIntoQuote() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBlockquote(blockId = "q", content = listOf(testParagraph("cd", blockId = "p1"))),
                    testParagraph("ef", blockId = "p2"),
                ),
                testConfig(),
            )
        state.setSelection(2, 2)
        state.deleteForward()
        val quote = assertIs<TiptapBlockquote>(state.tiptapDocument.blocks.single())
        val paragraph = assertIs<TiptapParagraph>(quote.content.single())
        assertEquals("cdef", paragraph.content.single().let { (it as TiptapText).text })
        assertEquals(EditorSelection(2, 2), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun enterAtStartOfHeadingCreatesParagraphBeforeHeading() {
        val state =
            TiptapEditorState(
                testDocument(TiptapHeading(blockId = "h", level = 2, content = listOf(TiptapText("Title")))),
                testConfig(),
            )
        state.setSelection(0, 0)
        state.insertLineBreak()
        val blocks = state.tiptapDocument.blocks
        assertEquals(2, blocks.size)
        assertIs<TiptapParagraph>(blocks[0])
        assertEquals("h", blocks[0].blockId)
        val heading = assertIs<TiptapHeading>(blocks[1])
        assertEquals("Title", heading.content.single().let { (it as TiptapText).text })
        assertEquals(1, state.selection.focus)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun enterKeepsMarksForTypingAfterSplit() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("bold", listOf(TiptapMark.Bold))),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(4, 4)
        state.insertLineBreak()
        assertEquals(listOf(TiptapMark.Bold), state.storedMarks)
        state.insertText("x")
        val second = assertIs<TiptapParagraph>(state.tiptapDocument.blocks[1])
        assertEquals(listOf(TiptapMark.Bold), second.content.single().let { (it as TiptapText).marks })

        val listState =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "p1",
                                            content = listOf(TiptapText("one", listOf(TiptapMark.Italic))),
                                        ),
                                    ),
                                ),
                            ),
                    ),
                ),
                testConfig(),
            )
        listState.setSelection(3, 3)
        listState.insertLineBreak()
        assertEquals(listOf(TiptapMark.Italic), listState.storedMarks)
    }

    @Test
    fun codeBlockEnterExitsOnTripleEnterAndHardBreakExitsCodeBlock() {
        val state =
            TiptapEditorState(
                testDocument(TiptapCodeBlock(blockId = "code", language = "kotlin", text = "ab")),
                testConfig(),
            )
        state.setSelection(1, 1)
        state.insertLineBreak()
        state.insertLineBreak()
        assertEquals("a\n\nb", state.text)
        state.setSelection(0, 0)
        // Shift-Enter / Mod-Enter exits a code block into a following paragraph.
        state.insertHardBreak()
        val blocks = state.tiptapDocument.blocks
        assertEquals(2, blocks.size)
        assertIs<TiptapCodeBlock>(blocks[0])
        assertIs<TiptapParagraph>(blocks[1])
        val code = blocks[0] as TiptapCodeBlock
        assertEquals("a\n\nb", code.text)
        assertEquals(2, state.document.lines.size)
        assertEquals(
            state.document.lines
                .last()
                .start,
            state.selection.focus,
        )

        val triple =
            TiptapEditorState(
                testDocument(TiptapCodeBlock(blockId = "code", language = null, text = "x\n\n")),
                testConfig(),
            )
        triple.setSelection(triple.length, triple.length)
        triple.insertLineBreak()
        val tripleBlocks = triple.tiptapDocument.blocks
        assertEquals(2, tripleBlocks.size)
        assertEquals("x", (tripleBlocks[0] as TiptapCodeBlock).text)
        assertIs<TiptapParagraph>(tripleBlocks[1])
        assertEquals(
            triple.document.lines
                .last()
                .start,
            triple.selection.focus,
        )
    }

    @Test
    fun codeBlockBackspaceClearsAtBoundaryAndMergesIntoPreviousTextblock() {
        val first =
            TiptapEditorState(
                testDocument(TiptapCodeBlock(blockId = "code", language = "kotlin", text = "ab")),
                testConfig(),
            )
        first.setSelection(0, 0)
        first.deleteBackward()
        val paragraph = assertIs<TiptapParagraph>(first.tiptapDocument.blocks.single())
        assertEquals("ab", paragraph.content.single().let { (it as TiptapText).text })
        assertEquals(EditorSelection(0, 0), first.selection)

        val emptyMiddle =
            TiptapEditorState(
                testDocument(
                    testParagraph("before", blockId = "p1"),
                    TiptapCodeBlock(blockId = "code", language = "kotlin", text = ""),
                ),
                testConfig(),
            )
        emptyMiddle.setSelection(emptyMiddle.length, emptyMiddle.length)
        emptyMiddle.deleteBackward()
        val emptied = assertIs<TiptapParagraph>(emptyMiddle.tiptapDocument.blocks[1])
        assertEquals("code", emptied.blockId)

        val afterParagraph =
            TiptapEditorState(
                testDocument(
                    testParagraph("ab", blockId = "p1"),
                    TiptapCodeBlock(blockId = "code", language = "kotlin", text = "cd"),
                ),
                testConfig(),
            )
        afterParagraph.setSelection(3, 3)
        afterParagraph.deleteBackward()
        val merged = assertIs<TiptapParagraph>(afterParagraph.tiptapDocument.blocks.single())
        assertEquals("abcd", merged.content.single().let { (it as TiptapText).text })
        assertEquals(EditorSelection(2, 2), afterParagraph.selection)
    }

    @Test
    fun backspaceAndDeleteSkipSurrogatePairAsOneCharacter() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("a\uD83D\uDE00b", blockId = "p")),
                testConfig(),
            )
        // Delete the emoji backward from offset 3.
        state.setSelection(3, 3)
        state.deleteBackward()
        assertEquals("ab", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)

        // Insert it back via paste and delete forward over it.
        state.setSelection(1, 1)
        state.pasteText("\uD83D\uDE00")
        assertEquals("a\uD83D\uDE00b", state.text)
        state.setSelection(1, 1)
        state.deleteForward()
        assertEquals("ab", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)
    }

    @Test
    fun deleteForwardMergesNextBlockAndDeletesSelectionAcrossBlocks() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("abc", blockId = "p1"),
                    testParagraph("def", blockId = "p2"),
                    testParagraph("ghi", blockId = "p3"),
                ),
                testConfig(),
            )
        state.setSelection(3, 3)
        state.deleteForward()
        assertEquals("abcdef\nghi", state.text)
        assertEquals(2, state.document.lines.size)
        assertEquals(EditorSelection(3, 3), state.selection)

        // Select from inside line 1 through the first character of line 2.
        state.setSelection(4, 8)
        state.deleteSelection()
        assertEquals("abcdhi", state.text)
        assertEquals(1, state.document.lines.size)
        assertEquals(EditorSelection(4, 4), state.selection)
    }

    @Test
    fun deleteForwardAtEndOfCodeBlockMergesIntoCodeText() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapCodeBlock(blockId = "code", language = "kotlin", text = "val a"),
                    testParagraph(" rest", blockId = "p"),
                ),
                testConfig(),
            )
        state.setSelection(5, 5)
        state.deleteForward()
        assertEquals(1, state.document.lines.size)
        assertEquals("val a rest", state.text)
        val code = state.tiptapDocument.blocks.single() as TiptapCodeBlock
        assertEquals("val a rest", code.text)
        assertEquals("kotlin", code.language)
        assertEquals(EditorSelection(5, 5), state.selection)
    }

    @Test
    fun deleteWordAndLineCommandsRespectBoundaries() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("hello brave new world", blockId = "p")),
                testConfig(),
            )
        state.setSelection(16, 16)
        state.deleteWordBackward()
        assertEquals("hello brave world", state.text)
        assertEquals(EditorSelection(12, 12), state.selection)

        state.setSelection(12, 12)
        state.deleteToLineEnd()
        assertEquals("hello brave ", state.text)
        assertEquals(EditorSelection(12, 12), state.selection)

        state.deleteToLineStart()
        assertEquals("", state.text)
        assertEquals(EditorSelection(0, 0), state.selection)
    }

    @Test
    fun insertHardBreakUsesSelectionMarksAndDeletesSelectionFirst() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("ab", listOf(TiptapMark.Bold)), TiptapText("cd")),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(1, 1)
        state.insertHardBreak()
        assertEquals("a\nbcd", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)
        val paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(
                TiptapText("a", listOf(TiptapMark.Bold)),
                TiptapHardBreak(listOf(TiptapMark.Bold)),
                TiptapText("b", listOf(TiptapMark.Bold)),
                TiptapText("cd"),
            ),
            paragraph.content,
        )

        state.setSelection(0, 2)
        state.insertHardBreak()
        assertEquals("\nbcd", state.text)
        assertEquals(EditorSelection(1, 1), state.selection)
        val replaced = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(
                TiptapHardBreak(listOf(TiptapMark.Bold)),
                TiptapText("b", listOf(TiptapMark.Bold)),
                TiptapText("cd"),
            ),
            replaced.content,
        )
    }

    @Test
    fun pasteMultilineTextCreatesBlocksAsSingleUndoGroup() {
        val clock = TestClock()
        val state =
            TiptapEditorState(
                testDocument(testParagraph("start", blockId = "p")),
                testConfig(clock = clock),
            )
        state.setSelection(5, 5)
        state.pasteText(" one\r\n two\nthree")

        assertEquals("start one\n two\nthree", state.text)
        assertEquals(3, state.document.lines.size)
        assertEquals(EditorSelection(state.text.length, state.text.length), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)

        assertTrue(state.undo())
        assertEquals("start", state.text)
        assertEquals(1, state.document.lines.size)
        assertEquals(EditorSelection(5, 5), state.selection)
        assertTrue(state.redo())
        assertEquals("start one\n two\nthree", state.text)
    }

    @Test
    fun insertTextIntoDocumentWithOnlyImageCreatesParagraph() {
        val state =
            TiptapEditorState(
                testDocument(TiptapImage(blockId = "img", src = "https://example.com/a.png")),
                testConfig(),
            )
        state.insertText("hello")
        assertEquals(1, state.document.lines.size)
        assertEquals("hello", state.text)
        assertEquals(EditorSelection(5, 5), state.selection)
        assertIs<TiptapImage>(state.tiptapDocument.blocks[0])
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks[1])
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun moveCursorSupportsLogicalAndWordNavigation() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("one two", blockId = "p1"),
                    testParagraph("three", blockId = "p2"),
                ),
                testConfig(),
            )
        state.setSelection(0, 0)
        state.moveCursor(EditorMovement.RIGHT)
        assertEquals(EditorSelection(1, 1), state.selection)
        state.moveCursor(EditorMovement.LINE_END)
        assertEquals(EditorSelection(7, 7), state.selection)
        state.moveCursor(EditorMovement.RIGHT)
        assertEquals(EditorSelection(8, 8), state.selection)
        state.moveCursor(EditorMovement.LEFT)
        assertEquals(EditorSelection(7, 7), state.selection)
        state.moveCursor(EditorMovement.WORD_LEFT)
        assertEquals(EditorSelection(4, 4), state.selection)
        state.moveCursor(EditorMovement.WORD_LEFT, extendSelection = true)
        assertEquals(EditorSelection(4, 0), state.selection)
        state.moveCursor(EditorMovement.RIGHT)
        assertEquals(EditorSelection(4, 4), state.selection)
        state.moveCursor(EditorMovement.DOCUMENT_END)
        assertEquals(EditorSelection(13, 13), state.selection)
        state.moveCursor(EditorMovement.LINE_START)
        assertEquals(EditorSelection(8, 8), state.selection)
        state.moveCursor(EditorMovement.WORD_RIGHT)
        assertEquals(EditorSelection(13, 13), state.selection)
        state.selectAll()
        assertEquals(EditorSelection(0, 13), state.selection)
        assertEquals("one two\nthree", state.selectedText)
        state.collapseSelectionToStart()
        assertEquals(EditorSelection(0, 0), state.selection)
        state.selectAll()
        state.collapseSelectionToEnd()
        assertEquals(EditorSelection(13, 13), state.selection)
    }

    @Test
    fun deleteAtDocumentBoundariesRemovesLeadingAndTrailingAtoms() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapImage(blockId = "lead", src = "https://example.com/a.png"),
                    testParagraph("abc", blockId = "p"),
                    TiptapHorizontalRule(blockId = "tail"),
                ),
                testConfig(),
            )
        state.setSelection(0, 0)
        state.deleteBackward()
        assertEquals("abc", state.text)
        assertEquals(2, state.tiptapDocument.blocks.size)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks.first())
        assertEquals(EditorSelection(0, 0), state.selection)

        state.setSelection(state.length, state.length)
        state.deleteForward()
        assertEquals("abc", state.text)
        val only = state.tiptapDocument.blocks.single()
        assertIs<TiptapParagraph>(only)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun selectAllDeleteAlsoRemovesBoundaryAtoms() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapImage(blockId = "lead", src = "https://example.com/a.png"),
                    testParagraph("abc", blockId = "p"),
                    TiptapHorizontalRule(blockId = "tail"),
                ),
                testConfig(),
            )
        state.selectAll()
        state.deleteSelection()
        assertEquals("", state.text)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun deletingFromPureAtomDocumentCreatesEditableParagraph() {
        val state =
            TiptapEditorState(
                testDocument(TiptapImage(blockId = "only", src = "https://example.com/a.png")),
                testConfig(),
            )
        state.deleteBackward()
        assertEquals("", state.text)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun enterInMiddleOfHeadingKeepsRightSideAsHeading() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapHeading(
                        blockId = "h",
                        level = 2,
                        content = listOf(TiptapText("Title")),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(2, 2)
        state.insertLineBreak()
        val blocks = state.tiptapDocument.blocks
        assertEquals(2, blocks.size)
        val left = assertIs<TiptapHeading>(blocks[0])
        assertEquals("Ti", left.content.joinToString("") { (it as TiptapText).text })
        val right = assertIs<TiptapHeading>(blocks[1])
        assertEquals(2, right.level)
        assertEquals("tle", right.content.joinToString("") { (it as TiptapText).text })
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun enterOnEmptyQuotedParagraphLiftsOutOfBlockquote() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBlockquote(
                        blockId = "q",
                        content =
                            listOf(
                                testParagraph("quoted", blockId = "p1"),
                                testParagraph("", blockId = "p2"),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(state.length, state.length)
        state.insertLineBreak()
        val blocks = state.tiptapDocument.blocks
        assertEquals(2, blocks.size)
        val quote = assertIs<TiptapBlockquote>(blocks[0])
        assertEquals(1, quote.content.size)
        val firstPara = assertIs<TiptapParagraph>(quote.content.single())
        assertEquals("quoted", firstPara.content.filterIsInstance<TiptapText>().joinToString("") { it.text })
        val lifted = assertIs<TiptapParagraph>(blocks[1])
        assertTrue(lifted.content.isEmpty())
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun enterOnEmptyQuotedParagraphOnlyRemovesQuoteWrapper() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBlockquote(
                        blockId = "q",
                        content = listOf(testParagraph("", blockId = "p")),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(0, 0)
        state.insertLineBreak()
        val block = state.tiptapDocument.blocks.single()
        assertIs<TiptapParagraph>(block)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun insertTextWithEmbeddedNewlinesSplitsBlocks() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("ab", blockId = "p")),
                testConfig(),
            )
        state.setSelection(1, 1)
        state.insertText("X\nY")
        assertEquals("aX\nYb", state.text)
        assertEquals(2, state.document.lines.size)
        assertEquals(EditorSelection(4, 4), state.selection)
        assertNotNull(state.currentLine)
    }
}
