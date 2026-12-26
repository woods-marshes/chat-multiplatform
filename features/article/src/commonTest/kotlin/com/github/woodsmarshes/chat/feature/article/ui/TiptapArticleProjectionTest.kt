package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.ui.graphics.Color
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.ui.TiptapInlineMarker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class TiptapArticleProjectionTest {
    private val revision = Uuid.parse("00000000-0000-0000-0000-0000000000b1")

    private val document =
        TiptapDocument(
            listOf(
                TiptapParagraph(blockId = "p0", content = listOf(TiptapText("Hello world"))),
                TiptapBlockquote(
                    blockId = "q0",
                    content =
                        listOf(
                            TiptapParagraph(blockId = "q-p1", content = listOf(TiptapText("Alpha"))),
                            TiptapParagraph(blockId = "q-p2", content = listOf(TiptapText("Beta"))),
                        ),
                ),
                TiptapBulletList(
                    blockId = "l0",
                    items =
                        listOf(
                            TiptapListItem(
                                listOf(TiptapParagraph(blockId = "l-p1", content = listOf(TiptapText("One")))),
                            ),
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(blockId = "l-p2", content = listOf(TiptapText("Two"))),
                                    TiptapParagraph(blockId = "l-p3", content = listOf(TiptapText("Three"))),
                                ),
                            ),
                        ),
                ),
                TiptapCodeBlock(blockId = "c0", language = "kotlin", text = "val a\nval b"),
                TiptapHeading(blockId = "h0", level = 2, content = listOf(TiptapText("Title"))),
            ),
        )

    private val projection = TiptapArticleProjection(document)

    @Test
    fun projectsLeavesAndTopBlockOffsetsInDocumentOrder() {
        assertEquals(
            listOf(
                ArticleTextLeaf(0, 0, "Hello world"),
                ArticleTextLeaf(1, 0, "Alpha"),
                ArticleTextLeaf(1, 5, "Beta"),
                ArticleTextLeaf(2, 0, "One"),
                ArticleTextLeaf(2, 3, "Two"),
                ArticleTextLeaf(2, 6, "Three"),
                ArticleTextLeaf(3, 0, "val a\nval b"),
                ArticleTextLeaf(4, 0, "Title"),
            ),
            projection.leaves,
        )
        assertEquals("Hello world", projection.blockText(0))
        assertEquals("AlphaBeta", projection.blockText(1))
        assertEquals("OneTwoThree", projection.blockText(2))
        assertEquals("val a\nval b", projection.blockText(3))
        assertEquals("Title", projection.blockText(4))
    }

    @Test
    fun mapsSingleLeafSelectionToBlockAndOffsets() {
        val selectables = projection.leaves.map { it.text }
        val selection =
            assertNotNull(
                projection.readSelection(
                    selectableTexts = selectables,
                    selectedTexts = listOf("world"),
                ),
            )
        assertEquals(TextSelection(block = 0, start = 6, end = 11, quote = "world"), selection)
        assertTrue(projection.isValidPassage(selection))
        assertTrue(projection.resolves(selection))
    }

    @Test
    fun mapsSelectionAcrossNestedLeavesInsideOneTopBlock() {
        val selectables = projection.leaves.map { it.text }
        // From "lpha" in the first quote paragraph through "Be" in the second.
        val selection =
            assertNotNull(
                projection.readSelection(
                    selectableTexts = selectables,
                    selectedTexts = listOf("lpha", "Be"),
                ),
            )
        assertEquals(
            TextSelection(block = 1, start = 1, end = 7, quote = "lphaBe"),
            selection,
        )
        assertFalse(projection.isWithinParagraph(selection))
        assertFalse(projection.isValidPassage(selection))

        val listSelection =
            assertNotNull(
                projection.readSelection(
                    selectableTexts = selectables,
                    selectedTexts = listOf("ne", "Two", "Th"),
                ),
            )
        assertEquals(
            TextSelection(block = 2, start = 1, end = 8, quote = "neTwoTh"),
            listSelection,
        )
    }

    @Test
    fun mapsSelectionAcrossTopBlocksWithNewlineQuote() {
        val selectables = projection.leaves.map { it.text }
        val selection =
            assertNotNull(
                projection.readSelection(
                    selectableTexts = selectables,
                    selectedTexts = listOf("world", "Alpha", "Be"),
                ),
            )
        assertEquals(0, selection.block)
        assertEquals(6, selection.start)
        assertEquals(7, selection.end)
        assertEquals(1, selection.endBlock)
        assertEquals("world\nAlphaBe", selection.quote)
        assertFalse(projection.isValidPassage(selection))
        assertEquals(selection.quote, projection.quoteFor(selection))
        assertTrue(projection.resolves(selection))
        assertFalse(projection.resolves(selection.copy(quote = "world\nAlpha\nBad")))
    }

    @Test
    fun collectsEveryCandidateForRepeatedText() {
        val repeated =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "a", content = listOf(TiptapText("Same"))),
                    TiptapParagraph(blockId = "b", content = listOf(TiptapText("Same"))),
                    TiptapParagraph(blockId = "c", content = listOf(TiptapText("Same Same"))),
                ),
            )
        val projection = TiptapArticleProjection(repeated)
        val candidates =
            projection.readSelectionCandidates(
                selectableTexts = projection.leaves.map { it.text },
                selectedTexts = listOf("Same"),
            )
        assertEquals(
            listOf(
                TextSelection(0, 0, 4, "Same"),
                TextSelection(1, 0, 4, "Same"),
                TextSelection(2, 0, 4, "Same"),
                TextSelection(2, 5, 9, "Same"),
            ),
            candidates,
        )
    }

    @Test
    fun rejectsMismatchedSelectableLayoutAndBlankSelections() {
        val selectables = projection.leaves.map { it.text }
        assertNull(projection.readSelection(selectables.dropLast(1), listOf("world")))
        assertNull(projection.readSelection(selectables.reversed(), listOf("world")))
        assertNull(projection.readSelection(selectables, emptyList()))
        assertNull(projection.readSelection(selectables, listOf("")))
        assertNull(projection.readSelection(selectables, listOf("missing")))
    }

    @Test
    fun groupsOverlappingAnnotationsAndReportsCounts() {
        val outer =
            annotation(
                author = "alice",
                selection = TextSelection(0, 0, 11, "Hello world"),
                canDelete = true,
            )
        val inner =
            annotation(
                author = "bob",
                selection = TextSelection(0, 6, 11, "world"),
                commenters = listOf(Uuid.random(), Uuid.random()),
            )
        val sibling =
            annotation(
                author = "carol",
                selection = TextSelection(4, 0, 5, "Title"),
            )
        val hidden =
            annotation(
                author = "hidden",
                selection = TextSelection(0, 0, 5, "Hello"),
                hidden = true,
            )
        val fullArticle =
            annotation(
                author = "full",
                selection = TextSelection(0, 0, 5, "Hello"),
                fullArticle = true,
            )
        val invalid =
            annotation(
                author = "invalid",
                selection = TextSelection(0, 0, 5, "Wrong"),
            )

        val groups =
            groupArticleAnnotations(
                projection,
                listOf(inner, sibling, outer, hidden, fullArticle, invalid),
            )
        assertEquals(2, groups.size)
        val outerGroup = groups.first { it.selection == outer.position }
        assertEquals(listOf(outer.id, inner.id), outerGroup.annotations.map { it.id })
        assertEquals(2, outerGroup.highlights)
        assertEquals(2, outerGroup.comments)
        assertEquals(outer.id, outerGroup.mineId)
        val siblingGroup = groups.first { it.selection == sibling.position }
        assertEquals(listOf(sibling.id), siblingGroup.annotations.map { it.id })
        assertEquals(1, siblingGroup.highlights)
        assertEquals(0, siblingGroup.comments)
    }

    @Test
    fun buildsDecorationsPerBlockAndClickableTags() {
        val group =
            ArticleAnnotationGroup(
                selection = TextSelection(block = 1, start = 3, end = 2, quote = "haBet", endBlock = 2),
                annotations = emptyList(),
            )
        val decorations =
            buildArticleAnnotationDecorations(
                projection = projection,
                groups = listOf(group),
                background = Color(0x33000000),
            )
        val tag = "annotation:0"
        assertEquals(mapOf(tag to group.selection), decorations.selectionsByTag)
        assertEquals(
            listOf(ArticleBlockRange(1, 3, 9)),
            decorations.byBlock[1]?.map { ArticleBlockRange(it.blockIndex, it.start, it.endExclusive) },
        )
        assertEquals(
            listOf(ArticleBlockRange(2, 0, 2)),
            decorations.byBlock[2]?.map { ArticleBlockRange(it.blockIndex, it.start, it.endExclusive) },
        )
        assertNull(decorations.byBlock[0])
        val decoration = decorations.byBlock.getValue(1).single()
        assertEquals(tag, decoration.tag)
        assertEquals(Color(0x33000000), decoration.style.background)
    }

    @Test
    fun producesRangesForMultiBlockSelectionSkippingEmptyEdges() {
        assertTrue(projection.decorationRanges(TextSelection(0, 11, 0, "", endBlock = 1)).isEmpty())
        assertEquals(
            listOf(
                ArticleBlockRange(0, 6, 11),
                ArticleBlockRange(1, 0, 9),
                ArticleBlockRange(2, 0, 11),
                ArticleBlockRange(3, 0, 1),
            ),
            projection.decorationRanges(TextSelection(0, 6, 1, "", endBlock = 3)),
        )
    }

    @Test
    fun buildsInlineMarkersOnlyForHighlightGroupsWithComments() {
        val multiBlock =
            TextSelection(
                block = 0,
                start = 6,
                end = 2,
                quote = "world\nAl",
                endBlock = 1,
            )
        val withComments =
            ArticleAnnotationGroup(
                selection = TextSelection(block = 0, start = 6, end = 11, quote = "world"),
                annotations =
                    listOf(
                        annotation(
                            author = "alice",
                            selection = TextSelection(block = 0, start = 6, end = 11, quote = "world"),
                            commenters = listOf(Uuid.random(), Uuid.random()),
                        ),
                    ),
            )
        val withoutComments =
            ArticleAnnotationGroup(
                selection = TextSelection(block = 1, start = 1, end = 7, quote = "lphaBe"),
                annotations =
                    listOf(
                        annotation(
                            author = "bob",
                            selection = TextSelection(block = 1, start = 1, end = 7, quote = "lphaBe"),
                        ),
                    ),
            )
        val multiBlockComments =
            ArticleAnnotationGroup(
                selection = multiBlock,
                annotations =
                    listOf(
                        annotation(
                            author = "carol",
                            selection = multiBlock,
                            commenters = listOf(Uuid.random()),
                        ),
                    ),
            )

        val markers =
            buildArticleAnnotationMarkers(
                projection = projection,
                groups = listOf(withComments, withoutComments, multiBlockComments),
            )
        assertEquals(
            listOf(
                TiptapInlineMarker(blockIndex = 0, offset = 11, tag = "comments:0"),
                TiptapInlineMarker(blockIndex = 1, offset = 2, tag = "comments:2"),
            ),
            markers.markers,
        )
        assertEquals(setOf("comments:0", "comments:2"), markers.groupsByTag.keys)
        assertEquals(withComments, markers.groupsByTag.getValue("comments:0"))
        assertEquals(multiBlockComments, markers.groupsByTag.getValue("comments:2"))
    }

    private fun annotation(
        author: String,
        selection: TextSelection,
        canDelete: Boolean = false,
        hidden: Boolean = false,
        fullArticle: Boolean = false,
        commenters: List<Uuid> = emptyList(),
    ): ArticleAnnotation =
        ArticleAnnotation(
            id = Uuid.random(),
            author = author,
            original = TextAnchor(revision, "id", selection),
            position = selection,
            canDelete = canDelete,
            hidden = hidden,
            fullArticle = fullArticle,
            commenters = commenters,
        )
}
