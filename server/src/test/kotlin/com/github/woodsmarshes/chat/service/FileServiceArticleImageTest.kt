package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class FileServiceArticleImageTest {
    private lateinit var root: File
    private lateinit var uploadDir: File
    private lateinit var articleDir: File
    private lateinit var service: FileService

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("article-image-service-").toFile()
        uploadDir = File(root, "uploads").apply { mkdirs() }
        articleDir = File(uploadDir, "article").apply { mkdirs() }
        service = newService(uploadDir)
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun newService(rootUploadDir: File): FileService =
        FileService(
            privateFileRepository = mockk<PrivateFileRepository>(relaxUnitFun = true),
            uploadDir = rootUploadDir.absolutePath,
            privateUploadDir = File(root, "private-uploads").absolutePath,
        )

    private fun managedName(extension: String = "png"): String = "${Uuid.random()}.$extension"

    private fun writeFile(
        dir: File,
        name: String,
    ): File =
        File(dir, name).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
        }

    private fun File.aged(ageMillis: Long): File = apply { setLastModified(System.currentTimeMillis() - ageMillis) }

    @Test
    fun listReturnsOnlyStrictlyNamedManagedRegularFiles() {
        val extensions = listOf("png", "jpg", "jpeg", "gif", "webp", "avif", "heic", "heif")
        val valid = extensions.map { extension -> managedName(extension).also { writeFile(articleDir, it) } }

        writeFile(articleDir, managedName("svg"))
        writeFile(articleDir, "not-a-uuid.png")
        writeFile(articleDir, "${Uuid.random().toString().uppercase()}.png")
        writeFile(articleDir, "${Uuid.random()}.PNG")
        writeFile(articleDir, "${Uuid.random()}.png.bak")
        writeFile(articleDir, "notes.txt")
        writeFile(articleDir, "thumb_${Uuid.random()}.png")
        writeFile(articleDir, Uuid.random().toString())
        File(articleDir, managedName("png")).mkdirs()

        assertEquals(valid.sorted(), service.listArticleImages().map { it.name })
    }

    @Test
    fun deleteRemovesOnlyTheTargetAndHonorsTheAgeGuard() {
        val target = writeFile(articleDir, managedName("png"))
        val keep = writeFile(articleDir, managedName("jpg"))
        val avatar = writeFile(File(uploadDir, "avatar"), managedName("jpg"))
        val image = writeFile(File(uploadDir, "image"), managedName("png"))
        val outside = writeFile(root, "outside.png")

        assertTrue(service.deleteArticleImage(target.name))
        assertFalse(target.exists())
        assertTrue(keep.isFile && avatar.isFile && image.isFile && outside.isFile)
        assertFalse(service.deleteArticleImage(target.name), "deleting a missing image is a no-op")

        assertFalse(service.deleteArticleImage(keep.name, minAgeMillis = 60_000), "fresh images must stay")
        assertTrue(keep.isFile)
        keep.aged(120_000)
        assertTrue(service.deleteArticleImage(keep.name, minAgeMillis = 60_000))
        assertFalse(keep.exists())
    }

    @Test
    fun deleteRejectsTraversalEncodedAndForeignNames() {
        val target = writeFile(articleDir, managedName("png")).aged(60_000)
        val avatar = writeFile(File(uploadDir, "avatar"), managedName("jpg")).aged(60_000)
        val outside = writeFile(root, "outside.png").aged(60_000)
        val invalidNames =
            listOf(
                "../avatar/${avatar.name}",
                "..\\avatar\\${avatar.name}",
                avatar.absolutePath,
                outside.absolutePath,
                "../${outside.name}",
                "../article/${target.name}",
                "subdir/${target.name}",
                "./${target.name}",
                target.name.uppercase(),
                target.name.replace(".png", ".PNG"),
                target.name.replace(".", "%2e"),
                "${target.name}%00",
                "${target.name}\u0000",
                "..%2F${target.name}",
                "%2e%2e%2f${target.name}",
                "",
                ".",
                "..",
                " ",
            )

        for (name in invalidNames) {
            assertFalse(service.deleteArticleImage(name), "must reject name: $name")
        }
        assertTrue(target.isFile, "the managed target itself must survive invalid names")
        assertTrue(avatar.isFile, "avatar files outside the article directory must survive")
        assertTrue(outside.isFile, "files outside the upload tree must survive")
    }

    @Test
    fun sweepDeletesOnlyStaleUnreferencedManagedImages() {
        val hour = 60L * 60 * 1000
        val staleOrphan = writeFile(articleDir, managedName("png")).aged(2 * hour)
        val referencedStale = writeFile(articleDir, managedName("jpg")).aged(2 * hour)
        val freshOrphan = writeFile(articleDir, managedName("webp"))
        val invalidOld = writeFile(articleDir, "notes.txt").aged(2 * hour)
        val badExtensionOld = writeFile(articleDir, "${Uuid.random()}.svg").aged(2 * hour)
        val directoryOld =
            File(articleDir, managedName("png")).apply {
                mkdirs()
                setLastModified(System.currentTimeMillis() - 2 * hour)
            }
        val avatar = writeFile(File(uploadDir, "avatar"), managedName("jpg")).aged(2 * hour)
        val image = writeFile(File(uploadDir, "image"), managedName("png")).aged(2 * hour)
        val thumbnail = writeFile(File(uploadDir, "thumbnails"), "thumb_${managedName("png")}").aged(2 * hour)
        val privateAttachment = writeFile(File(root, "private-uploads/file"), managedName("png")).aged(2 * hour)
        val rootFile = writeFile(root, "outside.png").aged(2 * hour)

        val first = service.sweepOrphanArticleImages(setOf(referencedStale.name), minAgeMillis = hour)

        assertEquals(1, first)
        assertFalse(staleOrphan.exists(), "stale unreferenced image must be swept")
        assertTrue(referencedStale.isFile, "referenced stale image must survive")
        assertTrue(freshOrphan.isFile, "age guard must protect in-flight uploads")
        assertTrue(invalidOld.isFile, "non-managed names inside the article directory must survive")
        assertTrue(badExtensionOld.isFile, "unsupported extensions must survive")
        assertTrue(directoryOld.isDirectory, "directories must never be treated as images")
        assertTrue(avatar.isFile && image.isFile && thumbnail.isFile && privateAttachment.isFile && rootFile.isFile)

        assertEquals(0, service.sweepOrphanArticleImages(setOf(referencedStale.name), minAgeMillis = hour))

        assertEquals(1, service.sweepOrphanArticleImages(setOf(referencedStale.name), minAgeMillis = 0))
        assertFalse(freshOrphan.exists(), "without an age guard the fresh orphan is swept")
        assertTrue(referencedStale.isFile)
        assertEquals(0, service.sweepOrphanArticleImages(setOf(referencedStale.name), minAgeMillis = 0))
        assertEquals(listOf(referencedStale.name), service.listArticleImages().map { it.name })
    }

    @Test
    fun articleImageOperationsAreNoOpsWithoutTheArticleDirectory() {
        val emptyUploads = File(root, "empty-uploads").apply { mkdirs() }
        val emptyService = newService(emptyUploads)

        assertEquals(emptyList(), emptyService.listArticleImages())
        assertFalse(emptyService.deleteArticleImage(managedName("png")))
        assertEquals(0, emptyService.sweepOrphanArticleImages(emptySet(), minAgeMillis = 0))
    }

    @Test
    fun symlinksInsideOrReplacingTheArticleDirectoryAreNeverFollowed() {
        val outsideDir = File(root, "outside").apply { mkdirs() }
        val outsideFile = writeFile(outsideDir, managedName("png")).aged(60_000)
        val link = File(articleDir, managedName("jpg"))
        val linkCreated =
            try {
                Files.createSymbolicLink(link.toPath(), outsideFile.toPath())
                true
            } catch (_: UnsupportedOperationException) {
                false
            } catch (_: java.io.IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        if (!linkCreated) return

        assertFalse(link.name in service.listArticleImages().map { it.name })
        assertFalse(service.deleteArticleImage(link.name))
        assertEquals(0, service.sweepOrphanArticleImages(emptySet(), minAgeMillis = 0))
        assertTrue(Files.isSymbolicLink(link.toPath()), "the symlink itself must be left untouched")
        assertTrue(outsideFile.isFile, "the symlink target outside uploads/article must survive")

        val linkedRoot = File(root, "linked").apply { mkdirs() }
        val linkedUploads = File(linkedRoot, "uploads").apply { mkdirs() }
        val linkedArticleDir = File(linkedUploads, "article")
        Files.createSymbolicLink(linkedArticleDir.toPath(), outsideDir.toPath())
        val linkedService = newService(linkedUploads)

        assertEquals(emptyList(), linkedService.listArticleImages())
        assertFalse(linkedService.deleteArticleImage(outsideFile.name))
        assertEquals(0, linkedService.sweepOrphanArticleImages(emptySet(), minAgeMillis = 0))
        assertTrue(outsideFile.isFile, "a symlinked article directory must never expose its target")
    }
}
