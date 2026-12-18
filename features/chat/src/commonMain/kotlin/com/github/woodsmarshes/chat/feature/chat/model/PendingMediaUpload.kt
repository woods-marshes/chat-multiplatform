package com.github.woodsmarshes.chat.feature.chat.model

import com.github.woodsmarshes.chat.core.model.FileType
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Local optimistic media message rendered while its file is uploading. */
data class PendingMediaUpload(
    val id: Uuid,
    val fileName: String,
    val fileType: FileType,
    val size: Long,
    val createdAt: Instant,
    val failed: Boolean = false,
    val replyToMessageId: Uuid? = null,
)
