package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class FileServiceAttachmentAccessTest {
    private val privateFileRepository = mockk<PrivateFileRepository>()

    private val service =
        FileService(
            privateFileRepository = privateFileRepository,
        )

    private val requesterId = Uuid.random()
    private val fileName = "${Uuid.random()}.pdf"
    private val storedFile = File("private-uploads/file", fileName)

    @BeforeTest
    fun seedStoredFile() {
        storedFile.parentFile.mkdirs()
        storedFile.writeBytes(byteArrayOf(1, 2, 3))
    }

    @AfterTest
    fun removeStoredFile() {
        storedFile.delete()
    }

    @Test
    fun memberOfAConversationTheFileReachedCanDownload() {
        coEvery { privateFileRepository.findReadableMedia(fileName, requesterId, null) } returns
            FileContent("/v1/files/content/$fileName", "file.pdf", "application/pdf", 3)

        runBlocking { assertNotNull(service.resolveAuthorizedPrivateFile(fileName, requesterId)) }
    }

    @Test
    fun nonMemberIsDeniedEvenWithTheExactFileName() {
        coEvery { privateFileRepository.findReadableMedia(fileName, requesterId, null) } returns null

        runBlocking { assertNull(service.resolveAuthorizedPrivateFile(fileName, requesterId)) }
    }

    @Test
    fun fileThatWasNeverSentIsDenied() {
        coEvery { privateFileRepository.findReadableMedia(fileName, requesterId, null) } returns null

        runBlocking { assertNull(service.resolveAuthorizedPrivateFile(fileName, requesterId)) }
    }
}
