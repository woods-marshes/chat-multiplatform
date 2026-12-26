package com.github.woodsmarshes.chat.core.document

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TiptapHtmlCodecTest {
    @Test
    fun encodesAndDecodesRichTiptapDocument() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapHeading(
                        level = 2,
                        textAlign = TiptapTextAlign.CENTER,
                        content =
                            listOf(
                                TiptapText("Title "),
                                TiptapText(
                                    "link",
                                    listOf(
                                        TiptapMark.Link("https://example.com", title = "Example"),
                                        TiptapMark.Bold,
                                    ),
                                ),
                            ),
                    ),
                    TiptapParagraph(
                        content =
                            listOf(
                                TiptapText("Hello "),
                                TiptapText("italic", listOf(TiptapMark.Italic)),
                                TiptapText(" "),
                                TiptapText("code", listOf(TiptapMark.Code)),
                                TiptapText(
                                    " marked",
                                    listOf(TiptapMark.Underline, TiptapMark.Highlight("#ffcc00")),
                                ),
                                TiptapHardBreak(),
                                TiptapText("next <line>"),
                            ),
                    ),
                    TiptapBlockquote(
                        content = listOf(TiptapParagraph(content = listOf(TiptapText("quoted")))),
                    ),
                    TiptapBulletList(
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(TiptapParagraph(content = listOf(TiptapText("one")))),
                                ),
                                TiptapListItem(
                                    listOf(TiptapParagraph(content = listOf(TiptapText("two")))),
                                ),
                            ),
                    ),
                    TiptapOrderedList(
                        start = 3,
                        items =
                            listOf(
                                TiptapListItem(
                                    listOf(TiptapParagraph(content = listOf(TiptapText("third")))),
                                ),
                            ),
                    ),
                    TiptapTaskList(
                        items =
                            listOf(
                                TiptapTaskItem(
                                    checked = true,
                                    content = listOf(TiptapParagraph(content = listOf(TiptapText("done")))),
                                ),
                                TiptapTaskItem(
                                    checked = false,
                                    content = listOf(TiptapParagraph(content = listOf(TiptapText("todo")))),
                                ),
                            ),
                    ),
                    TiptapCodeBlock(language = "kotlin", text = "fun x() = a < b && c > d\nprintln(\"hi\")"),
                    TiptapImage(
                        src = "https://example.com/a.png",
                        alt = "pic",
                        title = "title",
                        width = JsonPrimitive("640"),
                        height = JsonPrimitive("360"),
                    ),
                    TiptapHorizontalRule(),
                ),
            )
        val html = TiptapHtmlCodec.encode(document)
        assertTrue(html.contains("<h2 style=\"text-align: center\">"))
        assertTrue(html.contains("<strong>link</strong>"))
        assertTrue(html.contains("&lt;line&gt;"))
        assertTrue(html.contains("data-type=\"taskList\""))
        assertTrue(html.contains("class=\"language-kotlin\""))
        val decoded = assertNotNull(TiptapHtmlCodec.decode(html))
        assertEquals(document.blocks.size, decoded.blocks.size)
        val expectedHeading = (document.blocks[0] as TiptapHeading).copy(blockId = null)
        assertEquals(expectedHeading, decoded.blocks[0])
        val decodedParagraph = decoded.blocks[1] as TiptapParagraph
        assertTrue(decodedParagraph.content.any { it is TiptapHardBreak })
        val decodedCode = decoded.blocks[6] as TiptapCodeBlock
        assertEquals("kotlin", decodedCode.language)
        assertEquals(
            "fun x() = a < b && c > d\nprintln(\"hi\")",
            decodedCode.text,
        )
        val decodedImage = decoded.blocks[7] as TiptapImage
        assertEquals("https://example.com/a.png", decodedImage.src)
        assertEquals(JsonPrimitive("640"), decodedImage.width)
    }

    @Test
    fun decodesCommonExternalHtmlAndIgnoresScripts() {
        val html =
            """
            <div>
              <h2 style="text-align: center">Heading</h2>
              <p>Hello <b>bold</b> and <i>italic</i> <a href="https://example.com/x">link</a><br>next &amp; more</p>
              <ul><li>first</li><li>second</li></ul>
              <script>alert('x')</script>
              <pre><code class="language-kotlin">val x = 1 &lt; 2</code></pre>
            </div>
            """.trimIndent()
        val document = assertNotNull(TiptapHtmlCodec.decode(html))
        val heading = document.blocks[0] as TiptapHeading
        assertEquals(2, heading.level)
        assertEquals(TiptapTextAlign.CENTER, heading.textAlign)
        val paragraph = document.blocks[1] as TiptapParagraph
        assertTrue(paragraph.content.any { it is TiptapText && it.text == "bold" && TiptapMark.Bold in it.marks })
        assertTrue(paragraph.content.any { it is TiptapText && it.text == "italic" && TiptapMark.Italic in it.marks })
        assertTrue(paragraph.content.any { it is TiptapText && TiptapMark.Link("https://example.com/x") in it.marks })
        val list = document.blocks[2] as TiptapBulletList
        assertEquals(2, list.items.size)
        val code = document.blocks[3] as TiptapCodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("val x = 1 < 2", code.text)
    }

    @Test
    fun preservesLinkClassAndParagraphWrappedImages() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        content =
                            listOf(
                                TiptapText(
                                    "link",
                                    listOf(TiptapMark.Link("https://example.com", className = "mention")),
                                ),
                            ),
                    ),
                    TiptapImage(src = "https://example.com/b.png", alt = "b"),
                ),
            )
        val html = TiptapHtmlCodec.encode(document)
        assertTrue("class=\"mention\"" in html)
        assertEquals(document.blocks, assertNotNull(TiptapHtmlCodec.decode(html)).blocks)

        val wrapped = assertNotNull(TiptapHtmlCodec.decode("<p><img src=\"https://example.com/c.png\" alt=\"c\"></p>"))
        assertEquals(listOf(TiptapImage(src = "https://example.com/c.png", alt = "c")), wrapped.blocks)
    }
}
