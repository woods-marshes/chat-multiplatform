package com.github.woodsmarshes.chat.core.yjs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YjsNodeInteropTest {
    private val oracle = NodeOracle()

    private fun requireOracle(): NodeOracle? {
        if (!oracle.available) {
            println("SKIPPED: Node.js or collab-server/node_modules (yjs, y-protocols, @hocuspocus/transformer) not available")
            return null
        }
        return oracle
    }

    private fun kotlinDelta(text: YXmlTextType): List<Map<String, Any?>> =
        text.toDelta().ops.map { op ->
            linkedMapOf<String, Any?>("insert" to op.insert).also { entry ->
                if (op.attributes.isNotEmpty()) entry["attributes"] = op.attributes
            }
        }

    @Test
    fun kotlinDocumentIsReadableByJsAndTiptapTransformer() {
        val node = requireOracle() ?: return
        val doc = YDoc(clientId = 123_456L)
        val xml = doc.getXmlFragment("default")
        val paragraph = doc.createXmlElement("paragraph")
        paragraph.setAttr("blockId", "block-kotlin")
        val xmlText = doc.createXmlText()
        xmlText.insert(0, "Hello", mapOf("bold" to emptyMap<String, Any?>()))
        paragraph.push(xmlText)
        xml.push(paragraph)
        doc.getMap("article-metadata").set("title", "Kotlin Article")
        val update = oracle.encodeBase64(encodeStateAsUpdate(doc))

        val response = node.run(mapOf("mode" to "kotlin-edit-js-reply", "update" to update))
        val initial = MiniJson.asObject(response["initial"])
        assertEquals(listOf("article-metadata", "default"), MiniJson.asArray(initial["roots"]))
        assertEquals("""<paragraph blockId="block-kotlin"><bold>Hello</bold></paragraph>""", initial["xmlString"])
        assertEquals("""<paragraph blockId="block-kotlin"><bold>Hello</bold></paragraph>""", initial["xmlJson"])
        assertEquals(
            """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":"block-kotlin"},"content":[{"type":"text","text":"Hello","marks":[{"type":"bold","attrs":{}}]}]}]}""",
            initial["tiptapJson"],
        )
        assertEquals("""{"title":"Kotlin Article"}""", initial["mapJson"])
        assertEquals("""[{"insert":"Hello","attributes":{"bold":{}}}]""", initial["firstDeltaJson"])
        assertEquals(false, initial["pending"])

        // JS edited the document and sent back a full update; Kotlin applies it.
        val replyUpdate = oracle.decodeBase64(assertIs<String>(response["replyUpdate"]))
        applyUpdate(doc, replyUpdate)
        val readParagraph = assertIs<YXmlElementType>(xml.get(0))
        assertEquals("yes", readParagraph.getAttr("data-js"))
        assertEquals("js", doc.getMap("article-metadata").get("reviewedBy"))
        val readText = assertIs<YXmlTextType>(readParagraph.get(0))
        assertEquals(
            listOf(
                linkedMapOf("insert" to "Hello", "attributes" to mapOf("bold" to emptyMap<String, Any?>())),
                linkedMapOf("insert" to " (edited in JS)", "attributes" to mapOf("italic" to emptyMap<String, Any?>())),
            ),
            kotlinDelta(readText),
        )
        assertEquals(
            """<paragraph blockId="block-kotlin" data-js="yes"><bold>Hello</bold><italic> (edited in JS)</italic></paragraph>""",
            xml.toString(),
        )
    }

    @Test
    fun jsDocumentIsReadableAndEditableByKotlin() {
        val node = requireOracle() ?: return
        val created = node.run(mapOf("mode" to "create-js-doc"))
        val jsUpdate = assertIs<String>(created["update"])
        val jsStateVector = assertIs<String>(created["stateVector"])
        val createdInspection = MiniJson.asObject(created["inspection"])

        val doc = YDoc(clientId = 424_242L)
        applyUpdate(doc, oracle.decodeBase64(jsUpdate))
        val xml = doc.getXmlFragment("default")
        val map = doc.getMap("article-metadata")
        val tags = doc.getArray("tags")
        val notes = doc.getText("notes")

        assertEquals(listOf("article-metadata", "default", "notes", "tags"), doc.rootNames().toList())
        assertEquals(createdInspection["xmlString"], xml.toString())
        assertEquals(2, xml.length)
        val firstParagraph = assertIs<YXmlElementType>(xml.get(0))
        assertEquals("paragraph", firstParagraph.nodeName)
        assertEquals("p-js", firstParagraph.getAttr("blockId"))
        val firstText = assertIs<YXmlTextType>(firstParagraph.get(0))
        assertEquals("<bold>Hello from JS</bold>", firstText.toString())
        assertEquals(
            listOf(linkedMapOf("insert" to "Hello from JS", "attributes" to mapOf("bold" to emptyMap<String, Any?>()))),
            kotlinDelta(firstText),
        )
        val secondParagraph = assertIs<YXmlElementType>(xml.get(1))
        assertEquals("Second paragraph", assertIs<YXmlTextType>(secondParagraph.get(0)).toString())
        assertEquals("JS Title", map.get("title"))
        assertEquals(2L, map.get("version"))
        assertEquals(mapOf("words" to 3L, "published" to false), map.get("stats"))
        assertEquals(listOf("alpha", "beta"), tags.toList())
        assertEquals("Shared note", notes.toString())

        // Kotlin edits and sends only the delta JS is missing.
        firstText.insert(firstText.length, "!", emptyMap())
        firstParagraph.setAttr("data-kotlin", "yes")
        map.set("reviewedBy", "kotlin")
        map.set("nested", mapOf("a" to 1L))
        tags.push("gamma")
        notes.insert(0, "K: ")
        val kotlinReply = oracle.encodeBase64(encodeStateAsUpdate(doc, oracle.decodeBase64(jsStateVector)))

        val inspected = node.run(mapOf("mode" to "inspect", "updates" to listOf(jsUpdate, kotlinReply)))
        assertEquals(
            """<paragraph blockId="p-js" data-kotlin="yes"><bold>Hello from JS</bold>!</paragraph><paragraph blockId="p-js-2">Second paragraph</paragraph>""",
            inspected["xmlString"],
        )
        assertEquals(
            """{"title":"JS Title","version":2,"stats":{"words":3,"published":false},"reviewedBy":"kotlin","nested":{"a":1}}""",
            inspected["mapJson"],
        )
        assertEquals("""["alpha","beta","gamma"]""", inspected["tagsJson"])
        assertEquals("K: Shared note", inspected["notes"])
        assertEquals("""[{"insert":"Hello from JS","attributes":{"bold":{}}},{"insert":"!"}]""", inspected["firstDeltaJson"])
        assertEquals(false, inspected["pending"])
    }

    @Test
    fun concurrentEditsConvergeIdenticallyInKotlinAndJs() {
        val node = requireOracle() ?: return
        val base = YDoc(clientId = 100_001L)
        val baseParagraph = base.createXmlElement("paragraph")
        baseParagraph.setAttr("blockId", "p-concurrent")
        val baseText = base.createXmlText()
        baseText.insert(0, "Hello world")
        baseParagraph.push(baseText)
        base.getXmlFragment("default").push(baseParagraph)
        base.getMap("article-metadata").set("title", "Base")
        base.getMap("article-metadata").set("shared", "base")
        val baseUpdate = oracle.encodeBase64(encodeStateAsUpdate(base))
        val baseStateVector = oracle.encodeBase64(encodeStateVector(base))

        // Kotlin peer performs local edits on the shared base.
        val kotlinDoc = YDoc(clientId = 111_111L)
        applyUpdate(kotlinDoc, oracle.decodeBase64(baseUpdate))
        val kotlinParagraph = assertIs<YXmlElementType>(kotlinDoc.getXmlFragment("default").get(0))
        val kotlinText = assertIs<YXmlTextType>(kotlinParagraph.get(0))
        kotlinText.insert(5, " small")
        kotlinText.delete(0, 5)
        kotlinText.format(0, 5, mapOf("bold" to emptyMap<String, Any?>()))
        kotlinParagraph.setAttr("data-kotlin", "yes")
        kotlinDoc.getMap("article-metadata").set("shared", "changed-by-kotlin")
        kotlinDoc.getMap("article-metadata").set("kotlinOnly", "k")
        val kotlinUpdate = oracle.encodeBase64(encodeStateAsUpdate(kotlinDoc, oracle.decodeBase64(baseStateVector)))

        // JS peer performs concurrent edits on the same base.
        val jsResult =
            node.run(
                mapOf(
                    "mode" to "js-concurrent",
                    "baseUpdate" to baseUpdate,
                    "clientID" to 222_222L,
                ),
            )
        val jsUpdate = assertIs<String>(jsResult["jsUpdate"])
        applyUpdate(kotlinDoc, oracle.decodeBase64(jsUpdate))

        val kotlinXml = kotlinDoc.getXmlFragment("default").toString()
        val kotlinMap = kotlinDoc.getMap("article-metadata").toMap()
        val kotlinTextAfter = assertIs<YXmlTextType>(kotlinParagraph.get(0))
        val kotlinDelta = kotlinDelta(kotlinTextAfter)
        val kotlinPlainText = kotlinTextAfter.toDelta().ops.joinToString("") { op -> op.insert as? String ?: "" }

        // JS converges in both update orders.
        val firstOrder =
            node.run(
                mapOf("mode" to "converge", "updates" to listOf(baseUpdate, jsUpdate, kotlinUpdate)),
            )
        val secondOrder =
            node.run(
                mapOf("mode" to "converge", "updates" to listOf(baseUpdate, kotlinUpdate, jsUpdate)),
            )
        assertEquals(firstOrder["xmlString"], secondOrder["xmlString"])
        assertEquals(firstOrder["firstDeltaJson"], secondOrder["firstDeltaJson"])
        assertEquals(
            MiniJson.parse(assertIs<String>(firstOrder["tiptapJson"])),
            MiniJson.parse(assertIs<String>(secondOrder["tiptapJson"])),
        )
        assertEquals(firstOrder["roots"], secondOrder["roots"])
        assertEquals(firstOrder["tagsJson"], secondOrder["tagsJson"])
        assertEquals(firstOrder["notes"], secondOrder["notes"])
        assertEquals(firstOrder["pending"], secondOrder["pending"])
        val firstOrderMap = MiniJson.asObject(MiniJson.parse(assertIs<String>(firstOrder["mapJson"])))
        val secondOrderMap = MiniJson.asObject(MiniJson.parse(assertIs<String>(secondOrder["mapJson"])))
        assertEquals(firstOrderMap, secondOrderMap)
        assertEquals(kotlinXml, firstOrder["xmlString"])
        assertEquals(kotlinDelta, MiniJson.asArray(MiniJson.parse(assertIs<String>(firstOrder["firstDeltaJson"]))))
        val jsMap = MiniJson.asObject(MiniJson.parse(assertIs<String>(firstOrder["mapJson"])))
        assertEquals("Base", jsMap["title"])
        assertEquals("js", jsMap["reviewedBy"])
        assertEquals("k", jsMap["kotlinOnly"])
        assertEquals(kotlinMap["shared"], jsMap["shared"])
        assertTrue(jsMap["shared"] == "changed-by-kotlin" || jsMap["shared"] == "changed-by-js")
        assertTrue(kotlinPlainText.contains("small"))
        assertTrue(kotlinPlainText.contains("big"))
        assertEquals(false, firstOrder["pending"])

        // Sanity-check the expected concurrent structural additions on the Kotlin side.
        assertEquals("yes", kotlinParagraph.getAttr("data-kotlin"))
        assertEquals("yes", kotlinParagraph.getAttr("data-js"))
    }

    @Test
    fun unicodeTextOffsetsRoundTripWithYjs() {
        val node = requireOracle() ?: return
        val doc = YDoc(clientId = 852_963L)
        val text = doc.getText("unicode")
        text.insert(0, "你好😀world")
        assertEquals(9, text.length)
        assertEquals("你好😀world", text.toString())

        val response =
            node.run(
                mapOf("mode" to "unicode-text-roundtrip", "update" to oracle.encodeBase64(encodeStateAsUpdate(doc))),
            )
        val before = MiniJson.asObject(response["before"])
        assertEquals("你好😀world", before["text"])
        assertEquals(9L, before["length"])
        val after = MiniJson.asObject(response["after"])
        assertEquals("你好😀!world终", after["text"])
        assertEquals(11L, after["length"])

        applyUpdate(doc, oracle.decodeBase64(assertIs<String>(response["update"])))
        assertEquals("你好😀!world终", text.toString())
        text.insert(text.length, "🙂")
        assertEquals(13, text.length)
        assertEquals("你好😀!world终🙂", text.toString())
    }

    @Test
    fun v2UpdatesRoundTripWithYjs() {
        val node = requireOracle() ?: return
        val local = YDoc(clientId = 741_852L)
        val paragraph = local.createXmlElement("paragraph")
        paragraph.setAttr("blockId", "p-v2")
        val text = local.createXmlText()
        text.insert(0, "Version two")
        paragraph.push(text)
        local.getXmlFragment("default").push(paragraph)
        local.getMap("article-metadata").set("title", "V2")

        val response =
            node.run(
                mapOf("mode" to "v2-roundtrip", "update" to oracle.encodeBase64(encodeStateAsUpdateV2(local))),
            )
        val inspection = MiniJson.asObject(response["inspection"])
        assertEquals("""<paragraph blockId="p-v2">Version two</paragraph>""", inspection["xmlString"])
        assertEquals("""{"title":"V2"}""", inspection["mapJson"])
        assertEquals(false, inspection["pending"])

        val reader = YDoc(clientId = 963_258L)
        applyUpdateV2(reader, oracle.decodeBase64(assertIs<String>(response["update"])))
        assertEquals("""<paragraph blockId="p-v2">Version two</paragraph>""", reader.getXmlFragment("default").toString())
        assertEquals("V2", reader.getMap("article-metadata").get("title"))
    }

    @Test
    fun awarenessRoundTripsWithYProtocols() {
        val node = requireOracle() ?: return
        val jsCreated = node.run(mapOf("mode" to "awareness-js-create"))
        val jsUpdate = assertIs<String>(jsCreated["update"])
        val jsStates = MiniJson.asObject(MiniJson.parse(assertIs<String>(jsCreated["statesJson"])))
        val bob = MiniJson.asObject(MiniJson.asObject(jsStates["777777"])["user"])
        assertEquals("Bob", bob["name"])

        val kotlinDoc = YDoc(clientId = 444_444L)
        val kotlinAwareness = Awareness(kotlinDoc)
        val entries = decodeAwarenessUpdate(oracle.decodeBase64(jsUpdate))
        assertEquals(1, entries.size)
        assertEquals(777_777L, entries[0].clientId)
        assertEquals(1L, entries[0].clock)
        val bobState = assertNotNull(entries[0].state)
        val user = assertIs<YValue.MapValue>(bobState["user"])
        assertEquals("Bob", user.value["name"]?.toAny())
        applyAwarenessUpdate(kotlinAwareness, oracle.decodeBase64(jsUpdate), AwarenessOrigin.Local)
        val remoteState = assertNotNull(kotlinAwareness.getStates()[777_777L])
        assertEquals(42L, remoteState["count"]?.toAny())
        val cursor = assertIs<YValue.MapValue>(remoteState["cursor"])
        assertEquals(1L, cursor.value["anchor"]?.toAny())
        assertEquals(3L, cursor.value["head"]?.toAny())

        val aliceDoc = YDoc(clientId = 555_555L)
        val aliceAwareness = Awareness(aliceDoc)
        aliceAwareness.setLocalState(
            AwarenessState(
                mapOf(
                    "name" to YValue.from("Alice"),
                    "list" to YValue.from(listOf("x", 1L, true)),
                    "nested" to YValue.from(mapOf("ok" to true)),
                ),
            ),
        )
        val kotlinUpdate = oracle.encodeBase64(encodeAwarenessUpdate(aliceAwareness, listOf(555_555L)))
        val jsApplied = node.run(mapOf("mode" to "awareness-js-apply", "update" to kotlinUpdate))
        val jsAppliedStates = MiniJson.asObject(MiniJson.parse(assertIs<String>(jsApplied["statesJson"])))
        assertEquals(
            mapOf(
                "555555" to
                    mapOf(
                        "name" to "Alice",
                        "list" to listOf("x", 1L, true),
                        "nested" to mapOf("ok" to true),
                    ),
            ),
            jsAppliedStates,
        )

        val echoUpdate = oracle.decodeBase64(assertIs<String>(jsApplied["update"]))
        val echoDoc = YDoc(clientId = 666_666L)
        val echoAwareness = Awareness(echoDoc)
        applyAwarenessUpdate(echoAwareness, echoUpdate, AwarenessOrigin.Local)
        val aliceOnKotlin = assertNotNull(echoAwareness.getStates()[555_555L])
        assertEquals("Alice", aliceOnKotlin["name"]?.toAny())
        assertEquals(listOf("x", 1L, true), aliceOnKotlin["list"]?.toAny())
        assertEquals(mapOf("ok" to true), aliceOnKotlin["nested"]?.toAny())

        kotlinAwareness.close()
        aliceAwareness.close()
        echoAwareness.close()
    }

    @Test
    fun syncProtocolMessagesRoundTripWithYProtocols() {
        val node = requireOracle() ?: return
        val created = node.run(mapOf("mode" to "create-js-doc"))
        val jsUpdate = assertIs<String>(created["update"])
        val jsStateVector = assertIs<String>(created["stateVector"])
        val createdInspection = MiniJson.asObject(created["inspection"])

        val remote = YDoc(clientId = 321_000L)
        val step1FromKotlin = oracle.encodeBase64(encodeSyncStep1(remote))
        val jsSync =
            node.run(
                mapOf(
                    "mode" to "sync-js-apply",
                    "update" to jsUpdate,
                    "message" to step1FromKotlin,
                ),
            )
        assertEquals(true, jsSync["applied"])
        val replyFromJs = assertIs<String>(jsSync["reply"])
        assertTrue(oracle.decodeBase64(replyFromJs).isNotEmpty())
        val replyMessage = assertIs<SyncMessage.Step2>(decodeSyncMessage(oracle.decodeBase64(replyFromJs)))
        assertNull(handleSyncMessage(remote, oracle.decodeBase64(replyFromJs)))
        assertEquals(createdInspection["xmlString"], remote.getXmlFragment("default").toString())
        assertEquals(createdInspection["mapJson"], MiniJson.stringify(remote.getMap("article-metadata").toMap()))
        assertEquals(
            "Second paragraph",
            assertIs<YXmlTextType>(
                assertIs<YXmlElementType>(remote.getXmlFragment("default").get(1)).get(0),
            ).toString(),
        )

        // Kotlin sends a y-protocols Update message (delta) that JS applies.
        remote.getMap("article-metadata").set("fromKotlin", "yes")
        val kotlinDelta = encodeStateAsUpdate(remote, oracle.decodeBase64(jsStateVector))
        val updateMessage = oracle.encodeBase64(encodeSyncUpdate(kotlinDelta))
        val jsAppliedUpdate =
            node.run(
                mapOf(
                    "mode" to "sync-js-apply",
                    "update" to jsUpdate,
                    "message" to updateMessage,
                ),
            )
        val appliedInspection = MiniJson.asObject(jsAppliedUpdate["inspection"])
        assertTrue(assertIs<String>(appliedInspection["mapJson"]).contains(""""fromKotlin":"yes""""))

        // Kotlin sends SyncStep2 containing a complete local document; JS y-protocols applies it.
        val local = YDoc(clientId = 654_000L)
        val paragraph = local.createXmlElement("paragraph")
        paragraph.setAttr("blockId", "p-sync")
        val text = local.createXmlText()
        text.insert(0, "From Kotlin")
        paragraph.push(text)
        local.getXmlFragment("default").push(paragraph)
        local.getMap("article-metadata").set("title", "Kotlin Sync")
        val emptyUpdate = oracle.encodeBase64(encodeStateAsUpdate(YDoc(clientId = 1L)))
        val step2Message = oracle.encodeBase64(encodeSyncStep2(encodeStateAsUpdate(local)))
        val jsAppliedStep2 =
            node.run(
                mapOf(
                    "mode" to "sync-js-apply",
                    "update" to emptyUpdate,
                    "message" to step2Message,
                ),
            )
        val step2Inspection = MiniJson.asObject(jsAppliedStep2["inspection"])
        assertEquals("""<paragraph blockId="p-sync">From Kotlin</paragraph>""", step2Inspection["xmlString"])
        assertEquals("""{"title":"Kotlin Sync"}""", step2Inspection["mapJson"])
        assertEquals(false, step2Inspection["pending"])
        assertTrue(replyMessage.update.isNotEmpty())
    }
}
