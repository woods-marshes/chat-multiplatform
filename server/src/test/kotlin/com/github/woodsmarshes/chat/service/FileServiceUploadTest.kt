package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.model.AudioContent
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.error.FileError
import com.github.woodsmarshes.chat.repository.ConversationParticipantRepository
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import com.github.woodsmarshes.chat.utils.FfmpegImageDecoder
import com.github.woodsmarshes.chat.utils.MediaProbe
import com.github.woodsmarshes.chat.utils.WaveformGenerator
import com.github.woodsmarshes.chat.utils.isPrivateAttachmentKey
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class FileServiceUploadTest {
    private val privateFileRepository = mockk<PrivateFileRepository>(relaxUnitFun = true)

    private val service =
        FileService(
            privateFileRepository = privateFileRepository,
        )

    private val stored = mutableListOf<File>()

    @BeforeTest
    fun ensureDirectories() {
        service.ensureUploadDirectories()
    }

    @AfterTest
    fun cleanStoredFiles() {
        stored.forEach { it.delete() }
    }

    @Test
    fun sanitizeFileNameRejectsTraversalAndEmptyNames() {
        assertNull(service.sanitizeFileName(".."))
        assertNull(service.sanitizeFileName("a/b"))
        assertNull(service.sanitizeFileName("a\\b"))
        assertNull(service.sanitizeFileName(""))
        assertNull(service.sanitizeFileName("."))
        assertEquals("report.pdf", service.sanitizeFileName("report.pdf"))
    }

    @Test
    fun stageUploadProducesAValidKeyAtTheExtensionLimit() {
        val staged = assertNotNull(service.stageUpload(FileType.FILE, "report.${"a".repeat(24)}").get())
        assertEquals(61, staged.uniqueName.length)
        assertTrue(isPrivateAttachmentKey(staged.uniqueName))
        assertEquals(FileError.UnsupportedFormat, service.stageUpload(FileType.FILE, "report.${"a".repeat(25)}").getError())
    }

    @Test
    fun uploadRejectsBlockedExtensions() =
        runBlocking {
            val before = File("private-uploads/file").listFiles()?.size ?: 0

            val html = service.uploadFile(FileType.FILE, "payload.html", byteArrayOf(1), "text/html")
            assertEquals(FileError.UnsupportedFormat, html.getError())

            val svg = service.uploadFile(FileType.FILE, "payload.svg", byteArrayOf(1), "image/svg+xml")
            assertEquals(FileError.UnsupportedFormat, svg.getError())

            // Nothing was written to disk for the rejected uploads.
            val after = File("private-uploads/file").listFiles()?.size ?: 0
            assertEquals(before, after)
        }

    @Test
    fun uploadStoresTheFileUnderAUniquePrivateUrl() =
        runBlocking {
            val result =
                service.uploadFile(
                    fileType = FileType.FILE,
                    fileName = "quarterly report.pdf",
                    fileData = byteArrayOf(1, 2, 3),
                    mimeType = "application/pdf",
                    uploaderId = Uuid.random(),
                )

            val media = result.get()
            assertNotNull(media)
            assertTrue(media.url.startsWith("/v1/files/content/"), "private attachments must be served authenticated")
            assertTrue(media.url.endsWith(".pdf"))
            media.url.substringAfterLast('/').let { name ->
                val file = File("private-uploads/file", name)
                stored.add(file)
                assertTrue(file.isFile, "the bytes must be on disk")
            }
            coVerify(exactly = 1) { privateFileRepository.registerUpload(any(), any(), any()) }
        }

    private fun pngBytes(
        width: Int,
        height: Int,
    ): ByteArray =
        ByteArrayOutputStream().use { out ->
            ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out)
            out.toByteArray()
        }

    @Test
    fun oversizedPixelImagesAreRejectedBeforeDecode() =
        runBlocking {
            // A tiny compressed payload whose decoded size explodes past the
            // budget — the byte cap alone does not bound processing cost.
            val smallBudget =
                FileService(
                    privateFileRepository = privateFileRepository,
                    maxImagePixels = 1_000_000L,
                )
            smallBudget.ensureUploadDirectories()
            // 1200x1200 = 1.44M pixels, yet only a few KB compressed.
            val bytes = pngBytes(1200, 1200)
            val before = File("uploads/image").listFiles()?.size ?: 0

            val result = smallBudget.uploadFile(FileType.IMAGE, "pixel-bomb.png", bytes, "image/png")

            assertEquals(FileError.FileTooLarge, result.getError())
            // The staged bytes were removed again: no file left behind.
            assertEquals(before, File("uploads/image").listFiles()?.size ?: 0)
        }

    @Test
    fun oversizedPixelAvatarsAreRejectedBeforeDecode() =
        runBlocking {
            // Avatars feed the same decoder, so the pixel budget must gate them
            // too — the 400x400 output size says nothing about decode cost.
            val smallBudget =
                FileService(
                    privateFileRepository = privateFileRepository,
                    maxImagePixels = 1_000_000L,
                )
            smallBudget.ensureUploadDirectories()
            val bytes = pngBytes(1200, 1200)
            val before = File("uploads/avatar").listFiles()?.size ?: 0

            val result = smallBudget.uploadFile(FileType.AVATAR, "avatar.jpg", bytes, "image/jpeg")

            assertEquals(FileError.FileTooLarge, result.getError())
            assertEquals(before, File("uploads/avatar").listFiles()?.size ?: 0)
        }

    @Test
    fun imagesThatFailProcessingLeaveNoFilesBehind() =
        runBlocking {
            val before = File("uploads/image").listFiles()?.size ?: 0
            val thumbnailsBefore = File("uploads/thumbnails").listFiles()?.size ?: 0

            val result = service.uploadFile(FileType.IMAGE, "garbage.png", "definitely not an image".toByteArray(), "image/png")

            assertEquals(FileError.UnsupportedFormat, result.getError())
            assertEquals(before, File("uploads/image").listFiles()?.size ?: 0)
            assertEquals(thumbnailsBefore, File("uploads/thumbnails").listFiles()?.size ?: 0)
        }

    @Test
    fun imagesKeepTheirDimensionsAndDerivedArtifacts() =
        runBlocking {
            val bytes = pngBytes(640, 480)

            val media = service.uploadFile(FileType.IMAGE, "photo.png", bytes, "image/png", Uuid.random()).get()

            val image = assertNotNull(media) as ImageContent
            assertEquals(640, image.width)
            assertEquals(480, image.height)
            assertNotNull(image.blurHash)
            val thumbnailUrl = assertNotNull(image.thumbnailUrl)
            assertEquals("${image.url}?variant=preview", thumbnailUrl)
            val key = image.url.substringAfterLast('/')
            val thumbFile = File("private-uploads/file", "thumb_$key")
            stored.add(thumbFile)
            assertTrue(thumbFile.isFile, "the thumbnail must be on disk")
            stored += File("private-uploads/file", key)
            coVerify(exactly = 1) { privateFileRepository.registerUpload(any(), any(), any()) }
        }

    @Test
    fun articleImagesAreStoredPubliclyWithoutReEncoding() =
        runBlocking {
            val bytes = pngBytes(640, 480)
            val staged = assertNotNull(service.stageArticleImage("photo.png", "image/png").get())
            stored += staged.file
            staged.file.writeBytes(bytes)

            val media = assertNotNull(service.finalizeArticleImage(staged, "image/png", bytes.size.toLong()).get())

            assertTrue(media.url.startsWith("/uploads/article/"), "article images must use a public upload URL")
            assertTrue(media.url.endsWith(".png"))
            assertEquals(640, media.width)
            assertEquals(480, media.height)
            assertEquals(bytes.size.toLong(), media.size)
            assertContentEquals(bytes, staged.file.readBytes())
        }

    @Test
    fun invalidArticleImagesAreRejectedAndRemoved() =
        runBlocking {
            assertEquals(FileError.UnsupportedFormat, service.stageArticleImage("diagram.svg", "image/svg+xml").getError())

            val staged = assertNotNull(service.stageArticleImage("broken.png", "image/png").get())
            val result = service.finalizeArticleImage(staged, "image/png", 9)
            assertEquals(FileError.UnsupportedFormat, result.getError())
            assertFalse(staged.file.exists(), "rejected article images must be deleted")
        }

    @Test
    fun imageWithUnsupportedImageIoBytesFallsBackToManagedFfmpegDecode() =
        runBlocking {
            var decodedTemp: File? = null
            mockkObject(FfmpegImageDecoder)
            try {
                every { FfmpegImageDecoder.probe(any(), any()) } returns
                    FfmpegImageDecoder.ProbeResult.Dimensions(640, 480)
                every { FfmpegImageDecoder.decode(any(), any(), any()) } answers {
                    val output = arg<File>(1)
                    decodedTemp = output
                    output.writeBytes(pngBytes(640, 480))
                    true
                }

                val media =
                    service
                        .uploadFile(
                            fileType = FileType.IMAGE,
                            fileName = "mislabeled-heic.png",
                            fileData = "not a format ImageIO can decode".toByteArray(),
                            mimeType = "image/png",
                            uploaderId = Uuid.random(),
                        ).get()

                val image = assertNotNull(media) as ImageContent
                assertEquals(640, image.width)
                assertEquals(480, image.height)
                assertNotNull(image.blurHash)
                val thumbnailUrl = assertNotNull(image.thumbnailUrl)
                assertEquals("${image.url}?variant=preview", thumbnailUrl)
                val key = image.url.substringAfterLast('/')
                val originalFile = File("private-uploads/file", key)
                val thumbFile = File("private-uploads/file", "thumb_$key")
                stored += originalFile
                stored += thumbFile
                assertTrue(originalFile.isFile, "the staged original stays in place")
                assertTrue(thumbFile.isFile, "the thumbnail must be generated from the decoded image")
                assertFalse(assertNotNull(decodedTemp).exists(), "the temporary decoded image must be removed")
                coVerify(exactly = 1) { privateFileRepository.registerUpload(any(), any(), any()) }
            } finally {
                unmockkObject(FfmpegImageDecoder)
            }
        }

    @Test
    fun ffmpegImageFallbackRejectsOversizedDimensionsBeforeDecode() =
        runBlocking {
            val smallBudget =
                FileService(
                    privateFileRepository = privateFileRepository,
                    maxImagePixels = 1_000_000L,
                )
            smallBudget.ensureUploadDirectories()
            mockkObject(FfmpegImageDecoder)
            try {
                every { FfmpegImageDecoder.probe(any(), any()) } returns
                    FfmpegImageDecoder.ProbeResult.Dimensions(1200, 1200)
                every { FfmpegImageDecoder.decode(any(), any(), any()) } throws AssertionError("decode must not run")
                val before = File("private-uploads/file").listFiles()?.size ?: 0

                val result =
                    smallBudget.uploadFile(
                        FileType.IMAGE,
                        "mislabeled-heic.png",
                        "not a format ImageIO can decode".toByteArray(),
                        "image/png",
                    )

                assertEquals(FileError.FileTooLarge, result.getError())
                verify(exactly = 0) { FfmpegImageDecoder.decode(any(), any(), any()) }
                assertEquals(before, File("private-uploads/file").listFiles()?.size ?: 0)
            } finally {
                unmockkObject(FfmpegImageDecoder)
            }
        }

    @Test
    fun ffmpegImageProbeTimeoutFailsUpload() =
        runBlocking {
            mockkObject(FfmpegImageDecoder)
            try {
                every { FfmpegImageDecoder.probe(any(), any()) } returns
                    FfmpegImageDecoder.ProbeResult.Failure(FfmpegImageDecoder.FailureReason.TIMED_OUT)
                every { FfmpegImageDecoder.decode(any(), any(), any()) } throws AssertionError("decode must not run")
                val before = File("private-uploads/file").listFiles()?.size ?: 0

                val result =
                    service.uploadFile(
                        FileType.IMAGE,
                        "mislabeled-heic.png",
                        "not a format ImageIO can decode".toByteArray(),
                        "image/png",
                    )

                assertEquals(FileError.ProcessingFailed, result.getError())
                verify(exactly = 0) { FfmpegImageDecoder.decode(any(), any(), any()) }
                assertEquals(before, File("private-uploads/file").listFiles()?.size ?: 0)
            } finally {
                unmockkObject(FfmpegImageDecoder)
            }
        }

    @Test
    fun ffmpegImageDecodeFailureRemovesTemporaryOutput() =
        runBlocking {
            var decodedTemp: File? = null
            mockkObject(FfmpegImageDecoder)
            try {
                every { FfmpegImageDecoder.probe(any(), any()) } returns
                    FfmpegImageDecoder.ProbeResult.Dimensions(320, 240)
                every { FfmpegImageDecoder.decode(any(), any(), any()) } answers {
                    decodedTemp = arg<File>(1)
                    false
                }

                val result =
                    service.uploadFile(
                        FileType.IMAGE,
                        "mislabeled-heic.png",
                        "not a format ImageIO can decode".toByteArray(),
                        "image/png",
                    )

                assertEquals(FileError.ProcessingFailed, result.getError())
                assertFalse(assertNotNull(decodedTemp).exists(), "temporary decode output must be removed after failure")
            } finally {
                unmockkObject(FfmpegImageDecoder)
            }
        }

    @Test
    fun avatarWithUnsupportedImageIoBytesFallsBackToManagedFfmpegDecode() =
        runBlocking {
            mockkObject(FfmpegImageDecoder)
            try {
                every { FfmpegImageDecoder.probe(any(), any()) } returns
                    FfmpegImageDecoder.ProbeResult.Dimensions(640, 480)
                every { FfmpegImageDecoder.decode(any(), any(), any()) } answers {
                    arg<File>(1).writeBytes(pngBytes(640, 480))
                    true
                }

                val media =
                    service
                        .uploadFile(
                            fileType = FileType.AVATAR,
                            fileName = "avatar.heic",
                            fileData = "not a format ImageIO can decode".toByteArray(),
                            mimeType = "image/heic",
                        ).get()

                val image = assertNotNull(media) as ImageContent
                val originalFile = File(image.url.removePrefix("/"))
                stored += originalFile
                assertEquals(400, image.width)
                assertEquals(400, image.height)
                assertEquals("image/jpeg", image.mimeType)
                val processed = assertNotNull(ImageIO.read(originalFile))
                assertEquals(400, processed.width)
                assertEquals(400, processed.height)
            } finally {
                unmockkObject(FfmpegImageDecoder)
            }
        }

    @Test
    fun deletePublicUploadRemovesExactlyItsTarget() {
        val dir = File("uploads/avatar").apply { mkdirs() }
        val target = File(dir, "gone-${Uuid.random()}.jpg").apply { writeBytes(byteArrayOf(1)) }
        val keep = File(dir, "keep-${Uuid.random()}.jpg").apply { writeBytes(byteArrayOf(1)) }
        stored.add(keep)

        service.deletePublicUpload("/uploads/avatar/${target.name}")

        assertFalse(target.exists())
        assertTrue(keep.exists(), "unrelated files must survive")

        // Traversal and foreign prefixes resolve to nothing.
        service.deletePublicUpload("/uploads/../uploads/avatar/${keep.name}")
        service.deletePublicUpload("https://example.test/${keep.name}")
        assertTrue(keep.exists())
    }

    private fun pcm16LeWavBytes(
        sampleRate: Int = 8000,
        samples: ShortArray,
    ): ByteArray {
        val dataSize = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM format = 1
        buf.putShort(1) // mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2) // byte rate
        buf.putShort(2) // block align
        buf.putShort(16) // bits per sample
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        samples.forEach { buf.putShort(it) }
        return buf.array()
    }

    @Test
    fun audioUploadDegradesToEmptyWaveformWhenWaveformGenerationFails() =
        runBlocking {
            mockkObject(MediaProbe)
            mockkObject(WaveformGenerator)
            try {
                every { MediaProbe.probe(any(), any()) } returns
                    MediaProbe.Outcome.Success(MediaProbe.Result(durationMs = 1_000L, width = null, height = null))
                every { WaveformGenerator.generate(any(), any(), any(), any()) } throws
                    WaveformGenerator.WaveformGenerationException(
                        WaveformGenerator.FailureReason.NON_ZERO_EXIT,
                        "Simulated ffmpeg decode failure",
                    )

                val media =
                    service
                        .uploadFile(
                            fileType = FileType.AUDIO,
                            fileName = "broken-waveform.wav",
                            fileData = byteArrayOf(1, 2, 3, 4),
                            mimeType = "audio/wav",
                            uploaderId = Uuid.random(),
                        ).get()

                val audio = assertNotNull(media) as AudioContent
                stored += File("private-uploads/file", audio.url.substringAfterLast('/'))
                assertEquals(1_000L, audio.duration)
                assertEquals(emptyList(), audio.waveform)
            } finally {
                unmockkObject(WaveformGenerator)
                unmockkObject(MediaProbe)
            }
        }

    @Test
    fun audioUploadSucceedsWithNonEmptyWaveformForValidWav() =
        runBlocking {
            // 0.2s at 8000Hz = 1600 samples at ~50% peak amplitude
            val samples = ShortArray(1600) { 16384 }
            val wavBytes = pcm16LeWavBytes(sampleRate = 8000, samples = samples)

            val media =
                service
                    .uploadFile(
                        fileType = FileType.AUDIO,
                        fileName = "tone.wav",
                        fileData = wavBytes,
                        mimeType = "audio/wav",
                        uploaderId = Uuid.random(),
                    ).get()

            val audio = assertNotNull(media) as AudioContent
            stored += File("private-uploads/file", audio.url.substringAfterLast('/'))
            assertTrue(audio.duration > 0L)
            assertEquals(80, audio.waveform.size)
            assertTrue(audio.waveform.any { it > 0 }, "valid tone must produce non-zero waveform samples")
        }

    @Test
    fun sweepOrphanFilesRemovesOnlyStaleUnreferencedArtifacts() {
        val root =
            java.nio.file.Files
                .createTempDirectory("sweep-")
                .toFile()
        // Isolated upload tree: the sweep must never touch the real ./uploads.
        val service =
            FileService(
                privateFileRepository = privateFileRepository,
                uploadDir = root.absolutePath,
            )
        val oldStamp = System.currentTimeMillis() - 2 * 60 * 60 * 1000
        val dir = { name: String -> File(root, name).apply { mkdirs() } }
        val imageDir = dir("image")
        val videoDir = dir("video")
        val thumbnails = dir("thumbnails")
        val covers = dir("covers")
        val avatars = dir("avatar")

        fun stale(file: File) =
            file.apply {
                writeBytes(byteArrayOf(1))
                setLastModified(oldStamp)
            }

        fun fresh(file: File) = file.apply { writeBytes(byteArrayOf(1)) }

        try {
            File(imageDir, "live.png").writeBytes(byteArrayOf(1))
            File(videoDir, "liveuuid.mp4").writeBytes(byteArrayOf(1))

            val orphanThumb = stale(File(thumbnails, "thumb_orphan.png"))
            val liveThumb = stale(File(thumbnails, "thumb_live.png"))
            val freshThumb = fresh(File(thumbnails, "thumb_fresh.png")) // original missing but young
            val orphanCover = stale(File(covers, "cover_orphanuuid.jpg"))
            val liveCover = stale(File(covers, "cover_liveuuid.jpg"))
            val orphanAvatar = stale(File(avatars, "orphan.jpg"))
            val referencedAvatar = stale(File(avatars, "referenced.jpg"))

            val swept =
                service.sweepOrphanFiles(
                    referencedAvatarFileNames = setOf("referenced.jpg"),
                    minAgeMillis = 60L * 60 * 1000,
                )

            assertEquals(3, swept)
            assertFalse(orphanThumb.exists(), "thumbnail without its original must be swept")
            assertTrue(liveThumb.exists(), "thumbnail of a live image must survive")
            assertTrue(freshThumb.exists(), "age guard must protect artifacts of in-flight uploads")
            assertFalse(orphanCover.exists(), "cover without its video must be swept")
            assertTrue(liveCover.exists(), "cover of a live video must survive")
            assertFalse(orphanAvatar.exists(), "unreferenced avatar must be swept")
            assertTrue(referencedAvatar.exists(), "DB-referenced avatar must survive")
        } finally {
            root.deleteRecursively()
        }
    }
}
