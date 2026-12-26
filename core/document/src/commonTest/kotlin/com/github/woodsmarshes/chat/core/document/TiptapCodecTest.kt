package com.github.woodsmarshes.chat.core.document

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TiptapCodecTest {
    private fun parseJson(value: String): JsonElement = Json.parseToJsonElement(value)

    private fun objectJson(value: String): JsonObject = parseJson(value).jsonObject

    private fun assertInvalid(element: JsonElement) {
        assertFailsWith<TiptapDocumentException> { TiptapCodec.decode(element) }
    }

    private fun assertInvalid(json: String) {
        assertInvalid(parseJson(json))
    }

    private fun linkDocument(href: String): JsonObject =
        buildJsonObject {
            put("type", "doc")
            put(
                "content",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", "paragraph")
                            put(
                                "content",
                                buildJsonArray {
                                    add(
                                        buildJsonObject {
                                            put("type", "text")
                                            put("text", "link")
                                            put(
                                                "marks",
                                                buildJsonArray {
                                                    add(
                                                        buildJsonObject {
                                                            put("type", "link")
                                                            put(
                                                                "attrs",
                                                                buildJsonObject {
                                                                    put("href", href)
                                                                },
                                                            )
                                                        },
                                                    )
                                                },
                                            )
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
        }

    private fun imageDocument(src: String): JsonObject =
        buildJsonObject {
            put("type", "doc")
            put(
                "content",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", "image")
                            put(
                                "attrs",
                                buildJsonObject {
                                    put("src", src)
                                },
                            )
                        },
                    )
                },
            )
        }

    @Test
    fun blankSentinelsNormalizeToSingleEmptyParagraph() {
        val expected =
            objectJson(
                """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":null,"textAlign":null}}]}""",
            )

        assertEquals(expected, TiptapCodec.canonicalize("{}"))
        assertEquals(expected, TiptapCodec.canonicalize("""{"type":"doc"}"""))
        assertEquals(expected, TiptapCodec.canonicalize("""{"type":"doc","content":[]}"""))
        assertEquals(expected, TiptapCodec.encode(TiptapDocument.blank()))
        assertEquals(TiptapDocument.blank(), TiptapCodec.decode("{}"))
    }

    @Test
    fun canonicalEncodingFillsDefaultsSortsMarksAndMergesAdjacentText() {
        val input =
            """
            {
              "type": "doc",
              "content": [{
                "type": "paragraph",
                "attrs": {"blockId": "p1"},
                "content": [
                  {"type": "text", "text": "Hello ", "marks": [{"type": "italic"}, {"type": "bold"}]},
                  {"type": "text", "text": "world", "marks": [{"type": "bold"}, {"type": "italic"}]},
                  {"type": "text", "text": " ", "marks": [{"type": "link", "attrs": {"href": "https://example.com/"}}]},
                  {"type": "text", "text": "code", "marks": [{"type": "code"}]},
                  {"type": "text", "text": "hl", "marks": [{"type": "highlight"}]},
                  {"type": "text", "text": "sub", "marks": [{"type": "superscript"}, {"type": "subscript"}]}
                ]
              }]
            }
            """.trimIndent()
        val expected =
            objectJson(
                """
                {
                  "type": "doc",
                  "content": [{
                    "type": "paragraph",
                    "attrs": {"blockId": "p1", "textAlign": null},
                    "content": [
                      {
                        "type": "text",
                        "marks": [{"type": "bold"}, {"type": "italic"}],
                        "text": "Hello world"
                      },
                      {
                        "type": "text",
                        "marks": [{
                          "type": "link",
                          "attrs": {
                            "href": "https://example.com/",
                            "target": "_blank",
                            "rel": "noopener noreferrer nofollow",
                            "class": null,
                            "title": null
                          }
                        }],
                        "text": " "
                      },
                      {
                        "type": "text",
                        "marks": [{"type": "code"}],
                        "text": "code"
                      },
                      {
                        "type": "text",
                        "marks": [{"type": "highlight", "attrs": {"color": null}}],
                        "text": "hl"
                      },
                      {
                        "type": "text",
                        "marks": [{"type": "superscript"}, {"type": "subscript"}],
                        "text": "sub"
                      }
                    ]
                  }]
                }
                """.trimIndent(),
            )

        val canonical = TiptapCodec.canonicalize(input)
        assertEquals(expected, canonical)
        assertEquals(canonical, TiptapCodec.canonicalize(canonical))
    }

    @Test
    fun allSchemaNodesAndMarksRoundTrip() {
        val document =
            TiptapDocument(
                listOf(
                    TiptapHeading(
                        blockId = "h1",
                        textAlign = TiptapTextAlign.CENTER,
                        level = 2,
                        content = listOf(TiptapText("Title")),
                    ),
                    TiptapParagraph(
                        blockId = "p1",
                        textAlign = TiptapTextAlign.JUSTIFY,
                        content =
                            listOf(
                                TiptapText("bold ", listOf(TiptapMark.Bold, TiptapMark.Italic)),
                                TiptapHardBreak(listOf(TiptapMark.Bold)),
                                TiptapText("link", listOf(TiptapMark.Link("https://example.com/"))),
                                TiptapText("mark", listOf(TiptapMark.Highlight("#ffcc00"))),
                                TiptapText("strike", listOf(TiptapMark.Strike)),
                                TiptapText("under", listOf(TiptapMark.Underline)),
                                TiptapText("sup", listOf(TiptapMark.Superscript)),
                                TiptapText("sub", listOf(TiptapMark.Subscript)),
                            ),
                    ),
                    TiptapBlockquote(
                        blockId = "q1",
                        content =
                            listOf(
                                TiptapParagraph(content = listOf(TiptapText("quote"))),
                                TiptapBulletList(
                                    blockId = "bl",
                                    items =
                                        listOf(
                                            TiptapListItem(
                                                listOf(TiptapParagraph(content = listOf(TiptapText("bullet")))),
                                            ),
                                        ),
                                ),
                                TiptapOrderedList(
                                    blockId = "ol",
                                    start = 3,
                                    type = "lower-alpha",
                                    items =
                                        listOf(
                                            TiptapListItem(
                                                listOf(TiptapParagraph(content = listOf(TiptapText("ordered")))),
                                            ),
                                        ),
                                ),
                                TiptapTaskList(
                                    blockId = "tl",
                                    items =
                                        listOf(
                                            TiptapTaskItem(
                                                checked = true,
                                                content =
                                                    listOf(
                                                        TiptapParagraph(content = listOf(TiptapText("task"))),
                                                        TiptapTaskList(
                                                            blockId = "nested",
                                                            items =
                                                                listOf(
                                                                    TiptapTaskItem(
                                                                        checked = false,
                                                                        content =
                                                                            listOf(
                                                                                TiptapParagraph(
                                                                                    content = listOf(TiptapText("nested")),
                                                                                ),
                                                                            ),
                                                                    ),
                                                                ),
                                                        ),
                                                    ),
                                            ),
                                        ),
                                ),
                                TiptapCodeBlock(blockId = "cb", language = "kotlin", text = "fun main() {}"),
                                TiptapImage(
                                    blockId = "img",
                                    src = "data:image/png;base64,AAAA",
                                    alt = "alt",
                                    title = "title",
                                    width = JsonPrimitive(100),
                                    height = JsonPrimitive("50"),
                                ),
                                TiptapHorizontalRule(blockId = "hr"),
                            ),
                    ),
                ),
            )

        val encoded = TiptapCodec.encode(document)
        assertEquals(document, TiptapCodec.decode(encoded))
        assertEquals(encoded, TiptapCodec.encode(TiptapCodec.decode(encoded)))
        assertEquals(
            encoded,
            TiptapCodec.canonicalize(TiptapCodec.encodeToString(document)),
        )

        val quoteAttrs =
            encoded
                .getValue("content")
                .jsonArray[2]
                .jsonObject
                .getValue("attrs")
                .jsonObject
        assertEquals("q1", (quoteAttrs.getValue("blockId") as JsonPrimitive).content)

        val orderedAttrs =
            encoded
                .getValue("content")
                .jsonArray[2]
                .jsonObject
                .getValue("content")
                .jsonArray[2]
                .jsonObject
                .getValue("attrs")
                .jsonObject
        assertEquals(JsonPrimitive(3), orderedAttrs["start"])
        assertEquals(JsonPrimitive("lower-alpha"), orderedAttrs["type"])

        val imageContent =
            encoded
                .getValue("content")
                .jsonArray[2]
                .jsonObject
                .getValue("content")
                .jsonArray[5]
                .jsonObject
        val imageAttrs = imageContent.getValue("attrs").jsonObject
        assertEquals(JsonPrimitive(100), imageAttrs["width"])
        assertEquals(JsonPrimitive("50"), imageAttrs["height"])
        assertEquals(JsonPrimitive("title"), imageAttrs["title"])
    }

    @Test
    fun codeBlockTextNodesAndEmptyContentAreCanonicalized() {
        val input =
            objectJson(
                """
                {"type":"doc","content":[
                  {"type":"codeBlock","attrs":{"language":"js"},"content":[
                    {"type":"text","text":"const "},
                    {"type":"text","text":"x = 1"}
                  ]},
                  {"type":"paragraph","content":[]},
                  {"type":"image","attrs":{"src":"https://example.com/a.png"},"content":[]},
                  {"type":"horizontalRule","content":[]}
                ]}
                """.trimIndent(),
            )
        val expected =
            objectJson(
                """
                {"type":"doc","content":[
                  {"type":"codeBlock","attrs":{"blockId":null,"language":"js"},"content":[
                    {"type":"text","text":"const x = 1"}
                  ]},
                  {"type":"paragraph","attrs":{"blockId":null,"textAlign":null}},
                  {"type":"image","attrs":{
                    "blockId":null,
                    "src":"https://example.com/a.png",
                    "alt":null,
                    "title":null,
                    "width":null,
                    "height":null
                  }},
                  {"type":"horizontalRule","attrs":{"blockId":null}}
                ]}
                """.trimIndent(),
            )

        assertEquals(expected, TiptapCodec.canonicalize(input))
        assertEquals(
            objectJson(
                """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":null,"textAlign":null}}]}""",
            ),
            TiptapCodec.canonicalize(
                """{"type":"doc","attrs":{},"content":[{"type":"paragraph"}]}""",
            ),
        )
    }

    @Test
    fun hardBreakMarksArePreserved() {
        val input =
            """
            {"type":"doc","content":[{"type":"paragraph","content":[
              {"type":"text","text":"a"},
              {"type":"hardBreak","marks":[{"type":"bold"},{"type":"link","attrs":{"href":"https://example.com/"}}]}
            ]}]}
            """.trimIndent()
        val canonical = TiptapCodec.canonicalize(input)
        val breakNode =
            canonical
                .getValue("content")
                .jsonArray[0]
                .jsonObject
                .getValue("content")
                .jsonArray[1]
                .jsonObject
        assertEquals("hardBreak", (breakNode.getValue("type") as JsonPrimitive).content)
        assertEquals(
            listOf("link", "bold"),
            breakNode.getValue("marks").jsonArray.map { (it.jsonObject.getValue("type") as JsonPrimitive).content },
        )
    }

    @Test
    fun safeLinksAreAcceptedAndDangerousSchemesAreRejected() {
        val allowed =
            listOf(
                "https://example.com/",
                "http://example.com/path",
                "HTTPS://EXAMPLE.COM",
                "mailto:alice@example.com",
                "tel:+123456789",
                "posts/1",
                "//example.com/path",
            )
        for (href in allowed) {
            TiptapCodec.decode(linkDocument(href))
        }

        val rejected =
            listOf(
                "javascript:alert(1)",
                " JavaScript:alert(1)",
                "java\nscript:alert(1)",
                "data:text/html;base64,AAAA",
                "vbscript:msgbox(1)",
                "file:///etc/passwd",
                "blob:https://example.com/id",
                "ftp://example.com/file",
            )
        for (href in rejected) {
            assertInvalid(linkDocument(href))
        }
    }

    @Test
    fun safeImageSourcesAreAcceptedAndDangerousSchemesAreRejected() {
        val allowed =
            listOf(
                "https://example.com/a.png",
                "http://example.com/a.png",
                "uploads/a.png",
                "data:image/png;base64,AAAA",
                "DATA:IMAGE/JPG;base64,AAAA",
                "data:image/webp;base64,abcd+/=",
                "data:image/avif;base64,AAAA",
            )
        for (src in allowed) {
            TiptapCodec.decode(imageDocument(src))
        }

        val rejected =
            listOf(
                "javascript:alert(1)",
                "data:image/svg+xml;base64,AAAA",
                "data:text/html;base64,AAAA",
                "data:image/png;base64,",
                "file:///a.png",
                "blob:https://example.com/a",
                "ftp://example.com/a.png",
            )
        for (src in rejected) {
            assertInvalid(imageDocument(src))
        }
    }

    @Test
    fun unknownFieldsAndInvalidAttributeShapesAreRejected() {
        assertInvalid("[]")
        assertInvalid("null")
        assertInvalid("""{"type":"paragraph"}""")
        assertInvalid("""{"type":"doc","attrs":{},"content":[]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"unknownNode"}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","futureField":1}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","attrs":{"futureBlockId":"x"}}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","attrs":null}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","attrs":[]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","text":"x"}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","marks":[{"type":"bold"}]}]}""")
        assertInvalid("""{"type":"doc","marks":[{"type":"bold"}],"content":[{"type":"paragraph"}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","attrs":{"x":1}}]}]}""")
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","marks":[{"type":"bold","attrs":{"x":1}}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","marks":[{"type":"unknownMark"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","marks":[{"type":"bold"},{"type":"bold"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","marks":[{"type":"code"},{"type":"bold"}]}]}]}""",
        )
        assertInvalid("""{"type":"doc","content":[{"type":"heading","attrs":{"level":7},"content":[{"type":"text","text":"h"}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"heading","attrs":{"level":"2"},"content":[{"type":"text","text":"h"}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"heading","attrs":{"level":null},"content":[{"type":"text","text":"h"}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","attrs":{"textAlign":"middle"}}]}""")
        assertInvalid(
            """{"type":"doc","content":[{"type":"taskList","content":[{"type":"taskItem","attrs":{"checked":null},"content":[{"type":"paragraph"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"taskList","content":[{"type":"taskItem","attrs":{"checked":"yes"},"content":[{"type":"paragraph"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"orderedList","attrs":{"start":"2"},"content":[{"type":"listItem","content":[{"type":"paragraph"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"orderedList","attrs":{"start":null},"content":[{"type":"listItem","content":[{"type":"paragraph"}]}]}]}""",
        )
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":""}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","content":[]}]}]}""")
    }

    @Test
    fun invalidContentNestingIsRejected() {
        assertInvalid("""{"type":"doc","content":[{"type":"text","text":"x"}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"hardBreak"}]}""")
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"image","attrs":{"src":"https://example.com/a.png"}}]}]}""",
        )
        assertInvalid("""{"type":"doc","content":[{"type":"paragraph","content":[{"type":"paragraph"}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"blockquote","content":[]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"blockquote","content":[{"type":"text","text":"x"}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"bulletList","content":[]}]}""")
        assertInvalid(
            """{"type":"doc","content":[{"type":"bulletList","content":[{"type":"taskItem","attrs":{"checked":false},"content":[{"type":"paragraph"}]}]}]}""",
        )
        assertInvalid("""{"type":"doc","content":[{"type":"taskList","content":[{"type":"listItem","content":[{"type":"paragraph"}]}]}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"bulletList","content":[{"type":"listItem","content":[]}]}]}""")
        assertInvalid(
            """{"type":"doc","content":[{"type":"bulletList","content":[{"type":"listItem","content":[{"type":"heading","content":[{"type":"text","text":"h"}]}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"taskList","content":[{"type":"taskItem","content":[{"type":"heading","content":[{"type":"text","text":"h"}]}]}]}]}""",
        )
        assertInvalid("""{"type":"doc","content":[{"type":"codeBlock","content":[{"type":"hardBreak"}]}]}""")
        assertInvalid(
            """{"type":"doc","content":[{"type":"codeBlock","content":[{"type":"text","text":"x","marks":[{"type":"bold"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","marks":[{"type":"link"}]}]}]}""",
        )
        assertInvalid(
            """{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"x","marks":[{"type":"link","attrs":{"href":"javascript:alert(1)"}}]}]}]}""",
        )
        assertInvalid("""{"type":"doc","content":[{"type":"image","attrs":{"src":"data:image/svg+xml;base64,AAAA"}}]}""")
        assertInvalid("""{"type":"doc","content":[{"type":"image"}]}""")
    }
}
