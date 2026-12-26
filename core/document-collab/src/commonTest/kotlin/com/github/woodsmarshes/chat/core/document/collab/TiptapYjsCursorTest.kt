package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YXmlElementType
import com.github.woodsmarshes.chat.core.yjs.createRelativePositionFromTypeIndex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class TiptapYjsCursorTest {
    @Test
    fun rawOffsetsRoundTripThroughTiptapRelativePositions() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapHeading(blockId = "h", level = 2, content = listOf(TiptapText("Title"))),
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("Hello "),
                                TiptapText("bold", listOf(TiptapMark.Bold)),
                                TiptapText(" line"),
                                TiptapHardBreak(),
                                TiptapText("next"),
                            ),
                    ),
                    TiptapCodeBlock(
                        blockId = "code",
                        language = "kotlin",
                        text = "val one = 1\nval two = 2",
                    ),
                    TiptapParagraph(blockId = "end", content = listOf(TiptapText("End"))),
                ),
            )
        val doc = YDoc(clientId = 77_001L)
        TiptapYjsCodec.writeDocument(doc, document)
        val editorDocument = TiptapEditorState(document).document
        val mapper = TiptapYjsCursorMapper(doc, editorDocument)
        val probes = linkedSetOf<Int>()
        editorDocument.lines.forEach { line ->
            probes += line.start
            probes += line.end
            if (line.length > 0) {
                probes += line.start + line.length / 2
                probes += line.end - 1
            }
            val breakIndex = line.text.indexOf('\n')
            if (breakIndex >= 0) {
                probes += line.start + breakIndex
                probes += line.start + breakIndex + 1
            }
        }
        probes += editorDocument.length
        for (offset in probes.sorted()) {
            val relative = assertNotNull(mapper.relativePositionForRawOffset(offset), "no relative for $offset")
            val restored =
                assertNotNull(
                    mapper.rawOffsetForRelativePosition(relative),
                    "no raw offset for relative at $offset",
                )
            assertEquals(offset, restored, "round trip failed at $offset (relative=$relative)")
        }
    }

    @Test
    fun trailingAndConsecutiveHardBreaksRoundTripEveryOffset() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("ab"),
                                TiptapHardBreak(),
                                TiptapHardBreak(),
                                TiptapText("cd"),
                                TiptapHardBreak(),
                            ),
                    ),
                    TiptapParagraph(blockId = "next", content = listOf(TiptapText("next"))),
                ),
            )
        val doc = YDoc(clientId = 77_002L)
        TiptapYjsCodec.writeDocument(doc, document)
        val editorDocument = TiptapEditorState(document).document
        val mapper = TiptapYjsCursorMapper(doc, editorDocument)
        val line = editorDocument.lines.first()
        assertEquals("ab\n\ncd\n", line.text)
        for (offset in line.start..line.end) {
            val relative = assertNotNull(mapper.relativePositionForRawOffset(offset), "no relative for $offset")
            val restored =
                assertNotNull(
                    mapper.rawOffsetForRelativePosition(relative),
                    "no raw offset for relative at $offset",
                )
            assertEquals(offset, restored, "round trip failed at $offset (relative=$relative)")
        }
    }

    @Test
    fun atomicNodeSelectionAnchorsOnNearestEditableLineEnd() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(blockId = "before", content = listOf(TiptapText("before"))),
                    TiptapImage(blockId = "img", src = "https://example.com/a.png"),
                    TiptapParagraph(blockId = "after", content = listOf(TiptapText("after"))),
                ),
            )
        val doc = YDoc(clientId = 77_003L)
        TiptapYjsCodec.writeDocument(doc, document)
        val editorDocument = TiptapEditorState(document).document
        val mapper = TiptapYjsCursorMapper(doc, editorDocument)
        val fragment = doc.getXmlFragment("default")
        val imageBoundary = createRelativePositionFromTypeIndex(fragment, 1, assoc = 0)
        assertEquals(6, mapper.rawOffsetForRelativePosition(imageBoundary))
    }

    @Test
    fun listItemEndMapsToItsLastEditableOffset() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(TiptapParagraph(blockId = "a", content = listOf(TiptapText("A")))),
                                ),
                                TiptapListItem(
                                    listOf(TiptapParagraph(blockId = "b", content = listOf(TiptapText("B")))),
                                ),
                            ),
                    ),
                ),
            )
        val doc = YDoc(clientId = 77_004L)
        TiptapYjsCodec.writeDocument(doc, document)
        val editorDocument = TiptapEditorState(document).document
        val mapper = TiptapYjsCursorMapper(doc, editorDocument)
        val list = doc.getXmlFragment("default").toArray().first() as YXmlElementType
        val firstItem = list.toArray().first() as YXmlElementType
        val itemEnd = createRelativePositionFromTypeIndex(firstItem, firstItem.length, assoc = 0)
        assertEquals(editorDocument.lines.first().end, mapper.rawOffsetForRelativePosition(itemEnd))
    }
}
