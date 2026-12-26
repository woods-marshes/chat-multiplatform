package com.github.woodsmarshes.chat.feature.articleeditor.ui

import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsCursorMapper
import com.github.woodsmarshes.chat.core.document.editor.insertText
import com.github.woodsmarshes.chat.core.yjs.Awareness
import com.github.woodsmarshes.chat.core.yjs.AwarenessOrigin
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YValue
import com.github.woodsmarshes.chat.core.yjs.encodeAwarenessUpdate
import com.github.woodsmarshes.chat.core.yjs.relativePositionToJSON
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ArticleNativeEditorSessionTest {
    private fun findNodeModules(): File? {
        var directory: File? = File(System.getProperty("user.dir")).absoluteFile
        while (directory != null) {
            val candidate = File(directory, "collab-server/node_modules")
            if (File(candidate, "@hocuspocus/server/dist/hocuspocus-server.esm.js").isFile) {
                return candidate
            }
            directory = directory.parentFile
        }
        return null
    }

    private fun extractScript(): File {
        val resource =
            javaClass.getResourceAsStream("/native-editor-hocuspocus-server.mjs")
                ?: error("native-editor-hocuspocus-server.mjs missing")
        val file = File.createTempFile("native-editor-server-", ".mjs")
        resource.use { input -> file.outputStream().use(input::copyTo) }
        file.deleteOnExit()
        return file
    }

    @Test
    fun sessionSyncsEditsSavesAndCallsHistoryProtocol() {
        val nodeModules = findNodeModules()
        if (nodeModules == null) {
            println("SKIPPED: collab-server node_modules not available")
            return
        }
        val port = ServerSocket(0).use { it.localPort }
        val process =
            ProcessBuilder("node", extractScript().absolutePath, nodeModules.absolutePath, port.toString())
                .redirectErrorStream(true)
                .start()
        val log = StringBuilder()
        val logThread =
            Thread {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(log) { log.appendLine(line) }
                }
            }.apply {
                isDaemon = true
                start()
            }
        try {
            val deadline = System.currentTimeMillis() + 15_000
            while (System.currentTimeMillis() < deadline && !synchronized(log) { log.contains("READY") }) {
                Thread.sleep(30)
            }
            assertTrue(synchronized(log) { log.contains("READY") }, "Server failed: $log")

            val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
            val sessionScope = CoroutineScope(SupervisorJob() + dispatcher)
            val client = HttpClient(CIO) { install(WebSockets) }
            val readiness = mutableListOf<Boolean>()
            val saveResults = mutableListOf<Pair<String, String?>>()
            val recoveryStore =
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
                    val session =
                        ArticleNativeEditorSession(
                            scope = sessionScope,
                            httpClient = client,
                            recoveryStore = recoveryStore,
                            recoveryKey = articleRecoveryKey("server", "actor", "draft:11111111-1111-4111-8111-111111111111"),
                            collabUrl = "ws://127.0.0.1:$port",
                            roomId = "draft:11111111-1111-4111-8111-111111111111",
                            tokenProvider = { "valid-token" },
                            userInfoName = "Tester",
                            userInfoColor = "#ffcc00",
                            offlineEntry = false,
                            onSaveReady = { readiness += it },
                            onSaveResult = { id, revision -> saveResults += id to revision },
                        )
                    try {
                        withTimeout(10_000L) {
                            while (!session.isSynced || !session.isWritable) delay(30L)
                        }
                        assertTrue(session.isSynced)
                        assertTrue(session.isWritable)
                        assertTrue(readiness.contains(true))
                        assertNotNull(session.awareness.getLocalState()?.get(AWARENESS_CURSOR_FIELD))

                        session.binding.performCommand {
                            setSelection(0, 0)
                            insertText("Hello native")
                        }
                        session.updateTitle("Native title")
                        delay(100)
                        assertTrue(session.metadata.title == "Native title")

                        val mapper = TiptapYjsCursorMapper(session.ydoc, session.engine.document)
                        val anchor = relativePositionToJSON(assertNotNull(mapper.relativePositionForRawOffset(2)))
                        val head = relativePositionToJSON(assertNotNull(mapper.relativePositionForRawOffset(5)))
                        val remoteDoc = YDoc(clientId = 999_002L)
                        val remoteAwareness = Awareness(remoteDoc)
                        try {
                            remoteAwareness.setLocalStateField(
                                "user",
                                YValue.from(mapOf("name" to "Peer", "color" to "#ff0000")),
                            )
                            remoteAwareness.setLocalStateField(
                                "cursor",
                                YValue.from(mapOf("anchor" to anchor, "head" to head)),
                            )
                            val update = encodeAwarenessUpdate(remoteAwareness, listOf(remoteAwareness.clientId))
                            session.awareness.applyUpdate(update, object : AwarenessOrigin {})
                            val remoteCursor = session.remoteCursors.single()
                            assertEquals("Peer", remoteCursor.name)
                            assertEquals(2, remoteCursor.anchor)
                            assertEquals(5, remoteCursor.head)
                        } finally {
                            remoteAwareness.destroy()
                        }

                        val requestId = "44444444-4444-4444-8444-444444444444"
                        session.saveVersion(requestId)
                        assertEquals(1, saveResults.size)
                        assertEquals(requestId, saveResults.single().first)
                        assertEquals("22222222-2222-4222-8222-222222222222", saveResults.single().second)

                        delay(2_300L)
                        assertEquals("saved", session.checkpointStatus)

                        val list = session.historyCommand { put("action", "list") }
                        assertTrue((list["owner"] as? JsonPrimitive)?.content == "true")
                        val revision =
                            session.historyCommand {
                                put("action", "revision")
                                put("revisionId", "rev-1")
                            }
                        assertEquals("Draft title", revision.string("title"))
                        val fork =
                            session.historyCommand {
                                put("action", "fork")
                                put("revisionId", "rev-1")
                                put("name", "My proposal")
                            }
                        assertEquals("33333333-3333-4333-8333-333333333333", fork.string("roomId"))

                        val preview =
                            session.historyCommand {
                                put("action", "preview")
                                put("branchId", "branch-1")
                            }
                        val conflicts = preview["conflicts"] as? kotlinx.serialization.json.JsonArray
                        assertNotNull(conflicts)
                        assertEquals(1, conflicts.size)
                    } finally {
                        session.close()
                        sessionScope.cancel()
                    }
                }
            } finally {
                client.close()
                dispatcher.close()
            }
        } finally {
            process.destroy()
            if (!process.waitFor(4, TimeUnit.SECONDS)) process.destroyForcibly()
            logThread.join(1000)
        }
    }
}
