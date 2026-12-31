package com.github.woodsmarshes.chat.core.contract.api

import com.github.woodsmarshes.chat.core.model.FileType

/**
 * Upload limits shared by the client's pre-flight checks and the server's
 * authoritative validation. These are wire-contract constraints, not domain
 * model data; keeping one table prevents the client from accepting files the
 * server will reject after the whole body was uploaded.
 */
object FileUploadLimits {
    const val AVATAR_MAX_BYTES: Long = 5L * 1024 * 1024
    const val IMAGE_MAX_BYTES: Long = 5L * 1024 * 1024
    const val AUDIO_MAX_BYTES: Long = 20L * 1024 * 1024
    const val VIDEO_MAX_BYTES: Long = 100L * 1024 * 1024
    const val FILE_MAX_BYTES: Long = 50L * 1024 * 1024

    fun maxBytes(fileType: FileType): Long =
        when (fileType) {
            FileType.AVATAR -> AVATAR_MAX_BYTES
            FileType.IMAGE -> IMAGE_MAX_BYTES
            FileType.AUDIO -> AUDIO_MAX_BYTES
            FileType.VIDEO -> VIDEO_MAX_BYTES
            FileType.FILE -> FILE_MAX_BYTES
        }
}
