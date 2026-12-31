package com.github.woodsmarshes.chat.core.contract.api

import com.github.woodsmarshes.chat.core.model.FileType
import kotlin.test.Test
import kotlin.test.assertEquals

class FileUploadLimitsTest {
    @Test
    fun exposesPerTypeUploadCaps() {
        assertEquals(5L * 1024 * 1024, FileUploadLimits.maxBytes(FileType.AVATAR))
        assertEquals(5L * 1024 * 1024, FileUploadLimits.maxBytes(FileType.IMAGE))
        assertEquals(20L * 1024 * 1024, FileUploadLimits.maxBytes(FileType.AUDIO))
        assertEquals(100L * 1024 * 1024, FileUploadLimits.maxBytes(FileType.VIDEO))
        assertEquals(50L * 1024 * 1024, FileUploadLimits.maxBytes(FileType.FILE))
    }
}
