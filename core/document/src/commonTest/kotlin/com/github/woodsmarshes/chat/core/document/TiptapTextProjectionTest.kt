package com.github.woodsmarshes.chat.core.document

import kotlin.test.Test
import kotlin.test.assertEquals

class TiptapTextProjectionTest {
    @Test
    fun projectsTopLevelBlocksAndNestedParagraphRanges() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        blockId = "p0",
                        content = listOf(TiptapText("Hello "), TiptapText("world")),
                    ),
                    TiptapBlockquote(
                        blockId = "q0",
                        content =
                            listOf(
                                TiptapParagraph(content = listOf(TiptapText("A"))),
                                TiptapBulletList(
                                    items =
                                        listOf(
                                            TiptapListItem(
                                                listOf(
                                                    TiptapParagraph(content = listOf(TiptapText("B"))),
                                                    TiptapParagraph(content = listOf(TiptapText("C"))),
                                                ),
                                            ),
                                        ),
                                ),
                                TiptapTaskList(
                                    items =
                                        listOf(
                                            TiptapTaskItem(
                                                checked = true,
                                                content =
                                                    listOf(
                                                        TiptapParagraph(content = listOf(TiptapText("D"))),
                                                    ),
                                            ),
                                        ),
                                ),
                            ),
                    ),
                    TiptapCodeBlock(blockId = "c0", text = "line1\nline2"),
                    TiptapImage(blockId = "img0", src = "https://example.com/a.png"),
                    TiptapHorizontalRule(blockId = "hr0"),
                    TiptapHeading(
                        blockId = "h0",
                        level = 2,
                        content = listOf(TiptapText("Hi"), TiptapHardBreak(), TiptapText("x")),
                    ),
                    TiptapParagraph(blockId = "empty"),
                ),
            )

        val projection = document.textProjection()

        assertEquals(
            TiptapTextBlock(
                index = 0,
                blockId = "p0",
                text = "Hello world",
                paragraphs = listOf(0..10),
            ),
            projection.blocks[0],
        )
        assertEquals(
            TiptapTextBlock(
                index = 1,
                blockId = "q0",
                text = "ABCD",
                paragraphs = listOf(0..0, 1..1, 2..2, 3..3),
            ),
            projection.blocks[1],
        )
        assertEquals(
            TiptapTextBlock(
                index = 2,
                blockId = "c0",
                text = "line1\nline2",
                paragraphs = listOf(0..10),
            ),
            projection.blocks[2],
        )
        assertEquals(
            TiptapTextBlock(
                index = 3,
                blockId = "img0",
                text = "",
                paragraphs = emptyList(),
            ),
            projection.blocks[3],
        )
        assertEquals(
            TiptapTextBlock(
                index = 4,
                blockId = "hr0",
                text = "",
                paragraphs = emptyList(),
            ),
            projection.blocks[4],
        )
        assertEquals(
            TiptapTextBlock(
                index = 5,
                blockId = "h0",
                text = "Hi\nx",
                paragraphs = listOf(0..3),
            ),
            projection.blocks[5],
        )
        assertEquals(
            TiptapTextBlock(
                index = 6,
                blockId = "empty",
                text = "",
                paragraphs = listOf(0 until 0),
            ),
            projection.blocks[6],
        )
        assertEquals(
            "Hello world\nABCD\nline1\nline2\n\n\nHi\nx\n",
            projection.text,
        )
    }

    @Test
    fun projectedTextMatchesCanonicalDecodedBlocks() {
        val json =
            """
            {"type":"doc","content":[
              {"type":"heading","attrs":{"blockId":"h"},"content":[{"type":"text","text":"Title"}]},
              {"type":"paragraph","attrs":{"blockId":"p"},"content":[
                {"type":"text","text":"one"},
                {"type":"hardBreak"},
                {"type":"text","text":"two"}
              ]}
            ]}
            """.trimIndent()
        val projection = TiptapCodec.decode(json).textProjection()
        assertEquals(listOf("Title", "one\ntwo"), projection.blocks.map { it.text })
        assertEquals(listOf(0..4), projection.blocks[0].paragraphs)
        assertEquals(listOf(0..6), projection.blocks[1].paragraphs)
    }
}
