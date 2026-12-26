package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TiptapEditorClipboardTest {
    @Test
    fun copiesInlineSelectionWithPlainHtmlAndJsonRepresentations() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(
                            content =
                                listOf(
                                    TiptapText("Hello "),
                                    TiptapText("bold", listOf(TiptapMark.Bold)),
                                    TiptapText(" world"),
                                ),
                        ),
                    ),
                ),
            )
        state.setSelection(6, 10)
        val content = assertNotNull(state.copySelectionToClipboard())
        assertEquals("bold", content.plainText)
        assertTrue(content.html.orEmpty().contains("<strong>bold</strong>"))
        val json = assertNotNull(content.tiptapJson)
        val decoded = TiptapCodec.decode(json)
        val paragraph = decoded.blocks.single() as TiptapParagraph
        assertEquals("bold", paragraph.content.single().let { (it as TiptapText).text })
        assertEquals(listOf(TiptapMark.Bold), (paragraph.content.single() as TiptapText).marks)
    }

    @Test
    fun copiesAcrossBlocksAndPastesRichContentAsOneUndoableEdit() {
        val source =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapHeading(level = 1, content = listOf(TiptapText("Title"))),
                        TiptapParagraph(content = listOf(TiptapText("Alpha "), TiptapText("beta", listOf(TiptapMark.Bold)))),
                        TiptapParagraph(content = listOf(TiptapText("Gamma"))),
                    ),
                ),
            )
        val sourceLines = source.document.lines
        val start = sourceLines[0].start + 3
        val end = sourceLines[1].end
        source.setSelection(start, end)
        val content = assertNotNull(source.copySelectionToClipboard())
        assertEquals("le\nAlpha beta", content.plainText)
        val decoded = TiptapCodec.decode(assertNotNull(content.tiptapJson))
        assertEquals(2, decoded.blocks.size)
        assertEquals("le", plainTextOf(decoded.blocks[0]))
        assertTrue(decoded.blocks[1] is TiptapParagraph)
        assertTrue(content.html.orEmpty().contains("<strong>beta</strong>"))

        val target = TiptapEditorState(TiptapDocument.blank())
        target.pasteClipboardContent(content)
        assertEquals(2, target.tiptapDocument.blocks.size)
        assertEquals("le", plainTextOf(target.tiptapDocument.blocks[0]))
        assertEquals("Alpha beta", plainTextOf(target.tiptapDocument.blocks[1]))
        val boldRun =
            ((target.tiptapDocument.blocks[1] as TiptapParagraph).content.filterIsInstance<TiptapText>()).first {
                it.text.contains("beta")
            }
        assertTrue(TiptapMark.Bold in boldRun.marks)
        assertEquals("le\nAlpha beta", target.text)
        assertTrue(target.canUndo)
        target.undo()
        assertEquals("", target.text)
    }

    @Test
    fun pastesExternalHtmlWithMarksLinksAndLists() {
        val target = TiptapEditorState(TiptapDocument.blank())
        target.pasteClipboardContent(
            EditorClipboardContent(
                plainText = "Hi bold link\none\ntwo",
                html =
                    "<p>Hi <strong>bold</strong> <a href=\"https://example.com/x\">link</a></p>" +
                        "<ul><li>one</li><li>two</li></ul>",
            ),
        )
        val blocks = target.tiptapDocument.blocks
        assertEquals(2, blocks.size)
        val paragraph = blocks[0] as TiptapParagraph
        val bold = paragraph.content.filterIsInstance<TiptapText>().first { it.text == "bold" }
        assertEquals(listOf(TiptapMark.Bold), bold.marks)
        val link = paragraph.content.filterIsInstance<TiptapText>().first { it.text == "link" }
        assertTrue(
            link.marks
                .filterIsInstance<TiptapMark.Link>()
                .single()
                .href == "https://example.com/x",
        )
        val list = blocks[1] as TiptapBulletList
        assertEquals(2, list.items.size)
        assertTrue(list.items.all { it.content.first() is TiptapParagraph })
    }

    @Test
    fun pastesSingleRichParagraphInlineInsideTextAndCodeBlocks() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(content = listOf(TiptapText("Hello world"))),
                        TiptapParagraph(content = listOf(TiptapText("Second"))),
                    ),
                ),
            )
        val paragraphStart = state.document.lines[0].start
        state.setSelection(paragraphStart + 6, paragraphStart + 11)
        state.pasteClipboardContent(
            EditorClipboardContent(
                plainText = "bold and italic",
                html = "<p><strong>bold</strong> and <em>italic</em></p>",
            ),
        )
        val first = state.tiptapDocument.blocks[0] as TiptapParagraph
        val bold = first.content.filterIsInstance<TiptapText>().first { it.text.contains("bold") }
        assertTrue(TiptapMark.Bold in bold.marks)
        val italic = first.content.filterIsInstance<TiptapText>().first { it.text.contains("italic") }
        assertTrue(TiptapMark.Italic in italic.marks)
        assertEquals("Hello bold and italic", plainTextOf(first))

        val code =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        com.github.woodsmarshes.chat.core.document
                            .TiptapCodeBlock(language = "kotlin", text = "ab"),
                    ),
                ),
            )
        code.setSelection(1, 1)
        code.pasteClipboardContent(EditorClipboardContent(plainText = "X", html = "<p>X</p>"))
        val codeBlock = code.tiptapDocument.blocks.single() as com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
        assertEquals("aXb", codeBlock.text)
        assertEquals(2, code.selection.start)
    }

    @Test
    fun pastingBlockIntoLeadingListItemParagraphKeepsSchemaValid() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapBulletList(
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
                    ),
                ),
            )
        state.setSelection(0, 0)
        val clipboardDoc =
            TiptapDocument(
                listOf(
                    TiptapHeading(
                        blockId = "heading",
                        level = 1,
                        content = listOf(TiptapText("Title")),
                    ),
                ),
            )
        state.pasteClipboardContent(
            EditorClipboardContent(
                plainText = "Title",
                tiptapJson = TiptapCodec.encodeToString(clipboardDoc),
            ),
        )
        val list = state.tiptapDocument.blocks.single() as TiptapBulletList
        val content = list.items.single().content
        assertTrue(content.first() is TiptapParagraph)
        assertTrue(content.any { it is TiptapHeading && plainTextOf(it) == "Title" })
        assertTrue(content.filterIsInstance<TiptapParagraph>().any { plainTextOf(it) == "item" })
    }

    @Test
    fun cutRemovesSelectionAndUndoRestoresIt() {
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapParagraph(content = listOf(TiptapText("Hello"))),
                        TiptapParagraph(content = listOf(TiptapText("World"))),
                    ),
                ),
            )
        state.setSelection(2, 8)
        val content = assertNotNull(state.cutSelectionToClipboard())
        assertEquals("llo\nWo", content.plainText)
        assertEquals("Herld", state.text)
        state.undo()
        assertEquals("Hello\nWorld", state.text)
    }

    private fun plainTextOf(block: com.github.woodsmarshes.chat.core.document.TiptapBlock): String =
        when (block) {
            is TiptapParagraph -> {
                block.content.joinToString("") { inline ->
                    when (inline) {
                        is TiptapText -> inline.text
                        is com.github.woodsmarshes.chat.core.document.TiptapHardBreak -> "\n"
                    }
                }
            }

            is TiptapHeading -> {
                block.content.joinToString("") { (it as? TiptapText)?.text.orEmpty() }
            }

            is TiptapBlockquote -> {
                block.content.joinToString("\n") { plainTextOf(it) }
            }

            else -> {
                ""
            }
        }
}
