package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocumentException
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TiptapEditorMarksTest {
    @Test
    fun rangeToggleAddsAndRemovesMarksWithoutChangingTextOrSelection() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("hello world", blockId = "p")),
                testConfig(),
            )
        state.setSelection(0, 5)
        state.toggleBold()
        assertEquals("hello world", state.text)
        assertEquals(EditorSelection(0, 5), state.selection)
        val paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(TiptapText("hello", listOf(TiptapMark.Bold)), TiptapText(" world")),
            paragraph.content,
        )
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)
        assertTrue(state.isMarkTypeActive(TiptapMark.BOLD))

        state.toggleBold()
        val plain = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("hello world")), plain.content)
        assertEquals(emptyList(), state.activeMarks)
        assertFalse(state.isMarkTypeActive(TiptapMark.BOLD))
    }

    @Test
    fun toggleAppliesToMixedSelectionThenRemovesFromAll() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("ab", listOf(TiptapMark.Bold)),
                                TiptapText("cd"),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(0, 4)
        assertEquals(emptyList(), state.activeMarks)
        state.toggleMark(TiptapMark.Bold)
        val bold = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("abcd", listOf(TiptapMark.Bold))), bold.content)
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)

        state.toggleMark(TiptapMark.Bold)
        val plain = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("abcd")), plain.content)
    }

    @Test
    fun codeMarkIsExclusiveWithEveryOtherMark() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("code", blockId = "p")),
                testConfig(),
            )
        state.setSelection(0, 4)
        state.toggleBold()
        state.toggleMark(TiptapMark.Code)
        var paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("code", listOf(TiptapMark.Code))), paragraph.content)
        assertEquals(listOf(TiptapMark.Code), state.activeMarks)

        state.toggleMark(TiptapMark.Bold)
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("code", listOf(TiptapMark.Bold))), paragraph.content)
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)

        state.toggleMark(TiptapMark.Code)
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("code", listOf(TiptapMark.Code))), paragraph.content)
        // Toggling code again removes only code from the range when already active.
        state.toggleMark(TiptapMark.Code)
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("code")), paragraph.content)
    }

    @Test
    fun linksValidateHrefAndPreserveOtherMarks() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("link", listOf(TiptapMark.Italic))),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(0, 4)
        state.setLink("https://example.com/path", title = "Example")
        var paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        val link = TiptapMark.Link(href = "https://example.com/path", title = "Example")
        assertEquals(
            listOf(TiptapText("link", listOf(TiptapMark.Link(href = "https://example.com/path", title = "Example"), TiptapMark.Italic))),
            paragraph.content,
        )
        assertTrue(state.isMarkActive(link))

        state.setLink("mailto:test@example.com")
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        val updated = paragraph.content.single() as TiptapText
        assertEquals(
            listOf(TiptapMark.Link(href = "mailto:test@example.com"), TiptapMark.Italic),
            updated.marks,
        )

        state.removeLink()
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("link", listOf(TiptapMark.Italic))), paragraph.content)

        assertFailsWith<TiptapDocumentException> { state.setLink("javascript:alert(1)") }
        assertEquals(
            listOf<TiptapText>(TiptapText("link", listOf(TiptapMark.Italic))),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }

    @Test
    fun highlightsReplaceColorAndToggleOffWhenEqual() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("mark", blockId = "p")),
                testConfig(),
            )
        state.setSelection(0, 4)
        state.toggleHighlight("var(--tt-color-highlight-yellow)")
        state.toggleHighlight("var(--tt-color-highlight-blue)")
        var paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(TiptapText("mark", listOf(TiptapMark.Highlight("var(--tt-color-highlight-blue)")))),
            paragraph.content,
        )
        state.toggleHighlight("var(--tt-color-highlight-blue)")
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("mark")), paragraph.content)

        state.setHighlight("var(--tt-color-highlight-green)")
        state.removeHighlight()
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(listOf(TiptapText("mark")), paragraph.content)
    }

    @Test
    fun collapsedToggleStagesMarksForNextTyping() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("ab", blockId = "p")),
                testConfig(),
            )
        state.setSelection(1, 1)
        state.toggleBold()
        assertEquals(listOf(TiptapMark.Bold), state.storedMarks)
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)

        state.insertText("X")
        assertEquals("aXb", state.text)
        assertEquals(EditorSelection(2, 2), state.selection)
        assertEquals(null, state.storedMarks)
        var paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(TiptapText("a"), TiptapText("X", listOf(TiptapMark.Bold)), TiptapText("b")),
            paragraph.content,
        )
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)

        state.toggleBold()
        assertEquals(emptyList(), state.storedMarks)
        state.insertText("Y")
        assertEquals("aXYb", state.text)
        paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(TiptapText("a"), TiptapText("X", listOf(TiptapMark.Bold)), TiptapText("Yb")),
            paragraph.content,
        )
        assertEquals(EditorSelection(3, 3), state.selection)
    }

    @Test
    fun removingInactiveCollapsedMarkDoesNotEmitTransaction() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("plain", blockId = "p")),
                testConfig(),
            )
        var emitted = 0
        state.subscribe { emitted++ }
        state.setSelection(2, 2)
        val afterSelection = emitted
        state.removeLink()
        state.removeHighlight()
        assertEquals(afterSelection, emitted)
        assertEquals(null, state.storedMarks)

        state.setLink("https://example.com")
        assertEquals(1, state.storedMarks?.size)
        state.clearMarks()
        assertEquals(emptyList(), state.storedMarks)
        assertTrue(emitted > afterSelection)
    }

    @Test
    fun activeMarksReflectIntersectionAcrossParagraphs() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("bold", blockId = "p1", marks = listOf(TiptapMark.Bold)),
                    testParagraph("bold", blockId = "p2", marks = listOf(TiptapMark.Bold)),
                    testParagraph("plain", blockId = "p3"),
                ),
                testConfig(),
            )
        // Select "old" at the end of line one through "bol" at the start of line two.
        state.setSelection(1, 8)
        assertEquals(listOf(TiptapMark.Bold), state.activeMarks)
        state.setSelection(1, 9)
        assertTrue(state.activeMarks.contains(TiptapMark.Bold))
        state.setSelection(1, 11)
        assertEquals(emptyList(), state.activeMarks)
    }

    @Test
    fun marksApplyAcrossMultipleParagraphsAndSkipCodeBlocks() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph("one", blockId = "p1"),
                    testParagraph("two", blockId = "p2"),
                    TiptapCodeBlock(blockId = "code", text = "code"),
                    testParagraph("three", blockId = "p3"),
                ),
                testConfig(),
            )
        // Select from line one offset 1 through line four (p3) offset 2.
        val start = 1
        val end = state.document.lines[3].start + 2
        state.setSelection(start, end)
        state.toggleBold()
        val blocks = state.tiptapDocument.blocks
        assertEquals(listOf(TiptapText("o"), TiptapText("ne", listOf(TiptapMark.Bold))), (blocks[0] as TiptapParagraph).content)
        assertEquals(listOf(TiptapText("two", listOf(TiptapMark.Bold))), (blocks[1] as TiptapParagraph).content)
        assertEquals("code", (blocks[2] as TiptapCodeBlock).text)
        assertEquals(listOf(TiptapText("th", listOf(TiptapMark.Bold)), TiptapText("ree")), (blocks[3] as TiptapParagraph).content)
        assertEquals(EditorSelection(start, end), state.selection)
        assertCanonicalRoundTrip(state.tiptapDocument)
    }

    @Test
    fun markToggleOnCodeBlockSelectionIsNoOp() {
        val state =
            TiptapEditorState(
                testDocument(TiptapCodeBlock(blockId = "code", text = "abc")),
                testConfig(),
            )
        state.setSelection(0, 3)
        val revision = state.revision
        state.toggleBold()
        state.setMark(TiptapMark.Italic)
        state.removeLink()
        assertEquals(revision, state.revision)
        assertEquals("abc", state.text)
    }

    @Test
    fun clearMarksRemovesAllRangeMarks() {
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph(
                        "all",
                        blockId = "p",
                        marks = listOf(TiptapMark.Bold, TiptapMark.Italic, TiptapMark.Underline),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(0, 3)
        state.clearMarks()
        assertEquals(listOf(TiptapText("all")), (state.tiptapDocument.blocks.single() as TiptapParagraph).content)
    }

    @Test
    fun superscriptAndSubscriptReplaceEachOther() {
        val state =
            TiptapEditorState(
                testDocument(testParagraph("x", blockId = "p")),
                testConfig(),
            )
        state.setSelection(0, 1)
        state.toggleSuperscript()
        state.toggleSubscript()
        val paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(TiptapText("x", listOf(TiptapMark.Superscript, TiptapMark.Subscript))),
            paragraph.content,
        )
        state.toggleSubscript()
        assertEquals(
            listOf(TiptapText("x", listOf(TiptapMark.Superscript))),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }

    @Test
    fun updateActiveLinkExpandsWholeLinkRunAndKeepsCollapsedSelection() {
        val oldLink = TiptapMark.Link(href = "https://old.example")
        val newLink = TiptapMark.Link(href = "https://new.example")
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("before "),
                                TiptapText("link", listOf(oldLink, TiptapMark.Bold)),
                                TiptapText("ed", listOf(oldLink, TiptapMark.Italic)),
                                TiptapText(" after"),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(9, 9)
        assertTrue(state.isMarkTypeActive(TiptapMark.LINK))

        assertTrue(state.updateActiveLink("https://new.example"))

        assertEquals(EditorSelection(9, 9), state.selection)
        val paragraph = state.tiptapDocument.blocks.single() as TiptapParagraph
        assertEquals(
            listOf(
                TiptapText("before "),
                TiptapText("link", listOf(newLink, TiptapMark.Bold)),
                TiptapText("ed", listOf(newLink, TiptapMark.Italic)),
                TiptapText(" after"),
            ),
            paragraph.content,
        )
    }

    @Test
    fun partialSelectionStillUpdatesWholeLinkRun() {
        val oldLink = TiptapMark.Link(href = "https://old.example")
        val newLink = TiptapMark.Link(href = "https://new.example")
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("linked", listOf(oldLink))),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(1, 3)
        assertTrue(state.updateActiveLink("https://new.example"))
        assertEquals(EditorSelection(1, 3), state.selection)
        assertEquals(
            listOf(TiptapText("linked", listOf(newLink))),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }

    @Test
    fun removeActiveLinkRemovesWholeRunFromCollapsedCursor() {
        val link = TiptapMark.Link(href = "https://example.com")
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("before "), TiptapText("linked", listOf(link)), TiptapText(" after")),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(9, 9)

        assertTrue(state.removeActiveLink())

        assertEquals(EditorSelection(9, 9), state.selection)
        assertEquals(
            listOf(TiptapText("before linked after")),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }

    @Test
    fun activeLinkOperationsOnlyTouchTheRunUnderTheSelection() {
        val first = TiptapMark.Link(href = "https://first.example")
        val second = TiptapMark.Link(href = "https://second.example")
        val updatedFirst = TiptapMark.Link(href = "https://updated.example")
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("first", listOf(first)),
                                TiptapText("second", listOf(second)),
                            ),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(1, 1)
        assertTrue(state.updateActiveLink("https://updated.example"))
        assertEquals(
            listOf(
                TiptapText("first", listOf(updatedFirst)),
                TiptapText("second", listOf(second)),
            ),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )

        state.setSelection(7, 7)
        assertTrue(state.removeActiveLink())
        assertEquals(
            listOf(
                TiptapText("first", listOf(updatedFirst)),
                TiptapText("second"),
            ),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }

    @Test
    fun linkAtCharacterOffsetFindsLinkForTapHitTesting() {
        val link = TiptapMark.Link(href = "https://example.com")
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("Hello "),
                                TiptapText("Example", listOf(link)),
                                TiptapText(" world"),
                            ),
                    ),
                ),
                testConfig(),
            )
        assertEquals(link, state.linkAtCharacterOffset(6))
        assertEquals(link, state.linkAtCharacterOffset(8))
        assertEquals(link, state.linkAtCharacterOffset(12))
        assertNull(state.linkAtCharacterOffset(2))
        assertNull(state.linkAtCharacterOffset(13))
        assertNull(state.linkAtCharacterOffset(14))
    }

    @Test
    fun removeActiveLinkPreservesOtherInlineMarks() {
        val link = TiptapMark.Link(href = "https://example.com")
        val state =
            TiptapEditorState(
                testDocument(
                    testParagraph(
                        "linked",
                        blockId = "p",
                        marks = listOf(link, TiptapMark.Bold, TiptapMark.Italic),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(3, 3)
        assertTrue(state.removeActiveLink())
        assertEquals(
            listOf(TiptapText("linked", listOf(TiptapMark.Bold, TiptapMark.Italic))),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }

    @Test
    fun activeLinkOperationsReturnFalseOutsideLinksAndRejectUnsafeHref() {
        val link = TiptapMark.Link(href = "https://example.com")
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("before "), TiptapText("linked", listOf(link))),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(2, 2)
        assertFalse(state.updateActiveLink("https://new.example"))
        assertFalse(state.removeActiveLink())

        state.setSelection(8, 8)
        assertFailsWith<TiptapDocumentException> {
            state.updateActiveLink("javascript:alert(1)")
        }
        assertEquals(
            listOf(TiptapText("before "), TiptapText("linked", listOf(link))),
            (state.tiptapDocument.blocks.single() as TiptapParagraph).content,
        )
    }
}
