package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.repository.ChatUpload
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.uuid.Uuid

class AttachmentLifecycleTest {
    @Test
    fun onlyTheOwnerCanAttachAPendingFileAndItsMetadataComesFromTheServer() =
        runBlocking {
            val owner = Uuid.random()
            val key = "pending.pdf"
            val stored = FileContent("/v1/files/content/$key", "original.pdf", "application/pdf", 10)
            val repository = mockk<PrivateFileRepository>()
            val service = mockk<FileService>()
            coEvery { service.privateFileExists(key) } returns true
            coEvery { repository.getUpload(key) } returns ChatUpload(owner, stored, Clock.System.now(), false)
            coEvery { repository.findReadableMedia(key, any(), null) } returns null
            val lifecycle = AttachmentLifecycle(mockk(), service, repository)
            val submitted = stored.copy(fileName = "forged.pdf")
            assertEquals(stored, lifecycle.resolveTrustedMedia(submitted, owner))
            assertNull(lifecycle.resolveTrustedMedia(submitted, Uuid.random()))
        }
}
