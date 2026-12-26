package com.github.woodsmarshes.chat.core.yjs

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YjsCoreTest {
    private fun buildArticleDoc(): YDoc {
        val doc = YDoc(clientId = 12_345L)
        val xml = doc.getXmlFragment("default")
        val paragraph = doc.createXmlElement("paragraph")
        paragraph.setAttr("blockId", "block-1")
        val text = doc.createXmlText()
        text.insert(0, "Hello", mapOf("bold" to emptyMap<String, Any?>()))
        paragraph.push(text)
        xml.push(paragraph)
        doc.getMap("article-metadata").set("title", "Kotlin Title")
        return doc
    }

    @Test
    fun xmlMapAndTextRoundTripV1() {
        val writer = buildArticleDoc()
        val update = encodeStateAsUpdate(writer)

        val reader = YDoc(clientId = 54_321L)
        applyUpdate(reader, update)

        val xml = reader.getXmlFragment("default")
        assertEquals(1, xml.length)
        val paragraph = assertIs<YXmlElementType>(xml.get(0))
        assertEquals("paragraph", paragraph.nodeName)
        assertEquals("block-1", paragraph.getAttr("blockId"))
        assertEquals(1, paragraph.length)
        val text = assertIs<YXmlTextType>(paragraph.get(0))
        assertEquals("<bold>Hello</bold>", text.toString())
        assertEquals(
            listOf(mapOf("insert" to "Hello", "attributes" to mapOf("bold" to emptyMap<String, Any?>()))),
            text.toDelta().ops.map { op -> mapOf("insert" to op.insert, "attributes" to op.attributes) },
        )
        assertEquals(
            """<paragraph blockId="block-1"><bold>Hello</bold></paragraph>""",
            xml.toString(),
        )
        assertEquals("Kotlin Title", reader.getMap("article-metadata").get("title"))
        assertTrue(reader.getMap("article-metadata").keys().contains("title"))
    }

    @Test
    fun incrementalSyncAndStateVector() {
        val writer = buildArticleDoc()
        val reader = YDoc(clientId = 54_321L)
        applyUpdate(reader, encodeStateAsUpdate(writer))
        val writerVectorAfterFirstSync = encodeStateVector(writer)
        val readerVector = encodeStateVector(reader)
        assertContentEquals(writerVectorAfterFirstSync, readerVector)

        val paragraph = assertIs<YXmlElementType>(writer.getXmlFragment("default").get(0))
        val text = assertIs<YXmlTextType>(paragraph.get(0))
        text.insert(text.length, " world")
        writer.getMap("article-metadata").set("title", "Updated")
        writer.getArray("tags").push("yjs", "kmp")

        val diff = encodeStateAsUpdate(writer, readerVector)
        applyUpdate(reader, diff)
        val readerParagraph = assertIs<YXmlElementType>(reader.getXmlFragment("default").get(0))
        val readerText = assertIs<YXmlTextType>(readerParagraph.get(0))
        assertEquals("<bold>Hello</bold> world", readerText.toString())
        assertEquals("Hello world", readerText.toDelta().ops.joinToString("") { op -> op.insert as? String ?: "" })
        assertEquals("Updated", reader.getMap("article-metadata").get("title"))
        assertEquals(listOf("yjs", "kmp"), reader.getArray("tags").toList())

        // Re-applying the same update is idempotent.
        applyUpdate(reader, diff)
        assertEquals("<bold>Hello</bold> world", assertIs<YXmlTextType>(readerParagraph.get(0)).toString())
        assertEquals(1, reader.getXmlFragment("default").length)
    }

    @Test
    fun mergedAndConvertedUpdatesAreEquivalent() {
        val first = YDoc(clientId = 101L)
        first.getText("body").insert(0, "first")
        val update1 = encodeStateAsUpdate(first)

        val second = YDoc(clientId = 202L)
        second.getText("body").insert(0, "second")
        val update2 = encodeStateAsUpdate(second)

        val merged = mergeUpdates(listOf(update1, update2))
        val mergedReader = YDoc()
        applyUpdate(mergedReader, merged)
        assertEquals(11, mergedReader.getText("body").length)
        assertTrue(mergedReader.getText("body").toString().contains("first"))
        assertTrue(mergedReader.getText("body").toString().contains("second"))

        val v2 = encodeStateAsUpdateV2(first)
        val v2Reader = YDoc()
        applyUpdateV2(v2Reader, v2)
        assertEquals("first", v2Reader.getText("body").toString())
        assertContentEquals(update1, convertUpdateFormatV2ToV1(v2))
        assertContentEquals(v2, convertUpdateFormatV1ToV2(update1))

        val mergedV2 = mergeUpdatesV2(listOf(encodeStateAsUpdateV2(first), encodeStateAsUpdateV2(second)))
        val mergedV2Reader = YDoc()
        applyUpdateV2(mergedV2Reader, mergedV2)
        assertEquals(mergedReader.getText("body").toString(), mergedV2Reader.getText("body").toString())
    }

    @Test
    fun textFormattingDeleteAndMapArrayDelete() {
        val doc = YDoc(clientId = 303L)
        val text = doc.getText("body")
        text.insert(0, "hello world")
        text.format(0, 5, mapOf("bold" to true))
        assertEquals("hello world", text.toString())
        text.delete(5, 1)
        assertEquals("helloworld", text.toString())
        val delta = text.toDelta().ops
        assertEquals("hello", delta[0].insert)
        assertEquals(mapOf("bold" to true), delta[0].attributes)

        val map = doc.getMap("meta")
        map.set("a", 1L)
        map.set("b", listOf("x", 2L))
        assertEquals(1L, map.get("a"))
        assertEquals(listOf("x", 2L), map.get("b"))
        map.delete("a")
        assertNull(map.get("a"))

        val array = doc.getArray("items")
        array.push("one", "two", "three")
        array.delete(1)
        assertEquals(listOf("one", "three"), array.toList())

        val reader = YDoc()
        applyUpdate(reader, encodeStateAsUpdate(doc))
        assertEquals("helloworld", reader.getText("body").toString())
        assertNull(reader.getMap("meta").get("a"))
        assertEquals(listOf("one", "three"), reader.getArray("items").toList())
    }

    @Test
    fun nestedTypesAndDetachedTypesSurviveSync() {
        val doc = YDoc(clientId = 404L)
        val root = doc.getMap("root")
        val nestedMap = doc.createMap()
        nestedMap.set("answer", 42L)
        root.set("nested", nestedMap)

        val nestedArray = doc.createArray()
        nestedArray.push("a", 1L)
        root.set("list", nestedArray)

        val reader = YDoc()
        applyUpdate(reader, encodeStateAsUpdate(doc))
        val readNested = assertIs<YMap>(reader.getMap("root").get("nested"))
        assertEquals(42L, readNested.get("answer"))
        val readArray = assertIs<YArray>(reader.getMap("root").get("list"))
        assertEquals(listOf("a", 1L), readArray.toList())

        // Concurrent edits inside the same nested map converge.
        nestedMap.set("fromWriter", true)
        readNested.set("fromReader", true)
        applyUpdate(reader, encodeStateAsUpdate(doc, encodeStateVector(reader)))
        applyUpdate(doc, encodeStateAsUpdate(reader, encodeStateVector(doc)))
        assertEquals(true, nestedMap.get("fromWriter"))
        assertEquals(true, nestedMap.get("fromReader"))
    }

    @Test
    fun decodeRejectsMalformedUpdates() {
        assertFailsWith<YjsException> {
            applyUpdate(YDoc(), byteArrayOf(0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0xff.toByte()))
        }
        assertFailsWith<YjsException> {
            decodeSyncMessage(byteArrayOf(99))
        }
    }

    @Test
    fun awarenessRoundTripAndRemoval() {
        val doc = YDoc(clientId = 777L)
        val awareness = Awareness(doc)
        assertNotNull(awareness.getLocalState())
        awareness.setLocalStateField("user", YValue.from(mapOf("name" to "Alice")))
        awareness.setLocalStateField("cursor", YValue.from(mapOf("anchor" to 1L, "head" to 3L)))
        val update = awareness.encodeUpdate()
        val entries = decodeAwarenessUpdate(update)
        assertEquals(1, entries.size)
        assertEquals(777L, entries[0].clientId)
        assertEquals(2L, entries[0].clock)
        assertEquals("Alice", (entries[0].state?.get("user") as YValue.MapValue).value["name"]?.toAny())

        val remoteDoc = YDoc(clientId = 888L)
        val remoteAwareness = Awareness(remoteDoc)
        remoteAwareness.removeStates(listOf(888L), AwarenessOrigin.Local)
        applyAwarenessUpdate(remoteAwareness, update, AwarenessOrigin.Local)
        val remoteState = assertNotNull(remoteAwareness.getStates()[777L])
        assertEquals("Alice", (remoteState["user"] as YValue.MapValue).value["name"]?.toAny())

        // Removing a client encodes an explicit null state with the next clock.
        remoteAwareness.removeStates(listOf(777L), AwarenessOrigin.Local)
        assertNull(remoteAwareness.getStates()[777L])
        val removeUpdate = encodeAwarenessUpdate(remoteAwareness, listOf(777L))
        val decodedRemove = decodeAwarenessUpdate(removeUpdate).singleOrNull { it.clientId == 777L }
        assertNotNull(decodedRemove)
        assertEquals(2L, decodedRemove.clock)
        assertNull(decodedRemove.state)
        applyAwarenessUpdate(awareness, removeUpdate, AwarenessOrigin.Local)
        assertNotNull(awareness.getLocalState())
        assertEquals(3L, awareness.getMeta().getValue(777L).clock)

        awareness.close()
        remoteAwareness.close()
    }

    @Test
    fun syncAndHocuspocusProtocolMessages() {
        val local = buildArticleDoc()
        val remote = YDoc(clientId = 9_999L)

        val step1 = encodeSyncStep1(remote)
        val decodedStep1 = assertIs<SyncMessage.Step1>(decodeSyncMessage(step1))
        assertContentEquals(encodeStateVector(remote), decodedStep1.stateVector)

        val step2 = handleSyncMessage(local, step1)
        assertNotNull(step2)
        val decodedStep2 = assertIs<SyncMessage.Step2>(decodeSyncMessage(step2))
        assertNull(handleSyncMessage(remote, step2))
        assertEquals(
            """<paragraph blockId="block-1"><bold>Hello</bold></paragraph>""",
            remote.getXmlFragment("default").toString(),
        )

        remote.getText("body").insert(0, "update")
        val updateMessage = encodeSyncUpdate(encodeStateAsUpdate(remote, encodeStateVector(local)))
        assertNull(handleSyncMessage(local, updateMessage))
        assertEquals("update", local.getText("body").toString())

        // Hocuspocus outer framing: Sync=0 / SyncReply=4 + inner y-protocols sync message.
        val envelope = encodeHocuspocusSyncMessage(encodeSyncStep1(remote))
        val decodedEnvelope = assertIs<HocuspocusMessage.Sync>(decodeHocuspocusMessage(envelope))
        assertIs<SyncMessage.Step1>(decodedEnvelope.sync)

        val awarenessDoc = YDoc(clientId = 555L)
        val awareness = Awareness(awarenessDoc)
        awareness.setLocalStateField("name", YValue.from("Awareness"))
        val awarenessEnvelope = encodeHocuspocusAwarenessMessage(awareness.encodeUpdate())
        val decodedAwareness = assertIs<HocuspocusMessage.Awareness>(decodeHocuspocusMessage(awarenessEnvelope))
        assertEquals(1, decodeAwarenessUpdate(decodedAwareness.update).size)
        assertEquals(HocuspocusMessage.QueryAwareness, decodeHocuspocusMessage(encodeHocuspocusQueryAwarenessMessage()))
        assertEquals(
            HocuspocusMessage.Auth(HocuspocusAuthType.TOKEN, "token-value"),
            decodeHocuspocusMessage(encodeHocuspocusAuthTokenMessage("token-value")),
        )
        assertEquals(
            HocuspocusMessage.SyncStatus(true),
            decodeHocuspocusMessage(encodeHocuspocusSyncStatusMessage(true)),
        )
    }
}
