package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.repository.ArticleDataSourceImpl
import com.github.woodsmarshes.chat.repository.ArticleImageReferenceRepository
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceDetachedEntries
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.support.createBook
import com.github.woodsmarshes.chat.support.uniqueTitle
import com.github.woodsmarshes.chat.utils.dbQuery
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Wires the real trash service to [ArticleImageLifecycle] and a temporary
 * upload directory so the tests prove that candidate names are captured
 * inside the purge transaction and deleted only after it commits, while
 * shared images stay because the post-commit reference scan sees the keeper.
 */
class ArticleTrashImageCleanupTest {
    private lateinit var root: File
    private lateinit var fileService: FileService
    private lateinit var references: ArticleImageReferenceRepository
    private lateinit var lifecycle: ArticleImageLifecycle
    private lateinit var trashService: ArticleTrashService
    private lateinit var articleService: ArticleService

    @BeforeTest
    fun setUp() {
        TestDb.reset()
        root = Files.createTempDirectory("article-trash-images-").toFile()
        fileService =
            FileService(
                privateFileRepository = mockk<PrivateFileRepository>(relaxUnitFun = true),
                uploadDir = File(root, "uploads").absolutePath,
                privateUploadDir = File(root, "private-uploads").absolutePath,
            )
        fileService.ensureUploadDirectories()
        references = ArticleImageReferenceRepository()
        lifecycle = ArticleImageLifecycle(fileService, references)
        trashService = ArticleTrashService(ArticleTrashRepository(), references, lifecycle)
        articleService = ArticleService(ArticleDataSourceImpl(), trashService)
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun imageName(): String = "${Uuid.random()}.png"

    private fun imageFile(name: String): File =
        File(root, "uploads/article/$name").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(System.currentTimeMillis() - 60_000)
        }

    private fun docWithImages(vararg names: String): JsonElement {
        val images =
            names.joinToString(",") { name ->
                """{"type":"image","attrs":{"src":"/uploads/article/$name"}}"""
            }
        return Json.parseToJsonElement("""{"type":"doc","content":[$images]}""")
    }

    private suspend fun publishWithImages(
        author: Uuid,
        vararg names: String,
    ): Article =
        articleService
            .createArticle(
                author,
                uniqueTitle("image-article"),
                docWithImages(*names),
                "excerpt",
                ArticleStatus.PUBLISHED,
            ).get()!!

    @Test
    fun permanentDeleteRemovesOnlyUnreferencedCandidateImages(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val targetOnly = imageName()
            val targetCover = imageName()
            val shared = imageName()
            val keeperOnly = imageName()
            val unlisted = imageName()
            val target = publishWithImages(alice, targetOnly, shared)
            val keeper = publishWithImages(alice, keeperOnly, shared)
            dbQuery { Articles.update({ Articles.id eq target.id }) { it[coverImage] = "/uploads/article/$targetCover" } }
            val files =
                listOf(targetOnly, targetCover, shared, keeperOnly, unlisted).associateWith { name ->
                    imageFile(name)
                }
            val now = Instant.parse("2026-03-01T12:00:00Z")

            // While only in the trash the article still references its images.
            trashService.moveToTrash(alice, target.id, now).get()
            assertTrue(files.getValue(targetOnly).isFile)
            assertTrue(files.getValue(targetCover).isFile)

            trashService.permanentlyDelete(alice, target.id).get()

            // Candidate names were captured before the purge rows disappeared.
            assertFalse(files.getValue(targetOnly).exists(), "target content image must be deleted immediately")
            assertFalse(files.getValue(targetCover).exists(), "target cover image must be deleted immediately")
            assertTrue(files.getValue(shared).isFile, "image still referenced by keeper must survive the global rescan")
            assertTrue(files.getValue(keeperOnly).isFile)
            assertTrue(files.getValue(unlisted).isFile, "cleanup is scoped to candidates")
            assertNotNull(articleService.getArticle(keeper.id).get())
        }

    @Test
    fun emptyTrashRemovesImagesOfEveryPurgedArticle(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val firstImage = imageName()
            val secondImage = imageName()
            val keeperImage = imageName()
            val unlisted = imageName()
            val first = publishWithImages(alice, firstImage)
            val second = publishWithImages(alice, secondImage)
            val keeper = publishWithImages(alice, keeperImage)
            val files = listOf(firstImage, secondImage, keeperImage, unlisted).associateWith { imageFile(it) }
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, first.id, now).get()
            trashService.moveToTrash(alice, second.id, now).get()

            assertEquals(2, trashService.emptyTrash(alice).get()!!.purgedCount)

            assertFalse(files.getValue(firstImage).exists())
            assertFalse(files.getValue(secondImage).exists())
            assertTrue(files.getValue(keeperImage).isFile)
            assertTrue(files.getValue(unlisted).isFile)
            assertNotNull(articleService.getArticle(keeper.id).get())
        }

    @Test
    fun purgeExpiredRemovesImagesForEachExpiredBatchOnly(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val oldImage = imageName()
            val oldImage2 = imageName()
            val insideImage = imageName()
            val activeImage = imageName()
            val old = publishWithImages(alice, oldImage)
            val older = publishWithImages(alice, oldImage2)
            val inside = publishWithImages(alice, insideImage)
            val active = publishWithImages(alice, activeImage)
            val files = listOf(oldImage, oldImage2, insideImage, activeImage).associateWith { imageFile(it) }
            val now = Instant.parse("2026-06-01T00:00:00Z")
            trashService.moveToTrash(alice, old.id, now - 31.days).get()
            trashService.moveToTrash(alice, older.id, now - 32.days).get()
            trashService.moveToTrash(alice, inside.id, now - 29.days).get()

            assertEquals(2, trashService.purgeExpired(now, batchSize = 1))

            assertFalse(files.getValue(oldImage).exists())
            assertFalse(files.getValue(oldImage2).exists())
            assertTrue(files.getValue(insideImage).isFile, "unexpired trash still references its image")
            assertTrue(files.getValue(activeImage).isFile)
            assertNotNull(articleService.getArticle(active.id).get())
        }

    @Test
    fun imageCandidatesAreCollectedInsideTheTransactionAndCleanedOncePerBatch(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val now = Instant.parse("2026-06-01T00:00:00Z")
            val old = publishWithImages(alice, imageName())
            val older = publishWithImages(alice, imageName())
            val inside = publishWithImages(alice, imageName())
            val active = publishWithImages(alice, imageName())
            trashService.moveToTrash(alice, old.id, now - 31.days).get()
            trashService.moveToTrash(alice, older.id, now - 32.days).get()
            trashService.moveToTrash(alice, inside.id, now - 29.days).get()
            val refs = mockk<ArticleImageReferenceRepository>()
            val mockLifecycle = mockk<ArticleImageLifecycle>()
            val collected = mutableListOf<List<Uuid>>()
            val cleaned = mutableListOf<List<String>>()
            coEvery { refs.collectReferencedFileNames(any()) } coAnswers {
                val ids = firstArg<Collection<Uuid>>().toList()
                // Rows must still exist when the candidate scan runs.
                assertEquals(
                    ids.size,
                    dbQuery {
                        Articles
                            .selectAll()
                            .where { Articles.id inList ids }
                            .count()
                            .toInt()
                    },
                )
                collected += ids
                ids.map { "$it.png" }.toSet()
            }
            coEvery { mockLifecycle.cleanupUnreferencedImages(any(), any()) } coAnswers {
                cleaned += firstArg<Collection<String>>().toList()
                0
            }
            val service = ArticleTrashService(ArticleTrashRepository(), refs, mockLifecycle)

            assertEquals(2, service.purgeExpired(now, batchSize = 1))

            assertEquals(2, collected.size, "purgeExpired must collect candidates once per batch")
            assertTrue(collected.all { it.size == 1 })
            assertEquals(setOf(old.id, older.id), collected.flatten().toSet())
            assertEquals(2, cleaned.size, "post-commit cleanup must run once per batch")
            assertEquals(setOf("${old.id}.png", "${older.id}.png"), cleaned.flatten().toSet())
        }

    @Test
    fun cleanupIsNotInvokedWhenThePurgeTransactionRollsBack(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val article = publishWithImages(alice, imageName())
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, article.id, now).get()
            val refs = mockk<ArticleImageReferenceRepository>()
            val mockLifecycle = mockk<ArticleImageLifecycle>()
            var collected = 0
            var cleaned = 0
            coEvery { refs.collectReferencedFileNames(any()) } coAnswers {
                collected++
                setOf("candidate.png")
            }
            coEvery { mockLifecycle.cleanupUnreferencedImages(any(), any()) } coAnswers {
                cleaned++
                0
            }
            val service = ArticleTrashService(ArticleTrashRepository(), refs, mockLifecycle)
            try {
                transaction(TestDb.database) { exec("DROP TABLE article_space_detached_entries CASCADE") }
                assertFailsWith<Exception> { service.permanentlyDelete(alice, article.id) }
                // Exposed retries a failed transaction; candidates may be scanned more than once.
                assertTrue(collected >= 1, "candidate collection must have run inside the rolled back transaction")
                assertEquals(0, cleaned, "files must not be cleaned before the purge transaction commits")
                assertNotNull(dbQuery { Articles.selectAll().where { Articles.id eq article.id }.singleOrNull() })
            } finally {
                transaction(TestDb.database) { SchemaUtils.create(ArticleSpaceDetachedEntries) }
            }
        }

    @Test
    fun detachRecordsInABookStillYieldPostCommitCleanup(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val image = imageName()
            val article = publishWithImages(alice, image)
            val file = imageFile(image)
            val spaces = ArticleSpaceRepository()
            val group = SpaceEntry(Uuid.random(), "Volume")
            val chapter =
                SpaceEntry(
                    Uuid.random(),
                    "Chapter",
                    parentId = group.id,
                    articleId = article.id,
                    revisionId = article.publishedRevisionId,
                )
            spaces.createBook(alice, "Book", listOf(group, chapter))
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, article.id, now).get()

            trashService.permanentlyDelete(alice, article.id).get()

            assertFalse(file.exists())
            assertEquals(0, dbQuery { ArticleSpaceDetachedEntries.selectAll().count().toInt() })
        }

    @Test
    fun candidateScanFailureDoesNotBlockPermanentDeleteOrExpiredCleanup() =
        runBlocking {
            val alice = TestDb.user("alice")
            val now = Instant.parse("2026-06-01T00:00:00Z")
            val directImage = imageName()
            val expiredImage = imageName()
            val direct = publishWithImages(alice, directImage)
            val expired = publishWithImages(alice, expiredImage)
            val files = listOf(directImage, expiredImage).associateWith { imageFile(it) }
            trashService.moveToTrash(alice, direct.id, now - 1.days).get()
            trashService.moveToTrash(alice, expired.id, now - 31.days).get()
            val refs = mockk<ArticleImageReferenceRepository>()
            val mockLifecycle = mockk<ArticleImageLifecycle>()
            var cleaned = 0
            coEvery { refs.collectReferencedFileNames(any()) } coAnswers {
                throw IllegalStateException("corrupt compressed state")
            }
            coEvery { mockLifecycle.cleanupUnreferencedImages(any(), any()) } coAnswers {
                cleaned++
                0
            }
            val service = ArticleTrashService(ArticleTrashRepository(), refs, mockLifecycle)

            assertNull(service.permanentlyDelete(alice, direct.id).getError())
            assertEquals(1, service.purgeExpired(now, batchSize = 1))

            assertEquals(0, cleaned, "failed candidate scan must skip immediate delete, not abort")
            assertTrue(files.getValue(directImage).isFile, "files stay for the periodic sweep")
            assertTrue(files.getValue(expiredImage).isFile)
            assertEquals(0, dbQuery { Articles.selectAll().count().toInt() })
        }
}
