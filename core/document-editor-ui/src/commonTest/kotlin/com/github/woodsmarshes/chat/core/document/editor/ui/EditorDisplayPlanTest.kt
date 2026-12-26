package com.github.woodsmarshes.chat.core.document.editor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodeToken
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EditorDisplayPlanTest {
    private fun planFor(
        document: TiptapDocument,
        imageHeights: Map<String, Int> = emptyMap(),
        markerWidths: Map<String, Float> = emptyMap(),
    ): EditorDisplayPlan {
        val state = TiptapEditorState(document)
        return buildEditorDisplayPlan(
            presentation = state.presentation,
            rawText = state.text,
            style = testEditorDocumentStyle(),
            density = testEditorDensity,
            imageHeightsPx = imageHeights,
            markerWidthsPx = markerWidths,
        )
    }

    private fun assertParagraphRegionsTile(plan: EditorDisplayPlan) {
        val sorted = plan.paragraphStyles.sortedBy { it.start }
        var covered = 0
        for (style in sorted) {
            assertEquals(covered, style.start, "Paragraph styles must tile display text: $sorted")
            covered = style.end
        }
        assertEquals(plan.displayText.length, covered, "Paragraph styles must cover display text")
    }

    @Test
    fun insertsVirtualSpacerLinesBetweenBlocksAndKeepsRawOffsetsMappable() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        content = listOf(TiptapText("Hello", listOf(TiptapMark.Bold))),
                    ),
                    TiptapParagraph(
                        content = listOf(TiptapText("World")),
                        textAlign = TiptapTextAlign.CENTER,
                    ),
                ),
            )
        val plan = planFor(document)
        assertEquals("Hello\nWorld", plan.rawText)
        assertEquals("Hello\u200B\u200BWorld", plan.displayText)
        assertEquals(2, plan.lines.size)
        assertEquals(0, plan.lines[0].displayStart)
        assertEquals(5, plan.lines[0].displayEnd)
        assertEquals(7, plan.lines[1].displayStart)
        assertEquals(12, plan.lines[1].displayEnd)
        assertEquals(1, plan.spacers.size)
        assertEquals(6, plan.spacers[0].displayOffset)
        assertEquals(14f, plan.spacers[0].heightPx)

        // Raw line ends map to the anchor char inside the preceding paragraph so the caret stays
        // on the visual line just edited instead of dropping to the spacer line below it.
        assertEquals(0, plan.rawOffsetToDisplay(0))
        assertEquals(5, plan.rawOffsetToDisplay(5))
        assertEquals(7, plan.rawOffsetToDisplay(6))
        assertEquals(12, plan.rawOffsetToDisplay(11))
        assertEquals(0, plan.displayOffsetToRaw(0))
        assertEquals(5, plan.displayOffsetToRaw(5))
        assertEquals(6, plan.displayOffsetToRaw(6))
        assertEquals(6, plan.displayOffsetToRaw(7))
        assertEquals(11, plan.displayOffsetToRaw(12))

        assertTrue(
            plan.spanStyles.any {
                it.start == 0 && it.end == 5 && it.style == SpanStyle(fontWeight = FontWeight.Bold)
            },
            "Expected bold style over Hello: ${plan.spanStyles}",
        )
        assertTrue(
            plan.paragraphStyles.any {
                it.start == 0 && it.end == 6
            },
            "Expected first paragraph to include its zero-width end anchor: ${plan.paragraphStyles}",
        )
        assertTrue(
            plan.paragraphStyles.any {
                it.start == 6 && it.end == 7 && it.style.lineHeight.value == 14f
            },
            "Expected spacer paragraph style: ${plan.paragraphStyles}",
        )
        assertTrue(
            plan.spanStyles.any {
                it.start == 6 && it.end == 7 && it.style.fontSize.value == 1f
            },
            "Expected tiny spacer span: ${plan.spanStyles}",
        )
        assertTrue(
            plan.paragraphStyles.any {
                it.start == 7 && it.end == 12 && it.style.textAlign == TextAlign.Center
            },
            "Expected centered second paragraph: ${plan.paragraphStyles}",
        )
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun trailingEmptyLineGetsPlaceholderAndAppendMapping() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(content = listOf(TiptapText("A"))),
                    TiptapParagraph(content = emptyList()),
                ),
            )
        val plan = planFor(document)
        assertEquals("A\n", plan.rawText)
        assertEquals("A\u200B\u200B\u200B", plan.displayText)
        assertEquals(2, plan.lines.size)
        assertEquals(3, plan.lines[1].displayStart)
        assertEquals(4, plan.lines[1].displayEnd)
        assertEquals(1, plan.rawOffsetToDisplay(1))
        assertEquals(3, plan.rawOffsetToDisplay(2))
        assertEquals(2, plan.displayOffsetToRaw(2))
        assertEquals(2, plan.displayOffsetToRaw(3))
        assertTrue(
            plan.paragraphStyles.any { it.start == 3 && it.end == 4 },
            "Expected trailing empty line paragraph style: ${plan.paragraphStyles}",
        )
        assertTrue(
            plan.paragraphStyles.any { it.start == 0 && it.end == 2 },
            "Expected preceding line paragraph style to include its anchor: ${plan.paragraphStyles}",
        )
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun blankDocumentProducesSinglePlaceholderLine() {
        val plan = planFor(TiptapDocument.blank())
        assertEquals("", plan.rawText)
        assertEquals("\u200B", plan.displayText)
        assertEquals(1, plan.lines.size)
        assertEquals(0, plan.lines[0].displayStart)
        assertEquals(1, plan.lines[0].displayEnd)
        assertTrue(plan.replacements.single().let { it.rawStart == 0 && it.rawEnd == 0 })
        assertEquals(0, plan.rawOffsetToDisplay(0))
        assertEquals(0, plan.displayOffsetToRaw(1))
        assertTrue(plan.paragraphStyles.any { it.start == 0 && it.end == 1 })
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun atomBoundaryReplacesSeparatorWithPlaceholderLines() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(content = listOf(TiptapText("before"))),
                    TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                    TiptapParagraph(content = listOf(TiptapText("after"))),
                ),
            )
        val plan = planFor(document, imageHeights = mapOf("img" to 120))
        assertEquals("before\nafter", plan.rawText)
        assertEquals("before\u200B\u200Bafter", plan.displayText)
        val atom = plan.atoms.single()
        assertEquals("img", atom.blockId)
        assertEquals(7, atom.displayOffset)
        assertEquals(120f, atom.contentHeightPx)
        assertEquals(136f, atom.lineHeightPx)
        assertEquals(8, plan.lines[1].displayStart)
        assertEquals(6, plan.rawOffsetToDisplay(6))
        assertEquals(8, plan.rawOffsetToDisplay(7))
        assertTrue(
            plan.paragraphStyles.any { it.start == 0 && it.end == 7 },
            "Expected preceding paragraph to include its anchor: ${plan.paragraphStyles}",
        )
        assertTrue(
            plan.paragraphStyles.any { it.start == 7 && it.end == 8 && it.style.lineHeight.value == 136f },
            "Expected atom paragraph style: ${plan.paragraphStyles}",
        )
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun hardBreakInsideParagraphStaysInSingleParagraphRegion() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        content =
                            listOf(
                                TiptapText("first"),
                                TiptapHardBreak(),
                                TiptapText("line"),
                            ),
                    ),
                ),
            )
        val plan = planFor(document)
        assertEquals("first\nline", plan.rawText)
        assertEquals("first\nline", plan.displayText)
        assertTrue(plan.replacements.isEmpty())
        assertEquals(1, plan.lines.size)
        assertTrue(
            plan.paragraphStyles.any { it.start == 0 && it.end == 10 && it.style.lineHeight.value == 24f },
            "Expected one paragraph region across internal newline: ${plan.paragraphStyles}",
        )
        assertEquals(1, plan.paragraphStyles.size)
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun middleEmptyParagraphGetsPlaceholderAndParagraphRegion() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(content = listOf(TiptapText("A"))),
                    TiptapParagraph(content = emptyList()),
                    TiptapParagraph(content = listOf(TiptapText("B"))),
                ),
            )
        val plan = planFor(document)
        assertEquals("A\n\nB", plan.rawText)
        assertEquals("A\u200B\u200B\u200B\u200B\u200BB", plan.displayText)
        assertEquals(3, plan.lines.size)
        assertEquals(3, plan.lines[1].displayStart)
        assertEquals(4, plan.lines[1].displayEnd)
        assertEquals(6, plan.lines[2].displayStart)
        assertEquals(7, plan.lines[2].displayEnd)
        assertEquals(3, plan.rawOffsetToDisplay(2))
        assertEquals(6, plan.rawOffsetToDisplay(3))
        assertEquals(2, plan.displayOffsetToRaw(2))
        assertEquals(2, plan.displayOffsetToRaw(3))
        assertEquals(3, plan.displayOffsetToRaw(6))
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun emLineHeightsResolveAgainstEachParagraphTextStyleFontSize() {
        val base = testEditorDocumentStyle()
        val emHeading = base.heading(1).copy(fontSize = 32.sp, lineHeight = 1.24.em)
        val emBody = base.body.copy(fontSize = 17.sp, lineHeight = 1.85.em)
        val emCode = base.codeBlock.textStyle.copy(fontSize = 14.sp, lineHeight = 1.6.em)
        val style =
            base.copy(
                body = emBody,
                headings = base.headings.copy(h1 = emHeading),
                codeBlock = base.codeBlock.copy(textStyle = emCode),
            )
        val state =
            TiptapEditorState(
                TiptapDocument(
                    listOf(
                        TiptapHeading(blockId = "h", level = 1, content = listOf(TiptapText("Title"))),
                        TiptapCodeBlock(blockId = "c", language = "kotlin", text = "val x = 1"),
                        TiptapParagraph(blockId = "p", content = listOf(TiptapText("Body"))),
                    ),
                ),
            )
        val plan =
            buildEditorDisplayPlan(
                presentation = state.presentation,
                rawText = state.text,
                style = style,
                density = testEditorDensity,
                imageHeightsPx = emptyMap(),
            )
        val lineHeights = plan.paragraphStyles.map { it.style.lineHeight }
        assertTrue(
            lineHeights.any { it.isSp && kotlin.math.abs(it.value - 32f * 1.24f) < 0.01f },
            "Expected resolved heading line height 39.68sp: $lineHeights",
        )
        assertTrue(
            lineHeights.any { it.isSp && kotlin.math.abs(it.value - 17f * 1.85f) < 0.01f },
            "Expected resolved body line height 31.45sp: $lineHeights",
        )
        assertTrue(
            lineHeights.any { it.isSp && kotlin.math.abs(it.value - 14f * 1.6f) < 0.01f },
            "Expected resolved code line height 22.4sp: $lineHeights",
        )
        assertTrue(lineHeights.none { it.isEm }, "Paragraph line heights must not stay in em: $lineHeights")
    }

    @Test
    fun leadingAndTrailingAtomsFlowAroundEditableLines() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapHorizontalRule(blockId = "lead"),
                    TiptapParagraph(blockId = "p", content = listOf(TiptapText("body"))),
                    TiptapImage(blockId = "tail", src = "https://example.com/a.png"),
                ),
            )
        val plan = planFor(document, imageHeights = mapOf("tail" to 100))
        assertEquals("body", plan.rawText)
        assertEquals("\u200Bbody\u200B\u200B", plan.displayText)
        assertEquals(1, plan.lines.size)
        assertEquals(1, plan.lines[0].displayStart)
        assertEquals(5, plan.lines[0].displayEnd)
        assertEquals(2, plan.atoms.size)
        assertEquals("lead", plan.atoms[0].blockId)
        assertEquals(0, plan.atoms[0].displayOffset)
        assertEquals("tail", plan.atoms[1].blockId)
        assertEquals(6, plan.atoms[1].displayOffset)
        assertEquals(100f, plan.atoms[1].contentHeightPx)
        assertEquals(1, plan.rawOffsetToDisplay(0))
        assertEquals(5, plan.rawOffsetToDisplay(4))
        assertEquals(0, plan.displayOffsetToRaw(0))
        assertEquals(0, plan.displayOffsetToRaw(1))
        assertEquals(4, plan.displayOffsetToRaw(5))
        assertEquals(4, plan.displayOffsetToRaw(6))
        assertTrue(plan.paragraphStyles.any { it.start == 0 && it.end == 1 })
        assertTrue(plan.paragraphStyles.any { it.start == 1 && it.end == 6 })
        assertTrue(plan.paragraphStyles.any { it.start == 6 && it.end == 7 })
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun listItemsUseItemSpacingAndDetailMarkersCarryIndent() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        items =
                            listOf(
                                TiptapListItem(listOf(TiptapParagraph(content = listOf(TiptapText("one"))))),
                                TiptapListItem(listOf(TiptapParagraph(content = listOf(TiptapText("two"))))),
                            ),
                    ),
                ),
            )
        val plan = planFor(document)
        assertEquals(2, plan.lines.size)
        assertEquals("•", plan.lines[0].presentation.listMarker)
        assertEquals("•", plan.lines[1].presentation.listMarker)
        assertEquals(30f, plan.lines[0].indentPx)
        assertEquals(6f, plan.spacers.single().heightPx)
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun blockquoteContainersSpanChildrenAndUseNestedSpacingInsideQuote() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "before", content = listOf(TiptapText("before"))),
                    TiptapBlockquote(
                        blockId = "outer",
                        content =
                            listOf(
                                TiptapParagraph(blockId = "p1", content = listOf(TiptapText("one"))),
                                TiptapParagraph(blockId = "p2", content = listOf(TiptapText("two"))),
                                TiptapBlockquote(
                                    blockId = "inner",
                                    content =
                                        listOf(
                                            TiptapParagraph(blockId = "p3", content = listOf(TiptapText("three"))),
                                            TiptapParagraph(blockId = "p4", content = listOf(TiptapText("four"))),
                                        ),
                                ),
                                TiptapParagraph(blockId = "p5", content = listOf(TiptapText("five"))),
                            ),
                    ),
                    TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
                ),
            )
        val plan = planFor(document)
        assertEquals(
            listOf(
                EditorDisplayQuote("outer", 1, startOffset = 8, endOffset = 35, indentPx = 0f),
                EditorDisplayQuote("inner", 2, startOffset = 18, endOffset = 29, indentPx = 17f),
            ),
            plan.quotes,
        )
        assertEquals(listOf(14f, 8f, 8f, 8f, 8f, 14f), plan.spacers.map { it.heightPx })
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun blockquoteAtomOnlyContainerCoversItsPlaceholderLine() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "before", content = listOf(TiptapText("before"))),
                    TiptapBlockquote(
                        blockId = "q",
                        content =
                            listOf(
                                TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                                TiptapHorizontalRule(blockId = "hr"),
                            ),
                    ),
                    TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
                ),
            )
        val plan = planFor(document, imageHeights = mapOf("img" to 100))
        assertEquals(listOf(7, 8), plan.atoms.map { it.displayOffset })
        assertEquals(listOf(EditorDisplayQuote("q", 1, startOffset = 7, endOffset = 9)), plan.quotes)
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun atomOnlyDocumentPlacesEveryAtomOnVisibleFlowLines() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                    TiptapHorizontalRule(blockId = "hr"),
                ),
            )
        val plan = planFor(document, imageHeights = mapOf("img" to 120))
        assertEquals("", plan.rawText)
        assertEquals("\u200B\u200B", plan.displayText)
        assertEquals(listOf(0, 1), plan.atoms.map { it.displayOffset })
        assertEquals(120f, plan.atoms[0].contentHeightPx)
        assertEquals(0, plan.rawOffsetToDisplay(0))
        assertEquals(0, plan.displayOffsetToRaw(0))
        assertEquals(0, plan.displayOffsetToRaw(1))
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun blockquoteInsideListItemIndentsItsBarAndContent() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(
                                        TiptapParagraph(blockId = "item", content = listOf(TiptapText("item"))),
                                        TiptapBlockquote(
                                            blockId = "quote",
                                            content =
                                                listOf(
                                                    TiptapParagraph(
                                                        blockId = "quoted",
                                                        content = listOf(TiptapText("quoted")),
                                                    ),
                                                ),
                                        ),
                                    ),
                                ),
                            ),
                    ),
                ),
            )
        val plan = planFor(document)
        assertEquals(listOf(30f, 47f), plan.lines.map { it.indentPx })
        val quote = plan.quotes.single()
        assertEquals(30f, quote.indentPx)
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun spacingClassifiesNestedListQuoteAndRootBoundaries() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "intro", content = listOf(TiptapText("intro"))),
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(
                                        TiptapParagraph(blockId = "a1", content = listOf(TiptapText("a1"))),
                                        TiptapParagraph(blockId = "a2", content = listOf(TiptapText("a2"))),
                                        TiptapBulletList(
                                            blockId = "nested",
                                            items =
                                                listOf(
                                                    TiptapListItem(
                                                        listOf(
                                                            TiptapParagraph(
                                                                blockId = "n1",
                                                                content = listOf(TiptapText("n1")),
                                                            ),
                                                        ),
                                                    ),
                                                ),
                                        ),
                                    ),
                                ),
                                TiptapListItem(
                                    listOf(
                                        TiptapParagraph(blockId = "b1", content = listOf(TiptapText("b1"))),
                                    ),
                                ),
                            ),
                    ),
                    TiptapBlockquote(
                        blockId = "quote",
                        content =
                            listOf(
                                TiptapParagraph(blockId = "q1", content = listOf(TiptapText("q1"))),
                                TiptapParagraph(blockId = "q2", content = listOf(TiptapText("q2"))),
                            ),
                    ),
                    TiptapParagraph(blockId = "outro", content = listOf(TiptapText("outro"))),
                ),
            )
        val plan = planFor(document)
        assertEquals(listOf(14f, 8f, 8f, 6f, 14f, 8f, 14f), plan.spacers.map { it.heightPx })
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun longOrderedMarkersExpandColumnsAndNestedQuoteIndent() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapOrderedList(
                        blockId = "ordered",
                        start = 100,
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "hundred",
                                            content = listOf(TiptapText("hundred")),
                                        ),
                                        TiptapBlockquote(
                                            blockId = "quote",
                                            content =
                                                listOf(
                                                    TiptapParagraph(
                                                        blockId = "quoted",
                                                        content = listOf(TiptapText("quoted")),
                                                    ),
                                                ),
                                        ),
                                    ),
                                ),
                                TiptapListItem(
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "second",
                                            content = listOf(TiptapText("second")),
                                        ),
                                    ),
                                ),
                            ),
                    ),
                ),
            )
        val defaultPlan = planFor(document)
        assertEquals(listOf(30f, 47f, 30f), defaultPlan.lines.map { it.indentPx })
        assertEquals(30f, defaultPlan.quotes.single().indentPx)

        val plan = planFor(document, markerWidths = mapOf("100." to 40f, "101." to 40f))
        assertEquals(listOf(48f, 65f, 48f), plan.lines.map { it.indentPx })
        assertEquals(48f, plan.quotes.single().indentPx)
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun codeBlockChromeAddsHeaderAndBottomPaddingLines() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "before", content = listOf(TiptapText("before"))),
                    TiptapCodeBlock(
                        blockId = "code",
                        language = "kotlin",
                        text = "val a = 1\nval b = 2",
                    ),
                    TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
                ),
            )
        val plan = planFor(document)
        val chrome = plan.codeBlocks.single()
        assertEquals(1, chrome.lineIndex)
        assertEquals("code", chrome.blockId)
        assertEquals("kotlin", chrome.language)
        assertTrue(chrome.showLanguage)
        assertTrue(chrome.showCopyButton)
        val topAreaOffset = assertNotNull(chrome.topAreaOffset)
        val bottomPaddingOffset = assertNotNull(chrome.bottomPaddingOffset)
        assertEquals(topAreaOffset + 1, plan.lines[1].displayStart)
        assertTrue(bottomPaddingOffset > plan.lines[1].displayEnd)
        assertEquals(48f, chrome.topAreaHeightPx)
        assertEquals(12f, chrome.bottomPaddingPx)
        val state = TiptapEditorState(document)
        assertEquals(plan.lines[1].displayStart, plan.rawOffsetToDisplay(state.document.lines[1].start))
        assertEquals(plan.lines[1].displayEnd, plan.rawOffsetToDisplay(state.document.lines[1].end))
        assertTrue(plan.paragraphStyles.any { it.start == topAreaOffset && it.style.lineHeight.value == 48f })
        assertTrue(plan.paragraphStyles.any { it.start == bottomPaddingOffset && it.style.lineHeight.value == 12f })
        assertParagraphRegionsTile(plan)
    }

    @Test
    fun codeBlockTokensAddPresentationSpanStylesWithinCodeTextBounds() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "before", content = listOf(TiptapText("before"))),
                    TiptapCodeBlock(
                        blockId = "code",
                        language = "kotlin",
                        text = "val x = 1\nval y = 2",
                    ),
                    TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
                ),
            )
        val state = TiptapEditorState(document)
        val style = testEditorDocumentStyle()
        val plan =
            buildEditorDisplayPlan(
                presentation = state.presentation,
                rawText = state.text,
                style = style,
                density = testEditorDensity,
                imageHeightsPx = emptyMap(),
                codeTokens = { _, language ->
                    assertEquals("kotlin", language)
                    listOf(
                        TiptapCodeToken(0, 3, TiptapCodeTokenKind.KEYWORD),
                        TiptapCodeToken(4, 5, TiptapCodeTokenKind.STRING),
                        TiptapCodeToken(8, 9, TiptapCodeTokenKind.NUMBER),
                        TiptapCodeToken(13, 17, TiptapCodeTokenKind.COMMENT),
                        TiptapCodeToken(-1, 2, TiptapCodeTokenKind.KEYWORD),
                        TiptapCodeToken(8, 99, TiptapCodeTokenKind.ANNOTATION),
                        TiptapCodeToken(5, 5, TiptapCodeTokenKind.KEYWORD),
                    )
                },
            )
        val codeLine = plan.lines[1]
        val colors = style.codeBlock.highlightColors
        val codeSpans = plan.spanStyles.filter { it.start >= codeLine.displayStart && it.end <= codeLine.displayEnd }

        fun hasColorSpan(
            start: Int,
            end: Int,
            color: Color,
        ) = codeSpans.any { span ->
            span.start == codeLine.displayStart + start &&
                span.end == codeLine.displayStart + end &&
                span.style.color == color
        }

        assertTrue(hasColorSpan(0, 3, colors.keyword))
        assertTrue(hasColorSpan(4, 5, colors.string))
        assertTrue(hasColorSpan(8, 9, colors.number))
        assertTrue(hasColorSpan(13, 17, colors.comment))
        assertTrue(hasColorSpan(0, 2, colors.keyword), "Out-of-bounds token start should be clamped")
        assertTrue(hasColorSpan(8, 19, colors.annotation), "Out-of-bounds token end should be clamped")
        assertTrue(codeSpans.none { it.start == it.end })
        assertTrue(codeSpans.any { it.style.color == colors.comment && it.style.fontStyle == FontStyle.Italic })
    }

    @Test
    fun checkedTaskItemAppliesStrikethroughAndDimming() {
        val document =
            TiptapDocument(
                listOf(
                    com.github.woodsmarshes.chat.core.document.TiptapTaskList(
                        blockId = "tasks",
                        items =
                            listOf(
                                com.github.woodsmarshes.chat.core.document.TiptapTaskItem(
                                    checked = true,
                                    content =
                                        listOf(
                                            TiptapParagraph(
                                                blockId = "done",
                                                content = listOf(TiptapText("done")),
                                            ),
                                        ),
                                ),
                                com.github.woodsmarshes.chat.core.document.TiptapTaskItem(
                                    checked = false,
                                    content =
                                        listOf(
                                            TiptapParagraph(
                                                blockId = "todo",
                                                content = listOf(TiptapText("todo")),
                                            ),
                                        ),
                                ),
                            ),
                    ),
                ),
            )
        val plan = planFor(document)
        val doneLine = plan.lines[0]
        val todoLine = plan.lines[1]
        assertTrue(
            plan.spanStyles.any { span ->
                span.start <= doneLine.displayStart + doneLine.presentation.text.length &&
                    span.end > doneLine.displayStart &&
                    span.style.textDecoration == androidx.compose.ui.text.style.TextDecoration.LineThrough &&
                    span.style.color.alpha < 1f
            },
        )
        assertTrue(
            plan.spanStyles.none { span ->
                span.start == todoLine.displayStart &&
                    span.style.textDecoration == androidx.compose.ui.text.style.TextDecoration.LineThrough
            },
        )
    }
}
