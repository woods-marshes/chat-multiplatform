package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStats
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.repository.ArticleDataSourceImpl
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftMigrationCandidates
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceDetachedEntries
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceFeed
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.YjsDocuments
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.support.createBook
import com.github.woodsmarshes.chat.support.createPublished
import com.github.woodsmarshes.chat.support.sampleDoc
import com.github.woodsmarshes.chat.sweepExpiredArticleTrash
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleTrashDatabaseTest {
    private val articleRepository = ArticleDataSourceImpl()
    private val trashRepository = ArticleTrashRepository()
    private val trashService = ArticleTrashService(trashRepository)
    private val articleService = ArticleService(articleRepository, trashService)

    @BeforeTest
    fun freshDatabase() {
        TestDb.reset()
    }

    @Test
    fun movingToTrashIsIdempotentAndDoesNotResetTheDeletionDeadline(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val article = articleService.createPublished(alice, "doomed")
            val now = Instant.parse("2026-03-01T12:00:00Z")

            val first = trashService.moveToTrash(alice, article.id, now)
            assertNull(first.getError())
            assertEquals(now, articleRepository.getById(article.id)!!.deletedAt)

            // A retry must not extend the 30-day window nor duplicate detach rows.
            val retry = trashService.moveToTrash(alice, article.id, now + 5.hours)
            assertNull(retry.getError())
            assertEquals(now, articleRepository.getById(article.id)!!.deletedAt)

            assertEquals(ArticleError.NotFound, trashService.moveToTrash(bob, article.id, now).getError())
            assertEquals(now, articleRepository.getById(article.id)!!.deletedAt)
            assertEquals(ArticleError.NotFound, trashService.moveToTrash(alice, Uuid.random(), now).getError())

            // Trashed articles disappear from every author/public read path.
            assertEquals(ArticleError.NotFound, articleService.getArticle(article.id).getError())
            assertEquals(ArticleError.NotFound, articleService.getMyArticle(article.id, alice).getError())
            assertEquals(ArticleError.NotFound, articleService.updateArticle(alice, article.id, "new", sampleDoc, null, null).getError())
            assertEquals(emptyList(), articleService.listArticles(limit = 10).get())
            assertEquals(emptyList(), articleService.listMyArticles(alice).get()!!.map { it.id })
            assertEquals(
                0,
                trashService
                    .listTrash(bob, now = now)
                    .get()!!
                    .items.size,
            )
            assertEquals(
                listOf(article.id),
                trashService
                    .listTrash(alice, now = now)
                    .get()!!
                    .items
                    .map { it.id },
            )
        }

    @Test
    fun trashListingPaginatesByDeletionTimeAndIdAndHidesExpiredOrForeignArticles(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val now = Instant.parse("2026-03-01T12:00:00Z")
            val articles = (0 until 5).map { articleService.createPublished(alice, "mine-$it") }
            val foreign = articleService.createPublished(bob, "foreign")
            val timestamps =
                mapOf(
                    articles[0].id to now - 10.days,
                    articles[1].id to now - 1.days,
                    articles[2].id to now - 1.days,
                    articles[3].id to now - 30.days,
                    articles[4].id to now - 30.days + 1.seconds,
                    foreign.id to now - 1.hours,
                )
            dbQuery {
                Articles.update({ Articles.id eq articles[0].id }) { it[coverImage] = "/uploads/article/cover.png" }
                for ((id, deletedAt) in timestamps) {
                    Articles.update({ Articles.id eq id }) { it[Articles.deletedAt] = deletedAt }
                }
            }
            val tieOrdered =
                listOf(articles[1].id, articles[2].id).sortedByDescending { it.toString() }
            val expectedOrder = tieOrdered + articles[0].id + articles[4].id

            val all = trashService.listTrash(alice, limit = 50, now = now).get()!!
            assertEquals(expectedOrder, all.items.map { it.id })
            assertNull(all.nextBeforeDeletedAt)
            assertNull(all.nextBeforeId)
            val first = all.items.first { it.id == tieOrdered[0] }
            val tieArticle = if (tieOrdered[0] == articles[1].id) articles[1] else articles[2]
            assertEquals(29, first.remainingDays)
            assertEquals(now - 1.days + 30.days, first.expiresAt)
            assertEquals(now - 1.days, first.deletedAt)
            assertEquals(tieArticle.title, first.title)
            assertEquals("excerpt-${tieArticle.title}", first.excerpt)
            assertEquals(ArticleStatus.PUBLISHED, first.status)
            val almostExpired = all.items.single { it.id == articles[4].id }
            assertEquals(1, almostExpired.remainingDays)
            assertEquals(now + 1.seconds, almostExpired.expiresAt)
            val withCover = all.items.single { it.id == articles[0].id }
            assertEquals("/uploads/article/cover.png", withCover.coverImage)
            assertEquals(20, withCover.remainingDays)

            // Walk the composite cursor one row at a time; equal deleted_at tie-breaks on id DESC.
            val walked = mutableListOf<Uuid>()
            var beforeDeletedAt: String? = null
            var beforeId: Uuid? = null
            var guard = 0
            while (guard++ < 10) {
                val page = trashService.listTrash(alice, beforeDeletedAt, beforeId, limit = 1, now = now).get()!!
                if (page.items.isEmpty()) break
                walked += page.items.single().id
                if (page.nextBeforeDeletedAt == null) {
                    assertNull(page.nextBeforeId)
                    break
                }
                assertEquals(page.items.single().deletedAt, page.nextBeforeDeletedAt)
                assertEquals(page.items.single().id, page.nextBeforeId)
                beforeDeletedAt = page.nextBeforeDeletedAt.toString()
                beforeId = page.nextBeforeId
            }
            assertEquals(expectedOrder, walked)

            // Expired boundary (deleted_at <= now - 30d) and other authors are excluded.
            assertTrue(all.items.none { it.id == articles[3].id })
            assertTrue(all.items.none { it.id == foreign.id })
            assertEquals(
                listOf(foreign.id),
                trashService
                    .listTrash(bob, now = now)
                    .get()!!
                    .items
                    .map { it.id },
            )

            assertEquals(ArticleError.InvalidSpace, trashService.listTrash(alice, "not-an-instant", Uuid.random(), 10, now).getError())
            assertEquals(ArticleError.InvalidSpace, trashService.listTrash(alice, now.toString(), null, 10, now).getError())
            assertEquals(ArticleError.InvalidSpace, trashService.listTrash(alice, null, Uuid.random(), 10, now).getError())
            assertEquals(
                1,
                trashService
                    .listTrash(alice, limit = 0, now = now)
                    .get()!!
                    .items.size,
            )
        }

    @Test
    fun restorePreservesArticleStateAndClearsDeletedAt(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val article = articleService.createPublished(alice, "restore me")
            val slug = "slug-${Uuid.random()}"
            val stats = ArticleStats(views = 7, likes = 3, comments = 2, wordCount = 99, readTimeMinutes = 4, allowCollaboration = false)
            val publishedAt = Instant.parse("2026-01-02T03:04:05Z")
            dbQuery {
                Articles.update({ Articles.id eq article.id }) {
                    it[Articles.slug] = slug
                    it[Articles.stats] = stats
                    it[Articles.publishedAt] = publishedAt
                    it[Articles.tags] = listOf("alpha", "beta")
                    it[Articles.coverImage] = "/uploads/article/restore.png"
                }
            }
            val before = articleRepository.getById(article.id)!!
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, article.id, now).get()
            val thrashed = articleRepository.getById(article.id)!!
            assertEquals(before.copy(deletedAt = now), thrashed)

            assertEquals(ArticleError.NotFound, trashService.restore(bob, article.id, now + 1.days).getError())
            val restored = trashService.restore(alice, article.id, now + 1.days).get()!!
            assertEquals(before, restored)
            assertEquals(before, articleRepository.getById(article.id))
            assertNull(articleRepository.getById(article.id)!!.deletedAt)
            assertEquals(article.publishedRevisionId, restored.publishedRevisionId)
            assertEquals(publishedAt, restored.publishedAt)
            assertEquals(ArticleStatus.PUBLISHED, restored.status)
            assertEquals(slug, restored.slug)
            assertEquals(stats, restored.stats)
            assertEquals(
                listOf("alpha", "beta"),
                dbQuery { Articles.selectAll().where { Articles.id eq article.id }.single()[Articles.tags] },
            )
            assertEquals(article.id, articleService.getArticle(article.id).get()!!.id)
            assertEquals(article.id, articleService.getMyArticle(article.id, alice).get()!!.id)
            assertTrue(articleService.listMyArticles(alice).get()!!.any { it.id == article.id })
            // Restoring an article that is not in the trash is not found and has no side effects.
            assertEquals(ArticleError.NotFound, trashService.restore(alice, article.id, now + 2.days).getError())
            assertEquals(ArticleError.NotFound, trashService.restore(alice, Uuid.random(), now).getError())
        }

    @Test
    fun restoreRejectsExpiredTrashEvenBeforeTheWorkerRuns(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val boundary = articleService.createPublished(alice, "expired-boundary")
            val inside = articleService.createPublished(alice, "expired-inside")
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, boundary.id, now - 30.days).get()
            trashService.moveToTrash(alice, inside.id, now - 30.days + 1.seconds).get()

            assertEquals(ArticleError.TrashExpired, trashService.restore(alice, boundary.id, now).getError())
            assertEquals(ArticleError.NotFound, trashService.restore(bob, boundary.id, now).getError())
            assertEquals(now - 30.days, articleRepository.getById(boundary.id)!!.deletedAt)
            assertTrue(
                trashService
                    .listTrash(alice, now = now)
                    .get()!!
                    .items
                    .none { it.id == boundary.id },
            )
            assertTrue(
                trashService
                    .listTrash(alice, now = now)
                    .get()!!
                    .items
                    .any { it.id == inside.id },
            )
            assertEquals(inside.id, trashService.restore(alice, inside.id, now).get()!!.id)
            assertNull(articleRepository.getById(inside.id)!!.deletedAt)
        }

    @Test
    fun emptyTrashPurgesOnlyTheCallersTrashAndIsIdempotent(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val expired = articleService.createPublished(alice, "expired")
            val fresh = articleService.createPublished(alice, "fresh")
            val active = articleService.createPublished(alice, "active")
            val bobs = articleService.createPublished(bob, "bobs")
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, expired.id, now - 31.days).get()
            trashService.moveToTrash(alice, fresh.id, now - 1.days).get()
            trashService.moveToTrash(bob, bobs.id, now - 1.days).get()

            assertEquals(2, trashService.emptyTrash(alice).get()!!.purgedCount)
            assertNull(articleRepository.getById(expired.id))
            assertNull(articleRepository.getById(fresh.id))
            assertNull(articleRepository.getById(active.id)?.deletedAt)
            assertNotNull(articleRepository.getById(bobs.id)?.deletedAt)
            assertEquals(0, trashService.emptyTrash(alice).get()!!.purgedCount)
            assertEquals(1, trashService.emptyTrash(bob).get()!!.purgedCount)
            assertNull(articleRepository.getById(bobs.id))
        }

    @Test
    fun purgeExpiredHonorsRetentionBoundaryAcrossBatches(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val now = Instant.parse("2026-06-01T00:00:00Z")
            val boundary = articleService.createPublished(alice, "boundary")
            val inside = articleService.createPublished(alice, "inside")
            val old = articleService.createPublished(alice, "old")
            val bobs = articleService.createPublished(bob, "bobs-old")
            val active = articleService.createPublished(alice, "active")
            trashService.moveToTrash(alice, boundary.id, now - 30.days).get()
            trashService.moveToTrash(alice, inside.id, now - 30.days + 1.seconds).get()
            trashService.moveToTrash(alice, old.id, now - 31.days).get()
            trashService.moveToTrash(bob, bobs.id, now - 40.days).get()

            assertEquals(3, trashService.purgeExpired(now, batchSize = 1))
            assertNull(articleRepository.getById(boundary.id))
            assertNull(articleRepository.getById(old.id))
            assertNull(articleRepository.getById(bobs.id))
            assertNotNull(articleRepository.getById(inside.id)?.deletedAt)
            assertNull(articleRepository.getById(active.id)?.deletedAt)
            assertEquals(inside.id, trashService.restore(alice, inside.id, now).get()!!.id)
            assertEquals(0, trashService.purgeExpired(now))
        }

    @Test
    fun purgeWorkerHelperUsesTheProvidedFixedNow(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val fixedNow = Instant.parse("2001-01-01T00:00:00Z")
            val expired = articleService.createPublished(alice, "expired-at-fixed-now")
            val stillValid = articleService.createPublished(alice, "valid-at-fixed-now")
            trashService.moveToTrash(alice, expired.id, fixedNow - 31.days).get()
            trashService.moveToTrash(alice, stillValid.id, fixedNow - 29.days).get()

            assertEquals(1, sweepExpiredArticleTrash(trashService, fixedNow))
            assertNull(articleRepository.getById(expired.id))
            assertNotNull(articleRepository.getById(stillValid.id)?.deletedAt)
        }

    @Test
    fun movingToTrashRollsBackArticleAndManifestWhenDetachPersistenceFails(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val article = articleService.createPublished(alice, "rollback-move")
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
            val book = spaces.createBook(alice, "Rollback Book", listOf(group, chapter))
            val now = Instant.parse("2026-03-01T12:00:00Z")
            try {
                transaction(TestDb.database) { exec("DROP TABLE article_space_detached_entries CASCADE") }
                assertFailsWith<Exception> { trashService.moveToTrash(alice, article.id, now) }
                assertNull(articleRepository.getById(article.id)!!.deletedAt)
                val workspace = spaces.workspace(book.id, alice)
                assertEquals(book.token, workspace.draftToken)
                assertEquals(listOf(group, chapter), workspace.draft!!.entries)
            } finally {
                transaction(TestDb.database) { SchemaUtils.create(ArticleSpaceDetachedEntries) }
            }
        }

    @Test
    fun permanentDeletionRollsBackEveryTableWhenALaterDeleteFails(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val article = articleService.createPublished(alice, "rollback-purge")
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
            val book = spaces.createBook(alice, "Rollback Purge Book", listOf(group, chapter))
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, article.id, now).get()
            dbQuery {
                val roomId = Uuid.random()
                val revisionId = Uuid.random()
                ArticleDraftRooms.insert {
                    it[ArticleDraftRooms.id] = roomId
                    it[ArticleDraftRooms.articleId] = article.id
                    it[ArticleDraftRooms.state] = ExposedBlob(byteArrayOf(0, 0))
                    it[ArticleDraftRooms.updatedAt] = now
                }
                ArticleRevisions.insert {
                    it[ArticleRevisions.id] = revisionId
                    it[ArticleRevisions.articleId] = article.id
                    it[ArticleRevisions.createdBy] = alice
                    it[ArticleRevisions.createdAt] = now
                    it[ArticleRevisions.snapshot] = PublishedArticle(article.title, sampleDoc, article.excerpt, null)
                    it[ArticleRevisions.draftRoomId] = roomId
                }
                ArticleBranches.insert {
                    it[ArticleBranches.id] = Uuid.random()
                    it[ArticleBranches.articleId] = article.id
                    it[ArticleBranches.roomId] = roomId
                    it[ArticleBranches.name] = "alt"
                    it[ArticleBranches.headRevisionId] = revisionId
                }
                ArticlePublications.insert {
                    it[ArticlePublications.articleId] = article.id
                    it[ArticlePublications.requestId] = Uuid.random()
                    it[ArticlePublications.revisionId] = revisionId
                    it[ArticlePublications.expectedRevisionId] = null
                    it[ArticlePublications.publishedAt] = now
                }
                ArticleDraftMigrationCandidates.insert {
                    it[ArticleDraftMigrationCandidates.articleId] = article.id
                    it[ArticleDraftMigrationCandidates.sourceStatus] = "PUBLISHED"
                    it[ArticleDraftMigrationCandidates.legacyRest] = PublishedArticle(article.title, sampleDoc, null, null)
                }
                ArticleSpaceFeed.insert {
                    it[ArticleSpaceFeed.spaceId] = book.id
                    it[ArticleSpaceFeed.articleId] = article.id
                    it[ArticleSpaceFeed.entryId] = chapter.id
                    it[ArticleSpaceFeed.revisionId] = checkNotNull(article.publishedRevisionId)
                    it[ArticleSpaceFeed.label] = chapter.label
                    it[ArticleSpaceFeed.announcedAt] = now
                    it[ArticleSpaceFeed.tags] = emptyList()
                }
            }
            try {
                transaction(TestDb.database) { exec("DROP TABLE yjs_documents CASCADE") }
                assertFailsWith<Exception> { trashService.permanentlyDelete(alice, article.id) }
                dbQuery {
                    assertTrue(Articles.selectAll().where { Articles.id eq article.id }.any())
                    assertEquals(1, ArticleSpaceFeed.selectAll().where { ArticleSpaceFeed.articleId eq article.id }.count())
                    assertEquals(
                        1,
                        ArticleSpaceDetachedEntries.selectAll().where { ArticleSpaceDetachedEntries.articleId eq article.id }.count(),
                    )
                    assertEquals(1, ArticleBranches.selectAll().where { ArticleBranches.articleId eq article.id }.count())
                    assertEquals(1, ArticlePublications.selectAll().where { ArticlePublications.articleId eq article.id }.count())
                    assertEquals(2, ArticleRevisions.selectAll().where { ArticleRevisions.articleId eq article.id }.count())
                    assertEquals(1, ArticleDraftRooms.selectAll().where { ArticleDraftRooms.articleId eq article.id }.count())
                    assertEquals(
                        1,
                        ArticleDraftMigrationCandidates
                            .selectAll()
                            .where {
                                ArticleDraftMigrationCandidates.articleId eq
                                    article.id
                            }.count(),
                    )
                }
                val workspace = spaces.workspace(book.id, alice)
                assertTrue(workspace.draft!!.entries.none { it.articleId == article.id })
            } finally {
                transaction(TestDb.database) { SchemaUtils.create(YjsDocuments) }
            }
        }
}
