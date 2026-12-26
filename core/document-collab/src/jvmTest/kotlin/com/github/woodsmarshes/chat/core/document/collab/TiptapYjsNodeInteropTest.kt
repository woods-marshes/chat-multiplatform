package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YTextDelta
import com.github.woodsmarshes.chat.core.yjs.applyUpdate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TiptapYjsNodeInteropTest {
    private fun collabServerDir(): File? {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, "collab-server")
            if (File(candidate, "node_modules/@hocuspocus/transformer").isDirectory) return candidate
            directory = directory.parentFile
        }
        return null
    }

    private fun runOracle(
        collabServer: File,
        mode: String,
        input: ByteArray? = null,
    ): kotlinx.serialization.json.JsonObject {
        val template =
            javaClass.getResourceAsStream("/tiptap-oracle.mjs.template")
                ?: error("tiptap-oracle.mjs.template missing")
        val script = File.createTempFile(".tiptap-oracle-", ".mjs", collabServer)
        try {
            template.use { stream -> script.outputStream().use(stream::copyTo) }
            val command = mutableListOf("node", script.absolutePath, mode)
            if (input != null) command += Base64.getEncoder().encodeToString(input)
            val process =
                ProcessBuilder(command).directory(collabServer).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            assertTrue(process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS), "node oracle timed out")
            check(process.exitValue() == 0) { "node oracle failed: $output" }
            return Json.parseToJsonElement(output).jsonObject
        } finally {
            script.delete()
        }
    }

    private fun sampleDocument(): TiptapDocument =
        TiptapDocument(
            listOf(
                TiptapHeading(
                    blockId = "11111111-1111-4111-8111-111111111111",
                    level = 2,
                    textAlign = TiptapTextAlign.CENTER,
                    content =
                        listOf(
                            TiptapText("Title "),
                            TiptapText(
                                "link",
                                listOf(
                                    TiptapMark.Link(href = "https://example.com"),
                                    TiptapMark.Bold,
                                ),
                            ),
                        ),
                ),
                TiptapParagraph(
                    blockId = "22222222-2222-4222-8222-222222222222",
                    content =
                        listOf(
                            TiptapText("hello"),
                            TiptapHardBreak(),
                            TiptapText("world", listOf(TiptapMark.Code)),
                            TiptapText(
                                " hi",
                                listOf(TiptapMark.Underline, TiptapMark.Highlight("#ffcc00")),
                            ),
                        ),
                ),
                TiptapTaskList(
                    blockId = "33333333-3333-4333-8333-333333333333",
                    items =
                        listOf(
                            TiptapTaskItem(
                                checked = true,
                                content =
                                    listOf(
                                        TiptapParagraph(
                                            content = listOf(TiptapText("done")),
                                        ),
                                    ),
                            ),
                        ),
                ),
                TiptapCodeBlock(
                    blockId = "44444444-4444-4444-8444-444444444444",
                    language = "kotlin",
                    text = "fun main() {\n  println()\n}",
                ),
                com.github.woodsmarshes.chat.core.document.TiptapImage(
                    blockId = "55555555-5555-4555-8555-555555555555",
                    src = "https://example.com/a.png",
                    alt = "pic",
                    height = kotlinx.serialization.json.JsonPrimitive("120"),
                ),
                com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule(
                    blockId = "66666666-6666-4666-8666-666666666666",
                ),
            ),
        )

    @Test
    fun kotlinWrittenDocumentIsAcceptedByHocuspocusTransformerAndCanonicalBody() {
        val collabServer = collabServerDir()
        if (collabServer == null) {
            println("SKIPPED: collab-server dependencies not available")
            return
        }
        val doc = YDoc(clientId = 51_001L)
        TiptapYjsCodec.writeDocument(doc, sampleDocument())
        val metadata = TiptapYjsMetadata(doc)
        metadata.title = "Shared title"
        val update = doc.encodeStateAsUpdate()
        val result = runOracle(collabServer, "kotlin-to-js", update)
        val canonical = (result["json"] as? kotlinx.serialization.json.JsonObject) ?: error("missing json: $result")
        val blocks = (canonical["content"] as kotlinx.serialization.json.JsonArray)
        assertEquals(6, blocks.size)
        assertTrue((result["metadata"]?.toString() ?: "").contains("Shared title"))
    }

    @Test
    fun javascriptTiptapDocumentProjectsIntoSameKotlinDocument() {
        val collabServer = collabServerDir()
        if (collabServer == null) {
            println("SKIPPED: collab-server dependencies not available")
            return
        }
        val result = runOracle(collabServer, "js-to-kotlin")
        val update = Base64.getDecoder().decode(result.getValue("update").jsonPrimitive.content)
        val doc = YDoc(clientId = 51_002L)
        applyUpdate(doc, update, "remote")
        val read = TiptapYjsCodec.readDocument(doc)
        val expected =
            TiptapDocument(
                listOf(
                    TiptapHeading(
                        blockId = "11111111-1111-4111-8111-111111111111",
                        level = 2,
                        textAlign = TiptapTextAlign.CENTER,
                        content =
                            listOf(
                                TiptapText("Title "),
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
                        blockId = "22222222-2222-4222-8222-222222222222",
                        content =
                            listOf(
                                TiptapText("hello"),
                                TiptapHardBreak(),
                                TiptapText("world", listOf(TiptapMark.Code)),
                                TiptapText(
                                    " hi",
                                    listOf(TiptapMark.Underline, TiptapMark.Highlight("#ffcc00")),
                                ),
                            ),
                    ),
                    TiptapTaskList(
                        blockId = "33333333-3333-4333-8333-333333333333",
                        items =
                            listOf(
                                TiptapTaskItem(
                                    checked = true,
                                    content =
                                        listOf(
                                            TiptapParagraph(
                                                content = listOf(TiptapText("done")),
                                            ),
                                        ),
                                ),
                            ),
                    ),
                    TiptapCodeBlock(
                        blockId = "44444444-4444-4444-8444-444444444444",
                        language = "kotlin",
                        text = "fun main() {\n  println()\n}",
                    ),
                    com.github.woodsmarshes.chat.core.document.TiptapImage(
                        blockId = "55555555-5555-4555-8555-555555555555",
                        src = "https://example.com/a.png",
                        alt = "pic",
                        height = kotlinx.serialization.json.JsonPrimitive("120"),
                    ),
                    com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule(
                        blockId = "66666666-6666-4666-8666-666666666666",
                    ),
                ),
            )
        // The JS document's task list paragraph has no blockId; engine assignment is separate from
        // pure codec decoding, so compare the canonical fields that the transformer preserves.
        assertEquals(expected.blocks[0], read.blocks[0])
        assertEquals(expected.blocks[1], read.blocks[1])
        assertEquals(
            (expected.blocks[2] as TiptapTaskList).items.single().checked,
            (read.blocks[2] as TiptapTaskList).items.single().checked,
        )
        assertEquals(expected.blocks[3], read.blocks[3])
        assertEquals(expected.blocks[4], read.blocks[4])
        assertEquals(expected.blocks[5], read.blocks[5])
        assertEquals("Shared title", TiptapYjsMetadata(doc).title)
    }
}
