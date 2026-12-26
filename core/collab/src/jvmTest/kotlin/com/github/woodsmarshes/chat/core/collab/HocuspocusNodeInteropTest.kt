package com.github.woodsmarshes.chat.core.collab

import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.collab.TiptapCollabOrigins
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsSync
import com.github.woodsmarshes.chat.core.yjs.Awareness
import com.github.woodsmarshes.chat.core.yjs.AwarenessOrigin
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YValue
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
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HocuspocusNodeInteropTest {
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
            javaClass.getResourceAsStream("/hocuspocus-oracle.mjs")
                ?: error("hocuspocus-oracle.mjs resource missing")
        val file = File.createTempFile("hocuspocus-oracle-", ".mjs")
        resource.use { input -> file.outputStream().use(input::copyTo) }
        file.deleteOnExit()
        return file
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    @Test
    fun twoKotlinProvidersSyncThroughRealHocuspocusServer() {
        val nodeModules = findNodeModules()
        if (nodeModules == null) {
            println("SKIPPED: collab-server node_modules not available")
            return
        }
        val port = freePort()
        val script = extractScript()
        val process =
            ProcessBuilder("node", script.absolutePath, nodeModules.absolutePath, port.toString())
                .redirectErrorStream(true)
                .start()
        try {
            val reader = process.inputStream.bufferedReader()
            val serverLog = StringBuilder()
            val logThread =
                Thread {
                    reader.forEachLine { line ->
                        synchronized(serverLog) { serverLog.appendLine(line) }
                    }
                }.apply {
                    isDaemon = true
                    start()
                }
            val readyDeadline = System.currentTimeMillis() + 15_000L
            var ready = false
            val output = StringBuilder()
            while (System.currentTimeMillis() < readyDeadline) {
                val line = synchronized(serverLog) { serverLog.toString() }
                if (line.contains("READY")) {
                    ready = true
                    break
                }
                if (!process.isAlive) break
                Thread.sleep(25)
            }
            assertTrue(ready, "Hocuspocus test server failed to start:\n${synchronized(serverLog) { serverLog.toString() }}")

            val hostDispatcher =
                java.util.concurrent.Executors
                    .newSingleThreadExecutor()
                    .asCoroutineDispatcher()
            val hostScope = CoroutineScope(SupervisorJob() + hostDispatcher)
            try {
                runBlocking(hostDispatcher) {
                    val client = HttpClient(CIO) { install(WebSockets) }
                    val url = "ws://127.0.0.1:$port"
                    try {
                        val syncA = TiptapYjsSync(YDoc(clientId = 91_001L), TiptapCollabOrigins.LOCAL)
                        val initialA =
                            TiptapDocument(
                                listOf(
                                    TiptapParagraph(
                                        blockId = "p1",
                                        content = listOf(TiptapText("Hello")),
                                    ),
                                ),
                            )
                        syncA.writeLocalDocument(initialA)
                        val awarenessA = Awareness(syncA.ydoc)
                        awarenessA.setLocalStateField("user", YValue.from(mapOf("name" to "A", "color" to "#ff0000")))
                        val providerA =
                            TiptapHocuspocusProvider(
                                documentName = "integration-room",
                                url = url,
                                sync = syncA,
                                connector = KtorCollabWebSocketConnector(client),
                                scope = hostScope,
                                tokenProvider = { _ -> "valid-token" },
                                awareness = awarenessA,
                                flushDelayMs = 10L,
                                reconnectDelayMs = 200L,
                            )

                        val syncB = TiptapYjsSync(YDoc(clientId = 91_002L), TiptapCollabOrigins.LOCAL)
                        val awarenessB = Awareness(syncB.ydoc)
                        awarenessB.setLocalStateField("user", YValue.from(mapOf("name" to "B", "color" to "#00ff00")))
                        val projectedB = mutableListOf<TiptapDocument>()
                        syncB.addRemoteDocumentListener { projectedB += it }
                        val providerB =
                            TiptapHocuspocusProvider(
                                documentName = "integration-room",
                                url = url,
                                sync = syncB,
                                connector = KtorCollabWebSocketConnector(client),
                                scope = hostScope,
                                tokenProvider = { _ -> "valid-token" },
                                awareness = awarenessB,
                                flushDelayMs = 10L,
                                reconnectDelayMs = 200L,
                            )

                        providerA.start()
                        providerB.start()

                        try {
                            withTimeout(8_000L) {
                                while (!(providerA.isSynced && providerB.isSynced)) delay(30L)
                            }
                        } catch (error: Throwable) {
                            println("SERVER LOG:\n" + synchronized(serverLog) { serverLog.toString() })
                            println(
                                "A state connected=${providerA.isConnected} auth=${providerA.isAuthenticated} synced=${providerA.isSynced} revoked=${providerA.isRevoked} scope=${providerA.authorizedScope}",
                            )
                            println(
                                "B state connected=${providerB.isConnected} auth=${providerB.isAuthenticated} synced=${providerB.isSynced} revoked=${providerB.isRevoked} scope=${providerB.authorizedScope}",
                            )
                            throw error
                        }
                        assertEquals("read-write", providerA.authorizedScope)
                        assertIs<Boolean>(providerA.isSynced)

                        withTimeout(10_000L) {
                            while (!documentHasText(syncB.readDocument(), "Hello")) {
                                delay(30L)
                            }
                        }
                        assertTrue(documentHasText(syncB.readDocument(), "Hello"))
                        assertTrue(projectedB.isNotEmpty())

                        val before = syncB.readDocument()
                        val after =
                            TiptapDocument(
                                listOf(
                                    TiptapParagraph(
                                        blockId = before.blocks.single().blockId,
                                        content = listOf(TiptapText("Hello from B")),
                                    ),
                                ),
                            )
                        assertTrue(syncB.applyLocalChange(before, after))
                        withTimeout(10_000L) {
                            while (!documentHasText(syncA.readDocument(), "Hello from B")) delay(30L)
                        }
                        assertTrue(documentHasText(syncA.readDocument(), "Hello from B"))

                        withTimeout(10_000L) {
                            while (awarenessA.getStates().keys.none { it != awarenessA.clientId }) delay(30L)
                        }
                        assertTrue(awarenessA.getStates().size >= 2)

                        providerA.destroy()
                        providerB.destroy()
                        awarenessA.close()
                        awarenessB.close()
                    } finally {
                        hostScope.cancel()
                        client.close()
                    }
                }
            } finally {
                hostDispatcher.close()
            }
        } finally {
            process.destroy()
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly()
            }
        }
    }

    private fun documentHasText(
        document: TiptapDocument,
        text: String,
    ): Boolean =
        document.blocks.filterIsInstance<TiptapParagraph>().any { paragraph ->
            paragraph.content.filterIsInstance<TiptapText>().any { it.text == text }
        }
}
