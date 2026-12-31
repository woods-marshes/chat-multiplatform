package com.github.woodsmarshes.chat.feature.chat.ui

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.github.michaelbull.result.onErr
import com.github.michaelbull.result.onOk
import com.github.woodsmarshes.chat.core.contract.api.FileUploadLimits
import com.github.woodsmarshes.chat.core.data.repository.ConversationRepository
import com.github.woodsmarshes.chat.core.data.repository.MessageRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.presentation.ConversationHeader
import com.github.woodsmarshes.chat.core.model.presentation.ConversationUiModel
import com.github.woodsmarshes.chat.core.model.presentation.MessageState
import com.github.woodsmarshes.chat.core.model.presentation.MessageUiModel
import com.github.woodsmarshes.chat.core.model.presentation.SenderUser
import com.github.woodsmarshes.chat.core.network.api.rest.FileApi
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.network.ktor.StaleRequestGenerationException
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import com.github.woodsmarshes.chat.core.ui.utils.formatFileSize
import com.github.woodsmarshes.chat.feature.chat.model.ChatUiState
import com.github.woodsmarshes.chat.feature.chat.model.MediaFileTyper
import com.github.woodsmarshes.chat.feature.chat.model.PendingMediaUpload
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
@Stable
class ChatViewModel(
    conversationId: String,
    private val isGroup: Boolean,
    private val messageRepository: MessageRepository,
    private val userRepository: UserRepository,
    private val conversationRepository: ConversationRepository,
    private val fileApi: FileApi,
) : ViewModel() {
    val connectionState = messageRepository.connectionState

    private val log = KotlinLogging.logger {}

    // User-facing strings for ViewModel-produced messages (no CompositionLocal here).
    private val strings = getLocaleStrings()

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    // Optimistic media messages live outside the database until upload succeeds,
    // so the outbox never sends placeholder content to the server.
    private val _pendingMediaUploads = MutableStateFlow<List<PendingMediaUpload>>(emptyList())
    val pendingMediaUploads: StateFlow<List<PendingMediaUpload>> = _pendingMediaUploads.asStateFlow()

    /** Keyed by pending upload id; null means indeterminate progress. */
    private val _mediaUploadProgress = MutableStateFlow<Map<Uuid, Float?>>(emptyMap())
    val mediaUploadProgress: StateFlow<Map<Uuid, Float?>> = _mediaUploadProgress.asStateFlow()

    private val pendingMediaBytes = mutableMapOf<Uuid, ByteArray>()

    // Conversation top bar streams live OUTSIDE uiState for the same reason as
    // the draft input: the 1s typing ticker must not invalidate every scope
    // reading uiState (most importantly the message list).
    private val _chatHeader = MutableStateFlow<ConversationHeader?>(null)
    val chatHeader: StateFlow<ConversationHeader?> = _chatHeader.asStateFlow()
    private val isArchived get() = _chatHeader.value?.isArchived == true

    private val _typingUsers = MutableStateFlow<List<SenderUser>>(emptyList())
    val typingUsers: StateFlow<List<SenderUser>> = _typingUsers.asStateFlow()

    private val _memberCount = MutableStateFlow<Int?>(null)
    val memberCount: StateFlow<Int?> = _memberCount.asStateFlow()

    /**
     * Draft input as its own stream: keystrokes must not invalidate the
     * scopes reading [uiState] (the message list above all), so the input
     * bar collects this separately in its own recompose scope.
     */
    private var draftRevision = 0L
    private var replyRevision = 0L
    private val _input = MutableStateFlow(TextFieldValue())
    val input: StateFlow<TextFieldValue> = _input.asStateFlow()

    private val conversationUuid: Uuid? = runCatching { Uuid.parse(conversationId) }.getOrNull()

    private var isTypingActive = false
    private var lastTypingSentAt = 0L
    private var lastReportedReadMessageId: Uuid? = null
    private var typingStopJob: Job? = null
    private var forwardJob: Job? = null

    /** Conversation picker data for the forward dialog. */
    val forwardTargets: Flow<List<ConversationUiModel>> =
        flow {
            emitAll(conversationRepository.getConversationListFlow().map { items -> items.filterNot { it.isArchived } })
        }

    init {
        viewModelScope.launch {
            userRepository
                .getMeFlow()
                .map { it?.id }
                .collectLatest { ownUserId ->
                    _uiState.update { it.copy(ownUserId = ownUserId) }
                }
        }

        val convId = conversationUuid
        if (convId != null) {
            // Chat header: live title/avatar from Room (group profile or peer user).
            viewModelScope.launch {
                conversationRepository.getConversationHeaderFlow(convId).collect { header ->
                    if (isArchived && header?.isArchived != true) return@collect
                    val newlyArchived = !isArchived && header?.isArchived == true
                    _chatHeader.value = header
                    if (newlyArchived) {
                        clearReplyTo()
                        clearSelection()
                        dismissForward()
                        clearPendingMediaUploads()
                        typingStopJob?.cancel()
                        isTypingActive = false
                    }
                }
            }

            // Members + typing indicator, combined with a 1s ticker so stale
            // typing entries (lost "stopped" event) age out on screen.
            // distinctUntilChanged keeps the ticker from re-emitting identical
            // state every second, and the dedicated streams above confine each
            // update to the top bar scopes only.
            viewModelScope.launch {
                combine(
                    conversationRepository.getGroupMembersFlow(convId),
                    messageRepository.getTypingUsersFlow(convId),
                    userRepository.getMeFlow(),
                    tickerFlow(),
                ) { members, typing, me, _ ->
                    val now = Clock.System.now().toEpochMilliseconds()
                    // The server echoes typing events back to the sender's own
                    // sessions, so exclude the local user explicitly.
                    val activeTypingUsers =
                        typing
                            .filterValues { now - it < TYPING_VISIBLE_MS }
                            .keys
                            .filterNot { it == me?.id }
                            .let { ids -> members.filter { it.id in ids } }
                    members to activeTypingUsers
                }.distinctUntilChanged()
                    .collectLatest { (members, activeTypingUsers) ->
                        _typingUsers.value = activeTypingUsers
                        _memberCount.value = if (isGroup) members.size else null
                    }
            }
        }
    }

    /** Newest stored message outside the paged viewport window; drives arrival detection. */
    val latestMessage: Flow<MessageUiModel?> =
        conversationUuid?.let { convId -> messageRepository.getLatestMessageFlow(convId) } ?: flowOf(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: Flow<PagingData<MessageUiModel>> =
        userRepository
            .getMeFlow()
            .map { it?.id }
            .distinctUntilChanged()
            .onEach { userId ->
                log.info { "[ChatVM-messages] getMeFlow emitted userId=$userId" }
            }.flatMapLatest { ownUserId ->
                val uid = ownUserId ?: return@flatMapLatest flowOf(pendingMessagePage())
                log.info { "[ChatVM-messages] flatMapLatest calling getMessages(ownUserId=$uid)" }
                conversationUuid?.let { convId ->
                    messageRepository.getMessages(
                        ownUserId = uid,
                        conversationId = convId,
                        isGroup = isGroup,
                    )
                } ?: flowOf(PagingData.empty())
            }.onEach {
                log.info { "[ChatVM-messages] got new PagingData from getMessages" }
            }.cachedIn(viewModelScope)

    /**
     * Reports the messages currently visible in the chat viewport. Only
     * persisted messages are eligible for read receipts; local pending and
     * failed bubbles must never advance the server read cursor.
     */
    fun onMessagesVisible(messages: List<MessageUiModel>) {
        if (isArchived) return
        val conversationId = conversationUuid ?: return
        val readMessageId =
            messages
                .asSequence()
                .filter { it.conversationId == conversationId }
                .filter { it.revokedAt == null }
                .filter { it.isReadReceiptEligible }
                .filter { it.sendStatus == MessageState.Completed }
                .map { it.id }
                .maxOrNull() ?: return

        val lastReported = lastReportedReadMessageId
        if (lastReported != null && readMessageId <= lastReported) return
        lastReportedReadMessageId = readMessageId
        viewModelScope.launch {
            messageRepository.markAsRead(conversationId, readMessageId)
        }
    }

    fun onInputChanged(value: TextFieldValue) {
        if (isArchived) return
        val contentChanged = _input.value.text != value.text
        if (contentChanged) draftRevision++
        _input.value = value
        if (contentChanged) onTextInputChanged(value.text)
    }

    fun insertEmoji(emoji: String) {
        val input = _input.value
        val newText =
            input.text.substring(0, input.selection.start) +
                emoji +
                input.text.substring(input.selection.end)
        val newCursor = input.selection.start + emoji.length
        onInputChanged(
            input.copy(
                text = newText,
                selection =
                    androidx.compose.ui.text
                        .TextRange(newCursor),
                composition = null,
            ),
        )
    }

    fun sendMessage() {
        val text = _input.value.text
        if (text.isBlank()) return

        sendContent(
            text = text,
            replyToMessageId = _uiState.value.replyToMessage?.id,
        )
    }

    /**
     * Retry a failed bubble by re-sending the SAME record, never by sending its text again:
     * a fresh send mints a new request id, which leaves the failed bubble in place and makes
     * the server store a second message when the first attempt had actually been delivered.
     * The draft box is deliberately untouched — a message restored from the database has no
     * draft behind it.
     */
    fun retryMessage(message: MessageUiModel) {
        if (isArchived || _uiState.value.isSending) return

        _uiState.update { it.copy(isSending = true) }
        viewModelScope.launch {
            messageRepository
                .retryMessage(message.id)
                .onOk {
                    _uiState.update { it.copy(isSending = false, error = null) }
                }.onErr { error ->
                    log.warn { "[ChatVM] retryMessage failed: ${error.message}" }
                    _uiState.update { it.copy(isSending = false, error = strings.sendFailed) }
                }
        }
    }

    /**
     * Validates a picked file, reads it, uploads it and eventually sends the
     * server-enriched content (dimensions, blurhash, waveform, ...) through the
     * durable outbox. The sending flag covers the read too, so rapid picker
     * results cannot silently race past each other.
     */
    fun sendMediaFile(
        fileName: String,
        fileSize: Long,
        readBytes: suspend () -> ByteArray,
    ) {
        if (isArchived) return
        if (_uiState.value.isSending) {
            _uiState.update { it.copy(error = strings.mediaUploadBusy) }
            return
        }
        val conversationId = conversationUuid ?: return
        if (fileName.isBlank() || fileSize <= 0L) {
            _uiState.update { it.copy(error = strings.mediaUploadFailed) }
            return
        }

        val fileType = MediaFileTyper.infer(fileName)
        val maxBytes = FileUploadLimits.maxBytes(fileType)
        if (fileSize > maxBytes) {
            _uiState.update {
                it.copy(error = strings.mediaFileTooLargeFmt(formatFileSize(maxBytes)))
            }
            return
        }

        val pending =
            PendingMediaUpload(
                id = Uuid.generateV7(),
                fileName = fileName,
                fileType = fileType,
                size = fileSize,
                createdAt = Clock.System.now(),
                replyToMessageId = _uiState.value.replyToMessage?.id,
            )
        _pendingMediaUploads.update { it + pending }
        // Indeterminate until the local read finishes and the HTTP upload starts.
        _mediaUploadProgress.update { it + (pending.id to null) }
        _uiState.update { it.copy(isSending = true) }
        viewModelScope.launch {
            val bytes =
                try {
                    readBytes()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.warn(e) { "[ChatVM] media read failed for ${pending.fileName}" }
                    null
                }
            if (isArchived) {
                clearPendingMediaUploads()
                _uiState.update { it.copy(isSending = false) }
                return@launch
            }
            when {
                bytes == null || bytes.isEmpty() -> {
                    removePendingMediaUpload(pending.id)
                    _uiState.update { it.copy(isSending = false, error = strings.mediaUploadFailed) }
                }

                bytes.size.toLong() > maxBytes -> {
                    removePendingMediaUpload(pending.id)
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            error = strings.mediaFileTooLargeFmt(formatFileSize(maxBytes)),
                        )
                    }
                }

                else -> {
                    val ready = pending.copy(size = bytes.size.toLong())
                    _pendingMediaUploads.update { list ->
                        list.map { if (it.id == pending.id) ready else it }
                    }
                    pendingMediaBytes[pending.id] = bytes
                    _mediaUploadProgress.update { it + (pending.id to 0f) }
                    uploadAndSendPendingMedia(ready, bytes, conversationId)
                }
            }
        }
    }

    /** Convenience entry point for bytes that were already read elsewhere. */
    fun sendMediaFile(
        fileName: String,
        bytes: ByteArray,
    ) {
        sendMediaFile(fileName, bytes.size.toLong()) { bytes }
    }

    /**
     * Retries a failed pending bubble in place. A failed upload reuses the kept
     * bytes; a failed outbox send reuses the uploaded media without uploading
     * the file a second time.
     */
    fun retryMediaUpload(id: Uuid) {
        if (isArchived) return
        if (_uiState.value.isSending) {
            _uiState.update { it.copy(error = strings.mediaUploadBusy) }
            return
        }
        val conversationId = conversationUuid ?: return
        val pending = _pendingMediaUploads.value.firstOrNull { it.id == id && it.failed } ?: return
        val retrying = pending.copy(failed = false)
        val uploaded = pending.uploadedContent
        if (uploaded != null) {
            _pendingMediaUploads.update { list ->
                list.map { if (it.id == id) retrying else it }
            }
            _mediaUploadProgress.update { it + (id to 1f) }
            _uiState.update { it.copy(isSending = true) }
            viewModelScope.launch {
                sendUploadedMediaMessage(retrying, uploaded, conversationId)
            }
            return
        }

        val bytes = pendingMediaBytes[id]
        if (bytes == null) {
            _uiState.update { it.copy(error = strings.mediaUploadFailed) }
            return
        }
        _pendingMediaUploads.update { list ->
            list.map { if (it.id == id) retrying else it }
        }
        _mediaUploadProgress.update { it + (id to 0f) }
        _uiState.update { it.copy(isSending = true) }
        viewModelScope.launch {
            uploadAndSendPendingMedia(retrying, bytes, conversationId)
        }
    }

    private suspend fun uploadAndSendPendingMedia(
        pending: PendingMediaUpload,
        bytes: ByteArray,
        conversationId: Uuid,
    ) {
        val uploaded =
            try {
                fileApi.uploadFile(
                    bytes = bytes,
                    fileName = pending.fileName,
                    fileType = pending.fileType,
                    onProgress = { bytesSent, total ->
                        if (!isArchived) {
                            val fraction =
                                total?.takeIf { it > 0L }?.let {
                                    (bytesSent.toDouble() / it.toDouble()).coerceIn(0.0, 1.0).toFloat()
                                }
                            updateMediaUploadProgress(pending.id, fraction)
                        }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn(e) { "[ChatVM] media upload failed for ${pending.fileName}" }
                null
            }

        if (isArchived) {
            clearPendingMediaUploads()
            _uiState.update { it.copy(isSending = false) }
            return
        }
        if (uploaded == null) {
            _pendingMediaUploads.update { list ->
                list.map { if (it.id == pending.id) it.copy(failed = true) else it }
            }
            _mediaUploadProgress.update { it - pending.id }
            pendingMediaBytes[pending.id] = bytes
            _uiState.update { it.copy(isSending = false, error = null) }
            return
        }

        // The server now owns the bytes; keep only the processed content so a
        // later send failure can be retried without uploading the file again.
        pendingMediaBytes.remove(pending.id)
        val ready = pending.copy(failed = false, uploadedContent = uploaded)
        _pendingMediaUploads.update { list ->
            list.map { if (it.id == pending.id) ready else it }
        }
        sendUploadedMediaMessage(ready, uploaded, conversationId)
    }

    private suspend fun sendUploadedMediaMessage(
        pending: PendingMediaUpload,
        content: MediaContent,
        conversationId: Uuid,
    ) {
        // Keep the placeholder and its uploaded content through the outbox
        // handoff; a failure marks the same bubble retryable instead of losing it.
        messageRepository
            .sendMessage(
                conversationId = conversationId,
                content = content,
                replyToMessageId = pending.replyToMessageId,
            ).onOk {
                removePendingMediaUpload(pending.id)
                if (_uiState.value.replyToMessage?.id == pending.replyToMessageId) clearReplyTo()
                _uiState.update { it.copy(isSending = false, error = null) }
            }.onErr {
                log.warn { "[ChatVM] media sendMessage failed: ${it.message}" }
                _mediaUploadProgress.update { it - pending.id }
                _pendingMediaUploads.update { list ->
                    list.map {
                        if (it.id == pending.id) {
                            it.copy(failed = true, uploadedContent = content)
                        } else {
                            it
                        }
                    }
                }
                _uiState.update { it.copy(isSending = false, error = strings.sendFailed) }
            }
    }

    private fun updateMediaUploadProgress(
        id: Uuid,
        fraction: Float?,
    ) {
        _mediaUploadProgress.update { current ->
            val previous = current[id]
            when {
                previous == fraction -> current
                fraction != null && previous != null && fraction < 1f && abs(fraction - previous) < 0.01f -> current
                else -> current + (id to fraction)
            }
        }
    }

    private fun removePendingMediaUpload(id: Uuid) {
        pendingMediaBytes.remove(id)
        _pendingMediaUploads.update { list -> list.filterNot { it.id == id } }
        _mediaUploadProgress.update { it - id }
    }

    private fun clearPendingMediaUploads() {
        pendingMediaBytes.clear()
        _pendingMediaUploads.value = emptyList()
        _mediaUploadProgress.value = emptyMap()
    }

    internal suspend fun loadPrivateMedia(
        path: String,
        generation: Long?,
    ): MediaTicketResult {
        val conversation = conversationUuid ?: return MediaTicketResult.Unavailable
        return try {
            fileApi.playbackTicket(path, conversation, generation)
        } catch (e: CancellationException) {
            throw e
        } catch (_: StaleRequestGenerationException) {
            MediaTicketResult.Unavailable
        } catch (_: Exception) {
            MediaTicketResult.Failed
        }
    }

    suspend fun downloadFileContent(content: FileContent): ByteArray? {
        val path = content.url.takeIf { it.startsWith("/") } ?: return null
        return try {
            fileApi.downloadFileContent(path, conversationUuid ?: return null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn(e) { "[ChatVM] file download failed: ${content.fileName}" }
            null
        }
    }

    private fun sendContent(
        text: String,
        replyToMessageId: Uuid?,
    ) {
        // A double tap must not create a second message: the repository mints a fresh
        // request id per call, so the duplicate would be a real second bubble.
        if (isArchived || _uiState.value.isSending) return
        val conversationId = conversationUuid ?: return

        val submittedDraftRevision = draftRevision
        val submittedReplyRevision = replyRevision
        log.info { "[ChatVM] sendMessage triggered" }

        _uiState.update { it.copy(isSending = true) }

        viewModelScope.launch {
            val result =
                messageRepository.sendMessage(
                    conversationId = conversationId,
                    content = TextContent(text),
                    replyToMessageId = replyToMessageId,
                )
            result
                .onOk {
                    log.info { "[ChatVM] sendMessage result OK" }
                    // Repository success accepts the local outbox submission, not server delivery.
                    if (draftRevision == submittedDraftRevision) {
                        onInputChanged(TextFieldValue())
                    }
                    if (replyRevision == submittedReplyRevision) clearReplyTo()
                    _uiState.update { it.copy(isSending = false, error = null) }
                }.onErr {
                    log.warn { "[ChatVM] sendMessage result ERR: ${it.message}" }
                    _uiState.update { it.copy(isSending = false, error = strings.sendFailed) }
                }
            if (draftRevision == submittedDraftRevision || _input.value.text.isBlank()) {
                stopTyping(conversationId)
            }
        }
    }

    fun setReplyTo(message: MessageUiModel) {
        if (isArchived || message.revokedAt != null) return
        if (_uiState.value.replyToMessage?.id != message.id) replyRevision++
        _uiState.update { it.copy(replyToMessage = message) }
    }

    /** Called by the UI after an error has been displayed once. */
    fun consumeError() {
        _uiState.update { it.copy(error = null) }
    }

    fun clearReplyTo() {
        if (_uiState.value.replyToMessage != null) replyRevision++
        _uiState.update { it.copy(replyToMessage = null) }
    }

    /**
     * Swipe-to-reply toggle: swiping the message that is already the reply
     * target cancels the reply instead of re-setting it.
     */
    fun toggleReplyTo(message: MessageUiModel) {
        if (_uiState.value.replyToMessage?.id == message.id) {
            clearReplyTo()
        } else {
            setReplyTo(message)
        }
    }

    // ---------------- Multi-select ----------------

    fun enterSelection(message: MessageUiModel) {
        if (isArchived || message.revokedAt != null) return
        _uiState.update {
            it.copy(
                selectionMode = true,
                selectedMessages = listOf(message),
            )
        }
    }

    fun toggleSelection(message: MessageUiModel) {
        if (isArchived || message.revokedAt != null) return
        if (!_uiState.value.selectionMode) {
            enterSelection(message)
            return
        }
        val current = _uiState.value.selectedMessages
        val updated =
            if (current.any { it.id == message.id }) {
                current.filterNot { it.id == message.id }
            } else {
                current + message
            }
        _uiState.update {
            it.copy(
                selectionMode = updated.isNotEmpty(),
                selectedMessages = updated,
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectionMode = false,
                selectedMessages = emptyList(),
            )
        }
    }

    // ---------------- Forward ----------------

    fun startForward(messages: List<MessageUiModel>) {
        if (isArchived) return
        val forwardable = messages.filter { it.revokedAt == null }
        if (forwardable.isEmpty()) return
        _uiState.update { it.copy(forwardingMessages = forwardable) }
    }

    fun dismissForward() {
        if (!_uiState.value.isForwarding) {
            _uiState.update { it.copy(forwardingMessages = emptyList()) }
        }
    }

    /**
     * Resends the selected messages' content into the target conversation,
     * sequentially, preserving order.
     */
    fun forwardMessages(targetConversationId: Uuid) {
        if (isArchived) return
        val messages = _uiState.value.forwardingMessages.filter { it.revokedAt == null }
        if (messages.isEmpty()) {
            _uiState.update { it.copy(forwardingMessages = emptyList()) }
            return
        }
        // A second tap on the target dialog would cancel the running job after it already
        // sent part of the batch and resend everything, duplicating the forwarded messages.
        if (_uiState.value.isForwarding) return
        forwardJob?.cancel()
        forwardJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isForwarding = true) }
                var failed = 0
                for (message in messages) {
                    if (isArchived) break
                    messageRepository
                        .sendMessage(
                            conversationId = targetConversationId,
                            content = message.content,
                        ).onErr { failed++ }
                }
                _uiState.update {
                    it.copy(
                        isForwarding = false,
                        forwardingMessages = emptyList(),
                        error = if (failed > 0) strings.forwardFailed else null,
                    )
                }
            }
    }

    fun setReplyToAndClearSelection(message: MessageUiModel) {
        setReplyTo(message)
        clearSelection()
    }

    fun clearReplyToAndSelection() {
        clearReplyTo()
        clearSelection()
    }

    // ---------------- Typing indicator ----------------

    private fun onTextInputChanged(text: String) {
        val convId = conversationUuid ?: return
        typingStopJob?.cancel()

        if (text.isBlank()) {
            stopTyping(convId)
            return
        }
        if (!isTypingActive) {
            isTypingActive = true
            sendTyping(convId, true)
        } else {
            // Keep-alive so peers do not age the indicator out mid-typing.
            val now = Clock.System.now().toEpochMilliseconds()
            if (now - lastTypingSentAt > TYPING_KEEPALIVE_MS) {
                sendTyping(convId, true)
            }
        }
        typingStopJob =
            viewModelScope.launch {
                delay(TYPING_IDLE_STOP_MS)
                stopTyping(convId)
            }
    }

    private fun sendTyping(
        conversationId: Uuid,
        isTyping: Boolean,
    ) {
        lastTypingSentAt = Clock.System.now().toEpochMilliseconds()
        viewModelScope.launch {
            messageRepository.sendTyping(conversationId, isTyping)
        }
    }

    private fun stopTyping(conversationId: Uuid?) {
        if (conversationId == null || isArchived) return
        if (isTypingActive) {
            isTypingActive = false
            sendTyping(conversationId, false)
        }
    }

    private fun tickerFlow() =
        flow {
            while (true) {
                emit(Unit)
                delay(TYPING_TICK_MS)
            }
        }

    private companion object {
        /** How long a typing entry stays visible since its last event. */
        const val TYPING_VISIBLE_MS = 4_000L

        /** Re-announce typing at this interval while the user keeps typing. */
        const val TYPING_KEEPALIVE_MS = 2_500L

        /** Stop announcing typing after this idle time without keystrokes. */
        const val TYPING_IDLE_STOP_MS = 3_000L

        const val TYPING_TICK_MS = 1_000L
    }
}

/** Missing session identity is pending initialization, not an empty conversation. */
internal fun pendingMessagePage(): PagingData<MessageUiModel> =
    PagingData.empty(
        sourceLoadStates =
            LoadStates(
                refresh = LoadState.Loading,
                prepend = LoadState.NotLoading(false),
                append = LoadState.NotLoading(false),
            ),
    )
