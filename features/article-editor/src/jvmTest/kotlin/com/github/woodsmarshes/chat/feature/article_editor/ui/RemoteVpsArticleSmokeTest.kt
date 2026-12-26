package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.core.document.editor.insertText
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Opt-in integration test against the production VPS. It creates a throwaway article, exercises
 * checkpoints, proposals, reviews, merges and conflict resolution over the real Hocuspocus
 * endpoint, then deletes the article. Run with `REMOTE_VPS_SMOKE=1`.
 */
class RemoteVpsArticleSmokeTest {
    private fun currentToken(): String {
        val prefs = File(System.getProperty("user.home"), ".chat-multiplatform/chat-multiplatform.preferences_pb")
        val ascii = prefs.readBytes().toString(Charsets.ISO_8859_1)
        return Regex("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
            .findAll(ascii)
            .lastOrNull()
            ?.value
            ?: error("No persisted JWT found in $prefs")
    }

    private fun String.string(key: String): String? =
        (Json.parseToJsonElement(this) as? JsonObject)
            ?.get(key)
            ?.let { it as? JsonPrimitive }
            ?.contentOrNull

    private class SessionHarness(
        val session: ArticleNativeEditorSession,
    ) : AutoCloseable {
        var savedRevision: String? = null

        suspend fun awaitWritable() {
            withTimeout(30_000L) {
                while (!session.isSynced || !session.isWritable) delay(50L)
            }
            assertTrue(session.isSynced)
            assertTrue(session.isWritable)
        }

        suspend fun saveVersion(): String {
            savedRevision = null
            session.saveVersion(UUID.randomUUID().toString())
            return assertNotNull(savedRevision, "checkpoint did not return a revision id")
        }

        override fun close() {
            session.close()
        }
    }

    private fun openSession(
        scope: CoroutineScope,
        client: HttpClient,
        recovery: NativeEditorRecoveryStore,
        baseUrl: String,
        collabUrl: String,
        roomUuid: String,
        token: String,
    ): SessionHarness {
        lateinit var harness: SessionHarness
        val session =
            ArticleNativeEditorSession(
                scope = scope,
                httpClient = client,
                recoveryStore = recovery,
                recoveryKey = articleRecoveryKey(baseUrl, "remote-smoke", "draft:$roomUuid"),
                collabUrl = collabUrl,
                roomId = "draft:$roomUuid",
                tokenProvider = { token },
                userInfoName = "wood",
                userInfoColor = "#4f8cff",
                offlineEntry = false,
                onSaveReady = {},
                onSaveResult = { _, revision -> harness.savedRevision = revision },
            )
        harness = SessionHarness(session)
        return harness
    }

    @Test
    fun realRemoteVpsDraftCheckpointProposalMergeAndConflictResolution() {
        if (System.getenv("REMOTE_VPS_SMOKE") != "1") {
            println("REMOTE_SKIP set REMOTE_VPS_SMOKE=1 to run the production VPS smoke test")
            return
        }
        val token = currentToken()
        val baseUrl = "https://chat.iaminpain.top"
        val collabUrl = "wss://chat.iaminpain.top/collab"
        // The VPS only negotiates TLS 1.3, which Ktor's CIO engine does not support.
        val client = HttpClient(OkHttp) { install(WebSockets) }
        val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        var articleId: String? = null
        val recovery =
            object : NativeEditorRecoveryStore {
                private val data = mutableMapOf<String, ByteArray>()

                override suspend fun read(key: String): ByteArray? = data[key]

                override suspend fun write(
                    key: String,
                    bytes: ByteArray,
                ) {
                    data[key] = bytes
                }
            }
        try {
            runBlocking(dispatcher) {
                val createdResponse =
                    client.post("$baseUrl/v1/articles/create-blank") {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        header(HttpHeaders.Accept, "application/json")
                    }
                assertEquals(HttpStatusCode.OK, createdResponse.status)
                val created = Json.parseToJsonElement(createdResponse.bodyAsText()).jsonObject
                val createdId = assertNotNull((created["id"] as? JsonPrimitive)?.contentOrNull)
                articleId = createdId
                val draftRoomId =
                    (created["draftRoomId"] as? JsonPrimitive)?.contentOrNull ?: createdId
                println("REMOTE_CREATED article=$createdId draftRoom=$draftRoomId")

                val publisherName = "native-smoke-${System.currentTimeMillis()}"
                var mergedRoom: String
                var mergedRevision: String
                var conflictBranchRoom: String
                var conflictRevision: String
                var mainRevision: String

                openSession(scope, client, recovery, baseUrl, collabUrl, draftRoomId, token).use { main ->
                    main.awaitWritable()
                    main.session.binding.performCommand {
                        setSelection(0, 0)
                        insertText("Remote smoke text")
                    }
                    main.session.updateTitle("Remote smoke title")
                    withTimeout(8_000L) {
                        while (main.session.checkpointStatus != "saved" &&
                            main.session.checkpointStatus != "failed"
                        ) {
                            delay(100)
                        }
                    }
                    assertEquals("saved", main.session.checkpointStatus, "automatic draft checkpoint failed")
                    println("REMOTE_DRAFT_SAVED")

                    val historyList = main.session.historyCommand { put("action", "list") }
                    assertTrue((historyList["owner"] as? JsonPrimitive)?.content == "true")
                    val branches = historyList["branches"] as? JsonArray
                    assertNotNull(branches)
                    println("REMOTE_HISTORY_INITIAL branches=${branches.size}")

                    main.session.binding.performCommand {
                        setSelection(main.session.engine.length, main.session.engine.length)
                        insertText(" edited")
                    }
                    val mainBase = main.saveVersion()
                    println("REMOTE_SAVED revision=$mainBase")
                    assertTrue(Regex("^[0-9a-f-]{36}$").matches(mainBase))

                    val list = main.session.historyCommand { put("action", "list") }
                    val revisions = list["revisions"] as? JsonArray
                    assertNotNull(revisions)
                    assertTrue(
                        revisions.any {
                            (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull == mainBase
                        },
                    )
                    val revision =
                        main.session.historyCommand {
                            put("action", "revision")
                            put("revisionId", mainBase)
                        }
                    assertEquals("Remote smoke title", revision.string("title"))

                    val fork =
                        main.session.historyCommand {
                            put("action", "fork")
                            put("revisionId", mainBase)
                            put("name", publisherName)
                        }
                    val branchRoom = assertNotNull(fork.string("roomId"), "fork did not return a room id")
                    println("REMOTE_FORK room=$branchRoom")
                    val cleanPreview =
                        main.session.historyCommand {
                            put("action", "preview")
                            put("branchId", branchRoom)
                        }
                    assertEquals(0, (cleanPreview["conflicts"] as? JsonArray)?.size)
                    assertNotNull(cleanPreview.string("targetId"))
                    assertNotNull(cleanPreview.string("sourceId"))
                    assertNotNull(cleanPreview.string("baseId"))
                    assertNotNull(cleanPreview["snapshot"] as? JsonObject)
                    println(
                        "REMOTE_PREVIEW conflicts=${(cleanPreview["conflicts"] as? JsonArray)?.size ?: -1} " +
                            "base=${cleanPreview.string("baseId")}",
                    )

                    openSession(scope, client, recovery, baseUrl, collabUrl, branchRoom, token).use { branch ->
                        branch.awaitWritable()
                        branch.session.binding.performCommand {
                            setSelection(branch.session.engine.length, branch.session.engine.length)
                            insertText(" proposal")
                        }
                        delay(150)
                        val proposalRevision = branch.saveVersion()
                        println("REMOTE_BRANCH_SAVED revision=$proposalRevision")

                        main.session.historyCommand {
                            put("action", "submit")
                            put("branchId", branchRoom)
                            put("username", "wood")
                        }
                        main.session.historyCommand {
                            put("action", "review")
                            put("branchId", branchRoom)
                            put("revisionId", proposalRevision)
                            put("approve", true)
                        }
                        val mergePreview =
                            main.session.historyCommand {
                                put("action", "preview")
                                put("branchId", branchRoom)
                            }
                        assertEquals(0, (mergePreview["conflicts"] as? JsonArray)?.size)
                        val merged =
                            main.session.historyCommand {
                                put("action", "merge")
                                put("branchId", branchRoom)
                                put("targetId", mergePreview.string("targetId"))
                                put("sourceId", mergePreview.string("sourceId"))
                                put("baseId", mergePreview.string("baseId"))
                            }
                        mergedRoom = assertNotNull(merged.string("roomId"), "merge did not return a room id")
                        mergedRevision = assertNotNull(merged.string("revisionId"), "merge did not return a revision")
                        println("REMOTE_MERGED room=$mergedRoom revision=$mergedRevision")
                    }
                }

                openSession(scope, client, recovery, baseUrl, collabUrl, mergedRoom, token).use { main ->
                    main.awaitWritable()
                    val mergedText = main.session.engine.text
                    println("REMOTE_MERGED_TEXT=$mergedText")
                    assertTrue(mergedText.contains("Remote smoke text edited proposal"))

                    main.session.binding.performCommand {
                        setSelection(main.session.engine.length, main.session.engine.length)
                        insertText(" main-edit")
                    }
                    mainRevision = main.saveVersion()

                    val conflictFork =
                        main.session.historyCommand {
                            put("action", "fork")
                            put("revisionId", mergedRevision)
                            put("name", "$publisherName-conflict")
                        }
                    conflictBranchRoom =
                        assertNotNull(conflictFork.string("roomId"), "second fork did not return a room id")
                    println("REMOTE_CONFLICT_FORK room=$conflictBranchRoom")

                    openSession(scope, client, recovery, baseUrl, collabUrl, conflictBranchRoom, token).use { branch ->
                        branch.awaitWritable()
                        assertTrue(
                            branch.session.engine.text
                                .contains("edited proposal"),
                        )
                        branch.session.binding.performCommand {
                            setSelection(branch.session.engine.length, branch.session.engine.length)
                            insertText(" proposal-edit")
                        }
                        delay(150)
                        conflictRevision = branch.saveVersion()
                        println("REMOTE_CONFLICT_BRANCH_SAVED revision=$conflictRevision")
                    }

                    main.session.historyCommand {
                        put("action", "submit")
                        put("branchId", conflictBranchRoom)
                        put("username", "wood")
                    }
                    main.session.historyCommand {
                        put("action", "review")
                        put("branchId", conflictBranchRoom)
                        put("revisionId", conflictRevision)
                        put("approve", true)
                    }
                    val conflictPreview =
                        main.session.historyCommand {
                            put("action", "preview")
                            put("branchId", conflictBranchRoom)
                        }
                    val conflicts = conflictPreview["conflicts"] as? JsonArray
                    assertNotNull(conflicts)
                    assertTrue(conflicts.isNotEmpty(), "Overlapping main and proposal edits must conflict")
                    val conflictKeys =
                        conflicts.mapNotNull {
                            ((it as? JsonObject)?.get("key") as? JsonPrimitive)?.contentOrNull
                        }
                    println("REMOTE_CONFLICT_KEYS=$conflictKeys")
                    val resolutions =
                        buildJsonObject {
                            for (key in conflictKeys) {
                                put(
                                    key,
                                    buildJsonObject { put("side", "main") },
                                )
                            }
                        }
                    val resolvedPreview =
                        main.session.historyCommand {
                            put("action", "preview")
                            put("branchId", conflictBranchRoom)
                            put("baseId", conflictPreview.string("baseId"))
                            put("sourceId", conflictPreview.string("sourceId"))
                            put("targetId", conflictPreview.string("targetId"))
                            put("resolutions", resolutions)
                        }
                    assertEquals(0, (resolvedPreview["conflicts"] as? JsonArray)?.size)
                    val resolvedMerge =
                        main.session.historyCommand {
                            put("action", "merge")
                            put("branchId", conflictBranchRoom)
                            put("baseId", resolvedPreview.string("baseId"))
                            put("sourceId", resolvedPreview.string("sourceId"))
                            put("targetId", resolvedPreview.string("targetId"))
                            put("resolutions", resolutions)
                        }
                    val finalRoom = assertNotNull(resolvedMerge.string("roomId"), "conflict merge returned no room")
                    println(
                        "REMOTE_CONFLICT_MERGED room=$finalRoom mainRevision=$mainRevision " +
                            "revision=${resolvedMerge.string("revisionId")}",
                    )
                    openSession(scope, client, recovery, baseUrl, collabUrl, finalRoom, token).use { finalSession ->
                        finalSession.awaitWritable()
                        val finalText = finalSession.session.engine.text
                        println("REMOTE_FINAL_TEXT=$finalText")
                        assertTrue(finalText.contains("main-edit"))
                        assertTrue(!finalText.contains("proposal-edit"))
                    }
                }
            }
        } finally {
            runCatching {
                runBlocking(dispatcher) {
                    val id = articleId
                    if (id != null) {
                        val deleteResponse =
                            client.delete("$baseUrl/v1/articles/$id") {
                                header(HttpHeaders.Authorization, "Bearer $token")
                            }
                        println("REMOTE_DELETE status=${deleteResponse.status}")
                    }
                }
            }
            client.close()
            scope.cancel()
            dispatcher.close()
        }
    }
}
