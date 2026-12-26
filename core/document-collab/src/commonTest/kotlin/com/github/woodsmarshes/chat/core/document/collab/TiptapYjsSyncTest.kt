package com.github.woodsmarshes.chat.core.document.collab

import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorConfig
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.deleteBackward
import com.github.woodsmarshes.chat.core.document.editor.deleteSelection
import com.github.woodsmarshes.chat.core.document.editor.insertHardBreak
import com.github.woodsmarshes.chat.core.document.editor.insertLineBreak
import com.github.woodsmarshes.chat.core.document.editor.insertText
import com.github.woodsmarshes.chat.core.document.editor.setHeading
import com.github.woodsmarshes.chat.core.document.editor.setParagraph
import com.github.woodsmarshes.chat.core.document.editor.toggleBlockquote
import com.github.woodsmarshes.chat.core.document.editor.toggleBold
import com.github.woodsmarshes.chat.core.document.editor.toggleBulletList
import com.github.woodsmarshes.chat.core.document.editor.toggleTaskItemCheckedAt
import com.github.woodsmarshes.chat.core.document.editor.toggleTaskList
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YXmlElementType
import com.github.woodsmarshes.chat.core.yjs.YXmlTextType
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TiptapYjsSyncTest {
    private fun engineWithBlockIds(document: TiptapDocument): TiptapEditorState {
        val counter = intArrayOf(0)
        val config =
            TiptapEditorConfig(
                blockIdGenerator = {
                    counter[0]++
                    "00000000-0000-4000-8000-${counter[0].toString().padStart(12, '0')}"
                },
            )
        return TiptapEditorState(document, config)
    }

    private fun paragraph(
        id: String,
        text: String,
        marks: List<TiptapMark> = emptyList(),
        align: TiptapTextAlign? = null,
    ): TiptapParagraph =
        TiptapParagraph(
            blockId = id,
            textAlign = align,
            content = if (text.isEmpty()) emptyList() else listOf(TiptapText(text, marks)),
        )

    private fun sycAndEngine(
        document: TiptapDocument,
        clientId: Long,
    ): Pair<TiptapYjsSync, TiptapEditorState> {
        val engine = engineWithBlockIds(document)
        val sync = TiptapYjsSync(YDoc(clientId = clientId), TiptapCollabOrigins.LOCAL)
        sync.writeLocalDocument(engine.tiptapDocument)
        assertEquals(engine.tiptapDocument, sync.readDocument())
        return sync to engine
    }

    private fun TiptapEditorState.captureApply(
        sync: TiptapYjsSync,
        block: TiptapEditorState.() -> Unit,
    ) {
        val before = tiptapDocument
        block()
        val after = tiptapDocument
        assertTrue(sync.applyLocalChange(before, after), "Expected a local document change")
        assertEquals(after, sync.readDocument(), "Yjs projection must match the engine document")
    }

    @Test
    fun incrementalTextAndMarkChangesPreserveDocument() {
        val initial =
            TiptapDocument(
                listOf(
                    paragraph("p1", "Hello"),
                    paragraph("p2", "World"),
                ),
            )
        val (sync, engine) = sycAndEngine(initial, 501L)
        engine.setSelection(EditorSelection(5, 5))
        engine.captureApply(sync) { insertText(" there") }
        assertEquals("Hello there", (sync.readDocument().blocks[0] as TiptapParagraph).content.first().let { (it as TiptapText).text })

        engine.setSelection(EditorSelection(6, 11))
        engine.captureApply(sync) { toggleBold() }
        val boldParagraph = sync.readDocument().blocks[0] as TiptapParagraph
        assertTrue(
            boldParagraph.content.filterIsInstance<TiptapText>().any { it.text == "there" && it.marks == listOf(TiptapMark.Bold) },
            "Expected bold mark on there: $boldParagraph",
        )

        engine.setSelection(EditorSelection(6, 11))
        engine.captureApply(sync) { toggleBold() }
        val plainParagraph = sync.readDocument().blocks[0] as TiptapParagraph
        assertEquals(listOf(TiptapText("Hello there")), plainParagraph.content)
    }

    @Test
    fun splitMergeAndDeleteBlocks() {
        val initial =
            TiptapDocument(
                listOf(
                    paragraph("p1", "Hello"),
                    paragraph("p2", "World"),
                ),
            )
        val (sync, engine) = sycAndEngine(initial, 502L)
        engine.setSelection(EditorSelection(2, 2))
        engine.captureApply(sync) { insertLineBreak() }
        assertEquals(3, sync.readDocument().blocks.size)
        assertEquals("He", ((sync.readDocument().blocks[0] as TiptapParagraph).content.single() as TiptapText).text)

        val secondLineStart = engine.document.lines[1].start
        engine.setSelection(EditorSelection(secondLineStart, secondLineStart))
        engine.captureApply(sync) { deleteBackward() }
        assertEquals(2, sync.readDocument().blocks.size)
        assertEquals("Hello", ((sync.readDocument().blocks[0] as TiptapParagraph).content.first() as TiptapText).text)

        engine.setSelection(EditorSelection(0, engine.length))
        engine.captureApply(sync) { deleteSelection() }
        assertEquals(1, sync.readDocument().blocks.size)
        assertEquals(1, sync.ydoc.getXmlFragment(TiptapYjsNames.FRAGMENT).length)
    }

    @Test
    fun headingQuoteAndListConversions() {
        val initial =
            TiptapDocument(
                listOf(
                    paragraph("p1", "Item one"),
                    paragraph("p2", "Item two"),
                ),
            )
        val (sync, engine) = sycAndEngine(initial, 503L)

        engine.setSelection(EditorSelection(0, 0))
        engine.captureApply(sync) { setHeading(2) }
        assertEquals("heading", (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).nodeName)
        engine.captureApply(sync) { setParagraph() }
        assertEquals("paragraph", (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).nodeName)

        engine.captureApply(sync) { toggleBlockquote() }
        assertEquals("blockquote", (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).nodeName)
        engine.captureApply(sync) { toggleBlockquote() }
        assertEquals("paragraph", (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).nodeName)

        engine.setSelection(EditorSelection(0, engine.length))
        engine.captureApply(sync) { toggleBulletList() }
        val bulletList = sync.readDocument().blocks.single()
        assertTrue(bulletList is TiptapBulletList && bulletList.items.size == 2)
        assertEquals("bulletList", (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).nodeName)

        engine.captureApply(sync) { toggleTaskList() }
        assertEquals("taskList", (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).nodeName)
        val taskListElement = sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType
        assertEquals(2, taskListElement.length)

        engine.captureApply(sync) { toggleTaskItemCheckedAt(0) }
        val checkedElement = (sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType).get(0) as YXmlElementType
        assertEquals(true, checkedElement.getAttr("checked"))
    }

    @Test
    fun hardBreaksAndCodeBlocksStayIncremental() {
        val initial =
            TiptapDocument(
                listOf(
                    paragraph("p1", "ab"),
                    TiptapCodeBlock(blockId = "code", language = "kotlin", text = "fun main() {}"),
                ),
            )
        val (sync, engine) = sycAndEngine(initial, 504L)
        engine.setSelection(EditorSelection(1, 1))
        engine.captureApply(sync) { insertHardBreak() }
        val paragraphElement = sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType
        assertTrue(paragraphElement.toArray().any { it is YXmlElementType && it.nodeName == "hardBreak" })

        engine.setSelection(EditorSelection(1, 2))
        engine.captureApply(sync) { deleteSelection() }
        val mergedElement = sync.ydoc.getXmlFragment("default").get(0) as YXmlElementType
        assertTrue(mergedElement.toArray().none { it is YXmlElementType })
        assertEquals(
            "ab",
            ((TiptapYjsCodec.readDocument(sync.ydoc).blocks[0]) as TiptapParagraph).content.single().let { (it as TiptapText).text },
        )

        val codeStart = engine.document.lines[1].start + engine.document.lines[1].length
        engine.setSelection(EditorSelection(codeStart, codeStart))
        engine.captureApply(sync) { insertText("\nprintln()") }
        val codeElement = sync.ydoc.getXmlFragment("default").get(1) as YXmlElementType
        val textNode = codeElement.get(0) as YXmlTextType
        assertEquals("fun main() {}\nprintln()", textNode.toDelta().ops.joinToString("") { it.insert as? String ?: "" })
    }

    @Test
    fun attributeUpdatesOnAtomicAndTextBlocks() {
        val initial =
            TiptapDocument(
                listOf(
                    paragraph("p1", "Hello", align = TiptapTextAlign.LEFT),
                    TiptapImage(blockId = "img", src = "https://example.com/a.png", alt = "old"),
                    TiptapHorizontalRule(blockId = "hr"),
                    TiptapCodeBlock(blockId = "code", language = "kotlin", text = "val x = 1"),
                ),
            )
        val (sync, _) = sycAndEngine(initial, 505L)
        val changed =
            TiptapDocument(
                listOf(
                    paragraph("p1", "Hello", align = TiptapTextAlign.CENTER),
                    TiptapImage(
                        blockId = "img",
                        src = "https://example.com/b.png",
                        alt = "new",
                        width = JsonPrimitive(640),
                    ),
                    TiptapHorizontalRule(blockId = "hr"),
                    TiptapCodeBlock(blockId = "code", language = "python", text = "print(1)"),
                ),
            )
        assertTrue(sync.applyLocalChange(initial, changed))
        assertEquals(changed, sync.readDocument())
        val fragment = sync.ydoc.getXmlFragment("default")
        val image = fragment.get(1) as YXmlElementType
        assertEquals("https://example.com/b.png", image.getAttr("src"))
        assertEquals(640L, image.getAttr("width"))
        assertEquals("new", image.getAttr("alt"))
    }

    @Test
    fun concurrentLocalEditsConvergeWithoutLosingText() {
        val base =
            TiptapDocument(
                listOf(
                    paragraph("p1", "Hello"),
                    paragraph("p2", "World"),
                ),
            )
        val engineA = engineWithBlockIds(base)
        val syncA = TiptapYjsSync(YDoc(clientId = 601L), TiptapCollabOrigins.LOCAL)
        syncA.writeLocalDocument(engineA.tiptapDocument)

        val syncB = TiptapYjsSync(YDoc(clientId = 602L), TiptapCollabOrigins.LOCAL)
        syncB.applyRemoteUpdate(syncA.ydoc.encodeStateAsUpdate())
        val engineB = engineWithBlockIds(syncB.readDocument())

        val updatesA = mutableListOf<ByteArray>()
        syncA.ydoc.onUpdate { update, origin, _, _ ->
            if (origin === syncA.localOrigin) updatesA += update
        }
        val updatesB = mutableListOf<ByteArray>()
        syncB.ydoc.onUpdate { update, origin, _, _ ->
            if (origin === syncB.localOrigin) updatesB += update
        }

        engineA.setSelection(EditorSelection(5, 5))
        engineA.captureApply(syncA) { insertText(" A") }
        engineB.setSelection(EditorSelection(5, 5))
        engineB.captureApply(syncB) { insertText(" B") }

        val updateA = updatesA.single()
        val updateB = updatesB.single()
        syncA.applyRemoteUpdate(updateB)
        syncB.applyRemoteUpdate(updateA)

        val projectedA = syncA.readDocument()
        val projectedB = syncB.readDocument()
        assertEquals(projectedA, projectedB)
        val text = ((projectedA.blocks[0] as TiptapParagraph).content.single() as TiptapText).text
        assertTrue(text.contains("A") && text.contains("B") && text.contains("Hello"), "Merged text was '$text'")
        assertEquals("World", ((projectedA.blocks[1] as TiptapParagraph).content.single() as TiptapText).text)
    }

    @Test
    fun remoteListenerFiresForRemoteUpdatesOnly() {
        val engine = engineWithBlockIds(TiptapDocument(listOf(paragraph("p1", "Remote"))))
        val sync = TiptapYjsSync(YDoc(clientId = 701L), TiptapCollabOrigins.LOCAL)
        sync.writeLocalDocument(engine.tiptapDocument)
        val remoteProjects = mutableListOf<TiptapDocument>()
        sync.addRemoteDocumentListener { remoteProjects += it }

        val other = YDoc(clientId = 702L)
        other.getXmlFragment("default").push(
            other.createXmlElement("paragraph").also { element ->
                element.setAttr("blockId", "p1")
                val text = other.createXmlText()
                text.insert(0, "Changed")
                element.push(text)
            },
        )
        val update = other.encodeStateAsUpdate()
        sync.applyRemoteUpdate(update)
        assertEquals(1, remoteProjects.size)
        assertTrue(
            remoteProjects
                .single()
                .blocks
                .filterIsInstance<TiptapParagraph>()
                .flatMap { it.content }
                .filterIsInstance<TiptapText>()
                .any { it.text == "Changed" },
            "Expected remote paragraph in projection: ${remoteProjects.single()}",
        )

        sync.writeLocalDocument(TiptapDocument(listOf(paragraph("p1", "Local only"))))
        assertEquals(1, remoteProjects.size, "Local updates must not trigger remote listeners")
    }

    @Test
    fun updateBytesAreStandardYjsAndRoundTrip() {
        val first = YDoc(clientId = 801L)
        TiptapYjsCodec.writeDocument(
            first,
            TiptapDocument(listOf(paragraph("p1", "Hello"))),
        )
        val update = first.encodeStateAsUpdate()
        val second = YDoc(clientId = 802L)
        second.applyUpdate(update)
        assertContentEquals(
            first.encodeStateAsUpdate(),
            second.encodeStateAsUpdate(),
        )
        assertEquals(TiptapYjsCodec.readDocument(first), TiptapYjsCodec.readDocument(second))
    }

    @Test
    fun deferredRemoteUpdatesKeepPreviewLocalPatchOnItsBaseline() {
        val initialEngine =
            engineWithBlockIds(
                TiptapDocument(
                    listOf(
                        paragraph("p1", "Hello"),
                        paragraph("p2", "World"),
                    ),
                ),
            )
        val initial = initialEngine.tiptapDocument
        val base = TiptapYjsSync(YDoc(clientId = 901L), TiptapCollabOrigins.LOCAL)
        base.writeLocalDocument(initial)
        val baseUpdate = base.ydoc.encodeStateAsUpdate()

        val local = TiptapYjsSync(YDoc(clientId = 902L), TiptapCollabOrigins.LOCAL)
        local.ydoc.applyUpdate(baseUpdate)
        val remote = TiptapYjsSync(YDoc(clientId = 903L), TiptapCollabOrigins.LOCAL)
        remote.ydoc.applyUpdate(baseUpdate)

        val remoteEdited =
            TiptapDocument(
                listOf(
                    paragraph("remote", "Remote first"),
                    paragraph("p1", "Hello"),
                    paragraph("p2", "World"),
                ),
            )
        assertTrue(remote.applyLocalChange(initial, remoteEdited))
        val remoteUpdate = remote.ydoc.encodeStateAsUpdate()

        local.setRemoteUpdatesDeferred(true)
        local.applyRemoteUpdate(remoteUpdate)
        assertEquals(initial, local.readDocument(), "remote update must stay queued during preview")

        val localEngine = engineWithBlockIds(initial)
        localEngine.setSelection(EditorSelection(5, 5))
        localEngine.insertText("!")
        val localEdited = localEngine.tiptapDocument
        assertTrue(local.applyLocalChange(initial, localEdited))
        assertEquals(localEdited, local.readDocument())

        local.setRemoteUpdatesDeferred(false)
        val merged = local.readDocument()
        assertEquals(listOf("remote", "p1", "p2"), merged.blocks.map { it.blockId })
        assertEquals(
            listOf("Remote first", "Hello!", "World"),
            merged.blocks.filterIsInstance<TiptapParagraph>().map { block ->
                block.content.filterIsInstance<TiptapText>().joinToString("") { it.text }
            },
        )
    }

    @Test
    fun hardBreakMarksRoundTripThroughIncrementalSync() {
        val initial =
            TiptapDocument(
                listOf(
                    TiptapParagraph(
                        blockId = "p",
                        content =
                            listOf(
                                TiptapText("ab", listOf(TiptapMark.Bold)),
                                TiptapText("cd"),
                            ),
                    ),
                ),
            )
        val (sync, engine) = sycAndEngine(initial, 506L)
        engine.setSelection(1, 1)
        engine.captureApply(sync) { insertHardBreak() }
        val inserted = sync.readDocument().blocks.single() as TiptapParagraph
        val insertedBreak = inserted.content.filterIsInstance<TiptapHardBreak>().single()
        assertEquals(listOf(TiptapMark.Bold), insertedBreak.marks)

        engine.setSelection(0, 2)
        engine.captureApply(sync) { toggleBold() }
        val formatted = sync.readDocument().blocks.single() as TiptapParagraph
        val formattedBreak = formatted.content.filterIsInstance<TiptapHardBreak>().single()
        assertEquals(emptyList(), formattedBreak.marks)
    }

    @Test
    fun concurrentListItemDeletesProjectToAValidDocument() {
        val initial =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        blockId = "list",
                        items =
                            listOf(
                                TiptapListItem(listOf(paragraph("a", "A"))),
                                TiptapListItem(listOf(paragraph("b", "B"))),
                            ),
                    ),
                ),
            )
        val base = TiptapYjsSync(YDoc(clientId = 911L), TiptapCollabOrigins.LOCAL)
        base.writeLocalDocument(initial)
        val baseUpdate = base.ydoc.encodeStateAsUpdate()

        val left = TiptapYjsSync(YDoc(clientId = 912L), TiptapCollabOrigins.LOCAL)
        left.ydoc.applyUpdate(baseUpdate)
        val right = TiptapYjsSync(YDoc(clientId = 913L), TiptapCollabOrigins.LOCAL)
        right.ydoc.applyUpdate(baseUpdate)

        val leftEdited =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        blockId = "list",
                        items = listOf(TiptapListItem(listOf(paragraph("b", "B")))),
                    ),
                ),
            )
        val rightEdited =
            TiptapDocument(
                listOf(
                    TiptapBulletList(
                        blockId = "list",
                        items = listOf(TiptapListItem(listOf(paragraph("a", "A")))),
                    ),
                ),
            )
        assertTrue(left.applyLocalChange(initial, leftEdited))
        assertTrue(right.applyLocalChange(initial, rightEdited))

        val projected = mutableListOf<TiptapDocument>()
        left.addRemoteDocumentListener { projected += it }
        left.applyRemoteUpdate(right.ydoc.encodeStateAsUpdate())
        right.applyRemoteUpdate(left.ydoc.encodeStateAsUpdate())

        assertEquals(TiptapDocument.blank(), left.readDocument())
        assertEquals(left.readDocument(), right.readDocument())
        assertEquals(listOf(TiptapDocument.blank()), projected)
    }
}
