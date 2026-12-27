package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import com.github.woodsmarshes.chat.core.collab.KtorCollabWebSocketConnector
import com.github.woodsmarshes.chat.core.collab.TiptapHocuspocusCallbacks
import com.github.woodsmarshes.chat.core.collab.TiptapHocuspocusProvider
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.collab.TiptapCollabOrigins
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsCursorMapper
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsMetadata
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsNames
import com.github.woodsmarshes.chat.core.document.collab.TiptapYjsSync
import com.github.woodsmarshes.chat.core.document.editor.EditorOrigin
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorState
import com.github.woodsmarshes.chat.core.document.editor.TiptapEditorSubscription
import com.github.woodsmarshes.chat.core.document.editor.ui.EditorRemoteCursor
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding
import com.github.woodsmarshes.chat.core.yjs.Awareness
import com.github.woodsmarshes.chat.core.yjs.AwarenessOrigin
import com.github.woodsmarshes.chat.core.yjs.RelativePosition
import com.github.woodsmarshes.chat.core.yjs.YDoc
import com.github.woodsmarshes.chat.core.yjs.YValue
import com.github.woodsmarshes.chat.core.yjs.applyUpdate
import com.github.woodsmarshes.chat.core.yjs.createRelativePositionFromJSON
import com.github.woodsmarshes.chat.core.yjs.encodeStateAsUpdate
import com.github.woodsmarshes.chat.core.yjs.relativePositionToJSON
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.random.Random
import kotlin.uuid.Uuid

internal object NativeRecoveryOrigin

internal enum class NativeEditorStatusNotice {
    INITIAL_DOCUMENT_INVALID,
}

internal fun articleRecoveryKey(
    instance: String?,
    actor: String?,
    roomId: String?,
): String? {
    if (instance.isNullOrBlank() || actor.isNullOrBlank() || roomId == null) return null
    if (!Regex("^draft:[0-9a-fA-F-]{36}$").matches(roomId)) return null
    return buildJsonArray {
        add(instance)
        add(actor)
        add(roomId)
    }.toString()
}

@Stable
internal class ArticleNativeEditorSession(
    private val scope: CoroutineScope,
    private val httpClient: HttpClient,
    private val recoveryStore: NativeEditorRecoveryStore,
    val recoveryKey: String?,
    collabUrl: String,
    val roomId: String,
    private val tokenProvider: () -> String?,
    private val freshTokenProvider: (suspend (rejectedAccessToken: String?) -> String?)? = null,
    userInfoName: String?,
    userInfoColor: String?,
    private val offlineEntry: Boolean,
    private val initialTitle: String = "",
    private val initialJsonStr: String = "{}",
    private val onSaveReady: (Boolean) -> Unit,
    private val onSaveResult: (String, String?) -> Unit,
    private val awaitPreviousRecoveryWrite: suspend () -> Unit = {},
) : AutoCloseable {
    private var disposed = false
    private var initialized = false
    private val recoveryGeneration: Long? = recoveryKey?.let(NativeRecoveryFlushCoordinator::activate)

    val ydoc: YDoc = YDoc(clientId = Random.nextLong(1L, 0x7FFF_FFFF_FFFFL))
    val sync: TiptapYjsSync = TiptapYjsSync(ydoc, TiptapCollabOrigins.LOCAL)
    val metadata: TiptapYjsMetadata = TiptapYjsMetadata(ydoc, sync.localOrigin)
    val awareness: Awareness = Awareness(ydoc)
    val engine: TiptapEditorState = TiptapEditorState(TiptapDocument.blank())
    val binding: TiptapEditorBinding =
        TiptapEditorBinding(
            engine,
            onPreviewStateChanged = { active -> sync.setRemoteUpdatesDeferred(active) },
        )

    var title: String by mutableStateOf("")
        private set
    var isConnected: Boolean by mutableStateOf(false)
        private set
    var isAuthenticated: Boolean by mutableStateOf(false)
        private set
    var isSynced: Boolean by mutableStateOf(false)
        private set
    var isRevoked: Boolean by mutableStateOf(false)
        private set
    var authorizedScope: String? by mutableStateOf(null)
        private set
    var hasRecovery: Boolean by mutableStateOf(false)
        private set
    var localState: String by mutableStateOf("")
        private set
    var checkpointStatus: String by mutableStateOf("")
        private set
    var statusNotice: NativeEditorStatusNotice? by mutableStateOf(null)
        private set
    var hasOfflineEdits: Boolean by mutableStateOf(false)
        private set
    var offlineEditSyncCount: Int by mutableStateOf(0)
        private set
    var collaborators: Int by mutableStateOf(0)
        private set
    var remoteCursors: List<EditorRemoteCursor> by mutableStateOf(emptyList())
        private set

    private var everWritable = false
    private var initialTitleFallbackApplied = false
    private var localCursorJob: Job? = null

    val isReadOnlyRoom: Boolean get() = roomId.startsWith("review:")

    val isWritable: Boolean
        get() =
            !disposed &&
                !isRevoked &&
                !isReadOnlyRoom &&
                authorizedScope != "readonly" &&
                (isSynced || everWritable || (offlineEntry && hasRecovery))

    val canSaveVersion: Boolean
        get() =
            !disposed &&
                isSynced &&
                !isRevoked &&
                !isReadOnlyRoom &&
                authorizedScope != "readonly"

    private var saveReadyReported = false
    private var editCounter = 0L
    private var savedEditCounter = 0L
    private var draftJob: Job? = null
    private var recoveryWriteJob: Job? = null
    private var finalRecoveryFlushJob: Job? = null

    private data class PendingCheckpoint(
        val deferred: CompletableDeferred<JsonObject>,
        val draft: Boolean,
    )

    private val historyWaiters = mutableMapOf<String, CompletableDeferred<JsonObject>>()
    private val checkpointWaiters = mutableMapOf<String, PendingCheckpoint>()

    private val provider: TiptapHocuspocusProvider =
        TiptapHocuspocusProvider(
            documentName = roomId,
            url = collabUrl,
            sync = sync,
            connector = KtorCollabWebSocketConnector(httpClient),
            scope = scope,
            tokenProvider = { rejectedAccessToken ->
                freshTokenProvider?.invoke(rejectedAccessToken) ?: tokenProvider()
            },
            awareness = awareness,
            callbacks =
                TiptapHocuspocusCallbacks(
                    onOpen = {
                        isConnected = true
                    },
                    onAuthenticated = { scopeValue ->
                        isAuthenticated = true
                        authorizedScope = scopeValue
                        if (scopeValue != "readonly") {
                            everWritable = true
                        }
                        refreshSaveReady()
                    },
                    onAuthenticationFailed = { reason ->
                        isAuthenticated = false
                        if (reason != "article-auth-unavailable") {
                            isRevoked = true
                        }
                        refreshSaveReady()
                    },
                    onSynced = { synced ->
                        isSynced = synced
                        if (synced) {
                            onSyncCompleted()
                        }
                        refreshSaveReady()
                    },
                    onDisconnect = {
                        isConnected = false
                        isAuthenticated = false
                        isSynced = false
                        refreshSaveReady()
                    },
                    onClose = { reason, code ->
                        isConnected = false
                        if (code == 4_403 || reason == "article-access-revoked") {
                            isRevoked = true
                        }
                        refreshSaveReady()
                    },
                    onStateless = ::handleStateless,
                    onSyncStatus = { saved ->
                        if (!saved && checkpointStatus == "saving") {
                            checkpointStatus = "failed"
                        }
                    },
                ),
        )

    private val engineSubscription: TiptapEditorSubscription =
        engine.subscribe { transaction ->
            if (transaction.documentChanged && transaction.origin != EditorOrigin.REMOTE) {
                val changed =
                    sync.applyLocalChange(
                        transaction.before.document.document,
                        transaction.after.document.document,
                    )
                if (changed) {
                    markEdited()
                }
                refreshPresence()
                publishLocalCursor()
            }
        }

    private val metadataSubscription =
        metadata.observe {
            val next = metadata.title
            if (next != title) {
                title = next
            }
        }

    private val awarenessSubscription =
        awareness.onUpdate { event ->
            if (event.origin == AwarenessOrigin.Local) return@onUpdate
            refreshPresence()
        }

    private val awarenessChangeSubscription =
        awareness.onChange { event ->
            if (event.origin == AwarenessOrigin.Local) return@onChange
            refreshPresence()
        }

    private val recoverySubscription =
        ydoc.onUpdate { _, _, _, _ ->
            scheduleRecoveryWrite()
        }

    private val remoteDocumentRemove: () -> Unit =
        sync.addRemoteDocumentListener { projected ->
            if (disposed) return@addRemoteDocumentListener
            val nextTitle = metadata.title
            if (nextTitle != title) title = nextTitle
            if (projected != engine.tiptapDocument) {
                engine.replaceDocument(
                    projected,
                    selection = engine.selection,
                    origin = EditorOrigin.REMOTE,
                    recordHistory = false,
                )
                binding.syncStateFromEngine()
                sync.syncBlockIds(engine.tiptapDocument)
            }
            refreshPresence()
        }

    init {
        awareness.setLocalStateField(
            "user",
            YValue.from(
                mapOf(
                    "name" to (userInfoName?.takeIf { it.isNotBlank() } ?: "Anonymous"),
                    "color" to (userInfoColor?.takeIf { it.isNotBlank() } ?: "#ffcc00"),
                ),
            ),
        )
        refreshPresence()
        scope.launch { binding.observeStateChanges() }
        localCursorJob =
            scope.launch {
                snapshotFlow { binding.state.selection }
                    .distinctUntilChanged()
                    .collect { publishLocalCursor() }
            }
        scope.launch { initialize() }
    }

    private suspend fun initialize() {
        val bytes =
            recoveryKey?.let { key ->
                awaitPreviousRecoveryWrite()
                if (disposed) return
                NativeRecoveryFlushCoordinator.await(key)
                if (disposed) return
                try {
                    recoveryStore.read(key)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    localState = "storage-error"
                    null
                }
            }
        if (disposed) return
        if (bytes != null) {
            if (bytes.isEmpty() || bytes.size > NATIVE_RECOVERY_MAX_BYTES) {
                localState = "storage-error"
            } else {
                try {
                    ydoc.applyUpdate(bytes, NativeRecoveryOrigin)
                    hasRecovery = true
                    localState = "local"
                    val restored = sync.readDocument()
                    if (restored != engine.tiptapDocument) {
                        engine.replaceDocument(
                            restored,
                            selection = engine.selection,
                            origin = EditorOrigin.REMOTE,
                            recordHistory = false,
                        )
                        binding.syncStateFromEngine()
                        sync.syncBlockIds(engine.tiptapDocument)
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    localState = "storage-error"
                }
            }
        }
        if (disposed) return
        title = metadata.title
        initialized = true
        provider.start()
        refreshSaveReady()
    }

    private fun onSyncCompleted() {
        val projected = sync.readDocument()
        val hasYjsContent = ydoc.getXmlFragment(TiptapYjsNames.FRAGMENT).length > 0
        if (!hasYjsContent) {
            val seed = parseInitialDocument()
            if (seed != null && seed != engine.tiptapDocument) {
                engine.replaceDocument(
                    seed,
                    selection = engine.selection,
                    origin = EditorOrigin.REMOTE,
                    recordHistory = false,
                )
                binding.syncStateFromEngine()
            }
            // An empty room must stay empty until the first edit; seeding a blank paragraph from
            // every concurrently opening client would merge duplicate empty paragraphs in Yjs.
            if (seed != null) {
                sync.writeLocalDocument(engine.tiptapDocument)
            }
            if (initialJsonStr.isNotBlank() && initialJsonStr.trim() != "{}" && seed == null) {
                statusNotice = NativeEditorStatusNotice.INITIAL_DOCUMENT_INVALID
            }
        } else if (projected != engine.tiptapDocument) {
            engine.replaceDocument(
                projected,
                selection = engine.selection,
                origin = EditorOrigin.REMOTE,
                recordHistory = false,
            )
            binding.syncStateFromEngine()
        }
        if (!initialTitleFallbackApplied) {
            initialTitleFallbackApplied = true
            if (initialTitle.isNotBlank() && metadata.title.isBlank()) {
                metadata.setTitle(initialTitle)
                title = initialTitle
            }
        }
        if (metadata.title.isNotEmpty() && title != metadata.title) {
            title = metadata.title
        }
        sync.syncBlockIds(engine.tiptapDocument)
        if (hasOfflineEdits) {
            hasOfflineEdits = false
            offlineEditSyncCount++
        }
        refreshPresence()
        publishLocalCursor()
        refreshSaveReady()
    }

    private fun parseInitialDocument(): TiptapDocument? {
        val raw = initialJsonStr.trim()
        if (raw.isEmpty() || raw == "{}") return null
        return runCatching {
            com.github.woodsmarshes.chat.core.document.TiptapCodec
                .decode(raw)
        }.getOrNull()
    }

    fun updateTitle(value: String) {
        if (!isWritable) return
        val clipped = value.take(512)
        if (clipped == title && metadata.title == clipped) return
        title = clipped
        metadata.setTitle(clipped)
        markEdited()
    }

    private fun markEdited() {
        editCounter++
        if (!isSynced) hasOfflineEdits = true
        checkpointStatus = ""
        draftJob?.cancel()
        draftJob =
            scope.launch {
                delay(2_000L)
                sendDraftCheckpoint()
            }
    }

    private suspend fun sendDraftCheckpoint() {
        if (!isSynced || !isWritable || disposed) return
        val requestId = Uuid.random().toString()
        val editedAtStart = editCounter
        checkpointStatus = "saving"
        val response =
            try {
                sendCheckpointRequest(requestId, draft = true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                null
            }
        if (response == null || response.string("error") != null) {
            checkpointStatus = "failed"
        } else {
            checkpointStatus = "saved"
            savedEditCounter = editedAtStart
        }
    }

    suspend fun saveVersion(requestId: String) {
        if (!isSynced || isReadOnlyRoom || authorizedScope == "readonly") {
            onSaveResult(requestId, null)
            return
        }
        val response =
            try {
                sendCheckpointRequest(requestId, draft = false)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                null
            }
        val revisionId = response?.string("revisionId")
        val error = response?.string("error")
        if (response == null || error != null || revisionId.isNullOrBlank()) {
            onSaveResult(requestId, null)
        } else {
            onSaveResult(requestId, revisionId)
        }
    }

    private suspend fun sendCheckpointRequest(
        requestId: String,
        draft: Boolean,
    ): JsonObject? {
        if (disposed) return null
        // Ensure every editable block has a stable id before committing a checkpoint.
        sync.syncBlockIds(engine.tiptapDocument)
        val deferred = CompletableDeferred<JsonObject>()
        checkpointWaiters[requestId] = PendingCheckpoint(deferred, draft)
        val payload = "article-checkpoint:" + (if (draft) "draft:" else "") + requestId
        val sent = provider.sendStateless(payload)
        if (!sent) {
            checkpointWaiters.remove(requestId)
            return null
        }
        val response =
            try {
                withTimeoutOrNull(12_000L) { deferred.await() }
            } finally {
                checkpointWaiters.remove(requestId)
            }
        return response
    }

    suspend fun historyCommand(builder: JsonObjectBuilder.() -> Unit): JsonObject {
        if (disposed) throw ArticleHistoryException(HistoryClientError.EDITOR_CLOSED)
        val requestId = Uuid.random().toString()
        val command =
            buildJsonObject {
                put("requestId", requestId)
                builder()
            }
        val deferred = CompletableDeferred<JsonObject>()
        historyWaiters[requestId] = deferred
        val sent = provider.sendStateless("article-history:$command")
        if (!sent) {
            historyWaiters.remove(requestId)
            throw ArticleHistoryException(HistoryClientError.NOT_SYNCED)
        }
        val response =
            try {
                withTimeout(15_000L) { deferred.await() }
            } catch (_: TimeoutCancellationException) {
                throw ArticleHistoryException(HistoryClientError.HISTORY_TIMEOUT)
            } finally {
                historyWaiters.remove(requestId)
            }
        response.string("error")?.let { throw IllegalStateException(it) }
        return response["data"] as? JsonObject ?: JsonObject(emptyMap())
    }

    fun refreshToken() {
        if (!provider.isAuthenticated || disposed) return
        scope.launch {
            try {
                provider.syncTokenIfChanged()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // The provider handles connection-level auth failures.
            }
        }
    }

    /** Resumes reconnect attempts immediately after the app becomes visible again. */
    fun onAppForegrounded() {
        if (disposed) return
        provider.setReconnectPaused(false)
        provider.ensureConnected()
        refreshToken()
    }

    /** Pauses reconnect attempts while minimized; an established socket stays connected. */
    fun onAppBackgrounded() {
        if (disposed) return
        provider.setReconnectPaused(true)
    }

    private fun handleStateless(payload: String) {
        when {
            payload.startsWith("article-checkpoint:") -> {
                val body = payload.removePrefix("article-checkpoint:")
                val response =
                    runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return
                val requestId = response.string("requestId") ?: return
                val pending = checkpointWaiters.remove(requestId) ?: return
                if (pending.draft && response.string("error") != null) {
                    checkpointStatus = "failed"
                }
                pending.deferred.complete(response)
            }

            payload.startsWith("article-history:") -> {
                val body = payload.removePrefix("article-history:")
                val response =
                    runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return
                val requestId = response.string("requestId") ?: return
                historyWaiters.remove(requestId)?.complete(response)
            }
        }
    }

    private fun scheduleRecoveryWrite() {
        val key = recoveryKey ?: return
        val generation = recoveryGeneration ?: return
        if (disposed) return
        localState = "storing"
        recoveryWriteJob?.cancel()
        recoveryWriteJob =
            scope.launch {
                delay(120L)
                val bytes =
                    try {
                        encodeStateAsUpdate(ydoc)
                    } catch (_: Throwable) {
                        localState = "storage-error"
                        return@launch
                    }
                if (bytes.size > NATIVE_RECOVERY_MAX_BYTES) {
                    localState = "storage-error"
                    return@launch
                }
                val handle = NativeRecoveryFlushCoordinator.beginWrite(key, generation) ?: return@launch
                try {
                    handle.awaitPrevious()
                    recoveryStore.write(key, bytes)
                    localState = "local"
                    hasRecovery = true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    localState = "storage-error"
                } finally {
                    NativeRecoveryFlushCoordinator.complete(handle)
                }
            }
    }

    private fun refreshPresence() {
        val states = awareness.getStates()
        collaborators = states.keys.count { it != awareness.clientId }
        val mapper = TiptapYjsCursorMapper(ydoc, engine.document)
        remoteCursors =
            states.entries.mapNotNull { (clientId, state) ->
                if (clientId == awareness.clientId) return@mapNotNull null
                val json = state.toJSON()
                val cursor = json[AWARENESS_CURSOR_FIELD] as? Map<*, *> ?: return@mapNotNull null
                val anchor = relativePositionFromAwarenessValue(cursor["anchor"]) ?: return@mapNotNull null
                val head = relativePositionFromAwarenessValue(cursor["head"]) ?: return@mapNotNull null
                val anchorRaw = mapper.rawOffsetForRelativePosition(anchor) ?: return@mapNotNull null
                val headRaw = mapper.rawOffsetForRelativePosition(head) ?: return@mapNotNull null
                val user = json["user"] as? Map<*, *>
                EditorRemoteCursor(
                    id = clientId.toString(),
                    name = (user?.get("name") as? String)?.takeIf { it.isNotBlank() } ?: "Anonymous",
                    color = parseAwarenessColor(user?.get("color") as? String),
                    anchor = anchorRaw,
                    head = headRaw,
                )
            }
    }

    private fun publishLocalCursor() {
        if (disposed) return
        if (!isWritable) {
            if (awareness.getLocalState()?.get(AWARENESS_CURSOR_FIELD) != null) {
                awareness.removeLocalStateField(AWARENESS_CURSOR_FIELD)
            }
            return
        }
        val selection = binding.state.selection
        val mapper = TiptapYjsCursorMapper(ydoc, engine.document)
        val anchor = mapper.relativePositionForRawOffset(selection.start)
        val head = mapper.relativePositionForRawOffset(selection.end)
        if (anchor == null || head == null) {
            if (awareness.getLocalState()?.get(AWARENESS_CURSOR_FIELD) != null) {
                awareness.removeLocalStateField(AWARENESS_CURSOR_FIELD)
            }
            return
        }
        val cursor =
            YValue.from(
                mapOf(
                    "anchor" to relativePositionToJSON(anchor),
                    "head" to relativePositionToJSON(head),
                ),
            )
        if (awareness.getLocalState()?.get(AWARENESS_CURSOR_FIELD) != cursor) {
            awareness.setLocalStateField(AWARENESS_CURSOR_FIELD, cursor)
        }
    }

    private fun relativePositionFromAwarenessValue(value: Any?): RelativePosition? {
        val normalized = normalizeAwarenessValue(value) as? Map<*, *> ?: return null
        val json = LinkedHashMap<String, Any?>()
        normalized.forEach { (key, nested) ->
            if (key is String) json[key] = nested
        }
        return try {
            createRelativePositionFromJSON(json)
        } catch (_: Throwable) {
            null
        }
    }

    private fun normalizeAwarenessValue(value: Any?): Any? =
        when (value) {
            is Map<*, *> -> {
                val normalized = LinkedHashMap<String, Any?>()
                value.forEach { (key, nested) ->
                    if (key is String) normalized[key] = normalizeAwarenessValue(nested)
                }
                normalized
            }

            is List<*> -> {
                value.map(::normalizeAwarenessValue)
            }

            else -> {
                value
            }
        }

    private fun parseAwarenessColor(value: String?): Color {
        val hex =
            value
                ?.trim()
                ?.removePrefix("#")
                ?.takeIf { candidate ->
                    (candidate.length == 6 || candidate.length == 8) &&
                        candidate.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                } ?: "ffcc00"
        val parsed = hex.toLong(16)
        val argb = if (hex.length == 6) 0xff000000L or parsed else parsed
        return Color(argb)
    }

    private fun refreshSaveReady() {
        val ready = canSaveVersion
        if (ready != saveReadyReported) {
            saveReadyReported = ready
            onSaveReady(ready)
        }
    }

    internal suspend fun awaitRecoveryFlush() {
        finalRecoveryFlushJob?.join()
    }

    override fun close() {
        if (disposed) return
        disposed = true
        draftJob?.cancel()
        draftJob = null
        localCursorJob?.cancel()
        localCursorJob = null
        recoveryWriteJob?.cancel()
        recoveryWriteJob = null
        val key = recoveryKey
        val generation = recoveryGeneration
        if (key != null && generation != null && initialized) {
            val bytes =
                try {
                    encodeStateAsUpdate(ydoc)
                } catch (_: Throwable) {
                    null
                }
            val handle =
                if (bytes != null && bytes.isNotEmpty() && bytes.size <= NATIVE_RECOVERY_MAX_BYTES) {
                    NativeRecoveryFlushCoordinator.beginWrite(key, generation)
                } else {
                    null
                }
            if (handle != null && bytes != null) {
                val flushScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
                finalRecoveryFlushJob =
                    flushScope.launch {
                        try {
                            handle.awaitPrevious()
                            recoveryStore.write(key, bytes)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Throwable) {
                            // Best effort final recovery flush.
                        } finally {
                            NativeRecoveryFlushCoordinator.complete(handle)
                            flushScope.cancel()
                        }
                    }
            }
        }
        saveReadyReported = false
        onSaveReady(false)
        provider.destroy()
        remoteDocumentRemove()
        sync.close()
        awareness.close()
        engineSubscription.dispose()
        binding.dispose()
        metadataSubscription.close()
        awarenessSubscription.close()
        awarenessChangeSubscription.close()
        recoverySubscription.close()
        for (deferred in historyWaiters.values.toList()) deferred.cancel()
        historyWaiters.clear()
        for (pending in checkpointWaiters.values.toList()) {
            pending.deferred.completeExceptionally(IllegalStateException("Editor session closed"))
        }
        checkpointWaiters.clear()
    }
}

internal const val AWARENESS_CURSOR_FIELD = "cursor"

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonElement)?.let { element ->
        element.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull
    }
