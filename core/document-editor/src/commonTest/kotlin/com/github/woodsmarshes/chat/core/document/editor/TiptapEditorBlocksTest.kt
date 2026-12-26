package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocumentException
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TiptapEditorBlocksTest {
    @Test
    fun headingAndParagraphCommandsKeepBlockIdsAndSelection() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("hello", blockId = "p")),
                testConfig(),
            )
        state.setSelection(5, 5)

        state.setHeading(2)
        var heading = assertIs<TiptapHeading>(state.tiptapDocument.blocks.single())
        assertEquals("p", heading.blockId)
        assertEquals(2, heading.level)
        assertEquals("hello", state.text)
        assertEquals(EditorSelection(5, 5), state.selection)

        state.toggleHeading(2)
        var paragraph = assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
        assertEquals("p", paragraph.blockId)
        assertEquals(listOf(TiptapText("hello")), paragraph.content)

        state.toggleHeading(3)
        heading = assertIs<TiptapHeading>(state.tiptapDocument.blocks.single())
        assertEquals(3, heading.level)

        state.setParagraph()
        paragraph = assertIs<TiptapParagraph>(state.tiptapDocument.blocks.single())
        assertEquals("p", paragraph.blockId)
        assertCanonicalRoundTrip(state.tiptapDocument)

        assertFailsWith<TiptapEditorException> { state.setHeading(0) }
        assertFailsWith<TiptapEditorException> { state.toggleHeading(7) }
    }

    @Test
    fun textAlignAppliesToSelectedParagraphsAndHeadingsOnly() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("one", blockId = "p1"),
                    TiptapHeading(blockId = "h", level = 1, content = listOf(TiptapText("head"))),
                    testParagraph("two", blockId = "p2"),
                ),
                testConfig(),
            )
        val end =
            state.document.lines
                .last()
                .end
        state.setSelection(1, end - 1)

        state.setTextAlign(TiptapTextAlign.CENTER)
        val blocks = state.tiptapDocument.blocks
        assertEquals(TiptapTextAlign.CENTER, (blocks[0] as TiptapParagraph).textAlign)
        assertEquals(TiptapTextAlign.CENTER, (blocks[1] as TiptapHeading).textAlign)
        assertEquals(TiptapTextAlign.CENTER, (blocks[2] as TiptapParagraph).textAlign)
        assertEquals(EditorSelection(1, end - 1), state.selection)

        state.clearTextAlign()
        val cleared = state.tiptapDocument.blocks
        assertEquals(null, (cleared[0] as TiptapParagraph).textAlign)
        assertEquals(null, (cleared[1] as TiptapHeading).textAlign)
        assertEquals(null, (cleared[2] as TiptapParagraph).textAlign)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun codeBlockToggleConvertsTextAndUpdatesLanguage() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("first", blockId = "p1"),
                    testParagraph("second", blockId = "p2"),
                ),
                testConfig(),
            )
        val end =
            state.document.lines
                .last()
                .end
        state.setSelection(0, end)

        state.toggleCodeBlock("kotlin")
        var blocks = state.tiptapDocument.blocks
        assertEquals(listOf("p1", "p2"), blocks.map { it.blockId })
        assertTrue(blocks.all { it is TiptapCodeBlock && it.language == "kotlin" })
        assertEquals(listOf("first", "second"), state.document.lines.map { it.text })
        assertEquals(EditorSelection(0, end), state.selection)

        state.toggleCodeBlock()
        blocks = state.tiptapDocument.blocks
        assertTrue(blocks.all { it is TiptapParagraph })
        assertEquals(listOf("first", "second"), state.document.lines.map { it.text })

        state.setSelection(0, 0)
        state.setCodeBlock("python")
        val code = assertIs<TiptapCodeBlock>(state.tiptapDocument.blocks[0])
        assertEquals("p1", code.blockId)
        assertEquals("python", code.language)
        assertEquals("first", code.text)
        assertIs<TiptapParagraph>(state.tiptapDocument.blocks[1])

        state.setCodeBlockLanguage("rust")
        assertEquals("rust", assertIs<TiptapCodeBlock>(state.tiptapDocument.blocks[0]).language)
        state.setCodeBlockLanguage(" ")
        assertEquals(null, assertIs<TiptapCodeBlock>(state.tiptapDocument.blocks[0]).language)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun blockquoteTogglesAroundSelectedBlocksAndPreservesFlatOffsets() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("one", blockId = "p1"),
                    testParagraph("two", blockId = "p2"),
                    testParagraph("three", blockId = "p3"),
                ),
                testConfig(),
            )
        state.setSelection(1, 6)
        state.toggleBlockquote()

        assertEquals(2, state.tiptapDocument.blocks.size)
        val quote = assertIs<TiptapBlockquote>(state.tiptapDocument.blocks[0])
        assertEquals(listOf("p1", "p2"), quote.content.map { it.blockId })
        assertEquals("p3", state.tiptapDocument.blocks[1].blockId)
        assertEquals("one\ntwo\nthree", state.text)
        assertEquals(EditorSelection(1, 6), state.selection)

        state.toggleBlockquote()
        assertEquals(listOf("p1", "p2", "p3"), state.tiptapDocument.blocks.map { it.blockId })
        assertEquals(EditorSelection(1, 6), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun blockquoteInsideFirstListItemWrapsTheEnclosingList() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("item", blockId = "item-p"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(2, 2)
        state.toggleBlockquote()

        val quote = assertIs<TiptapBlockquote>(state.tiptapDocument.blocks.single())
        val list = assertIs<TiptapBulletList>(quote.content.single())
        assertEquals("list", list.blockId)
        assertEquals("item", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)

        state.toggleBlockquote()
        val unwrapped = assertIs<TiptapBulletList>(state.tiptapDocument.blocks.single())
        assertEquals("list", unwrapped.blockId)
        assertEquals(EditorSelection(2, 2), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun listToggleWrapsConvertsAndLiftsItems() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("one", blockId = "p1"),
                    testParagraph("two", blockId = "p2"),
                    testParagraph("three", blockId = "p3"),
                ),
                testConfig(),
            )
        state.setSelection(1, 6)
        state.toggleBulletList()

        val bullet = assertIs<TiptapBulletList>(state.tiptapDocument.blocks[0])
        assertEquals(
            listOf("one", "two"),
            bullet.items.map {
                (it.content.single() as TiptapParagraph).content.joinToString("") { t -> (t as TiptapText).text }
            },
        )
        assertEquals(listOf("p1", "p2"), bullet.items.flatMap { it.content }.map { it.blockId })
        assertEquals("p3", state.tiptapDocument.blocks[1].blockId)
        assertEquals(EditorSelection(1, 6), state.selection)

        state.toggleOrderedList()
        val ordered = assertIs<TiptapOrderedList>(state.tiptapDocument.blocks[0])
        assertEquals(1, ordered.start)
        assertEquals(bullet.blockId, ordered.blockId)
        assertEquals(2, ordered.items.size)

        state.toggleTaskList()
        val taskList = assertIs<TiptapTaskList>(state.tiptapDocument.blocks[0])
        assertEquals(listOf("p1", "p2"), taskList.items.flatMap { it.content }.map { it.blockId })
        assertTrue(taskList.items.none { it.checked })

        state.toggleTaskItemCheckedAt(0)
        assertTrue(assertIs<TiptapTaskList>(state.tiptapDocument.blocks[0]).items[0].checked)
        assertEquals(EditorSelection(1, 6), state.selection)

        state.toggleTaskList()
        assertEquals(3, state.tiptapDocument.blocks.size)
        assertTrue(state.tiptapDocument.blocks.all { it is TiptapParagraph })
        assertEquals(listOf("p1", "p2", "p3"), state.tiptapDocument.blocks.map { it.blockId })
        assertEquals("one\ntwo\nthree", state.text)
        assertEquals(EditorSelection(1, 6), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun indentAndOutdentMoveListItemsBetweenLevelsAndLiftFromTopLevel() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("one", blockId = "p1"))),
                                TiptapListItem(listOf(testParagraph("two", blockId = "p2"))),
                                TiptapListItem(listOf(testParagraph("three", blockId = "p3"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(5, 5)

        state.indentListItem()
        var outerList = assertIs<TiptapBulletList>(state.tiptapDocument.blocks.single())
        assertEquals(2, outerList.items.size)
        val nested = assertIs<TiptapBulletList>(outerList.items[0].content[1])
        assertEquals(
            "p2",
            nested.items
                .single()
                .content
                .single()
                .blockId,
        )
        assertEquals(listOf("one", "two", "three"), state.document.lines.map { it.text })
        assertEquals(EditorSelection(5, 5), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)

        state.outdentListItem()
        outerList = assertIs<TiptapBulletList>(state.tiptapDocument.blocks.single())
        assertEquals(3, outerList.items.size)
        assertEquals(listOf("p1", "p2", "p3"), outerList.items.map { it.content.single().blockId })
        assertEquals(EditorSelection(5, 5), state.selection)

        state.outdentListItem()
        val blocks = state.tiptapDocument.blocks
        assertEquals(3, blocks.size)
        val before = assertIs<TiptapBulletList>(blocks[0])
        val lifted = assertIs<TiptapParagraph>(blocks[1])
        val after = assertIs<TiptapBulletList>(blocks[2])
        assertEquals("list", before.blockId)
        assertEquals("p2", lifted.blockId)
        assertEquals(
            "p3",
            after.items
                .single()
                .content
                .single()
                .blockId,
        )
        assertTrue(after.blockId != before.blockId)
        assertEquals(listOf("one", "two", "three"), state.document.lines.map { it.text })
        assertEquals(EditorSelection(5, 5), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun insertHorizontalRuleSplitsParagraphAndSelectsFollowingParagraph() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("abcd", blockId = "p")),
                testConfig(),
            )
        state.setSelection(2, 2)
        state.insertHorizontalRule()

        val blocks = state.tiptapDocument.blocks
        assertEquals(3, blocks.size)
        val left = assertIs<TiptapParagraph>(blocks[0])
        val rule = assertIs<TiptapHorizontalRule>(blocks[1])
        val right = assertIs<TiptapParagraph>(blocks[2])
        assertEquals("p", left.blockId)
        assertEquals("ab", left.content.single().let { (it as TiptapText).text })
        assertEquals("cd", right.content.single().let { (it as TiptapText).text })
        assertTrue(rule.blockId != left.blockId && rule.blockId != right.blockId)
        assertEquals("ab\ncd", state.text)
        assertEquals(EditorSelection(3, 3), state.selection)
        assertEquals(state.document.lines[1].start, state.selection.focus)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun insertImageValidatesSourceAndSelectsFollowingParagraph() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("abcd", blockId = "p")),
                testConfig(),
            )
        state.setSelection(2, 2)
        state.insertImage(
            src = "https://example.com/image.png",
            alt = "image",
            width = JsonPrimitive(320),
            height = JsonPrimitive("180px"),
        )
        val blocks = state.tiptapDocument.blocks
        val image = assertIs<TiptapImage>(blocks[1])
        assertEquals("https://example.com/image.png", image.src)
        assertEquals("image", image.alt)
        assertEquals(JsonPrimitive(320), image.width)
        assertEquals(JsonPrimitive("180px"), image.height)
        assertEquals(EditorSelection(3, 3), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)

        val revision = state.revision
        assertFailsWith<TiptapDocumentException> {
            state.insertImage("javascript:alert(1)")
        }
        assertEquals(revision, state.revision)
        assertEquals("ab\ncd", state.text)
    }

    @Test
    fun insertIntoImageOnlyDocumentAppendsRuleAndParagraph() {
        val state =
            TiptapEditorState(
                testDocument(TiptapImage(blockId = "img", src = "https://example.com/a.png")),
                testConfig(),
            )
        state.insertHorizontalRule()
        val blocks = state.tiptapDocument.blocks
        assertEquals(3, blocks.size)
        assertIs<TiptapImage>(blocks[0])
        assertIs<TiptapHorizontalRule>(blocks[1])
        assertIs<TiptapParagraph>(blocks[2])
        assertEquals(1, state.document.lines.size)
        assertEquals("", state.text)
        assertEquals(EditorSelection(0, 0), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun taskItemCheckedCommandsTargetContainingItem() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapTaskList(
                        blockId = "tasks",
                        items =
                            listOf(
                                TiptapTaskItem(false, listOf(testParagraph("one", blockId = "p1"))),
                                TiptapTaskItem(true, listOf(testParagraph("two", blockId = "p2"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(1, 1)
        state.setTaskItemChecked(true)
        var list = state.tiptapDocument.blocks.single() as TiptapTaskList
        assertTrue(list.items[0].checked)
        assertTrue(list.items[1].checked)
        assertEquals(EditorSelection(1, 1), state.selection)

        state.setTaskItemCheckedAt(1, false)
        list = state.tiptapDocument.blocks.single() as TiptapTaskList
        assertFalse(list.items[1].checked)
        assertEquals(EditorSelection(1, 1), state.selection)

        state.setSelection(5, 5)
        state.toggleTaskItemChecked()
        list = state.tiptapDocument.blocks.single() as TiptapTaskList
        assertTrue(list.items[1].checked)
        assertEquals("tasks", list.blockId)
        assertCanonicalRoundTrip(state.tiptapDocument)

        val paragraphState =
            TiptapEditorState(testDocument(testParagraph("plain", blockId = "p")), testConfig())
        val revision = paragraphState.revision
        paragraphState.toggleTaskItemCheckedAt(0)
        paragraphState.setTaskItemCheckedAt(0, true)
        assertEquals(revision, paragraphState.revision)
    }

    @Test
    fun convertingFirstParagraphOfListItemKeepsLeadingParagraphInvariant() {
        val headingState =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items = listOf(TiptapListItem(listOf(testParagraph("hello", blockId = "p")))),
                    ),
                ),
                testConfig(),
            )
        headingState.setSelection(2, 2)
        headingState.setHeading(2)
        val headingList = assertIs<TiptapBulletList>(headingState.tiptapDocument.blocks.single())
        val headingItem = headingList.items.single().content
        assertEquals(2, headingItem.size)
        val leadingParagraph = assertIs<TiptapParagraph>(headingItem[0])
        val heading = assertIs<TiptapHeading>(headingItem[1])
        assertTrue(leadingParagraph.content.isEmpty())
        assertTrue(leadingParagraph.blockId != heading.blockId)
        assertEquals("p", heading.blockId)
        assertEquals("hello", heading.content.single().let { (it as TiptapText).text })
        assertEquals(listOf("", "hello"), headingState.document.lines.map { it.text })
        assertEquals(EditorSelection(3, 3), headingState.selection)
        assertCanonicalRoundTrip(headingState.tiptapDocument)

        val codeState =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items = listOf(TiptapListItem(listOf(testParagraph("code", blockId = "p")))),
                    ),
                ),
                testConfig(),
            )
        codeState.setSelection(2, 2)
        codeState.toggleCodeBlock("kotlin")
        var codeList = assertIs<TiptapBulletList>(codeState.tiptapDocument.blocks.single())
        var codeItem = codeList.items.single().content
        assertEquals(2, codeItem.size)
        assertIs<TiptapParagraph>(codeItem[0])
        val code = assertIs<TiptapCodeBlock>(codeItem[1])
        assertEquals("p", code.blockId)
        assertEquals("kotlin", code.language)
        assertEquals("code", code.text)
        assertEquals(listOf("", "code"), codeState.document.lines.map { it.text })
        assertEquals(EditorSelection(3, 3), codeState.selection)
        assertCanonicalRoundTrip(codeState.tiptapDocument)

        codeState.toggleCodeBlock()
        codeList = assertIs<TiptapBulletList>(codeState.tiptapDocument.blocks.single())
        codeItem = codeList.items.single().content
        assertEquals(2, codeItem.size)
        assertIs<TiptapParagraph>(codeItem[1])
        assertEquals("code", codeState.document.lines[1].text)
        assertCanonicalRoundTrip(codeState.tiptapDocument)
    }

    @Test
    fun selectionTogglesLiftOnlySelectedListItemsAndBlockquoteChildren() {
        val listState =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("one", blockId = "p1"))),
                                TiptapListItem(listOf(testParagraph("two", blockId = "p2"))),
                                TiptapListItem(listOf(testParagraph("three", blockId = "p3"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        listState.setSelection(5, 5)
        listState.toggleBulletList()
        val blocks = listState.tiptapDocument.blocks
        assertEquals(3, blocks.size)
        val before = assertIs<TiptapBulletList>(blocks[0])
        assertEquals(
            "p1",
            before.items
                .single()
                .content
                .single()
                .blockId,
        )
        assertEquals("p2", blocks[1].blockId)
        val after = assertIs<TiptapBulletList>(blocks[2])
        assertEquals(
            "p3",
            after.items
                .single()
                .content
                .single()
                .blockId,
        )
        assertTrue(after.blockId != before.blockId)
        assertEquals(EditorSelection(5, 5), listState.selection)
        assertCanonicalRoundTrip(listState.tiptapDocument)

        val quoteState =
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
        quoteState.setSelection(5, 5)
        quoteState.toggleBlockquote()
        val quoteBlocks = quoteState.tiptapDocument.blocks
        assertEquals(3, quoteBlocks.size)
        assertEquals("p1", assertIs<TiptapBlockquote>(quoteBlocks[0]).content.single().blockId)
        assertEquals("p2", quoteBlocks[1].blockId)
        assertEquals("p3", assertIs<TiptapBlockquote>(quoteBlocks[2]).content.single().blockId)
        assertEquals(EditorSelection(5, 5), quoteState.selection)
        assertCanonicalRoundTrip(quoteState.tiptapDocument)
    }

    @Test
    fun selectionIndentAndOutdentMoveAllSelectedListItems() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("one", blockId = "p1"))),
                                TiptapListItem(listOf(testParagraph("two", blockId = "p2"))),
                                TiptapListItem(listOf(testParagraph("three", blockId = "p3"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(4, 9)
        state.indentListItem()
        val outer = assertIs<TiptapBulletList>(state.tiptapDocument.blocks.single())
        assertEquals(1, outer.items.size)
        val nested =
            assertIs<TiptapBulletList>(
                outer.items
                    .single()
                    .content
                    .last(),
            )
        assertEquals(2, nested.items.size)
        assertEquals(listOf("p2", "p3"), nested.items.map { it.content.single().blockId })
        assertEquals(EditorSelection(4, 9), state.selection)

        state.outdentListItem()
        val restored = assertIs<TiptapBulletList>(state.tiptapDocument.blocks.single())
        assertEquals(3, restored.items.size)
        assertEquals(listOf("p1", "p2", "p3"), restored.items.map { it.content.single().blockId })
        assertEquals(EditorSelection(4, 9), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun nestedCodeBlockInsideBlockquoteAndListRoundTrips() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(testParagraph("item", blockId = "p"))),
                            ),
                    ),
                ),
                testConfig(),
            )
        val end = state.document.length
        state.setSelection(0, end)
        state.toggleCodeBlock("bash")
        val saved = state.tiptapDocument
        assertCanonicalRoundTrip(saved)
    }
}
