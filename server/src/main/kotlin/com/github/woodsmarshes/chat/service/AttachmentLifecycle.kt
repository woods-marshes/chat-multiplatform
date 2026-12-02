package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.core.model.Message
import com.github.woodsmarshes.chat.repository.MessageRepository
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import com.github.woodsmarshes.chat.utils.privateAttachmentKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

class AttachmentLifecycle(
    private val messageRepository: MessageRepository,
    private val fileService: FileService,
    private val privateFileRepository: PrivateFileRepository,
) {
    // shortcut: locks are process-local; use durable claims before sharing a store across instances.
    private val locks = Array(64) { Mutex() }
    private val pendingLifetime = 30.minutes
    private val logger = LoggerFactory.getLogger(AttachmentLifecycle::class.java)

    suspend fun <T> withAttachmentLock(
        key: String,
        action: suspend () -> T,
    ): T = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size].withLock { action() }

    suspend fun resolveTrustedMedia(
        content: MediaContent,
        senderId: Uuid,
    ): MediaContent? {
        val key = privateAttachmentKey(content.url) ?: return null
        if (!fileService.privateFileExists(key)) return null
        val upload = privateFileRepository.getUpload(key)
        if (upload != null && upload.ready && !upload.attached && upload.owner == senderId &&
            Clock.System.now() - upload.createdAt < pendingLifetime
        ) {
            return upload.content
        }
        return privateFileRepository.findReadableMedia(key, senderId)
    }

    suspend fun gcAfterWithdraw(message: Message) {
        val key = (message.content as? MediaContent)?.url?.let(::privateAttachmentKey) ?: return
        withAttachmentLock(key) { deleteIfUnreferenced(key) }
    }

    suspend fun sweepExpiredUploads() {
        val cutoff = Clock.System.now() - pendingLifetime
        for (key in privateFileRepository.findCleanupCandidates(cutoff)) {
            withAttachmentLock(key) {
                val upload = privateFileRepository.getUpload(key) ?: return@withAttachmentLock
                if (upload.attached || upload.createdAt <= cutoff) deleteIfUnreferenced(key)
            }
        }
        // An interrupted upload may leave bytes before its metadata is committed.
        for (key in fileService.stalePrivateOriginals((cutoff - pendingLifetime).toEpochMilliseconds())) {
            withAttachmentLock(key) {
                if (privateFileRepository.getUpload(key) == null) deleteIfUnreferenced(key)
            }
        }
    }

    private suspend fun deleteIfUnreferenced(key: String) {
        try {
            if (!messageRepository.hasLiveAttachmentReference(key)) fileService.deletePrivateFile(key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Private attachment cleanup will retry", e)
        }
    }
}
