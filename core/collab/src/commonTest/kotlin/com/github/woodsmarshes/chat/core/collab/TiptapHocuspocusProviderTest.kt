package com.github.woodsmarshes.chat.core.collab

import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.collab.TiptapCollabOrigins
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsCodec
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsSync
import com.github.woodsmarshes.chat.core.yjs.BinaryEncoder
import com.github.woodsmarshes.chat.core.yjs.HocuspocusMessage
import com.github.woodsmarshes.chat.core.yjs.SyncMessage
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.applyUpdate
import com.github.woodsmarshes.chat.core.yjs.encodeStateAsUpdate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TiptapHocuspocusProviderTest {
    private val address = "draft:11111111-1111-4111-8111-111111111111"

    private class FakeConnection : CollabWebSocketConnection {
        val sent = Channel<ByteArray>(Channel.UNLIMITED)
        val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        var closed = false

        override suspend fun send(frame: ByteArray) {
            sent.send(frame)
        }

        override suspend fun receive(): ByteArray? = incoming.receiveCatching().getOrNull()

        override suspend fun close() {
            closed = true
            incoming.close()
        }

        override suspend fun closeInfo(): CollabCloseInfo = CollabCloseInfo(1000, "closed")

        fun serverSend(frame: ByteArray) {
            incoming.trySend(frame)
        }
    }

    private class FakeConnector : CollabWebSocketConnector {
        val connections = mutableListOf<FakeConnection>()

        override suspend fun open(url: String): CollabWebSocketConnection = FakeConnection().also { connections += it }
    }

    private fun paragraphDoc(
        id: String,
        text: String,
    ): TiptapDocument =
        TiptapDocument(
            listOf(
                TiptapParagraph(
                    blockId = id,
                    content = listOf(TiptapText(text)),
                ),
            ),
        )

    private fun serverAuthFrame(
        authType: Int,
        payload: String? = null,
    ): ByteArray {
        val encoder = BinaryEncoder()
        encoder.writeString(address)
        encoder.writeVarUInt(2L)
        encoder.writeVarUInt(authType.toLong())
        if (payload != null) encoder.writeString(payload)
        return encoder.toByteArray()
    }

    private fun serverCloseFrame(reason: String): ByteArray {
        val encoder = BinaryEncoder()
        encoder.writeString(address)
        encoder.writeVarUInt(7L)
        encoder.writeString(reason)
        return encoder.toByteArray()
    }

    private fun decode(frame: ByteArray): HocuspocusMessage = CollabFrames.decode(frame).message

    @Test
    fun handshakeSyncsBothWaysAndProjectsRemoteChanges() =
        runTest {
            val localEngineDoc = paragraphDoc("l1", "Local")
            val serverDoc = YDoc(clientId = 901L)
            TiptapYjsCodec.writeDocument(serverDoc, paragraphDoc("r1", "Remote"))
            val sync = TiptapYjsSync(YDoc(clientId = 902L), TiptapCollabOrigins.LOCAL)
            sync.writeLocalDocument(localEngineDoc)
            val remoteProjections = mutableListOf<TiptapDocument>()
            sync.addRemoteDocumentListener { remoteProjections += it }

            val connector = FakeConnector()
            val events = mutableListOf<String>()
            var token = "token-1"
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = sync,
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> token },
                    callbacks =
                        TiptapHocuspocusCallbacks(
                            onAuthenticated = { scope -> events += "auth:$scope" },
                            onSynced = { synced -> events += "synced:$synced" },
                            onOpen = { events += "open" },
                        ),
                )
            provider.start()
            runCurrent()

            val connection = connector.connections.single()
            val auth = CollabFrames.decode(connection.sent.receive())
            assertEquals(address, auth.address)
            assertEquals(
                HocuspocusMessage.Auth(0, "token-1"),
                auth.message,
            )
            val initialStep1 = CollabFrames.decode(connection.sent.receive())
            assertEquals(address, initialStep1.address)
            val clientStep1 = assertIs<HocuspocusMessage.Sync>(initialStep1.message).sync
            assertIs<SyncMessage.Step1>(clientStep1)

            connection.serverSend(serverAuthFrame(2, "read-write"))
            runCurrent()
            assertTrue(provider.isAuthenticated)
            assertEquals("read-write", provider.authorizedScope)
            assertEquals(listOf("open", "auth:read-write"), events)

            val initialClientStateVector = encodeStateVectorOf(sync.ydoc)

            // Server announces its sync state; client replies with its missing update.
            connection.serverSend(CollabFrames.encodeSyncStep1(address, serverDoc))
            runCurrent()
            val replyFrame = CollabFrames.decode(connection.sent.receive())
            val replySync = assertIs<HocuspocusMessage.Sync>(replyFrame.message).sync
            val replyStep2 = assertIs<SyncMessage.Step2>(replySync)
            applyUpdate(serverDoc, replyStep2.update)

            val serverUpdate = encodeStateAsUpdate(serverDoc, initialClientStateVector)
            connection.serverSend(CollabFrames.encodeSyncStep2Update(address, serverUpdate))
            runCurrent()
            assertTrue(provider.isSynced)
            assertTrue(events.contains("synced:true"))

            val clientDoc = sync.readDocument()
            assertTrue(clientDoc.blocks.any { blockText(it) == "Local" })
            assertTrue(clientDoc.blocks.any { blockText(it) == "Remote" })
            val serverProjection = TiptapYjsCodec.readDocument(serverDoc)
            assertTrue(serverProjection.blocks.any { blockText(it) == "Local" })
            assertTrue(serverProjection.blocks.any { blockText(it) == "Remote" })
            assertEquals(1, remoteProjections.size)
            assertEquals(clientDoc, remoteProjections.single())
            assertEquals(clientDoc, serverProjection)
            provider.destroy()
        }

    @Test
    fun batchesLocalUpdatesAndSendsStatelessWithFlush() =
        runTest {
            val sync = TiptapYjsSync(YDoc(clientId = 903L), TiptapCollabOrigins.LOCAL)
            sync.writeLocalDocument(paragraphDoc("p1", "Hello"))
            val connector = FakeConnector()
            val receivedStateless = mutableListOf<String>()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = sync,
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "t" },
                    flushDelayMs = 40L,
                    callbacks = TiptapHocuspocusCallbacks(onStateless = { receivedStateless += it }),
                )
            provider.start()
            runCurrent()
            val connection = connector.connections.single()
            connection.sent.receive() // auth
            connection.sent.receive() // step1
            connection.serverSend(serverAuthFrame(2, "read-write"))
            connection.serverSend(
                CollabFrames.encodeSyncStep2Update(address, encodeStateAsUpdate(YDoc(clientId = 999L))),
            )
            runCurrent()
            assertTrue(provider.isSynced)

            val before = sync.readDocument()
            sync.applyLocalChange(before, paragraphDoc("p1", "Hello!"))
            advanceTimeBy(20)
            runCurrent()
            assertTrue(connection.sent.tryReceive().isFailure, "Updates must wait for the flush window")
            advanceTimeBy(30)
            runCurrent()
            val updateFrame = CollabFrames.decode(connection.sent.receive())
            val updateSync = assertIs<HocuspocusMessage.Sync>(updateFrame.message).sync
            val update = assertIs<SyncMessage.Update>(updateSync).update
            assertEquals(address, updateFrame.address)
            assertTrue(update.isNotEmpty())
            val merged = YDoc(clientId = 904L)
            merged.applyUpdate(encodeStateAsUpdate(sync.ydoc))
            merged.applyUpdate(update)
            assertEquals(
                "Hello!",
                (TiptapYjsCodec.readDocument(merged).blocks.single() as TiptapParagraph).content.single().let {
                    (it as TiptapText).text
                },
            )

            val sent = provider.sendStateless("article-checkpoint:draft:abc")
            assertTrue(sent)
            val stateless = CollabFrames.decode(connection.sent.receive())
            assertEquals(
                "article-checkpoint:draft:abc",
                assertIs<HocuspocusMessage.Stateless>(stateless.message).payload,
            )
            connection.serverSend(CollabFrames.encodeStateless(address, "article-history:{\"ok\":true}"))
            runCurrent()
            assertEquals(listOf("article-history:{\"ok\":true}"), receivedStateless)
            provider.destroy()
        }

    @Test
    fun permissionDeniedRetriesOnlyForAuthUnavailable() =
        runTest {
            val sync = TiptapYjsSync(YDoc(clientId = 905L), TiptapCollabOrigins.LOCAL)
            val connector = FakeConnector()
            val failures = mutableListOf<String?>()
            val closeEvents = mutableListOf<Pair<String?, Int?>>()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = sync,
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "t" },
                    reconnectDelayMs = 3000L,
                    callbacks =
                        TiptapHocuspocusCallbacks(
                            onAuthenticationFailed = { failures += it },
                            onClose = { reason, code -> closeEvents += reason to code },
                        ),
                )
            provider.start()
            runCurrent()
            val first = connector.connections.single()
            first.sent.receive()
            first.sent.receive()
            first.serverSend(serverAuthFrame(1, "article-auth-unavailable"))
            runCurrent()
            assertEquals(listOf<String?>("article-auth-unavailable"), failures)
            assertFalse(provider.isRevoked)
            assertTrue(first.closed)

            advanceTimeBy(3000)
            runCurrent()
            assertEquals(2, connector.connections.size)
            val second = connector.connections[1]
            second.sent.receive()
            second.sent.receive()
            second.serverSend(serverAuthFrame(1, "article-access-revoked"))
            runCurrent()
            assertTrue(provider.isRevoked)
            assertEquals("article-access-revoked", failures.last())
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(2, connector.connections.size, "Revoked sessions must not reconnect")
            provider.destroy()
        }

    @Test
    fun serverCloseReasonAndTokenRefreshAreHandled() =
        runTest {
            val sync = TiptapYjsSync(YDoc(clientId = 906L), TiptapCollabOrigins.LOCAL)
            val connector = FakeConnector()
            var token = "first-token"
            val closeEvents = mutableListOf<Pair<String?, Int?>>()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = sync,
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> token },
                    reconnectDelayMs = 1000L,
                    callbacks =
                        TiptapHocuspocusCallbacks(
                            onClose = { reason, code -> closeEvents += reason to code },
                        ),
                )
            provider.start()
            runCurrent()
            val connection = connector.connections.single()
            connection.sent.receive()
            connection.sent.receive()
            connection.serverSend(serverAuthFrame(0))
            runCurrent()
            val refreshed = CollabFrames.decode(connection.sent.receive())
            assertEquals(HocuspocusMessage.Auth(0, "first-token"), refreshed.message)

            token = "second-token"
            provider.sendToken()
            val manualRefresh = CollabFrames.decode(connection.sent.receive())
            assertEquals(HocuspocusMessage.Auth(0, "second-token"), manualRefresh.message)

            connection.serverSend(serverCloseFrame("article-auth-unavailable"))
            runCurrent()
            assertEquals(1, closeEvents.size)
            assertEquals("article-auth-unavailable" to 1000, closeEvents.single())
            advanceTimeBy(1000)
            runCurrent()
            assertEquals(2, connector.connections.size)
            provider.destroy()
        }

    @Test
    fun reconnectDelayIsExponentiallyBoundedWithEqualJitter() {
        val random = Random(7)
        repeat(50) {
            assertTrue(collabReconnectDelayMs(0, 1_000L, 30_000L, random) in 500L..1_000L)
            assertTrue(collabReconnectDelayMs(1, 1_000L, 30_000L, random) in 1_000L..2_000L)
            assertTrue(collabReconnectDelayMs(2, 1_000L, 30_000L, random) in 2_000L..4_000L)
            assertTrue(collabReconnectDelayMs(10, 1_000L, 30_000L, random) in 15_000L..30_000L)
        }
        assertEquals(500L, collabReconnectDelayMs(0, 1_000L, 30_000L, FixedRandom(0.0)))
        assertEquals(1_000L, collabReconnectDelayMs(0, 1_000L, 30_000L, FixedRandom(0.999999)))
    }

    @Test
    fun backoffGrowsAndResetsAfterStableSyncedConnection() =
        runTest {
            val connector =
                object : CollabWebSocketConnector {
                    var attempts = 0
                    val connections = mutableListOf<FakeConnection>()

                    override suspend fun open(url: String): CollabWebSocketConnection {
                        attempts++
                        if (attempts <= 2) error("offline")
                        return FakeConnection().also { connections += it }
                    }
                }
            var wallNow = 0L
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 911L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    reconnectDelayMs = 1_000L,
                    reconnectJitter = Random(1),
                    stableConnectionMs = 15_000L,
                    heartbeatIntervalMs = 100_000L,
                    wallClockMs = { wallNow },
                )
            provider.start()
            runCurrent()
            assertEquals(1, connector.attempts)
            advanceTimeBy(499)
            runCurrent()
            assertEquals(1, connector.attempts)
            advanceTimeBy(501)
            runCurrent()
            assertEquals(2, connector.attempts)
            advanceTimeBy(999)
            runCurrent()
            assertEquals(2, connector.attempts)
            advanceTimeBy(1_001)
            runCurrent()
            assertEquals(3, connector.attempts)
            val connection = connector.connections.single()
            connection.sent.receive()
            connection.sent.receive()
            connection.serverSend(serverAuthFrame(2, "read-write"))
            connection.serverSend(
                CollabFrames.encodeSyncStep2Update(address, encodeStateAsUpdate(YDoc(clientId = 999L))),
            )
            runCurrent()
            assertTrue(provider.isAuthenticated)
            assertTrue(provider.isSynced)

            wallNow = 20_000L
            connection.close()
            runCurrent()
            advanceTimeBy(1_001)
            runCurrent()
            assertEquals(4, connector.attempts, "Stable connection must reset backoff to the base delay")
            provider.destroy()
        }

    @Test
    fun heartbeatKeepsConnectionAliveAndReconnectsWhenServerGoesSilent() =
        runTest {
            val connector = FakeConnector()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 912L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    reconnectDelayMs = 1_000L,
                    reconnectJitter = FixedRandom(0.0),
                    heartbeatIntervalMs = 20_000L,
                    heartbeatMaxMissed = 2,
                )
            provider.start()
            runCurrent()
            val first = connector.connections.single()
            first.sent.receive()
            first.sent.receive()
            first.serverSend(serverAuthFrame(2, "read-write"))
            runCurrent()

            advanceTimeBy(20_000L)
            runCurrent()
            val firstHeartbeat = CollabFrames.decode(first.sent.receive())
            val firstPing = assertIs<HocuspocusMessage.Stateless>(firstHeartbeat.message).payload
            assertTrue(firstPing.startsWith(COLLAB_HEARTBEAT_PING_PREFIX))
            first.serverSend(
                CollabFrames.encodeStateless(address, COLLAB_HEARTBEAT_PONG_PREFIX + "ack-1"),
            )
            runCurrent()
            assertEquals(1, connector.connections.size)

            advanceTimeBy(20_000L)
            runCurrent()
            val secondHeartbeat = CollabFrames.decode(first.sent.receive())
            val secondPing = assertIs<HocuspocusMessage.Stateless>(secondHeartbeat.message).payload
            assertTrue(secondPing.startsWith(COLLAB_HEARTBEAT_PING_PREFIX))
            first.serverSend(
                CollabFrames.encodeStateless(address, COLLAB_HEARTBEAT_PONG_PREFIX + "ack-2"),
            )
            runCurrent()
            assertEquals(1, connector.connections.size)

            advanceTimeBy(20_000L)
            runCurrent()
            CollabFrames.decode(first.sent.receive())
            advanceTimeBy(20_000L)
            runCurrent()
            assertFalse(first.closed)
            advanceTimeBy(20_000L)
            runCurrent()
            assertTrue(first.closed)
            advanceTimeBy(1_001L)
            runCurrent()
            assertEquals(2, connector.connections.size)
            provider.destroy()
        }

    @Test
    fun legacyServerWithoutHeartbeatPongStaysConnectedWhilePingsKeepItAlive() =
        runTest {
            val connector = FakeConnector()
            var wallNow = 0L
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 917L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    reconnectDelayMs = 1_000L,
                    reconnectJitter = FixedRandom(0.0),
                    heartbeatIntervalMs = 20_000L,
                    heartbeatMaxMissed = 2,
                    wallClockMs = { wallNow },
                )
            provider.start()
            runCurrent()
            val connection = connector.connections.single()
            connection.sent.receive()
            connection.sent.receive()
            connection.serverSend(serverAuthFrame(2, "read-write"))
            runCurrent()

            advanceTimeBy(100_000L)
            runCurrent()
            assertEquals(1, connector.connections.size)
            assertFalse(connection.closed)
            assertTrue(provider.isConnected)

            wallNow = 400_000L
            provider.ensureConnected()
            runCurrent()
            assertEquals(1, connector.connections.size, "Legacy no-pong connections must not be forced stale")
            assertFalse(connection.closed)
            provider.destroy()
        }

    @Test
    fun pausedBeforeStartWaitsForForegroundThenConnects() =
        runTest {
            val connector = FakeConnector()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 918L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    heartbeatIntervalMs = 100_000L,
                )
            provider.setReconnectPaused(true)
            provider.start()
            runCurrent()
            assertEquals(0, connector.connections.size)
            provider.setReconnectPaused(false)
            runCurrent()
            assertEquals(1, connector.connections.size)
            provider.destroy()
        }

    @Test
    fun retryableAuthFailureRotatesRejectedTokenOnNextAttempt() =
        runTest {
            val connector = FakeConnector()
            val rejectedTokens = mutableListOf<String?>()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 913L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { rejectedToken ->
                        rejectedTokens += rejectedToken
                        if (rejectedToken != null) "refreshed-token" else "stale-token"
                    },
                    reconnectDelayMs = 1_000L,
                    reconnectJitter = FixedRandom(0.0),
                    heartbeatIntervalMs = 100_000L,
                )
            provider.start()
            runCurrent()
            val first = connector.connections.single()
            assertEquals(HocuspocusMessage.Auth(0, "stale-token"), CollabFrames.decode(first.sent.receive()).message)
            first.sent.receive()
            first.serverSend(serverAuthFrame(1, "article-auth-unavailable"))
            runCurrent()
            assertTrue(first.closed)
            assertFalse(provider.isRevoked)
            assertEquals(listOf<String?>(null), rejectedTokens)

            advanceTimeBy(1_001L)
            runCurrent()
            val second = connector.connections[1]
            assertEquals(
                HocuspocusMessage.Auth(0, "refreshed-token"),
                CollabFrames.decode(second.sent.receive()).message,
            )
            assertEquals(listOf(null, "stale-token"), rejectedTokens)
            provider.destroy()
        }

    @Test
    fun ensureConnectedWakesBackoffAndReconnectsStaleSocketImmediately() =
        runTest {
            val connector =
                object : CollabWebSocketConnector {
                    var attempts = 0
                    val connections = mutableListOf<FakeConnection>()

                    override suspend fun open(url: String): CollabWebSocketConnection {
                        attempts++
                        if (attempts == 1) error("offline")
                        return FakeConnection().also { connections += it }
                    }
                }
            var wallNow = 0L
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 914L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    reconnectDelayMs = 10_000L,
                    reconnectJitter = FixedRandom(0.0),
                    heartbeatIntervalMs = 20_000L,
                    wallClockMs = { wallNow },
                )
            provider.start()
            runCurrent()
            assertEquals(1, connector.attempts)
            provider.ensureConnected()
            runCurrent()
            assertEquals(2, connector.attempts)
            val connection = connector.connections.single()
            connection.sent.receive()
            connection.sent.receive()
            connection.serverSend(serverAuthFrame(2, "read-write"))
            connection.serverSend(
                CollabFrames.encodeSyncStep2Update(address, encodeStateAsUpdate(YDoc(clientId = 999L))),
            )
            runCurrent()
            assertTrue(provider.isSynced)

            advanceTimeBy(20_000L)
            runCurrent()
            connection.serverSend(
                CollabFrames.encodeStateless(address, COLLAB_HEARTBEAT_PONG_PREFIX + "ack"),
            )
            runCurrent()

            wallNow = 400_000L
            provider.ensureConnected()
            runCurrent()
            runCurrent()
            assertEquals(3, connector.attempts, "A stale foreground connection must reconnect without backoff")
            assertTrue(connection.closed)
            provider.destroy()
        }

    @Test
    fun pausedReconnectWaitsForForegroundThenRetriesImmediately() =
        runTest {
            val connector =
                object : CollabWebSocketConnector {
                    var attempts = 0

                    override suspend fun open(url: String): CollabWebSocketConnection {
                        attempts++
                        error("offline")
                    }
                }
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 915L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    reconnectDelayMs = 10_000L,
                    reconnectJitter = FixedRandom(0.0),
                    heartbeatIntervalMs = 100_000L,
                )
            provider.start()
            runCurrent()
            assertEquals(1, connector.attempts)
            provider.setReconnectPaused(true)
            advanceTimeBy(100_000L)
            runCurrent()
            assertEquals(1, connector.attempts)
            provider.setReconnectPaused(false)
            runCurrent()
            assertEquals(2, connector.attempts)
            provider.destroy()
        }

    @Test
    fun hungSocketCloseIsBoundedAndDoesNotBlockReconnect() =
        runTest {
            val connector =
                object : CollabWebSocketConnector {
                    val connections = mutableListOf<HangingCloseConnection>()

                    override suspend fun open(url: String): CollabWebSocketConnection = HangingCloseConnection().also { connections += it }
                }
            val closeEvents = mutableListOf<String?>()
            val provider =
                TiptapHocuspocusProvider(
                    documentName = address,
                    url = "ws://test",
                    sync = TiptapYjsSync(YDoc(clientId = 916L), TiptapCollabOrigins.LOCAL),
                    connector = connector,
                    scope = backgroundScope,
                    tokenProvider = { _ -> "token" },
                    reconnectDelayMs = 1_000L,
                    reconnectJitter = FixedRandom(0.0),
                    closeTimeoutMs = 100L,
                    heartbeatIntervalMs = 100_000L,
                    callbacks = TiptapHocuspocusCallbacks(onClose = { reason, _ -> closeEvents += reason }),
                )
            provider.start()
            runCurrent()
            val first = connector.connections.single()
            first.sent.receive()
            first.sent.receive()
            first.serverSend(serverCloseFrame("article-auth-unavailable"))
            runCurrent()
            advanceTimeBy(400L)
            runCurrent()
            assertEquals("article-auth-unavailable", closeEvents.single())
            advanceTimeBy(1_001L)
            runCurrent()
            assertEquals(2, connector.connections.size)
            provider.destroy()
            advanceTimeBy(200L)
            runCurrent()
        }

    private fun blockText(block: Any): String =
        when (block) {
            is TiptapParagraph -> block.content.filterIsInstance<TiptapText>().joinToString("") { it.text }
            else -> ""
        }

    private fun encodeStateVectorOf(doc: YDoc): ByteArray = doc.encodeStateVector()

    private class FixedRandom(
        private val fraction: Double,
    ) : Random() {
        override fun nextBits(bitCount: Int): Int = 0

        override fun nextDouble(): Double = fraction
    }

    private class HangingCloseConnection : CollabWebSocketConnection {
        val sent = Channel<ByteArray>(Channel.UNLIMITED)
        val incoming = Channel<ByteArray>(Channel.UNLIMITED)

        override suspend fun send(frame: ByteArray) {
            sent.send(frame)
        }

        override suspend fun receive(): ByteArray? = incoming.receiveCatching().getOrNull()

        override suspend fun close() {
            kotlinx.coroutines.delay(100_000L)
        }

        override suspend fun closeInfo(): CollabCloseInfo = CollabCloseInfo(1000, "closed")

        fun serverSend(frame: ByteArray) {
            incoming.trySend(frame)
        }
    }
}
