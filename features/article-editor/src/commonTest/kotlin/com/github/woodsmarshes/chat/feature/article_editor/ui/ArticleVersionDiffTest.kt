package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArticleVersionDiffTest {
    private fun paragraph(
        id: String?,
        text: String,
        bold: Boolean = false,
    ): TiptapParagraph =
        TiptapParagraph(
            blockId = id,
            content =
                listOf(
                    TiptapText(
                        text = text,
                        marks = if (bold) listOf(TiptapMark.Bold) else emptyList(),
                    ),
                ),
        )

    @Test
    fun identicalDocumentsProduceNoLines() {
        val document = TiptapDocument(listOf(paragraph("a", "正文")))
        val diff = buildRevisionDiff("标题", document, "标题", document, ZhStrings)
        assertTrue(diff.isEmpty)
        assertEquals(0, diff.addedCount)
        assertEquals(0, diff.removedCount)
    }

    @Test
    fun changedParagraphEmitsRemovedAndAddedLines() {
        val base = TiptapDocument(listOf(paragraph("a", "当前内容")))
        val target = TiptapDocument(listOf(paragraph("a", "历史内容")))
        val diff = buildRevisionDiff("标题", base, "标题", target, ZhStrings)
        assertEquals(
            listOf(
                RevisionDiffLine(RevisionDiffKind.REMOVED, "当前内容"),
                RevisionDiffLine(RevisionDiffKind.ADDED, "历史内容"),
            ),
            diff.lines,
        )
        assertEquals(1, diff.addedCount)
        assertEquals(1, diff.removedCount)
    }

    @Test
    fun detectsInsertedDeletedAndMovedBlocks() {
        val base =
            TiptapDocument(
                listOf(
                    paragraph("a", "第一段"),
                    paragraph("b", "第二段"),
                ),
            )
        val target =
            TiptapDocument(
                listOf(
                    paragraph("c", "新增段"),
                    paragraph("a", "第一段"),
                ),
            )
        val diff = buildRevisionDiff("标题", base, "标题", target, ZhStrings)
        assertEquals(
            listOf(
                RevisionDiffLine(RevisionDiffKind.ADDED, "新增段"),
                RevisionDiffLine(RevisionDiffKind.REMOVED, "第二段"),
            ),
            diff.lines,
        )

        val movedIdentical =
            buildRevisionDiff(
                baseTitle = "标题",
                baseDocument = TiptapDocument(listOf(paragraph("a", "A"), paragraph("b", "B"))),
                targetTitle = "标题",
                targetDocument = TiptapDocument(listOf(paragraph("b", "B"), paragraph("a", "A"))),
                strings = ZhStrings,
            )
        assertEquals(
            listOf(RevisionDiffLine(RevisionDiffKind.NOTE, ZhStrings.articleDiffMovedParagraph("A"))),
            movedIdentical.lines,
        )
    }

    @Test
    fun removingBlockWhileMovingAnotherDoesNotDuplicateRemovedLines() {
        val base =
            TiptapDocument(
                listOf(
                    paragraph("a", "A"),
                    paragraph("x", "删除"),
                    paragraph("b", "B"),
                ),
            )
        val target =
            TiptapDocument(
                listOf(
                    paragraph("b", "B"),
                    paragraph("a", "A"),
                ),
            )
        val diff = buildRevisionDiff("标题", base, "标题", target, ZhStrings)
        assertEquals(
            listOf(
                RevisionDiffLine(RevisionDiffKind.REMOVED, "删除"),
                RevisionDiffLine(RevisionDiffKind.NOTE, ZhStrings.articleDiffMovedParagraph("A")),
            ),
            diff.lines,
        )
    }

    @Test
    fun formatOnlyChangeAndTitleChangeAreReported() {
        val base = TiptapDocument(listOf(paragraph("a", "相同文本", bold = false)))
        val target = TiptapDocument(listOf(paragraph("a", "相同文本", bold = true)))
        val formatDiff = buildRevisionDiff("旧标题", base, "新标题", target, ZhStrings)
        assertEquals(
            listOf(
                RevisionDiffLine(RevisionDiffKind.REMOVED, ZhStrings.articleDiffTitleLine("旧标题")),
                RevisionDiffLine(RevisionDiffKind.ADDED, ZhStrings.articleDiffTitleLine("新标题")),
                RevisionDiffLine(RevisionDiffKind.NOTE, ZhStrings.articleDiffFormatChanged("相同文本")),
            ),
            formatDiff.lines,
        )
    }

    @Test
    fun sameVisibleTextWithDifferentNodeSegmentationIsNotReported() {
        val base =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        blockId = "a",
                        content = listOf(TiptapText("Hello "), TiptapText("world")),
                    ),
                ),
            )
        val target =
            TiptapDocument(
                listOf(TiptapParagraph(blockId = "a", content = listOf(TiptapText("Hello world")))),
            )
        val diff = buildRevisionDiff("标题", base, "标题", target, ZhStrings)
        assertTrue(diff.isEmpty, "Node segmentation alone must not look like a content change")
    }

    @Test
    fun legacyBlocksWithoutIdsMatchByTypeAndText() {
        val base = TiptapDocument(listOf(paragraph(null, "保留"), paragraph(null, "旧值")))
        val target = TiptapDocument(listOf(paragraph(null, "保留"), paragraph(null, "新值")))
        val diff = buildRevisionDiff("标题", base, "标题", target, ZhStrings)
        assertEquals(
            listOf(
                RevisionDiffLine(RevisionDiffKind.REMOVED, "旧值"),
                RevisionDiffLine(RevisionDiffKind.ADDED, "新值"),
            ),
            diff.lines,
        )
    }

    @Test
    fun headingAndListMarkersRemainReadable() {
        val base = TiptapDocument(listOf(TiptapHeading(blockId = "h", level = 2, content = listOf(TiptapText("旧标题")))))
        val target = TiptapDocument(listOf(TiptapHeading(blockId = "h", level = 2, content = listOf(TiptapText("新标题")))))
        val diff = buildRevisionDiff("标题", base, "标题", target, ZhStrings)
        assertEquals("## 旧标题", diff.lines[0].text)
        assertEquals("## 新标题", diff.lines[1].text)
        assertFalse(diff.isEmpty)
    }

    @Test
    fun clipboardTextUsesUnifiedDiffPrefixes() {
        val base = TiptapDocument(listOf(paragraph("a", "旧")))
        val target = TiptapDocument(listOf(paragraph("a", "新")))
        val text =
            buildRevisionDiff("标题", base, "标题", target, ZhStrings)
                .asClipboardText(
                    baseLabel = "当前版本",
                    targetLabel = "历史版本 12-24 12:02",
                    strings = ZhStrings,
                )
        assertTrue(text.startsWith("--- 当前版本\n+++ 历史版本 12-24 12:02\n"))
        assertTrue(text.contains("- 旧"))
        assertTrue(text.contains("+ 新"))
    }
}
