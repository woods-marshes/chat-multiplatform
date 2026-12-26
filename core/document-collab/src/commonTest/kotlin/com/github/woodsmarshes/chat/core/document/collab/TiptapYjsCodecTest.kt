package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YXmlElementType
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TiptapYjsCodecTest {
    private fun richDocument(): TiptapDocument =
        TiptapDocument(
            listOf(
                TiptapHeading(
                    blockId = "h",
                    level = 2,
                    textAlign = TiptapTextAlign.CENTER,
                    content =
                        listOf(
                            TiptapText("Title ", listOf(TiptapMark.Bold)),
                            TiptapText(
                                "link",
                                listOf(
                                    TiptapMark.Link(
                                        href = "https://example.com",
                                        target = "_blank",
                                        rel = "noopener noreferrer nofollow",
                                    ),
                                    TiptapMark.Bold,
                                ),
                            ),
                        ),
                ),
                TiptapParagraph(
                    blockId = "p",
                    content =
                        listOf(
                            TiptapText("hello"),
                            TiptapHardBreak(),
                            TiptapText(
                                "world",
                                listOf(
                                    TiptapMark.Code,
                                ),
                            ),
                            TiptapText(
                                " hi",
                                listOf(
                                    TiptapMark.Underline,
                                    TiptapMark.Highlight("#ffcc00"),
                                ),
                            ),
                        ),
                ),
                TiptapParagraph(blockId = "empty"),
                TiptapBlockquote(
                    blockId = "q",
                    content =
                        listOf(
                            TiptapParagraph(
                                blockId = "q-p",
                                content = listOf(TiptapText("quoted", listOf(TiptapMark.Italic, TiptapMark.Strike))),
                            ),
                        ),
                ),
                TiptapBulletList(
                    blockId = "bullets",
                    items =
                        listOf(
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "b1",
                                        content = listOf(TiptapText("one")),
                                    ),
                                    TiptapBulletList(
                                        blockId = "nested",
                                        items =
                                            listOf(
                                                TiptapListItem(
                                                    listOf(
                                                        TiptapParagraph(
                                                            blockId = "b1-1",
                                                            content = listOf(TiptapText("nested item")),
                                                        ),
                                                    ),
                                                ),
                                            ),
                                    ),
                                ),
                            ),
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "b2",
                                        content = listOf(TiptapText("two", listOf(TiptapMark.Superscript))),
                                    ),
                                ),
                            ),
                        ),
                ),
                TiptapOrderedList(
                    blockId = "ordered",
                    start = 3,
                    type = "lower-alpha",
                    items =
                        listOf(
                            TiptapListItem(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "o1",
                                        content = listOf(TiptapText("alpha")),
                                    ),
                                ),
                            ),
                        ),
                ),
                TiptapTaskList(
                    blockId = "tasks",
                    items =
                        listOf(
                            TiptapTaskItem(
                                checked = true,
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "t1",
                                            content = listOf(TiptapText("done")),
                                        ),
                                    ),
                            ),
                            TiptapTaskItem(
                                checked = false,
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            blockId = "t2",
                                            content = listOf(TiptapText("todo")),
                                        ),
                                    ),
                            ),
                        ),
                ),
                TiptapCodeBlock(
                    blockId = "code",
                    language = "kotlin",
                    text = "fun main() {\n  println(\"hi\")\n}",
                ),
                TiptapCodeBlock(blockId = "empty-code"),
                TiptapImage(
                    blockId = "img",
                    src = "https://example.com/a.png",
                    alt = "pic",
                    width = JsonPrimitive(320),
                    height = JsonPrimitive("180"),
                ),
                TiptapHorizontalRule(blockId = "hr"),
            ),
        )

    @Test
    fun roundTripsRichDocumentThroughYjsXml() {
        val doc = YDoc(clientId = 1001L)
        TiptapYjsCodec.writeDocument(doc, richDocument())
        val fragment = doc.getXmlFragment(TiptapYjsNames.FRAGMENT)
        assertEquals(11, fragment.length)
        val codeBlock = fragment.get(7) as YXmlElementType
        assertEquals("codeBlock", codeBlock.nodeName)
        assertEquals("kotlin", codeBlock.getAttr("language"))
        val image = fragment.get(9) as YXmlElementType
        assertEquals("image", image.nodeName)
        assertEquals("https://example.com/a.png", image.getAttr("src"))
        assertEquals(320L, image.getAttr("width"))
        assertEquals("180", image.getAttr("height"))

        val decoded = TiptapYjsCodec.readDocument(doc)
        assertEquals(richDocument(), decoded)
    }

    @Test
    fun writesCanonicalYjsShapeForMarksAndAttributes() {
        val doc = YDoc(clientId = 1002L)
        TiptapYjsCodec.writeDocument(doc, richDocument())
        val fragment = doc.getXmlFragment(TiptapYjsNames.FRAGMENT)
        val heading = fragment.get(0) as YXmlElementType
        assertEquals(2L, heading.getAttr("level"))
        assertEquals("center", heading.getAttr("textAlign"))
        assertEquals("h", heading.getAttr("blockId"))
        val paragraph = fragment.get(1) as YXmlElementType
        assertTrue(paragraph.toArray().any { it is YXmlElementType && it.nodeName == "hardBreak" })
        val taskList = fragment.get(6) as YXmlElementType
        val firstTask = taskList.get(0) as YXmlElementType
        assertEquals(true, firstTask.getAttr("checked"))
        val secondTask = taskList.get(1) as YXmlElementType
        assertEquals(false, secondTask.getAttr("checked"))
    }

    @Test
    fun readsBlankAndEmptyFragmentAsBlankDocument() {
        val doc = YDoc()
        assertEquals(TiptapDocument.blank(), TiptapYjsCodec.readDocument(doc))
    }

    @Test
    fun rejectsUnsupportedNodes() {
        val doc = YDoc()
        val fragment = doc.getXmlFragment(TiptapYjsNames.FRAGMENT)
        fragment.push(doc.createXmlElement("table"))
        assertFailsWith<com.github.woodsmarshes.chat.core.document.TiptapDocumentException> {
            TiptapYjsCodec.readDocument(doc)
        }
    }

    @Test
    fun metadataRoundTripsThroughSharedMap() {
        val doc = YDoc(clientId = 1003L)
        val metadata = TiptapYjsMetadata(doc)
        assertEquals("", metadata.title)
        metadata.title = "Kotlin Article"
        metadata.excerpt = "Summary"
        metadata.coverImage = "https://example.com/cover.png"
        assertEquals("Kotlin Article", doc.getMap(TiptapYjsNames.METADATA).get("title"))
        val reader = TiptapYjsMetadata(doc)
        assertEquals("Kotlin Article", reader.title)
        assertEquals("Summary", reader.excerpt)
        assertEquals("https://example.com/cover.png", reader.coverImage)
        reader.excerpt = null
        assertEquals(null, reader.excerpt)
    }
}
