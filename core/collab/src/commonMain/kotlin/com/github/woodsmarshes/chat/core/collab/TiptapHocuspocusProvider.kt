package com.github.woodsmarshes.chat.core.collab

import com.github.woodsmarshes.chat.core.document.collab.TiptapCollabOrigins
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsSync
import com.github.woodsmarshes.chat.core.yjs.Awareness
import com.github.woodsmarshes.chat.core.yjs.AwarenessOrigin
import com.github.woodsmarshes.chat.core.yjs.HocuspocusAuthType
import com.github.woodsmarshes.chat.core.yjs.HocuspocusMessage
import com.github.woodsmarshes.chat.core.yjs.SyncMessage
import com.github.woodsmarshes.chat.core.yjs.mergeUpdates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Clock

/** Awareness origin used for updates applied from remote collaboration frames. */
private object RemoteAwarenessOrigin : AwarenessOrigin

internal const val COLLAB_HEARTBEAT_PING_PREFIX = "article-ping:"
internal const val COLLAB_HEARTBEAT_PONG_PREFIX = "article-pong:"

/** Callbacks observed by the native collaboration provider. */
class TiptapHocuspocusCallbacks(
    val onOpen: () -> Unit = {},
    val onAuthenticated: (scope: String) -> Unit = {},
    val onAuthenticationFailed: (reason: String?) -> Unit = {},
    val onSynced: (Boolean) -> Unit = {},
    val onDisconnect: () -> Unit = {},
    val onClose: (reason: String?, code: Int?) -> Unit = { _, _ -> },
    val onStateless: (payload: String) -> Unit = {},
    val onOutgoingMessage: (frame: ByteArray) -> Unit = {},
    val onIncomingMessage: (frame: ByteArray) -> Unit = {},
    val onSyncStatus: (saved: Boolean) -> Unit = {},
)

/**
 * Pure-Kotlin Hocuspocus provider speaking the same binary WebSocket protocol as the Web editor.
 *
 * All Yjs document and awareness access happens in [scope], which callers should confine to the
 * editor's serial UI context. Local document updates are batched for [flushDelayMs] milliseconds
 * and merged into a single Yjs update frame. Offline edits and recovery state are reconciled by
 * the sync step handshake on every (re)connect.
 *
 * Transport liveness is independent of document traffic: while authenticated, the provider sends
 * an application-level stateless ping every [heartbeatIntervalMs] (the server replies with a
 * stateless pong and refreshes its idle timer) and refreshes the access token before it expires.
 * Once a server has answered a pong, missing [heartbeatMaxMissed] heartbeat cycles closes and
 * reconnects the socket; legacy servers that ignore pings still receive the keepalive frames
 * without triggering false reconnects. Reconnects use bounded exponential backoff with equal
 * jitter and reset after a connection stays stable for [stableConnectionMs].
 */
class TiptapHocuspocusProvider(
    private val documentName: String,
    private val url: String,
    val sync: TiptapYjsSync,
    private val connector: CollabWebSocketConnector,
    private val scope: CoroutineScope,
    private val tokenProvider: suspend (rejectedAccessToken: String?) -> String?,
    val awareness: Awareness? = null,
    private val flushDelayMs: Long = 40L,
    private val reconnectDelayMs: Long = 1_000L,
    private val maxReconnectDelayMs: Long = 30_000L,
    private val reconnectJitter: Random = Random.Default,
    private val stableConnectionMs: Long = 15_000L,
    private val heartbeatIntervalMs: Long = 20_000L,
    private val heartbeatMaxMissed: Int = 2,
    private val closeTimeoutMs: Long = 1_000L,
    private val wallClockMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val callbacks: TiptapHocuspocusCallbacks = TiptapHocuspocusCallbacks(),
) {
    private val document = sync.ydoc
    private val address = documentName
    private val heartbeatTimeoutMs: Long
        get() = heartbeatIntervalMs.coerceAtLeast(1L) * (heartbeatMaxMissed.coerceAtLeast(1) + 1)

    var isConnected: Boolean = false
        private set
    var isAuthenticated: Boolean = false
        private set
    var isSynced: Boolean = false
        private set
    var authorizedScope: String? = null
        private set
    var isRevoked: Boolean = false
        private set

    private val sendMutex = Mutex()
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
    private val pendingUpdates = mutableListOf<ByteArray>()
    private val pendingAwarenessClients = linkedSetOf<Long>()
    private var flushJob: Job? = null
    private var connectionJob: Job? = null
    private var activeConnection: CollabWebSocketConnection? = null
    private var activeToken: String? = null
    private var lastInboundWallMs: Long = 0L
    private var reconnectAttempt: Int = 0
    private var rejectedTokenForRetry: String? = null
    private var heartbeatPongSupported: Boolean = false
    private var reconnectPaused: Boolean = false
    private var inBackoff: Boolean = false
    private var pendingImmediateReconnect: Boolean = false
    private var started: Boolean = false
    private var stopped: Boolean = false
    private var destroyed: Boolean = false

    private val documentSubscription =
        document.onUpdate { update, origin, _, _ ->
            if (origin === sync.localOrigin) {
                handleLocalDocumentUpdate(update)
            }
        }

    private val awarenessSubscription =
        awareness?.onUpdate { event ->
            if (event.origin == AwarenessOrigin.Local) {
                val changed =
                    buildList {
                        addAll(event.changes.added)
                        addAll(event.changes.updated)
                        addAll(event.changes.removed)
                    }
                if (changed.isNotEmpty()) {
                    pendingAwarenessClients.addAll(changed)
                    scheduleFlush()
                }
            }
        }

    /** Starts the automatic connection/reconnection loop. */
    fun start() {
        if (destroyed || stopped || isRevoked) return
        started = true
        if (reconnectPaused || connectionJob?.isActive == true) return
        connectionJob = scope.launch { runConnectionLoop() }
    }

    /** Stops reconnecting and closes the active socket. Subscriptions stay registered. */
    fun stop() {
        if (stopped) return
        stopped = true
        started = false
        flushJob?.cancel()
        flushJob = null
        pendingUpdates.clear()
        pendingAwarenessClients.clear()
        connectionJob?.cancel()
        connectionJob = null
    }

    /** Permanently releases the provider and its Yjs subscriptions. */
    fun destroy() {
        if (destroyed) return
        stop()
        destroyed = true
        documentSubscription.close()
        awarenessSubscription?.close()
    }

    /**
     * Requests an immediate connection attempt when the provider is waiting to reconnect.
     * An active healthy connection is left untouched; a connection that stopped receiving frames
     * past the heartbeat window is closed so the loop can reconnect immediately.
     */
    fun ensureConnected() {
        if (stopped || destroyed || isRevoked || !started || reconnectPaused) return
        if (connectionJob?.isActive != true) {
            start()
            return
        }
        if (isConnected) {
            val connection = activeConnection ?: return
            if (heartbeatPongSupported &&
                wallClockMs() - lastInboundWallMs > heartbeatTimeoutMs &&
                !pendingImmediateReconnect
            ) {
                pendingImmediateReconnect = true
                reconnectAttempt = 0
                scope.launch { closeConnectionBounded(connection) }
            }
            return
        }
        if (inBackoff) {
            pendingImmediateReconnect = true
            wakeSignal.trySend(Unit)
        }
    }

    /**
     * Pauses reconnect attempts while the app is minimized/backgrounded. An already established
     * connection and its heartbeats keep running so editing stays synchronized.
     */
    fun setReconnectPaused(paused: Boolean) {
        if (reconnectPaused == paused || stopped || destroyed) return
        reconnectPaused = paused
        if (!paused) {
            if (inBackoff) {
                pendingImmediateReconnect = true
                wakeSignal.trySend(Unit)
            } else if (started && !isRevoked && connectionJob?.isActive != true) {
                connectionJob = scope.launch { runConnectionLoop() }
            }
        }
    }

    /** Sends a fresh authentication token on the active connection (token refresh). */
    suspend fun sendToken() {
        val connection = activeConnection ?: return
        if (!isConnected) return
        val token = tokenProvider(null) ?: return
        activeToken = token
        sendFrame(connection, CollabFrames.encodeAuthToken(address, token))
    }

    /** Sends the latest token only when it differs from the one already on the connection. */
    suspend fun syncTokenIfChanged() {
        val connection = activeConnection ?: return
        if (!isConnected || !isAuthenticated) return
        val token = tokenProvider(null) ?: return
        if (token == activeToken) return
        activeToken = token
        sendFrame(connection, CollabFrames.encodeAuthToken(address, token))
    }

    /**
     * Sends a stateless protocol payload with its leading address frame.
     *
     * Pending document updates and awareness changes are flushed first so the server observes
     * them before processing the stateless message (required by checkpoint requests).
     */
    suspend fun sendStateless(payload: String): Boolean {
        flushPendingUpdates()
        val connection = activeConnection ?: return false
        if (!isConnected || !isAuthenticated) return false
        sendFrame(connection, CollabFrames.encodeStateless(address, payload))
        return true
    }

    /** Flushes all buffered local document and awareness updates immediately. */
    suspend fun flushPendingUpdates() {
        if (stopped) return
        val scheduled = flushJob
        flushJob = null
        if (scheduled != null && scheduled != currentCoroutineContext()[Job]) {
            scheduled.cancel()
        }
        flushPendingUpdatesInternal()
    }

    private fun handleLocalDocumentUpdate(update: ByteArray) {
        if (stopped || destroyed || !isConnected) return
        pendingUpdates += update
        scheduleFlush()
    }

    private fun scheduleFlush() {
        if (stopped || destroyed || !isConnected) return
        if (flushJob?.isActive == true) return
        flushJob =
            scope.launch {
                if (flushDelayMs > 0L) delay(flushDelayMs)
                flushPendingUpdatesInternal()
            }
    }

    private suspend fun flushPendingUpdatesInternal() {
        if (stopped || destroyed || !isConnected) return
        val connection = activeConnection ?: return
        if (!isAuthenticated) return
        if (pendingUpdates.isEmpty() && pendingAwarenessClients.isEmpty()) return

        val updates = pendingUpdates.toList()
        pendingUpdates.clear()
        val awarenessClients = pendingAwarenessClients.toList()
        pendingAwarenessClients.clear()

        if (updates.isNotEmpty()) {
            val merged = if (updates.size == 1) updates[0] else mergeUpdates(updates)
            sendFrame(connection, CollabFrames.encodeSyncUpdate(address, merged))
        }
        if (awarenessClients.isNotEmpty() && awareness != null) {
            val existing = awareness.getStates().keys
            val clients = awarenessClients.filter { it in existing }
            if (clients.isNotEmpty()) {
                sendFrame(
                    connection,
                    CollabFrames.encodeAwareness(address, awareness.encodeUpdate(clients)),
                )
            }
        }
    }

    private suspend fun sendFrame(
        connection: CollabWebSocketConnection,
        frame: ByteArray,
    ) {
        if (!isConnected || activeConnection !== connection) return
        sendMutex.withLock { connection.send(frame) }
        callbacks.onOutgoingMessage(frame)
    }

    private suspend fun closeConnectionBounded(connection: CollabWebSocketConnection) {
        withTimeoutOrNull(closeTimeoutMs.coerceAtLeast(1L)) {
            try {
                connection.close()
            } catch (_: Throwable) {
                // The socket may already be closed by the peer.
            }
        }
    }

    private suspend fun runConnectionLoop() {
        while (!stopped && !destroyed && currentCoroutineContext().isActive) {
            var retry = true
            var closeReasonFromServer: String? = null
            var closeCodeFromServer: Int? = null
            val connection =
                try {
                    connector.open(url)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Throwable) {
                    callbacks.onClose(error.message, null)
                    if (stopped || destroyed || isRevoked) break
                    backoffBeforeReconnect()
                    continue
                }

            val connectedAtWallMs = wallClockMs()
            var authenticatedOnConnection = false
            var syncedOnConnection = false
            activeConnection = connection
            activeToken = null
            heartbeatPongSupported = false
            isConnected = true
            isAuthenticated = false
            isSynced = false
            authorizedScope = null
            lastInboundWallMs = connectedAtWallMs
            pendingUpdates.clear()
            pendingAwarenessClients.clear()
            callbacks.onOpen()

            try {
                coroutineScope {
                    var receivedSinceLastHeartbeat = true
                    val heartbeatJob =
                        launch {
                            var missedHeartbeats = 0
                            var heartbeatSequence = 0L
                            while (isActive) {
                                delay(heartbeatIntervalMs.coerceAtLeast(1L))
                                if (!isConnected || activeConnection !== connection) break
                                if (receivedSinceLastHeartbeat) {
                                    missedHeartbeats = 0
                                } else {
                                    missedHeartbeats++
                                }
                                if (heartbeatPongSupported &&
                                    missedHeartbeats >= heartbeatMaxMissed.coerceAtLeast(1)
                                ) {
                                    closeConnectionBounded(connection)
                                    break
                                }
                                receivedSinceLastHeartbeat = false
                                if (!isAuthenticated) continue
                                try {
                                    val token = tokenProvider(null)
                                    if (token != null && token != activeToken) {
                                        activeToken = token
                                        sendFrame(connection, CollabFrames.encodeAuthToken(address, token))
                                    }
                                    sendFrame(
                                        connection,
                                        CollabFrames.encodeStateless(
                                            address,
                                            COLLAB_HEARTBEAT_PING_PREFIX + heartbeatSequence++,
                                        ),
                                    )
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Throwable) {
                                    closeConnectionBounded(connection)
                                    break
                                }
                            }
                        }
                    try {
                        val token = tokenProvider(rejectedTokenForRetry)
                        if (token == null) {
                            callbacks.onAuthenticationFailed("article-auth-unavailable")
                            closeReasonFromServer = "article-auth-unavailable"
                        } else {
                            activeToken = token
                            sendFrame(connection, CollabFrames.encodeAuthToken(address, token))
                            sendFrame(connection, CollabFrames.encodeSyncStep1(address, document))
                            while (!stopped && !destroyed && currentCoroutineContext().isActive) {
                                val frame = connection.receive() ?: break
                                lastInboundWallMs = wallClockMs()
                                receivedSinceLastHeartbeat = true
                                callbacks.onIncomingMessage(frame)
                                val outcome = handleFrame(connection, frame)
                                if (isAuthenticated) {
                                    authenticatedOnConnection = true
                                    rejectedTokenForRetry = null
                                }
                                if (isSynced) syncedOnConnection = true
                                if (outcome is FrameOutcome.Close) {
                                    closeReasonFromServer = outcome.reason
                                    retry = outcome.retry
                                    if (!outcome.retry) isRevoked = true
                                    break
                                }
                            }
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Throwable) {
                        // Transport failures fall through to disconnect + reconnect handling.
                    } finally {
                        heartbeatJob.cancel()
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } finally {
                val failedToken = activeToken
                activeConnection = null
                activeToken = null
                isConnected = false
                isAuthenticated = false
                isSynced = false
                authorizedScope = null
                callbacks.onDisconnect()
                if (!destroyed && awareness != null) {
                    val remoteIds = awareness.getStates().keys.filter { it != awareness.clientId }
                    if (remoteIds.isNotEmpty()) {
                        awareness.removeStates(remoteIds, RemoteAwarenessOrigin)
                    }
                }
                withContext(NonCancellable) {
                    closeConnectionBounded(connection)
                    val info =
                        withTimeoutOrNull(300L) {
                            try {
                                connection.closeInfo()
                            } catch (_: Throwable) {
                                null
                            }
                        }
                    if (closeReasonFromServer == null) closeReasonFromServer = info?.reason
                    if (closeCodeFromServer == null) closeCodeFromServer = info?.code
                }
                val effectiveReason = closeReasonFromServer
                if (closeCodeFromServer == 4_403 || effectiveReason == "article-access-revoked") {
                    isRevoked = true
                    retry = false
                }
                if (retry && effectiveReason == "article-auth-unavailable") {
                    rejectedTokenForRetry = failedToken
                }
                if (authenticatedOnConnection && syncedOnConnection &&
                    wallClockMs() - connectedAtWallMs >= stableConnectionMs
                ) {
                    reconnectAttempt = 0
                }
                callbacks.onClose(effectiveReason, closeCodeFromServer)
            }

            if (!retry || stopped || destroyed || isRevoked) break
            backoffBeforeReconnect()
        }
    }

    private suspend fun backoffBeforeReconnect() {
        val attempt = reconnectAttempt
        reconnectAttempt = (reconnectAttempt + 1).coerceAtMost(30)
        inBackoff = true
        try {
            if (reconnectPaused) {
                pendingImmediateReconnect = false
                while (reconnectPaused) {
                    wakeSignal.receive()
                }
                pendingImmediateReconnect = false
                reconnectAttempt = 0
                return
            }
            if (pendingImmediateReconnect) {
                pendingImmediateReconnect = false
                reconnectAttempt = 0
                return
            }
            val delayMs =
                collabReconnectDelayMs(
                    attempt = attempt,
                    baseDelayMs = reconnectDelayMs,
                    maxDelayMs = maxReconnectDelayMs,
                    random = reconnectJitter,
                )
            while (true) {
                if (reconnectPaused) {
                    pendingImmediateReconnect = false
                    while (reconnectPaused) {
                        wakeSignal.receive()
                    }
                    pendingImmediateReconnect = false
                    reconnectAttempt = 0
                    return
                }
                if (pendingImmediateReconnect) {
                    pendingImmediateReconnect = false
                    reconnectAttempt = 0
                    return
                }
                val woken = withTimeoutOrNull(delayMs) { wakeSignal.receive() } != null
                if (woken) {
                    if (!reconnectPaused && pendingImmediateReconnect) {
                        pendingImmediateReconnect = false
                        reconnectAttempt = 0
                        return
                    }
                    continue
                }
                if (!reconnectPaused) return
            }
        } finally {
            inBackoff = false
        }
    }

    private suspend fun handleFrame(
        connection: CollabWebSocketConnection,
        frame: ByteArray,
    ): FrameOutcome {
        val decoded =
            try {
                CollabFrames.decode(frame)
            } catch (_: Throwable) {
                return FrameOutcome.Continue
            }
        if (CollabFrames.documentNameOf(decoded.address) != documentName) {
            return FrameOutcome.Continue
        }
        return when (val message = decoded.message) {
            is HocuspocusMessage.Sync -> {
                handleSyncMessage(connection, message.sync)
                FrameOutcome.Continue
            }

            is HocuspocusMessage.SyncReply -> {
                handleSyncMessage(connection, message.sync)
                FrameOutcome.Continue
            }

            is HocuspocusMessage.Awareness -> {
                awareness?.applyUpdate(message.update, RemoteAwarenessOrigin)
                FrameOutcome.Continue
            }

            HocuspocusMessage.QueryAwareness -> {
                if (awareness != null) {
                    sendFrame(
                        connection,
                        CollabFrames.encodeAwareness(address, awareness.encodeUpdate()),
                    )
                }
                FrameOutcome.Continue
            }

            is HocuspocusMessage.Auth -> {
                when (message.authType) {
                    HocuspocusAuthType.AUTHENTICATED -> {
                        val scopeValue = message.payload?.takeIf { it.isNotBlank() } ?: "read-write"
                        isAuthenticated = true
                        authorizedScope = scopeValue
                        callbacks.onAuthenticated(scopeValue)
                        if (awareness != null) {
                            val localId = awareness.clientId
                            if (localId in awareness.getStates().keys) {
                                sendFrame(
                                    connection,
                                    CollabFrames.encodeAwareness(
                                        address,
                                        awareness.encodeUpdate(listOf(localId)),
                                    ),
                                )
                            }
                        }
                        scheduleFlush()
                        FrameOutcome.Continue
                    }

                    HocuspocusAuthType.PERMISSION_DENIED -> {
                        val reason = message.payload
                        isAuthenticated = false
                        callbacks.onAuthenticationFailed(reason)
                        val retry = reason == "article-auth-unavailable"
                        FrameOutcome.Close(reason, retry)
                    }

                    HocuspocusAuthType.TOKEN -> {
                        try {
                            sendToken()
                            FrameOutcome.Continue
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Throwable) {
                            callbacks.onAuthenticationFailed("article-auth-unavailable")
                            FrameOutcome.Close("article-auth-unavailable", retry = true)
                        }
                    }

                    else -> {
                        FrameOutcome.Continue
                    }
                }
            }

            is HocuspocusMessage.Stateless -> {
                if (!message.payload.startsWith(COLLAB_HEARTBEAT_PONG_PREFIX)) {
                    callbacks.onStateless(message.payload)
                } else {
                    heartbeatPongSupported = true
                }
                FrameOutcome.Continue
            }

            is HocuspocusMessage.SyncStatus -> {
                callbacks.onSyncStatus(message.saved)
                FrameOutcome.Continue
            }

            is HocuspocusMessage.Close -> {
                FrameOutcome.Close(
                    reason = message.reason,
                    retry = message.reason != "article-access-revoked",
                )
            }

            is HocuspocusMessage.Unknown -> {
                FrameOutcome.Continue
            }
        }
    }

    private suspend fun handleSyncMessage(
        connection: CollabWebSocketConnection,
        message: SyncMessage,
    ) {
        when (message) {
            is SyncMessage.Step1 -> {
                val update =
                    com.github.woodsmarshes.chat.core.yjs.encodeStateAsUpdate(
                        document,
                        message.stateVector,
                    )
                pendingUpdates.clear()
                sendFrame(connection, CollabFrames.encodeSyncStep2Update(address, update))
            }

            is SyncMessage.Step2 -> {
                sync.applyRemoteUpdate(message.update)
                if (!isSynced) {
                    isSynced = true
                    callbacks.onSynced(true)
                }
                scheduleFlush()
            }

            is SyncMessage.Update -> {
                sync.applyRemoteUpdate(message.update)
            }
        }
    }

    private sealed interface FrameOutcome {
        data object Continue : FrameOutcome

        data class Close(
            val reason: String?,
            val retry: Boolean,
        ) : FrameOutcome
    }
}

/** Exponential backoff with equal jitter: retry N waits within [cap/2, cap]. */
internal fun collabReconnectDelayMs(
    attempt: Int,
    baseDelayMs: Long,
    maxDelayMs: Long,
    random: Random,
): Long {
    val base = baseDelayMs.coerceAtLeast(1L)
    val max = maxDelayMs.coerceAtLeast(base)
    var cap = base.coerceAtMost(max)
    var remaining = attempt.coerceIn(0, 30)
    while (remaining > 0 && cap < max) {
        cap = if (cap > max / 2) max else cap * 2
        remaining--
    }
    val half = cap / 2
    val spread = cap - half
    val offset = (random.nextDouble() * (spread + 1L).toDouble()).toLong().coerceIn(0L, spread)
    return half + offset
}
