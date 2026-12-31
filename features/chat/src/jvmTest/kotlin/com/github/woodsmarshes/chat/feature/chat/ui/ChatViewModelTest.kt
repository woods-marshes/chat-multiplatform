package com.github.woodsmarshes.chat.feature.chat.ui

import androidx.compose.ui.text.input.TextFieldValue
import androidx.paging.PagingData
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.woodsmarshes.chat.core.contract.api.FileUploadLimits
import com.github.woodsmarshes.chat.core.data.repository.ConversationRepository
import com.github.woodsmarshes.chat.core.data.repository.MessageRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageContent
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.PrivacySetting
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.UserPreference
import com.github.woodsmarshes.chat.core.model.UserSetting
import com.github.woodsmarshes.chat.core.model.error.MessageError
import com.github.woodsmarshes.chat.core.model.presentation.ConversationHeader
import com.github.woodsmarshes.chat.core.model.presentation.ConversationUiModel
import com.github.woodsmarshes.chat.core.model.presentation.LastMessageInfo
import com.github.woodsmarshes.chat.core.model.presentation.MessageState
import com.github.woodsmarshes.chat.core.model.presentation.MessageUiModel
import com.github.woodsmarshes.chat.core.model.presentation.SenderUser
import com.github.woodsmarshes.chat.core.network.api.rest.FileApi
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * State-logic tests for [ChatViewModel].
 *
 * ChatViewModel launches infinite collectors (typing ticker et al.) in its
 * init block. kotlinx.coroutines.test.runTest would hang waiting for the
 * virtual-time scheduler to go idle (the ticker reschedules forever), so the
 * tests use runBlocking with Main routed to an UnconfinedTestDispatcher:
 * viewModelScope coroutines run eagerly on the unconfined dispatcher, the
 * ticker's delays simply never fire, and the JVM exits without waiting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {
    private val conversationId = Uuid.parse("00000000-0000-0000-0000-000000000001")

    private val sentMessages = mutableListOf<Pair<Uuid, MessageContent>>()
    private val sentReplies = mutableListOf<Pair<Uuid, Uuid?>>()
    private val typingSignals = mutableListOf<Pair<Uuid, Boolean>>()
    private val retriedMessageIds = mutableListOf<Uuid>()
    private val readReceipts = mutableListOf<Pair<Uuid, Uuid>>()
    private val lastMessageId = Uuid.parse("00000000-0000-0000-0000-000000000002")
    private var sendError: MessageError? = null
    private var sendInvocations = 0
    private var sendGate: (suspend () -> Unit)? = null

    private fun withViewModel(
        conversationFlow: Flow<List<ConversationUiModel>> = emptyFlow(),
        header: Flow<ConversationHeader?> = MutableStateFlow(null),
        fileApi: FileApi = mockk(relaxed = true),
        block: (ChatViewModel) -> Unit,
    ) {
        val messageRepository =
            FakeMessageRepository(
                onSend = { id, content, replyTo ->
                    sentMessages += id to content
                    sentReplies += id to replyTo
                },
                onSendStarted = { sendInvocations++ },
                onSendGate = { sendGate?.invoke() },
                sendError = { sendError },
                onTyping = { id, isTyping -> typingSignals += id to isTyping },
                onRetry = { messageId -> retriedMessageIds += messageId },
                onMarkAsRead = { id, messageId -> readReceipts += id to messageId },
            )
        val userRepository = FakeUserRepository(MutableStateFlow(null))
        val conversationRepository =
            FakeConversationRepository(
                conversations = conversationFlow,
                header = header,
            )
        val vm =
            ChatViewModel(
                conversationId = conversationId.toString(),
                isGroup = true,
                messageRepository = messageRepository,
                userRepository = userRepository,
                conversationRepository = conversationRepository,
                fileApi = fileApi,
            )
        block(vm)
    }

    @Test
    fun invalidConversationIdDoesNotCrash() {
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher())
            try {
                val vm =
                    ChatViewModel(
                        conversationId = "not-a-uuid",
                        isGroup = false,
                        messageRepository = FakeMessageRepository(),
                        userRepository = FakeUserRepository(MutableStateFlow(null)),
                        conversationRepository = FakeConversationRepository(),
                        fileApi = mockk(relaxed = true),
                    )
                assertNull(vm.chatHeader.value)
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun visibleMessagesMarkOnlyCompletedMessagesAndDeduplicateReceipts() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val completed = testMessage("visible-completed")
                val sending = testMessage("visible-sending").copy(sendStatus = MessageState.Sending)
                val failed =
                    testMessage("visible-failed").copy(
                        sendStatus = MessageState.SendFailed("offline"),
                    )
                val revoked =
                    testMessage("visible-revoked").copy(
                        revokedAt = Instant.fromEpochMilliseconds(1),
                    )
                val foreignConversation =
                    completed.copy(
                        id = testMessage("foreign-id").id,
                        conversationId = Uuid.parse("00000000-0000-0000-0000-000000000099"),
                    )

                vm.onMessagesVisible(listOf(sending, failed, revoked, foreignConversation, completed, completed))
                vm.onMessagesVisible(listOf(completed, completed))

                assertEquals(listOf(conversationId to completed.id), readReceipts)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun olderVisibleMessagesDoNotMoveReadReceiptBackwards() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val newer =
                    testMessage("older-visible-check").copy(
                        id = Uuid.parse("00000000-0000-0000-0000-000000000102"),
                    )
                val older = newer.copy(id = Uuid.parse("00000000-0000-0000-0000-000000000101"))

                vm.onMessagesVisible(listOf(newer))
                vm.onMessagesVisible(listOf(older))
                vm.onMessagesVisible(listOf(newer))

                assertEquals(listOf(conversationId to newer.id), readReceipts)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun openingChatDoesNotAutomaticallyMarkLatestMessageRead() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val latest =
                LastMessageInfo(
                    id = lastMessageId,
                    content = TextContent("latest message"),
                    renderType = MessageRenderType.TEXT,
                    createdAt = Instant.fromEpochMilliseconds(1),
                )
            withViewModel(
                conversationFlow =
                    MutableStateFlow(
                        listOf(
                            ConversationUiModel(
                                id = conversationId,
                                type = com.github.woodsmarshes.chat.core.model.ConversationType.GROUP,
                                lastMessage = latest,
                            ),
                        ),
                    ),
            ) {
                assertTrue(readReceipts.isEmpty())
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun longPressEntersSelectionAndTogglesOff() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val message = testMessage("m1")

                vm.enterSelection(message)
                assertTrue(vm.uiState.value.selectionMode)
                assertEquals(1, vm.uiState.value.selectedMessages.size)

                vm.toggleSelection(message)
                assertFalse(vm.uiState.value.selectionMode)
                assertEquals(0, vm.uiState.value.selectedMessages.size)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun selectionSupportsMultipleMessages() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val m1 = testMessage("m1")
                val m2 = testMessage("m2")

                vm.enterSelection(m1)
                vm.toggleSelection(m2)
                assertEquals(2, vm.uiState.value.selectedMessages.size)

                vm.toggleSelection(m1)
                assertEquals(
                    listOf(m2.id),
                    vm.uiState.value.selectedMessages
                        .map { it.id },
                )
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun replyToggleSetsThenClearsSameMessage() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val message = testMessage("reply-target")

                vm.toggleReplyTo(message)
                assertEquals(
                    message.id,
                    vm.uiState.value.replyToMessage
                        ?.id,
                )

                vm.toggleReplyTo(message)
                assertNull(vm.uiState.value.replyToMessage)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun replySwitchesToDifferentMessage() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val m1 = testMessage("r1")
                val m2 = testMessage("r2")

                vm.toggleReplyTo(m1)
                vm.toggleReplyTo(m2)
                assertEquals(
                    m2.id,
                    vm.uiState.value.replyToMessage
                        ?.id,
                )
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun liveArchiveClosesPendingActionsAndRejectsOldCallbacks() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            try {
                val active = ConversationHeader(conversationId, isGroup = true, title = "Group")
                val header = MutableStateFlow<ConversationHeader?>(active)
                withViewModel(header = header) { vm ->
                    val message = testMessage("pending")
                    vm.onInputChanged(TextFieldValue("Unsent draft"))
                    vm.setReplyTo(message)
                    vm.enterSelection(message)
                    vm.startForward(listOf(message))
                    assertTrue(
                        vm.uiState.value.forwardingMessages
                            .isNotEmpty(),
                    )

                    header.value = active.copy(isArchived = true)
                    assertTrue(vm.chatHeader.value?.isArchived == true)
                    assertNull(vm.uiState.value.replyToMessage)
                    assertFalse(vm.uiState.value.selectionMode)
                    assertTrue(
                        vm.uiState.value.forwardingMessages
                            .isEmpty(),
                    )
                    vm.onInputChanged(TextFieldValue("Stale callback"))
                    vm.sendMessage()
                    vm.retryMessage(message)
                    vm.sendMediaFile("image.png", byteArrayOf(1))
                    vm.setReplyTo(message)
                    vm.enterSelection(message)
                    vm.startForward(listOf(message))
                    vm.onMessagesVisible(listOf(message))
                    assertEquals("Unsent draft", vm.input.value.text)
                    assertTrue(sentMessages.isEmpty())
                    assertTrue(retriedMessageIds.isEmpty())
                    assertTrue(readReceipts.isEmpty())
                    assertNull(vm.uiState.value.replyToMessage)
                    assertFalse(vm.uiState.value.selectionMode)
                    assertTrue(
                        vm.uiState.value.forwardingMessages
                            .isEmpty(),
                    )
                }
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun forwardStagesMessagesAndSendsToTarget() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher())
            try {
                withViewModel { vm ->
                    val target = Uuid.parse("00000000-0000-0000-0000-000000000099")
                    val m1 = testMessage("f1")
                    val m2 = testMessage("f2")

                    vm.startForward(listOf(m1, m2))
                    assertEquals(2, vm.uiState.value.forwardingMessages.size)

                    vm.forwardMessages(target)
                    // Unconfined dispatcher: the forward coroutine completes
                    // synchronously against the fakes.
                    assertEquals(
                        listOf(target to m1.content, target to m2.content),
                        sentMessages,
                    )
                    assertTrue(
                        vm.uiState.value.forwardingMessages
                            .isEmpty(),
                    )
                }
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun clearSelectionExitsSelectionMode() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                vm.enterSelection(testMessage("x"))
                assertTrue(vm.uiState.value.selectionMode)

                vm.clearSelection()
                assertFalse(vm.uiState.value.selectionMode)
                assertTrue(
                    vm.uiState.value.selectedMessages
                        .isEmpty(),
                )
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    /**
     * A retry must reuse the failed record's identity. Sending the text again minted a fresh
     * request id, which left the failed bubble in place and made the server store a second
     * message whenever the first attempt had actually been delivered. The reply target now
     * travels with the stored row, so the ViewModel no longer passes one.
     */
    @Test
    fun retryReusesTheFailedMessagesIdentity() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                val failed =
                    testMessage("failed").copy(
                        content = TextContent("original text"),
                        sendStatus = MessageState.SendFailed("offline"),
                    )
                vm.onInputChanged(TextFieldValue("unrelated draft"))

                vm.retryMessage(failed)

                assertEquals(
                    listOf(failed.id),
                    retriedMessageIds,
                    "the retry must target the failed record itself",
                )
                assertEquals(emptyList(), sentMessages, "a retry must not create a new message")
                assertEquals("unrelated draft", vm.input.value.text, "a retry must not consume the draft")
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mediaUploadAppearsOptimisticallyTracksProgressAndHandsOffToRepository() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val gate = CompletableDeferred<Unit>()
            val fileApi = mockk<FileApi>()
            var reportedProgress = false
            coEvery { fileApi.uploadFile(any(), any(), any(), any()) } coAnswers {
                val onProgress: suspend (Long, Long?) -> Unit = arg(3)
                onProgress(50L, 100L)
                reportedProgress = true
                gate.await()
                FileContent(
                    url = "/v1/files/content/uploaded.txt",
                    fileName = "notes.txt",
                    mimeType = "text/plain",
                    size = 5,
                )
            }

            withViewModel(fileApi = fileApi) { vm ->
                vm.sendMediaFile("notes.txt", byteArrayOf(1, 25, 6599.toByte(), 3, 62))

                val pending = vm.pendingMediaUploads.value.single()
                assertTrue(reportedProgress)
                assertEquals("notes.txt", pending.fileName)
                assertEquals(com.github.woodsmarshes.chat.core.model.FileType.FILE, pending.fileType)
                assertFalse(pending.failed)
                assertEquals(0.5f, vm.mediaUploadProgress.value[pending.id])
                assertTrue(vm.uiState.value.isSending)
                assertTrue(sentMessages.isEmpty())

                gate.complete(Unit)

                assertTrue(vm.pendingMediaUploads.value.isEmpty())
                assertTrue(vm.mediaUploadProgress.value.isEmpty())
                val (targetConversation, content) = sentMessages.single()
                assertEquals(conversationId, targetConversation)
                assertEquals("/v1/files/content/uploaded.txt", (content as FileContent).url)
                assertFalse(vm.uiState.value.isSending)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedMediaUploadStaysRetryableAndRetryReusesTheBubble() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val fileApi = mockk<FileApi>()
            var uploadCalls = 0
            coEvery { fileApi.uploadFile(any(), any(), any(), any()) } coAnswers {
                uploadCalls++
                if (uploadCalls == 1) error("simulated upload failure")
                FileContent(
                    url = "/v1/files/content/retried.txt",
                    fileName = "retry.txt",
                    mimeType = "text/plain",
                    size = 5,
                )
            }

            withViewModel(fileApi = fileApi) { vm ->
                vm.sendMediaFile("retry.txt", byteArrayOf(1, 2, 3, 4, 5))

                val failed = vm.pendingMediaUploads.value.single()
                assertTrue(failed.failed)
                assertFalse(vm.uiState.value.isSending)
                assertTrue(sentMessages.isEmpty())

                vm.retryMediaUpload(failed.id)

                assertEquals(2, uploadCalls)
                assertTrue(vm.pendingMediaUploads.value.isEmpty())
                assertTrue(vm.mediaUploadProgress.value.isEmpty())
                assertEquals(1, sentMessages.size)
                assertEquals("/v1/files/content/retried.txt", (sentMessages.single().second as FileContent).url)
                assertFalse(vm.uiState.value.isSending)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun oversizedMediaIsRejectedBeforeReading() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            var readCalls = 0
            withViewModel { vm ->
                vm.sendMediaFile("huge.mp4", FileUploadLimits.VIDEO_MAX_BYTES + 1) {
                    readCalls++
                    byteArrayOf(1)
                }

                assertEquals(0, readCalls, "the oversized file must not be read into memory")
                assertTrue(vm.pendingMediaUploads.value.isEmpty())
                assertFalse(vm.uiState.value.isSending)
                assertNotNull(vm.uiState.value.error)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun mediaReadFailureRemovesPlaceholderAndReportsError() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            withViewModel { vm ->
                vm.sendMediaFile("unreadable.bin", 5L) { error("cannot read") }

                assertTrue(vm.pendingMediaUploads.value.isEmpty())
                assertTrue(vm.mediaUploadProgress.value.isEmpty())
                assertFalse(vm.uiState.value.isSending)
                assertNotNull(vm.uiState.value.error)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun secondMediaSelectionIsRejectedWhileFirstReadIsInFlight() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val readGate = CompletableDeferred<Unit>()
            val fileApi = mockk<FileApi>()
            coEvery { fileApi.uploadFile(any(), any(), any(), any()) } returns
                FileContent(
                    url = "/v1/files/content/first.txt",
                    fileName = "first.txt",
                    mimeType = "text/plain",
                    size = 5,
                )
            withViewModel(fileApi = fileApi) { vm ->
                vm.sendMediaFile("first.txt", 5L) {
                    readGate.await()
                    byteArrayOf(1, 2, 3, 4, 5)
                }
                val first = vm.pendingMediaUploads.value.single()
                assertTrue(vm.uiState.value.isSending)
                assertNull(vm.mediaUploadProgress.value[first.id], "the bubble is indeterminate while reading")

                var secondRead = false
                vm.sendMediaFile("second.txt", 5L) {
                    secondRead = true
                    byteArrayOf(6, 7, 8)
                }

                assertFalse(secondRead, "a second selection must not start a concurrent read")
                assertEquals(listOf("first.txt"), vm.pendingMediaUploads.value.map { it.fileName })
                assertNotNull(vm.uiState.value.error, "the rejected selection must surface feedback")

                readGate.complete(Unit)
                assertTrue(vm.pendingMediaUploads.value.isEmpty())
                assertEquals(1, sentMessages.size)
                assertFalse(vm.uiState.value.isSending)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun sendFailureKeepsPendingMediaAndRetrySkipsUpload() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val fileApi = mockk<FileApi>()
            var uploadCalls = 0
            coEvery { fileApi.uploadFile(any(), any(), any(), any()) } coAnswers {
                uploadCalls++
                FileContent(
                    url = "/v1/files/content/report.txt",
                    fileName = "report.txt",
                    mimeType = "text/plain",
                    size = 5,
                )
            }
            sendError = MessageError.PermissionDenied
            withViewModel(fileApi = fileApi) { vm ->
                vm.sendMediaFile("report.txt", byteArrayOf(1, 2, 3, 4, 5))

                val failed = vm.pendingMediaUploads.value.single()
                assertTrue(failed.failed)
                assertNotNull(failed.uploadedContent)
                assertEquals(1, uploadCalls)
                assertFalse(vm.uiState.value.isSending)
                assertNotNull(vm.uiState.value.error)
                assertTrue(sentMessages.isEmpty())

                sendError = null
                vm.retryMediaUpload(failed.id)

                assertEquals(1, uploadCalls, "retrying the message must reuse the uploaded media")
                assertTrue(vm.pendingMediaUploads.value.isEmpty())
                assertTrue(vm.mediaUploadProgress.value.isEmpty())
                assertEquals(1, sentMessages.size)
                assertEquals("/v1/files/content/report.txt", (sentMessages.single().second as FileContent).url)
                assertNull(vm.uiState.value.error)
                assertFalse(vm.uiState.value.isSending)
            }
        } finally {
            sendError = null
            Dispatchers.resetMain()
        }
    }

    @Test
    fun failedMediaUploadSurvivesAnUnrelatedTextSend() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val fileApi = mockk<FileApi>()
            coEvery { fileApi.uploadFile(any(), any(), any(), any()) } throws IllegalStateException("offline")
            withViewModel(fileApi = fileApi) { vm ->
                vm.sendMediaFile("offline.txt", byteArrayOf(1, 2, 3))
                val failed = vm.pendingMediaUploads.value.single()
                assertTrue(failed.failed)

                vm.onInputChanged(TextFieldValue("unrelated text"))
                vm.sendMessage()

                assertEquals(1, sentMessages.size)
                assertEquals(listOf(failed.id), vm.pendingMediaUploads.value.map { it.id })
                assertTrue(
                    vm.pendingMediaUploads.value
                        .single()
                        .failed,
                )
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun doubleTapSendsTheMessageOnlyOnce() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val gate = CompletableDeferred<Unit>()
            sendGate = { gate.await() }
            withViewModel { vm ->
                vm.onInputChanged(TextFieldValue("only once"))

                vm.sendMessage()
                vm.sendMessage()

                assertEquals(1, sendInvocations, "the second tap must be rejected while a send is in flight")

                gate.complete(Unit)
                assertEquals(1, sentMessages.size)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun successfulSubmissionClearsUnchangedDraftAndReply() =
        pendingSubmission { vm, gate ->
            gate.complete(Unit)
            assertEquals("", vm.input.value.text)
            assertNull(vm.uiState.value.replyToMessage)
            assertFalse(vm.uiState.value.isSending)
        }

    @Test
    fun successfulSubmissionPreservesEditedDraftAndNewReply() =
        pendingSubmission { vm, gate ->
            val nextReply = testMessage("next")
            vm.onInputChanged(TextFieldValue("next draft"))
            vm.setReplyTo(nextReply)
            gate.complete(Unit)
            assertEquals("next draft", vm.input.value.text)
            assertEquals(
                nextReply.id,
                vm.uiState.value.replyToMessage
                    ?.id,
            )
            assertEquals(TextContent("original"), sentMessages.single().second)
            assertEquals(testMessage("original reply").id, sentReplies.single().second)
            assertEquals(true, typingSignals.last().second)
        }

    @Test
    fun editingBackToOriginalTextStillPreservesDraft() =
        pendingSubmission { vm, gate ->
            vm.onInputChanged(TextFieldValue("changed"))
            vm.onInputChanged(TextFieldValue("original"))
            gate.complete(Unit)
            assertEquals("original", vm.input.value.text)
        }

    @Test
    fun selectionChangeDoesNotPreventSubmittedDraftCleanup() =
        pendingSubmission { vm, gate ->
            vm.onInputChanged(
                TextFieldValue(
                    "original",
                    androidx.compose.ui.text
                        .TextRange(3),
                ),
            )
            gate.complete(Unit)
            assertEquals("", vm.input.value.text)
        }

    @Test
    fun reselectingOriginalReplyPreservesNewReplyIntent() =
        pendingSubmission { vm, gate ->
            vm.clearReplyTo()
            vm.setReplyTo(testMessage("original reply"))
            gate.complete(Unit)
            assertEquals(
                testMessage("original reply").id,
                vm.uiState.value.replyToMessage
                    ?.id,
            )
        }

    @Test
    fun failedSubmissionPreservesDraftAndReply() =
        pendingSubmission { vm, gate ->
            sendError = MessageError.PermissionDenied
            gate.complete(Unit)
            assertEquals("original", vm.input.value.text)
            assertEquals(
                testMessage("original reply").id,
                vm.uiState.value.replyToMessage
                    ?.id,
            )
            assertFalse(vm.uiState.value.isSending)
            assertTrue(vm.uiState.value.error != null)
        }

    @Test
    fun emojiInsertionDuringSubmissionPreservesDraft() =
        pendingSubmission { vm, gate ->
            vm.insertEmoji("🙂")
            val draft = vm.input.value
            gate.complete(Unit)
            assertEquals(draft, vm.input.value)
        }

    private fun pendingSubmission(block: (ChatViewModel, CompletableDeferred<Unit>) -> Unit) {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val gate = CompletableDeferred<Unit>()
            sendGate = { gate.await() }
            withViewModel { vm ->
                vm.onInputChanged(TextFieldValue("original"))
                vm.setReplyTo(testMessage("original reply"))
                vm.sendMessage()
                assertTrue(vm.uiState.value.isSending)
                block(vm, gate)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun testMessage(seed: String): MessageUiModel {
        val hex =
            seed
                .hashCode()
                .toUInt()
                .toString(16)
                .padStart(12, '0')
                .take(12)
        val id = Uuid.parse("00000000-0000-0000-0000-$hex")
        return MessageUiModel(
            id = id,
            conversationId = conversationId,
            sender = null,
            category = MessageCategory.NORMAL,
            renderType = MessageRenderType.TEXT,
            createdAt = Instant.fromEpochMilliseconds(0),
            content = TextContent("hello $seed"),
            sendStatus = MessageState.Completed,
        )
    }

    @AfterTest
    fun tearDown() {
        sentMessages.clear()
        sentReplies.clear()
        typingSignals.clear()
        readReceipts.clear()
        sendInvocations = 0
        sendGate = null
        sendError = null
    }
}

private class FakeUserRepository(
    private val me: Flow<User?>,
) : UserRepository {
    override fun getMeFlow(): Flow<User?> = me

    override suspend fun syncMe() =
        Ok(
            User(
                id = Uuid.NIL,
                username = "",
                email = null,
                displayName = null,
                avatarUrl = null,
                bio = null,
                createdAt = Instant.fromEpochMilliseconds(0),
                updatedAt = Instant.fromEpochMilliseconds(0),
                deletedAt = null,
            ),
        )

    override suspend fun updateMyProfile(
        displayName: String?,
        avatarUrl: String?,
        bio: String?,
    ) = syncMe()

    override fun getGlobalSettingsFlow(): Flow<UserSetting?> = emptyFlow()

    override suspend fun syncGlobalSettings() = error("not used")

    override suspend fun updateGlobalSettings(
        privacy: PrivacySetting?,
        preferences: UserPreference?,
    ) = error("not used")

    override suspend fun fetchUserDetail(userId: Uuid) = error("not used")

    override fun getUserFlow(userId: Uuid) = emptyFlow<User?>()

    override suspend fun searchUsers(keyword: String) = error("not used")
}

private class FakeConversationRepository(
    private val header: Flow<ConversationHeader?> = MutableStateFlow(null),
    private val members: Flow<List<SenderUser>> = MutableStateFlow(emptyList()),
    private val conversations: Flow<List<ConversationUiModel>> = emptyFlow(),
) : ConversationRepository {
    override suspend fun getConversationListFlow() = conversations

    override suspend fun syncConversations() = Ok(Unit)

    override suspend fun createDirectChat(targetUserId: Uuid) = error("not used")

    override suspend fun createGroup(
        name: String,
        handle: String?,
        description: String?,
        avatar: String?,
        settings: com.github.woodsmarshes.chat.core.model.GroupSettings?,
        memberIds: List<Uuid>,
    ) = error("not used")

    override suspend fun joinGroup(
        id: Uuid,
        message: String?,
    ) = Ok(Unit)

    override suspend fun updateGroupProfile(
        conversationId: Uuid,
        name: String?,
        description: String?,
        avatarUrl: String?,
        handle: String?,
        ownerId: Uuid?,
        settings: com.github.woodsmarshes.chat.core.model.GroupSettings?,
    ) = error("not used")

    override suspend fun getParticipants(
        id: Uuid,
    ): Flow<List<Pair<com.github.woodsmarshes.chat.core.model.ConversationParticipant, User>>> = emptyFlow()

    override suspend fun updateMyParticipantSettings(
        conversationId: Uuid,
        settings: ParticipantSettings,
    ) = Ok(Unit)

    override suspend fun searchGroups(keyword: String) = error("not used")

    override fun getGroupProfileFlow(conversationId: Uuid) = emptyFlow<com.github.woodsmarshes.chat.core.model.GroupProfile?>()

    override fun getGroupMembersFlow(conversationId: Uuid) = members

    override suspend fun refreshGroupDetail(conversationId: Uuid) = Ok(Unit)

    override fun getConversationHeaderFlow(conversationId: Uuid) = header
}

private class FakeMessageRepository(
    private val onSend: (Uuid, MessageContent, Uuid?) -> Unit = { _, _, _ -> },
    private val onSendStarted: () -> Unit = {},
    private val onSendGate: suspend () -> Unit = {},
    private val sendError: () -> MessageError? = { null },
    private val onTyping: (Uuid, Boolean) -> Unit = { _, _ -> },
    private val onRetry: (Uuid) -> Unit = {},
    private val onMarkAsRead: (Uuid, Uuid) -> Unit = { _, _ -> },
) : MessageRepository {
    override val connectionState =
        kotlinx.coroutines.flow.MutableStateFlow<com.github.woodsmarshes.chat.core.model.ConnectionState>(
            com.github.woodsmarshes.chat.core.model.ConnectionState.Connected,
        )

    override suspend fun startSession() = Unit

    override suspend fun stopSession() = Unit

    override suspend fun retryPendingMessages() = Unit

    override suspend fun retryMessage(messageId: Uuid): com.github.michaelbull.result.Result<Unit, MessageError> {
        onRetry(messageId)
        return Ok(Unit)
    }

    override fun getMessages(
        ownUserId: Uuid,
        conversationId: Uuid,
        isGroup: Boolean,
        limit: Int,
    ): Flow<PagingData<MessageUiModel>> = emptyFlow()

    override suspend fun sendMessage(
        conversationId: Uuid,
        content: MessageContent,
        replyToMessageId: Uuid?,
    ): com.github.michaelbull.result.Result<Unit, MessageError> {
        onSendStarted()
        onSendGate()
        sendError()?.let { return Err(it) }
        onSend(conversationId, content, replyToMessageId)
        return Ok(Unit)
    }

    override suspend fun revokeMessage(messageId: Uuid) = Ok(Unit)

    override suspend fun markAsRead(
        conversationId: Uuid,
        messageId: Uuid,
    ) {
        onMarkAsRead(conversationId, messageId)
    }

    override fun getTypingUsersFlow(conversationId: Uuid) = MutableStateFlow(emptyMap<Uuid, Long>())

    override suspend fun sendTyping(
        conversationId: Uuid,
        isTyping: Boolean,
    ) {
        onTyping(conversationId, isTyping)
    }
}
