package com.github.woodsmarshes.chat.core.document.editor

import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TiptapEditorInputRulesTest {
    private fun blankState(): TiptapEditorState = TiptapEditorState(testDocument(testParagraph("", blockId = "p")), testConfig())

    private fun TiptapEditorState.typeText(text: String) {
        for (char in text) insertText(char.toString())
    }

    @Test
    fun headingRuleConvertsAndUndoRestoresLiteralMarkup() {
        val state = blankState()
        state.setSelection(EditorSelection(0, 0))
        state.insertText("# ")
        val heading = assertIs<TiptapHeading>(state.document.blocks.first())
        assertEquals(1, heading.level)
        assertEquals("", heading.content.joinToString("") { (it as TiptapText).text })
        assertTrue(state.canUndo)
        assertTrue(state.undo())
        val literal = assertIs<TiptapParagraph>(state.document.blocks.first())
        assertEquals("# ", literal.content.single().let { (it as TiptapText).text })
    }

    @Test
    fun previewHeadingRuleKeepsLiteralUndoBase() {
        val state = blankState()
        state.setSelection(EditorSelection(0, 0))
        state.beginPreview()
        state.insertText("## ")
        assertIs<TiptapHeading>(state.document.blocks.first()).let { assertEquals(2, it.level) }
        state.commitPreview(EditorTrigger.TEXT_INPUT)
        assertTrue(state.undo())
        val restored = assertIs<TiptapParagraph>(state.document.blocks.first())
        assertEquals("## ", restored.content.single().let { (it as TiptapText).text })
        assertTrue(state.redo())
        assertIs<TiptapHeading>(state.document.blocks.first())
    }

    @Test
    fun listTaskQuoteFenceAndRulePrefixes() {
        val bullet = blankState()
        bullet.insertText("-")
        bullet.insertText(" ")
        val list = assertIs<TiptapBulletList>(bullet.document.blocks.first())
        assertEquals(1, list.items.size)

        val ordered = blankState()
        ordered.insertText("1")
        ordered.insertText(".")
        ordered.insertText(" ")
        assertIs<TiptapOrderedList>(ordered.document.blocks.first())

        val task = blankState()
        task.insertText("[x]")
        task.insertText(" ")
        val taskList = assertIs<TiptapTaskList>(task.document.blocks.first())
        assertTrue(taskList.items.single().checked)

        val quote = blankState()
        quote.insertText(">")
        quote.insertText(" ")
        assertIs<TiptapBlockquote>(quote.document.blocks.first())

        val fence = blankState()
        fence.insertText("```")
        assertIs<TiptapParagraph>(fence.document.blocks.first())
        fence.insertText("kotlin ")
        val code = assertIs<TiptapCodeBlock>(fence.document.blocks.first())
        assertEquals("kotlin", code.language)
        assertEquals("", code.text)

        val tildeFence = blankState()
        tildeFence.insertText("~~~py")
        assertIs<TiptapParagraph>(tildeFence.document.blocks.first())
        tildeFence.insertLineBreak()
        val tildeCode = assertIs<TiptapCodeBlock>(tildeFence.document.blocks.first())
        assertEquals("py", tildeCode.language)
        assertEquals("", tildeCode.text)

        val enterFence = blankState()
        enterFence.insertText("```rust")
        enterFence.insertLineBreak()
        assertEquals("rust", assertIs<TiptapCodeBlock>(enterFence.document.blocks.first()).language)

        val rule = blankState()
        rule.insertText("---")
        assertIs<TiptapHorizontalRule>(rule.document.blocks.first())
        assertIs<TiptapParagraph>(rule.document.blocks[1])

        val starsRule = blankState()
        starsRule.insertText("*** ")
        assertIs<TiptapHorizontalRule>(starsRule.document.blocks.first())

        val starsEnterRule = blankState()
        starsEnterRule.insertText("***")
        starsEnterRule.insertLineBreak()
        assertIs<TiptapHorizontalRule>(starsEnterRule.document.blocks.first())

        val threeDots = blankState()
        threeDots.insertText("3. ")
        assertEquals(3, assertIs<TiptapOrderedList>(threeDots.document.blocks.first()).start)

        val orderedEnter = blankState()
        orderedEnter.insertText("4.")
        orderedEnter.insertLineBreak()
        assertEquals(4, assertIs<TiptapOrderedList>(orderedEnter.document.blocks.first()).start)

        val bulletEnter = blankState()
        bulletEnter.insertText("-")
        bulletEnter.insertLineBreak()
        assertEquals(1, assertIs<TiptapBulletList>(bulletEnter.document.blocks.first()).items.size)

        val quoteEnter = blankState()
        quoteEnter.insertText(">")
        quoteEnter.insertLineBreak()
        assertIs<TiptapBlockquote>(quoteEnter.document.blocks.first())

        val headingEnter = blankState()
        headingEnter.insertText("###")
        headingEnter.insertLineBreak()
        assertEquals(3, assertIs<TiptapHeading>(headingEnter.document.blocks.first()).level)

        val taskEnter = blankState()
        taskEnter.insertText("[ ]")
        taskEnter.insertLineBreak()
        assertEquals(false, assertIs<TiptapTaskList>(taskEnter.document.blocks.first()).items.single().checked)
    }

    @Test
    fun inlineRulesRespectWhitespaceBoundariesAndCodeMarkGates() {
        val attached = blankState()
        attached.typeText("foo*bar*")
        val attachedParagraph = assertIs<TiptapParagraph>(attached.document.blocks.first())
        assertEquals("foo*bar*", attachedParagraph.content.joinToString("") { (it as TiptapText).text })

        val spaced = blankState()
        spaced.typeText("say **hi**")
        val spacedParagraph = assertIs<TiptapParagraph>(spaced.document.blocks.first())
        val bold = spacedParagraph.content.filterIsInstance<TiptapText>().first { it.text == "hi" }
        assertEquals(listOf(TiptapMark.Bold), bold.marks)
        assertEquals("say ", spacedParagraph.content.first().let { (it as TiptapText).text })

        val codeMarked = blankState()
        codeMarked.insertText("x")
        codeMarked.setSelection(0, 1)
        codeMarked.toggleCode()
        codeMarked.setSelection(1, 1)
        codeMarked.typeText("**bold**")
        val codeParagraph = assertIs<TiptapParagraph>(codeMarked.document.blocks.first())
        assertTrue(codeParagraph.content.filterIsInstance<TiptapText>().any { it.text.contains("**bold**") })

        val autoInCode = blankState()
        autoInCode.insertText("x")
        autoInCode.setSelection(0, 1)
        autoInCode.toggleCode()
        autoInCode.setSelection(1, 1)
        autoInCode.typeText(" https://example.com ")
        val autoParagraph = assertIs<TiptapParagraph>(autoInCode.document.blocks.first())
        assertTrue(
            autoParagraph.content.filterIsInstance<TiptapText>().none { text ->
                text.marks.any { it is TiptapMark.Link }
            },
        )

        val decimal = blankState()
        decimal.insertText("https://example.com ")
        val autoText =
            assertIs<TiptapParagraph>(decimal.document.blocks.first())
                .content
                .filterIsInstance<TiptapText>()
        assertEquals(listOf(TiptapMark.Link("https://example.com")), autoText.first { it.text == "https://example.com" }.marks)
        assertTrue(autoText.any { it.text == " " && it.marks.isEmpty() })
    }

    @Test
    fun singleWholeInsertionDoesNotConvertInlineRulesUntilTypedCharacterByCharacter() {
        for (markup in listOf("**bold**", "_ital_", "`code`", "[site](https://example.com)")) {
            val single = blankState()
            single.insertText(markup)
            val paragraph = assertIs<TiptapParagraph>(single.document.blocks.first())
            assertEquals(markup, paragraph.content.joinToString("") { (it as TiptapText).text })
            assertTrue(paragraph.content.filterIsInstance<TiptapText>().all { it.marks.isEmpty() })
        }

        val typed = blankState()
        typed.typeText("**bold**")
        val bold = assertIs<TiptapParagraph>(typed.document.blocks.first()).content.single() as TiptapText
        assertEquals("bold", bold.text)
        assertEquals(listOf(TiptapMark.Bold), bold.marks)

        val split = blankState()
        split.insertText("**")
        split.insertText("bold**")
        val splitBold = assertIs<TiptapParagraph>(split.document.blocks.first()).content.single() as TiptapText
        assertEquals("bold", splitBold.text)
        assertEquals(listOf(TiptapMark.Bold), splitBold.marks)
    }

    @Test
    fun inlineRuleConversionClearsStoredMarksForFollowingTyping() {
        val state = blankState()
        state.typeText("**bold**")
        assertEquals(emptyList(), state.storedMarks)
        val converted = assertIs<TiptapParagraph>(state.document.blocks.first()).content.single() as TiptapText
        assertEquals("bold", converted.text)
        assertEquals(listOf(TiptapMark.Bold), converted.marks)

        state.insertText("x")
        val paragraph = assertIs<TiptapParagraph>(state.document.blocks.first())
        assertEquals("boldx", paragraph.content.joinToString("") { (it as TiptapText).text })
        val x = paragraph.content.filterIsInstance<TiptapText>().single { it.text == "x" }
        assertTrue(x.marks.isEmpty())
    }

    @Test
    fun inlineRulesDoNotTriggerInsideExistingFormattedText() {
        val boldRange =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("**"),
                                TiptapText("bold", listOf(TiptapMark.Bold)),
                                TiptapText("*"),
                            ),
                    ),
                ),
                testConfig(),
            )
        boldRange.setSelection(7, 7)
        boldRange.insertText("*")
        val boldParagraph = assertIs<TiptapParagraph>(boldRange.document.blocks.first())
        assertEquals("**bold**", boldParagraph.content.joinToString("") { (it as TiptapText).text })
        assertEquals(
            listOf(TiptapText("**"), TiptapText("bold", listOf(TiptapMark.Bold)), TiptapText("**")),
            boldParagraph.content,
        )

        val codeRange =
            TiptapEditorState(
                testDocument(
                    TiptapParagraph(
                        blockId = "p",
                        content = listOf(TiptapText("`"), TiptapText("code", listOf(TiptapMark.Code))),
                    ),
                ),
                testConfig(),
            )
        codeRange.setSelection(5, 5)
        codeRange.clearMarks()
        codeRange.insertText("`")
        val codeParagraph = assertIs<TiptapParagraph>(codeRange.document.blocks.first())
        assertEquals("`code`", codeParagraph.content.joinToString("") { (it as TiptapText).text })
        assertEquals(
            listOf(
                TiptapText("`"),
                TiptapText("code", listOf(TiptapMark.Code)),
                TiptapText("`"),
            ),
            codeParagraph.content,
        )

        val activeBold =
            TiptapEditorState(
                testDocument(testParagraph("bold", blockId = "p", marks = listOf(TiptapMark.Bold))),
                testConfig(),
            )
        activeBold.setSelection(4, 4)
        activeBold.typeText("**x**")
        val activeParagraph = assertIs<TiptapParagraph>(activeBold.document.blocks.first())
        assertEquals("bold**x**", activeParagraph.content.joinToString("") { (it as TiptapText).text })
    }

    @Test
    fun previewInlineRuleUndoRestoresLiteralMarkup() {
        val state = blankState()
        state.setSelection(EditorSelection(0, 0))
        state.beginPreview()
        state.typeText("**bold**")
        val bold = assertIs<TiptapParagraph>(state.document.blocks.first()).content.single() as TiptapText
        assertEquals(listOf(TiptapMark.Bold), bold.marks)
        state.commitPreview(EditorTrigger.TEXT_INPUT)
        assertTrue(state.undo())
        assertEquals(
            "**bold**",
            assertIs<TiptapParagraph>(state.document.blocks.first()).content.single().let { (it as TiptapText).text },
        )
    }

    @Test
    fun firstListItemSkipsTextblockTypeInputRules() {
        val state =
            TiptapEditorState(
                testDocument(
                    TiptapBulletList(
                        blockId = "list",
                        items = listOf(TiptapListItem(listOf(testParagraph("", blockId = "p")))),
                    ),
                ),
                testConfig(),
            )
        state.setSelection(0, 0)
        state.insertText("# ")
        val list = assertIs<TiptapBulletList>(state.document.blocks.first())
        assertIs<TiptapParagraph>(
            list.items
                .single()
                .content
                .single(),
        )
    }

    @Test
    fun inlineMarksAndLinksConvertDelimiters() {
        val bold = blankState()
        bold.typeText("**bold**")
        val boldParagraph = assertIs<TiptapParagraph>(bold.document.blocks.first())
        val boldText = boldParagraph.content.single() as TiptapText
        assertEquals("bold", boldText.text)
        assertEquals(listOf(TiptapMark.Bold), boldText.marks)
        assertTrue(bold.undo())
        assertEquals("**bold**", (bold.document.blocks.first() as TiptapParagraph).content.single().let { (it as TiptapText).text })

        val italic = blankState()
        italic.typeText("_ital_")
        assertEquals(
            listOf(TiptapMark.Italic),
            (assertIs<TiptapParagraph>(italic.document.blocks.first()).content.single() as TiptapText).marks,
        )

        val code = blankState()
        code.typeText("`code`")
        val codeText = assertIs<TiptapParagraph>(code.document.blocks.first()).content.single() as TiptapText
        assertEquals("code", codeText.text)
        assertEquals(listOf(TiptapMark.Code), codeText.marks)

        val link = blankState()
        link.typeText("[site](https://example.com)")
        val linkText = assertIs<TiptapParagraph>(link.document.blocks.first()).content.single() as TiptapText
        assertEquals("site", linkText.text)
        val linkMark = assertIs<TiptapMark.Link>(linkText.marks.single())
        assertEquals("https://example.com", linkMark.href)

        val auto = blankState()
        auto.insertText("https://example.com ")
        val autoParagraph = assertIs<TiptapParagraph>(auto.document.blocks.first())
        assertEquals("https://example.com ", autoParagraph.content.joinToString("") { (it as TiptapText).text })
        val autoText = autoParagraph.content.first() as TiptapText
        assertEquals("https://example.com", autoText.text)
        assertEquals(listOf(TiptapMark.Link("https://example.com")), autoText.marks)
    }

    @Test
    fun autoLinkStripsBoundaryPunctuationAndKeepsBalancedParentheses() {
        val punctuated = blankState()
        punctuated.insertText("(https://example.com), ")
        val punctuatedParagraph = assertIs<TiptapParagraph>(punctuated.document.blocks.first())
        assertEquals("(https://example.com), ", punctuated.text)
        val punctuatedLink =
            punctuatedParagraph.content.filterIsInstance<TiptapText>().single { run ->
                run.marks.any { it is TiptapMark.Link }
            }
        assertEquals("https://example.com", punctuatedLink.text)
        assertEquals(listOf(TiptapMark.Link("https://example.com")), punctuatedLink.marks)

        val balanced = blankState()
        balanced.insertText("https://en.wikipedia.org/wiki/Foo_(bar) ")
        val balancedParagraph = assertIs<TiptapParagraph>(balanced.document.blocks.first())
        val balancedLink =
            balancedParagraph.content.filterIsInstance<TiptapText>().single { run ->
                run.marks.any { it is TiptapMark.Link }
            }
        assertEquals("https://en.wikipedia.org/wiki/Foo_(bar)", balancedLink.text)

        val wrapped = blankState()
        wrapped.typeText("(https://en.wikipedia.org/wiki/Foo_(bar)) ")
        assertEquals("(https://en.wikipedia.org/wiki/Foo_(bar)) ", wrapped.text)
        val wrappedParagraph = assertIs<TiptapParagraph>(wrapped.document.blocks.first())
        val wrappedLink =
            wrappedParagraph.content.filterIsInstance<TiptapText>().single { run ->
                run.marks.any { it is TiptapMark.Link }
            }
        assertEquals("https://en.wikipedia.org/wiki/Foo_(bar)", wrappedLink.text)
        assertEquals(listOf(TiptapMark.Link("https://en.wikipedia.org/wiki/Foo_(bar)")), wrappedLink.marks)
    }

    @Test
    fun autoLinkSupportsWwwAndRejectsInvalidHostsAndSchemes() {
        val www = blankState()
        www.insertText("www.example.com ")
        val wwwRun =
            assertIs<TiptapParagraph>(www.document.blocks.first())
                .content
                .filterIsInstance<TiptapText>()
                .single { run -> run.marks.any { it is TiptapMark.Link } }
        assertEquals("www.example.com", wwwRun.text)
        assertEquals("https://www.example.com", assertIs<TiptapMark.Link>(wwwRun.marks.single()).href)

        val invalidTokens =
            listOf(
                "www.example ",
                "www.com ",
                "www..com ",
                "ftp://example.com ",
                "http:// ",
                "https:///path ",
                "http://-bad.com ",
                "https://.example.com ",
                "http:/example.com ",
            )
        for (token in invalidTokens) {
            val state = blankState()
            state.insertText(token)
            val paragraph = assertIs<TiptapParagraph>(state.document.blocks.first())
            assertTrue(
                paragraph.content.filterIsInstance<TiptapText>().none { run ->
                    run.marks.any { it is TiptapMark.Link }
                },
                "Expected no auto-link for $token",
            )
            assertEquals(token, state.text)
        }
    }

    @Test
    fun autoLinkTriggersOnWhitespaceAfterTypedUrlAndSkipsMarkedRanges() {
        val typed = blankState()
        typed.typeText("https://example.com")
        assertTrue(
            assertIs<TiptapParagraph>(typed.document.blocks.first())
                .content
                .filterIsInstance<TiptapText>()
                .none { run -> run.marks.any { it is TiptapMark.Link } },
        )
        typed.insertText(" ")
        val typedParagraph = assertIs<TiptapParagraph>(typed.document.blocks.first())
        val linkRun = typedParagraph.content.filterIsInstance<TiptapText>().single { it.text == "https://example.com" }
        assertEquals(listOf(TiptapMark.Link("https://example.com")), linkRun.marks)
        assertTrue(typedParagraph.content.filterIsInstance<TiptapText>().any { it.text == " " && it.marks.isEmpty() })

        val boldRegion =
            TiptapEditorState(
                testDocument(testParagraph("bold", blockId = "p", marks = listOf(TiptapMark.Bold))),
                testConfig(),
            )
        boldRegion.setSelection(4, 4)
        boldRegion.typeText(" https://example.com ")
        val boldParagraph = assertIs<TiptapParagraph>(boldRegion.document.blocks.first())
        assertTrue(
            boldParagraph.content.filterIsInstance<TiptapText>().none { run ->
                run.marks.any { it is TiptapMark.Link }
            },
        )

        val codeBlock = TiptapEditorState(testDocument(TiptapCodeBlock(blockId = "c", text = "")), testConfig())
        codeBlock.setSelection(0, 0)
        codeBlock.insertText("https://example.com ")
        assertEquals("https://example.com ", assertIs<TiptapCodeBlock>(codeBlock.document.blocks.first()).text)
    }

    @Test
    fun wholeUrlInsertionAndSingleLinePasteLinkTrimmedRangeOnly() {
        val inserted = blankState()
        inserted.insertText("https://example.com")
        val insertedRun = assertIs<TiptapParagraph>(inserted.document.blocks.first()).content.single() as TiptapText
        assertEquals("https://example.com", insertedRun.text)
        assertEquals(listOf(TiptapMark.Link("https://example.com")), insertedRun.marks)

        val padded = blankState()
        padded.insertText(" https://example.com ")
        val paddedParagraph = assertIs<TiptapParagraph>(padded.document.blocks.first())
        assertEquals(" https://example.com ", padded.text)
        val paddedLinks =
            paddedParagraph.content.filterIsInstance<TiptapText>().filter { run ->
                run.marks.any { it is TiptapMark.Link }
            }
        assertEquals(1, paddedLinks.size)
        assertEquals("https://example.com", paddedLinks.single().text)
        assertEquals(listOf(TiptapMark.Link("https://example.com")), paddedLinks.single().marks)

        val pasted = blankState()
        pasted.pasteText("https://example.com")
        val pastedRun = assertIs<TiptapParagraph>(pasted.document.blocks.first()).content.single() as TiptapText
        assertEquals("https://example.com", pastedRun.text)
        assertEquals(listOf(TiptapMark.Link("https://example.com")), pastedRun.marks)
        assertTrue(pasted.undo())
        val unlinked = assertIs<TiptapParagraph>(pasted.document.blocks.first()).content.single() as TiptapText
        assertEquals("https://example.com", unlinked.text)
        assertTrue(unlinked.marks.isEmpty())
        assertTrue(pasted.undo())
        assertEquals("", pasted.text)
        assertFalse(pasted.undo())

        val paddedPaste = blankState()
        paddedPaste.pasteText(" https://www.example.com/path ")
        val paddedPasteParagraph = assertIs<TiptapParagraph>(paddedPaste.document.blocks.first())
        assertEquals(" https://www.example.com/path ", paddedPaste.text)
        val paddedPasteLink =
            paddedPasteParagraph.content.filterIsInstance<TiptapText>().single { run ->
                run.marks.any { it is TiptapMark.Link }
            }
        assertEquals("https://www.example.com/path", paddedPasteLink.text)
    }

    @Test
    fun lineBreakAutoLinksUrlEndingLineAndSplitsBlock() {
        val state = blankState()
        state.insertText("see (https://example.com).")
        state.insertLineBreak()

        assertEquals(2, state.document.blocks.size)
        val first = assertIs<TiptapParagraph>(state.document.blocks.first())
        assertEquals("see (https://example.com).", first.content.joinToString("") { (it as TiptapText).text })
        val urlRun = first.content.filterIsInstance<TiptapText>().single { it.text == "https://example.com" }
        assertEquals(listOf(TiptapMark.Link("https://example.com")), urlRun.marks)
        assertTrue(
            first.content
                .filterIsInstance<TiptapText>()
                .filter { it !== urlRun }
                .all { it.marks.isEmpty() },
        )
        val second = assertIs<TiptapParagraph>(state.document.blocks[1])
        assertTrue(second.content.isEmpty())
    }

    @Test
    fun codeBlockDoesNotApplyInlineRules() {
        val state = TiptapEditorState(testDocument(TiptapCodeBlock(blockId = "c", text = "")), testConfig())
        state.setSelection(EditorSelection(0, 0))
        state.insertText("**x**")
        val code = assertIs<TiptapCodeBlock>(state.document.blocks.first())
        assertEquals("**x**", code.text)
    }
}
