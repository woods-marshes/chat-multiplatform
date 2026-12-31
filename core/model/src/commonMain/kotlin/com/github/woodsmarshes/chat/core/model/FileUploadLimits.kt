package com.github.woodsmarshes.chat.core.model

/**
 * Upload limits shared by the client's pre-flight checks and the server's
 * authoritative validation. Keeping one table prevents the client from
 * accepting files the server will reject after the whole body was uploaded.
 */
object FileUploadLimits {
    const val AVATAR_MAX_BYTES: Long = 5L * 1024 * 1024
    const val IMAGE_MAX_BYTES: Long = 5L * 1024 * 1024
    const val AUDIO_MAX_BYTES: Long = 20L * 1024 * 1024
    const val VIDEO_MAX_BYTES: Long = 100L * 1024 * 1024
    const val FILE_MAX_BYTES: Long = 50L * 1024 * 1024

    /**
     * Upper bound on DECODED image pixels. A small compressed file can still
     * decode into a huge in-memory buffer, so the byte cap alone does not
     * bound media processing cost.
     */
    const val MAX_IMAGE_PIXELS: Long = 20_000_000L

    fun maxBytes(fileType: FileType): Long =
        when (fileType) {
            FileType.AVATAR -> AVATAR_MAX_BYTES
            FileType.IMAGE -> IMAGE_MAX_BYTES
            FileType.AUDIO -> AUDIO_MAX_BYTES
            FileType.VIDEO -> VIDEO_MAX_BYTES
            FileType.FILE -> FILE_MAX_BYTES
        }
}
