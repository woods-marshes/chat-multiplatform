package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.repository.ArticleImageReferenceRepository
import com.github.woodsmarshes.chat.repository.ArticleImageReferenceScanException
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftMigrationCandidates
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.YjsDocuments
import com.github.woodsmarshes.chat.support.TestDb
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleImageLifecycleTest {
    private lateinit var root: File
    private lateinit var fileService: FileService
    private lateinit var referenceRepository: ArticleImageReferenceRepository
    private lateinit var lifecycle: ArticleImageLifecycle

    private val staleAgeMillis = 48L * 60 * 60 * 1000
    private val freshAgeMillis = 10L * 60 * 1000

    @BeforeTest
    fun setUp() {
        TestDb.reset()
        root = Files.createTempDirectory("article-image-lifecycle-").toFile()
        fileService =
            FileService(
                privateFileRepository = mockk<PrivateFileRepository>(relaxUnitFun = true),
                uploadDir = File(root, "uploads").absolutePath,
                privateUploadDir = File(root, "private-uploads").absolutePath,
            )
        fileService.ensureUploadDirectories()
        referenceRepository = ArticleImageReferenceRepository()
        lifecycle = ArticleImageLifecycle(fileService, referenceRepository)
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private suspend fun newAuthor(): Uuid = TestDb.user("u${Uuid.random().toString().take(8)}")

    private fun imageName(extension: String = "png"): String = "${Uuid.random()}.$extension"

    private fun uploadsDir(name: String): File = File(root, "uploads/$name")

    private fun createArticleImage(
        name: String,
        ageMillis: Long = staleAgeMillis,
    ): File =
        File(uploadsDir("article"), name).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
            setLastModified(System.currentTimeMillis() - ageMillis)
        }

    private fun createFile(
        dir: File,
        name: String,
        ageMillis: Long = staleAgeMillis,
    ): File =
        File(dir, name).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
            setLastModified(System.currentTimeMillis() - ageMillis)
        }

    private fun docJson(vararg urls: String): JsonElement =
        JsonObject(
            mapOf(
                "type" to JsonPrimitive("doc"),
                "content" to
                    JsonArray(
                        urls.map { url ->
                            JsonObject(
                                mapOf(
                                    "type" to JsonPrimitive("image"),
                                    "attrs" to JsonObject(mapOf("src" to JsonPrimitive(url))),
                                ),
                            )
                        },
                    ),
            ),
        )

    private fun binaryState(vararg parts: String): ByteArray =
        byteArrayOf(0, 1, 2, 0x7f, 0x0a) + parts.joinToString("\u0000").toByteArray(Charsets.UTF_8) + byteArrayOf(0, 3)

    private fun gzip(text: String): ByteArray =
        ByteArrayOutputStream().use { output ->
            GZIPOutputStream(output).use { gzip -> gzip.write(text.toByteArray(Charsets.UTF_8)) }
            output.toByteArray()
        }

    private fun zlib(text: String): ByteArray =
        ByteArrayOutputStream().use { output ->
            DeflaterOutputStream(output).use { deflater -> deflater.write(text.toByteArray(Charsets.UTF_8)) }
            output.toByteArray()
        }

    private fun escapedPath(name: String): String = "\\/uploads\\/article\\/$name"

    private fun insertArticle(
        author: Uuid,
        content: JsonElement,
        coverImage: String? = null,
        publishedSnapshot: PublishedArticle? = null,
        deletedAt: Instant? = null,
    ): Uuid {
        val id = Uuid.random()
        transaction(TestDb.database) {
            Articles.insert {
                it[Articles.id] = id
                it[Articles.title] = "Article ${id.toString().take(8)}"
                it[Articles.content] = content
                it[Articles.authorId] = author
                it[Articles.status] = ArticleStatus.DRAFT
                it[Articles.createdAt] = Clock.System.now()
                it[Articles.coverImage] = coverImage
                it[Articles.publishedSnapshot] = publishedSnapshot
                it[Articles.deletedAt] = deletedAt
            }
        }
        return id
    }

    private fun insertRevision(
        articleId: Uuid,
        author: Uuid,
        snapshot: PublishedArticle,
        checkpointState: ByteArray? = null,
    ) {
        transaction(TestDb.database) {
            ArticleRevisions.insert {
                it[ArticleRevisions.id] = Uuid.random()
                it[ArticleRevisions.articleId] = articleId
                it[ArticleRevisions.createdBy] = author
                it[ArticleRevisions.createdAt] = Clock.System.now()
                it[ArticleRevisions.snapshot] = snapshot
                it[ArticleRevisions.checkpointState] = checkpointState?.let(::ExposedBlob)
            }
        }
    }

    private fun insertDraftRoom(
        articleId: Uuid,
        state: ByteArray,
        retiredAt: Instant? = null,
    ): Uuid {
        val roomId = Uuid.random()
        transaction(TestDb.database) {
            ArticleDraftRooms.insert {
                it[ArticleDraftRooms.id] = roomId
                it[ArticleDraftRooms.articleId] = articleId
                it[ArticleDraftRooms.state] = ExposedBlob(state)
                it[ArticleDraftRooms.updatedAt] = Clock.System.now()
                it[ArticleDraftRooms.retiredAt] = retiredAt
            }
        }
        return roomId
    }

    private fun insertYjsDocument(
        articleId: Uuid,
        state: ByteArray,
    ) {
        transaction(TestDb.database) {
            YjsDocuments.insert {
                it[YjsDocuments.articleId] = articleId
                it[YjsDocuments.state] = ExposedBlob(state)
                it[YjsDocuments.updatedAt] = Clock.System.now()
            }
        }
    }

    private fun insertLegacyCandidate(
        articleId: Uuid,
        legacyRest: PublishedArticle,
        legacyYjs: ByteArray? = null,
    ) {
        transaction(TestDb.database) {
            ArticleDraftMigrationCandidates.insert {
                it[ArticleDraftMigrationCandidates.articleId] = articleId
                it[ArticleDraftMigrationCandidates.sourceStatus] = "PUBLISHED"
                it[ArticleDraftMigrationCandidates.legacyRest] = legacyRest
                it[ArticleDraftMigrationCandidates.legacyYjs] = legacyYjs?.let(::ExposedBlob)
            }
        }
    }

    @Test
    fun collectsReferencesFromEveryLiveSourceAndIgnoresForeignPaths(): Unit =
        runBlocking {
            val author = newAuthor()
            val contentName = imageName("png")
            val coverName = imageName("jpg")
            val snapshotContentName = imageName("jpeg")
            val snapshotCoverName = imageName("webp")
            val deletedContentName = imageName("gif")
            val revisionContentName = imageName("avif")
            val revisionCoverName = imageName("heic")
            val checkpointName = imageName("png")
            val draftRoomName = imageName("jpeg")
            val yjsName = imageName("png")
            val escapedYjsName = imageName("png")
            val bareYjsName = imageName("png")
            val foreignBlobName = imageName("jpg")
            val legacyContentName = imageName("png")
            val legacyCoverName = imageName("jpg")
            val legacyYjsName = imageName("heif")
            val sharedName = imageName("webp")

            val articleId =
                insertArticle(
                    author = author,
                    content =
                        docJson(
                            "/uploads/article/$contentName",
                            "https://chat.example.test/uploads/article/$sharedName?w=640#hero",
                            "https://cdn.example.test/external.png",
                            "data:image/png;base64,AAAA",
                            "/uploads/avatar/${imageName("jpg")}",
                            "/v1/files/content/${imageName("png")}",
                            "/uploads/article/not-a-uuid.png",
                            "/uploads/article/${Uuid.random().toString().uppercase()}.png",
                            "/uploads/article/../avatar/${imageName("jpg")}",
                            "%2Fuploads%2Farticle%2F${imageName("png")}",
                        ),
                    coverImage = "https://chat.example.test/uploads/article/$coverName?w=320#cover",
                    publishedSnapshot =
                        PublishedArticle(
                            "Published",
                            docJson("http://127.0.0.1:9051/uploads/article/$snapshotContentName"),
                            null,
                            "/uploads/article/$snapshotCoverName",
                        ),
                )
            val deletedArticleId =
                insertArticle(author, docJson("/uploads/article/$deletedContentName"), deletedAt = Clock.System.now())
            insertRevision(
                articleId,
                author,
                PublishedArticle(
                    "Revision",
                    docJson("/uploads/article/$revisionContentName", "uploads/article/$sharedName"),
                    null,
                    "/uploads/article/$revisionCoverName",
                ),
                checkpointState = gzip("/uploads/article/$checkpointName"),
            )
            insertDraftRoom(
                articleId,
                binaryState("/uploads/article/$draftRoomName?w=100#frag", "/uploads/article/$sharedName"),
                retiredAt = Clock.System.now(),
            )
            insertYjsDocument(
                articleId,
                binaryState(
                    "/uploads/article/$yjsName",
                    escapedPath(escapedYjsName),
                    escapedPath(sharedName),
                    bareYjsName,
                    "/uploads/avatar/$foreignBlobName",
                ),
            )
            insertLegacyCandidate(
                articleId,
                PublishedArticle(
                    "Legacy",
                    docJson("/uploads/article/$legacyContentName", "/uploads/article/$sharedName"),
                    null,
                    "/uploads/article/$legacyCoverName",
                ),
                legacyYjs = zlib("/uploads/article/$legacyYjsName"),
            )

            val expected =
                setOf(
                    contentName,
                    coverName,
                    snapshotContentName,
                    snapshotCoverName,
                    deletedContentName,
                    revisionContentName,
                    revisionCoverName,
                    checkpointName,
                    draftRoomName,
                    yjsName,
                    escapedYjsName,
                    bareYjsName,
                    legacyContentName,
                    legacyCoverName,
                    legacyYjsName,
                    sharedName,
                )
            assertEquals(expected, referenceRepository.collectReferencedFileNames())
            assertEquals(expected - deletedContentName, referenceRepository.collectReferencedFileNames(listOf(articleId)))
            assertEquals(setOf(deletedContentName), referenceRepository.collectReferencedFileNames(listOf(deletedArticleId)))
            assertEquals(emptySet(), referenceRepository.collectReferencedFileNames(emptyList()))
        }

    @Test
    fun sweepRemovesOnlyStaleUnreferencedImagesAndIsIdempotent(): Unit =
        runBlocking {
            val author = newAuthor()
            val contentName = imageName("png")
            val coverName = imageName("jpg")
            val snapshotName = imageName("jpeg")
            val revisionOnlyName = imageName("avif")
            val checkpointName = imageName("png")
            val draftRoomName = imageName("jpeg")
            val yjsName = imageName("png")
            val legacyRestName = imageName("png")
            val legacyYjsName = imageName("heif")
            val sharedName = imageName("webp")
            val deletedArticleName = imageName("gif")
            val staleOrphanName = imageName("png")
            val freshOrphanName = imageName("png")

            val articleId =
                insertArticle(
                    author,
                    docJson("/uploads/article/$contentName"),
                    coverImage = "https://chat.example.test/uploads/article/$coverName?w=320#cover",
                    publishedSnapshot = PublishedArticle("Published", docJson("/uploads/article/$snapshotName"), null, null),
                )
            insertArticle(author, docJson("/uploads/article/$deletedArticleName"), deletedAt = Clock.System.now())
            insertRevision(
                articleId,
                author,
                PublishedArticle(
                    "Revision",
                    docJson("/uploads/article/$revisionOnlyName", "/uploads/article/$sharedName"),
                    null,
                    null,
                ),
                checkpointState = gzip("/uploads/article/$checkpointName"),
            )
            insertDraftRoom(articleId, binaryState("/uploads/article/$draftRoomName", "/uploads/article/$sharedName"))
            insertYjsDocument(articleId, binaryState("/uploads/article/$yjsName", "/uploads/article/$sharedName"))
            insertLegacyCandidate(
                articleId,
                PublishedArticle(
                    "Legacy",
                    docJson("/uploads/article/$legacyRestName", "/uploads/article/$sharedName"),
                    null,
                    null,
                ),
                legacyYjs = gzip("/uploads/article/$legacyYjsName"),
            )

            val referenced =
                listOf(
                    contentName,
                    coverName,
                    snapshotName,
                    revisionOnlyName,
                    checkpointName,
                    draftRoomName,
                    yjsName,
                    legacyRestName,
                    legacyYjsName,
                    sharedName,
                    deletedArticleName,
                )
            referenced.forEach { createArticleImage(it) }
            createArticleImage(staleOrphanName)
            createArticleImage(freshOrphanName, ageMillis = freshAgeMillis)
            val invalidOld = createFile(uploadsDir("article"), "notes.txt")
            val unsupportedOld = createFile(uploadsDir("article"), "${Uuid.random()}.svg")
            val directoryOld = File(uploadsDir("article"), imageName("png")).apply { mkdirs() }
            val avatar = createFile(uploadsDir("avatar"), imageName("jpg"))
            val image = createFile(uploadsDir("image"), imageName("png"))
            val privateAttachment = createFile(File(root, "private-uploads/file"), imageName("png"))
            val outside = createFile(root, "outside.png")

            assertEquals(1, lifecycle.sweepOrphanArticleImages())
            assertFalse(File(uploadsDir("article"), staleOrphanName).exists())
            assertTrue(File(uploadsDir("article"), freshOrphanName).isFile, "age guard must protect fresh uploads")
            for (name in referenced) {
                assertTrue(File(uploadsDir("article"), name).isFile, "referenced image $name must survive")
            }
            assertTrue(invalidOld.isFile, "non-managed names must survive")
            assertTrue(unsupportedOld.isFile, "unsupported extensions must survive")
            assertTrue(directoryOld.isDirectory, "directories must never be treated as images")
            assertTrue(avatar.isFile && image.isFile && privateAttachment.isFile && outside.isFile)

            assertEquals(0, lifecycle.sweepOrphanArticleImages())
            assertEquals(1, lifecycle.sweepOrphanArticleImages(minAgeMillis = 0))
            assertFalse(File(uploadsDir("article"), freshOrphanName).exists())
            for (name in referenced) {
                assertTrue(File(uploadsDir("article"), name).isFile, "referenced image $name must survive")
            }
            assertEquals(0, lifecycle.sweepOrphanArticleImages(minAgeMillis = 0))
            assertEquals(referenced.sorted(), fileService.listArticleImages().map { it.name })
        }

    @Test
    fun cleanupAfterPermanentDeleteRechecksReferencesAndIsIdempotent(): Unit =
        runBlocking {
            val author = newAuthor()
            val referencedName = imageName("png")
            val revisionOnlyName = imageName("jpg")
            val crossArticleName = imageName("webp")
            val articleId = insertArticle(author, docJson("/uploads/article/$referencedName"))
            insertRevision(
                articleId,
                author,
                PublishedArticle("Revision", docJson("/uploads/article/$revisionOnlyName"), null, null),
            )
            insertArticle(author, docJson("/uploads/article/$crossArticleName"))

            val freedName = imageName("png")
            val freshFreedName = imageName("png")
            val unlistedName = imageName("png")
            val foreignName = imageName("jpg")
            createArticleImage(freedName)
            createArticleImage(freshFreedName, ageMillis = freshAgeMillis)
            createArticleImage(unlistedName)
            createArticleImage(referencedName)
            createArticleImage(revisionOnlyName)
            createArticleImage(crossArticleName)
            val avatar = createFile(uploadsDir("avatar"), foreignName)

            val candidates =
                listOf(
                    freedName,
                    referencedName,
                    revisionOnlyName,
                    crossArticleName,
                    freshFreedName,
                    foreignName,
                    "../avatar/$foreignName",
                    "not-a-uuid.png",
                    freedName,
                )
            val hour = 60L * 60 * 1000

            assertEquals(1, lifecycle.cleanupUnreferencedImages(candidates, minAgeMillis = hour))
            assertFalse(File(uploadsDir("article"), freedName).exists())
            assertTrue(File(uploadsDir("article"), freshFreedName).isFile, "minAgeMillis protects recent candidates")
            assertTrue(File(uploadsDir("article"), referencedName).isFile)
            assertTrue(File(uploadsDir("article"), revisionOnlyName).isFile, "revision reference must keep the shared image")
            assertTrue(File(uploadsDir("article"), crossArticleName).isFile, "another article's reference must keep the image")
            assertTrue(File(uploadsDir("article"), unlistedName).isFile, "non-candidates are left to the sweep")
            assertTrue(avatar.isFile, "avatar outside the article directory is untouched")

            assertEquals(1, lifecycle.cleanupUnreferencedImages(candidates, minAgeMillis = 0))
            assertFalse(File(uploadsDir("article"), freshFreedName).exists())
            assertTrue(File(uploadsDir("article"), referencedName).isFile)
            assertTrue(File(uploadsDir("article"), revisionOnlyName).isFile)
            assertTrue(File(uploadsDir("article"), crossArticleName).isFile)
            assertTrue(avatar.isFile)
            assertEquals(0, lifecycle.cleanupUnreferencedImages(candidates, minAgeMillis = 0))
            assertTrue(File(uploadsDir("article"), unlistedName).isFile)

            assertEquals(1, lifecycle.sweepOrphanArticleImages(minAgeMillis = 0))
            assertFalse(File(uploadsDir("article"), unlistedName).exists())
            assertEquals(0, lifecycle.sweepOrphanArticleImages(minAgeMillis = 0))
        }

    @Test
    fun corruptCompressedStateKeepsEveryImage(): Unit =
        runBlocking {
            val author = newAuthor()
            val articleId = insertArticle(author, docJson())
            insertDraftRoom(articleId, byteArrayOf(0x1f, 0x8b.toByte(), 0x08, 0x00))
            val orphan = createArticleImage(imageName("png"))

            assertEquals(0, lifecycle.sweepOrphanArticleImages(minAgeMillis = 0))
            assertTrue(orphan.isFile)
            assertEquals(0, lifecycle.cleanupUnreferencedImages(listOf(orphan.name), minAgeMillis = 0))
            assertTrue(orphan.isFile)
            assertFailsWith<ArticleImageReferenceScanException> {
                referenceRepository.collectReferencedFileNames()
            }
        }

    @Test
    fun referenceScanFailureKeepsEveryImage(): Unit =
        runBlocking {
            val repository = mockk<ArticleImageReferenceRepository>()
            coEvery { repository.collectReferencedFileNames() } throws IllegalStateException("database unavailable")
            val guarded = ArticleImageLifecycle(fileService, repository)
            val orphan = createArticleImage(imageName("png"))

            assertEquals(0, guarded.sweepOrphanArticleImages(minAgeMillis = 0))
            assertEquals(0, guarded.cleanupUnreferencedImages(listOf(orphan.name), minAgeMillis = 0))
            assertTrue(orphan.isFile)
        }

    @Test
    fun candidateDeleteFailuresDoNotAbortOtherCleanups(): Unit =
        runBlocking {
            val fileService = mockk<FileService>()
            val repository = mockk<ArticleImageReferenceRepository>()
            coEvery { repository.collectReferencedFileNames() } returns setOf("kept.png")
            every { fileService.deleteArticleImage("fails.png", 0L) } throws IOException("locked")
            every { fileService.deleteArticleImage("deleted.png", 0L) } returns true
            every { fileService.deleteArticleImage("missing.png", 0L) } returns false
            val guarded = ArticleImageLifecycle(fileService, repository)

            assertEquals(
                1,
                guarded.cleanupUnreferencedImages(
                    listOf("kept.png", "fails.png", "deleted.png", "missing.png"),
                    minAgeMillis = 0,
                ),
            )
        }

    @Test
    fun sweepFailureIsLoggedAndReturnsZero(): Unit =
        runBlocking {
            val fileService = mockk<FileService>()
            val repository = mockk<ArticleImageReferenceRepository>()
            coEvery { repository.collectReferencedFileNames() } returns emptySet()
            every { fileService.sweepOrphanArticleImages(any(), 0L) } throws IOException("disk error")
            val guarded = ArticleImageLifecycle(fileService, repository)

            assertEquals(0, guarded.sweepOrphanArticleImages(minAgeMillis = 0))
        }
}
