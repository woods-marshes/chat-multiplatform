package com.github.woodsmarshes.chat.feature.chat.model

import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.model.MediaContent
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Local optimistic media message rendered while its file is being uploaded or sent. */
data class PendingMediaUpload(
    val id: Uuid,
    val fileName: String,
    val fileType: FileType,
    val size: Long,
    val createdAt: Instant,
    val failed: Boolean = false,
    val replyToMessageId: Uuid? = null,
    /**
     * Server-processed media once the upload succeeded. Keeping it lets a failed
     * outbox submission be retried without uploading the file a second time.
     */
    val uploadedContent: MediaContent? = null,
)
