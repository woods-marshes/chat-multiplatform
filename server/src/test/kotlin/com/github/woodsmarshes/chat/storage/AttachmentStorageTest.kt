package com.github.woodsmarshes.chat.storage

import com.github.michaelbull.result.get
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.repository.PrivateFileSourceImpl
import com.github.woodsmarshes.chat.service.FileService
import com.github.woodsmarshes.chat.support.TestDb
import io.ktor.http.ContentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.io.readByteArray
import org.junit.Assume.assumeTrue
import java.net.URI
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class AttachmentStorageTest {
    @Test
    fun localSupportsTheSameReadWriteAndDeleteContract(): Unit =
        runBlocking {
            val directory = Files.createTempDirectory("chat-local-storage-test").toFile()
            try {
                LocalAttachmentStorage(directory).use { verifyContract(it, directory.resolve("test.bin"), this) }
            } finally {
                directory.deleteRecursively()
            }
        }

    @Test
    fun realS3CompatibleEndpointSupportsTheStorageContract(): Unit =
        runBlocking {
            val endpoint = System.getenv("TEST_S3_ENDPOINT")
            assumeTrue("TEST_S3_ENDPOINT is required for the real S3 compatibility test", !endpoint.isNullOrBlank())
            val bucket = "chat-test-${Uuid.random()}"
            val client = s3Client("us-east-1", URI(requireNotNull(endpoint)), pathStyle = true)
            val source = Files.createTempFile("chat-s3-test", ".bin").toFile()
            S3AttachmentStorage(client, bucket).use { storage ->
                try {
                    client.createBucket { it.bucket(bucket) }
                    verifyContract(storage, source, this)
                } finally {
                    source.delete()
                    storage.delete("test.bin")
                    client.deleteBucket { it.bucket(bucket) }
                }
            }
        }

    @Test
    fun uploadFinalizationPersistsStateBeforeS3WritesAndUsesNoLocalBytesForReading(): Unit =
        runBlocking {
            val endpoint = System.getenv("TEST_S3_ENDPOINT")
            assumeTrue("TEST_S3_ENDPOINT is required", !endpoint.isNullOrBlank())
            TestDb.reset()
            val owner = TestDb.user("s3-uploader")
            val bucket = "chat-test-${Uuid.random()}"
            val staging = Files.createTempDirectory("chat-s3-staging").toFile()
            s3Client("us-east-1", URI(requireNotNull(endpoint)), pathStyle = true).use { client ->
                client.createBucket { it.bucket(bucket) }
                try {
                    val config =
                        MapApplicationConfig(
                            "ktor.development" to "true",
                            "storage.driver" to "s3",
                            "storage.s3.endpoint" to endpoint,
                            "storage.s3.bucket" to bucket,
                            "storage.s3.region" to "us-east-1",
                            "storage.s3.pathStyle" to "true",
                        )
                    configureAttachmentStorage(
                        config,
                        TestDb.database,
                        postgres = true,
                        directory = staging.resolve("file"),
                    ).use { storage ->
                        val repo = PrivateFileSourceImpl()
                        val service = FileService(repo, privateUploadDir = staging.path, storage = storage)
                        service.ensureUploadDirectories()
                        val content =
                            assertNotNull(
                                service.uploadFile(FileType.FILE, "s3.bin", byteArrayOf(1, 2, 3), "application/octet-stream", owner).get(),
                            )
                        val name = content.url.substringAfterLast('/')
                        try {
                            val row = assertNotNull(repo.getUpload(name))
                            assertTrue(row.ready)
                            assertFalse(staging.resolve("file").resolve(name).exists())
                            assertTrue(service.privateFileExists(name))
                        } finally {
                            service.deletePrivateFile(name)
                            assertNull(repo.getUpload(name))
                        }
                    }
                } finally {
                    staging.deleteRecursively()
                    client.deleteBucket { it.bucket(bucket) }
                }
            }
        }

    @Test
    fun refusesNewBindingOnExistingDataAndRollsBackBeforeRetry() {
        TestDb.reset()
        assertFailsWith<IllegalStateException> { bindAttachmentStore(TestDb.database, "s3|wrong") { false } }
        bindAttachmentStore(TestDb.database, "local") { true }
        bindAttachmentStore(TestDb.database, "local") { error("Existing binding should not be replaced") }
        assertFailsWith<IllegalStateException> { bindAttachmentStore(TestDb.database, "s3|different") { true } }
    }

    private suspend fun verifyContract(
        storage: AttachmentStorage,
        source: java.io.File,
        scope: CoroutineScope,
    ) {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        source.writeBytes(bytes)
        storage.put("test.bin", source)
        assertTrue(storage.exists("test.bin"))
        val body = assertNotNull(storage.content("test.bin", ContentType.Application.OctetStream, scope))
        assertEquals(bytes.size.toLong(), body.contentLength)
        assertContentEquals(bytes, body.readFrom().readRemaining().readByteArray())
        assertContentEquals(byteArrayOf(2, 3), body.readFrom(1L..2L).readRemaining().readByteArray())
        storage.delete("test.bin")
        storage.delete("test.bin")
        assertFalse(storage.exists("test.bin"))
        assertNull(storage.content("test.bin", ContentType.Application.OctetStream, scope))
    }
}
