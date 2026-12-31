package com.github.woodsmarshes.chat.core.data.repository

import androidx.paging.PagingSource
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.data.paging.ArticleMediatorFactory
import com.github.woodsmarshes.chat.core.database.dao.ArticleDaoImpl
import com.github.woodsmarshes.chat.core.database.dao.UserDaoImpl
import com.github.woodsmarshes.chat.core.database.di.DatabaseHolder
import com.github.woodsmarshes.chat.core.database.di.createDatabase
import com.github.woodsmarshes.chat.core.database.session.ManagedDatabaseSessionGate
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleApi
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.UserEntity
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.github.woodsmarshes.chat.db.Article as DbArticle

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleTrashRepositoryTest {
    private val authorId = Uuid.parse("00000000-0000-0000-0000-0000000000a1")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)
    private val content = JsonObject(emptyMap())

    @Test
    fun listTrashReturnsNetworkPageWithoutTouchingLocalCache() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            val cursorId = Uuid.parse("00000000-0000-0000-0000-000000000009")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            fixture.dao.softDelete(id, now)
            val page = trashPage(id, nextBeforeDeletedAt = now - 1.days, nextBeforeId = cursorId)
            coEvery { fixture.api.listTrash("1700000000000", cursorId, 25) } returns page

            val result = fixture.repository.listTrash(beforeDeletedAt = "1700000000000", beforeId = cursorId, limit = 25)

            assertEquals(page, result.get())
            assertEquals(2, fixture.rows(id).size)
            assertTrue(fixture.rows(id).all { it.deleted_at != null })
            assertEquals(emptyList(), fixture.authorTitles())
            assertEquals(emptyList(), fixture.publicTitles())
        }

    @Test
    fun listTrashMapsGoneAndNotFound() =
        withFixture { fixture ->
            var failure: Throwable = clientError(HttpStatusCode.Gone)
            coEvery { fixture.api.listTrash(null, null, 50) } answers { throw failure }

            assertEquals(ArticleError.TrashExpired, fixture.repository.listTrash().getError())

            failure = clientError(HttpStatusCode.NotFound)
            assertEquals(ArticleError.NotFound, fixture.repository.listTrash().getError())

            failure = clientError(HttpStatusCode.Forbidden)
            assertEquals(ArticleError.PermissionDenied, fixture.repository.listTrash().getError())

            failure = clientError(HttpStatusCode.InternalServerError)
            assertIs<ArticleError.Unknown>(fixture.repository.listTrash().getError())

            failure = clientError(HttpStatusCode.BadRequest)
            assertEquals(ArticleError.OperationFailed, fixture.repository.listTrash().getError())
        }

    @Test
    fun listTrashNetworkFailureDoesNotFallBackToLocalTombstones() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            fixture.dao.softDelete(id, now)
            coEvery { fixture.api.listTrash(null, null, 50) } throws IllegalStateException("offline")

            val result = fixture.repository.listTrash()

            assertIs<ArticleError.Unknown>(result.getError())
            assertEquals(2, fixture.rows(id).size)
            assertTrue(fixture.rows(id).all { it.deleted_at != null })
        }

    @Test
    fun restoreArticleClearsTombstoneAndRestoresBothPagingViews() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            val otherId = Uuid.parse("00000000-0000-0000-0000-000000000002")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            fixture.seedBothCopies(otherId, authorTitle = "Other draft", publicTitle = "Other feed")
            coEvery { fixture.api.deleteArticle(id) } returns Unit
            coEvery { fixture.api.deleteArticle(otherId) } returns Unit
            assertNull(fixture.repository.deleteArticle(id).getError())
            assertNull(fixture.repository.deleteArticle(otherId).getError())
            assertEquals(emptyList(), fixture.authorTitles())
            assertEquals(emptyList(), fixture.publicTitles())
            val restored = domainArticle(id, title = "Restored draft", updatedAt = now + 1.seconds)
            coEvery { fixture.api.restoreArticle(id) } returns restored

            val result = fixture.repository.restoreArticle(id)

            assertEquals(restored, result.get())
            assertEquals(listOf("Restored draft"), fixture.authorTitles())
            assertEquals(listOf("Published snapshot"), fixture.publicTitles())
            assertTrue(fixture.rows(id).all { it.deleted_at == null })
            assertTrue(fixture.rows(otherId).all { it.deleted_at != null })
        }

    @Test
    fun restoreArticleMapsExpiredAndNotFoundWithoutClearingLocalTombstone() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            coEvery { fixture.api.deleteArticle(id) } returns Unit
            assertNull(fixture.repository.deleteArticle(id).getError())
            var failure: Throwable = clientError(HttpStatusCode.Gone)
            coEvery { fixture.api.restoreArticle(id) } answers { throw failure }

            assertEquals(ArticleError.TrashExpired, fixture.repository.restoreArticle(id).getError())

            failure = clientError(HttpStatusCode.NotFound)
            assertEquals(ArticleError.NotFound, fixture.repository.restoreArticle(id).getError())
            assertTrue(fixture.rows(id).all { it.deleted_at != null })
            assertEquals(emptyList(), fixture.authorTitles())
            assertEquals(emptyList(), fixture.publicTitles())
        }

    @Test
    fun permanentlyDeleteRemovesBothCopiesAndTreatsNotFoundAsIdempotentSuccess() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            val missingId = Uuid.parse("00000000-0000-0000-0000-000000000002")
            val liveId = Uuid.parse("00000000-0000-0000-0000-000000000003")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            fixture.seedBothCopies(missingId, authorTitle = "Missing draft", publicTitle = "Missing feed")
            fixture.seedBothCopies(liveId, authorTitle = "Live draft", publicTitle = "Live feed")
            coEvery { fixture.api.deleteArticle(id) } returns Unit
            coEvery { fixture.api.deleteArticle(missingId) } returns Unit
            assertNull(fixture.repository.deleteArticle(id).getError())
            assertNull(fixture.repository.deleteArticle(missingId).getError())

            coEvery { fixture.api.permanentlyDeleteArticle(id) } returns Unit
            assertNull(fixture.repository.permanentlyDeleteArticle(id).getError())
            assertTrue(fixture.rows(id).isEmpty())
            assertEquals(2, fixture.rows(missingId).size)

            coEvery { fixture.api.permanentlyDeleteArticle(missingId) } throws clientError(HttpStatusCode.NotFound)
            assertNull(fixture.repository.permanentlyDeleteArticle(missingId).getError())
            assertTrue(fixture.rows(missingId).isEmpty())
            // Repeated permanent delete of an absent entry stays idempotent.
            assertNull(fixture.repository.permanentlyDeleteArticle(missingId).getError())
            assertEquals(listOf("Live draft"), fixture.authorTitles())
            assertEquals(listOf("Live feed"), fixture.publicTitles())
        }

    @Test
    fun permanentlyDeleteFailureKeepsLocalRows() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            coEvery { fixture.api.deleteArticle(id) } returns Unit
            assertNull(fixture.repository.deleteArticle(id).getError())
            coEvery { fixture.api.permanentlyDeleteArticle(id) } throws IllegalStateException("offline")

            val result = fixture.repository.permanentlyDeleteArticle(id)

            assertIs<ArticleError.Unknown>(result.getError())
            assertEquals(2, fixture.rows(id).size)
            assertTrue(fixture.rows(id).all { it.deleted_at != null })
        }

    @Test
    fun emptyTrashCleansTombstonesButKeepsLiveArticles() =
        withFixture { fixture ->
            val liveId = Uuid.parse("00000000-0000-0000-0000-000000000001")
            val deletedId = Uuid.parse("00000000-0000-0000-0000-000000000002")
            fixture.seedBothCopies(liveId, authorTitle = "Live draft", publicTitle = "Live feed")
            fixture.seedBothCopies(deletedId, authorTitle = "Deleted draft", publicTitle = "Deleted feed")
            coEvery { fixture.api.deleteArticle(deletedId) } returns Unit
            assertNull(fixture.repository.deleteArticle(deletedId).getError())
            val purge = ArticleTrashPurgeResult(purgedCount = 1)
            coEvery { fixture.api.emptyTrash() } returns purge

            val result = fixture.repository.emptyTrash()

            assertEquals(purge, result.get())
            assertEquals(listOf("Live draft"), fixture.authorTitles())
            assertEquals(listOf("Live feed"), fixture.publicTitles())
            assertTrue(fixture.rows(deletedId).isEmpty())
            assertEquals(2, fixture.rows(liveId).size)
        }

    @Test
    fun emptyTrashFailureKeepsLocalTombstones() =
        withFixture { fixture ->
            val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
            fixture.seedBothCopies(id, authorTitle = "Draft copy", publicTitle = "Published snapshot")
            coEvery { fixture.api.deleteArticle(id) } returns Unit
            assertNull(fixture.repository.deleteArticle(id).getError())
            coEvery { fixture.api.emptyTrash() } throws IllegalStateException("offline")

            val result = fixture.repository.emptyTrash()

            assertIs<ArticleError.Unknown>(result.getError())
            assertEquals(2, fixture.rows(id).size)
            assertTrue(fixture.rows(id).all { it.deleted_at != null })
        }

    private inner class Fixture(
        val db: ChatDatabase,
        val dao: ArticleDaoImpl,
        val api: ArticleApi,
        val repository: OfflineFirstArticleRepositoryImpl,
        private val authorId: Uuid,
        private val now: Instant,
    ) {
        suspend fun rows(id: Uuid): List<DbArticle> = db.articleQueries.getArticlesByIds(listOf(id)).executeAsList()

        suspend fun authorTitles(): List<String> = dao.pagingSource(pageSize = 10, isAuthorCopy = true).loadRefresh().map { it.title }

        suspend fun publicTitles(): List<String> = dao.pagingSource(pageSize = 10, isAuthorCopy = false).loadRefresh().map { it.title }

        suspend fun seedBothCopies(
            id: Uuid,
            authorTitle: String,
            publicTitle: String,
        ) {
            db.articleQueries.upsertArticle(
                dbArticle(
                    id = id,
                    authorCopy = true,
                    title = authorTitle,
                    status = ArticleStatus.DRAFT,
                    authorId = authorId,
                    now = now,
                ),
            )
            db.articleQueries.upsertArticle(
                dbArticle(
                    id = id,
                    authorCopy = false,
                    title = publicTitle,
                    status = ArticleStatus.PUBLISHED,
                    authorId = authorId,
                    now = now,
                ),
            )
        }
    }

    private fun withFixture(block: suspend (Fixture) -> Unit) =
        runTest {
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
                val db =
                    createDatabase { schema ->
                        schema.create(driver).await()
                        driver
                    }
                val dispatcher = StandardTestDispatcher(testScheduler)
                val gate = ManagedDatabaseSessionGate(dispatcher, { db }, { 1L })
                val holder = mockk<DatabaseHolder> { every { sessionGate } returns gate }
                val api = mockk<ArticleApi>()
                val dao = ArticleDaoImpl({ db }, dispatcher, gate)
                val users = UserDaoImpl({ db }, dispatcher, gate)
                db.usersQueries.upsertUser(
                    UserEntity(
                        id = authorId,
                        username = "author",
                        email = null,
                        display_name = null,
                        avatar = null,
                        bio = null,
                        created_at = now,
                        updated_at = now,
                        deleted_at = null,
                        role = UserRole.MEMBER,
                    ),
                )
                val repository =
                    OfflineFirstArticleRepositoryImpl(
                        articleApi = api,
                        articleDao = dao,
                        databaseHolder = holder,
                        mediatorFactory = mockk<ArticleMediatorFactory>(relaxed = true),
                    )
                val fixture = Fixture(db, dao, api, repository, authorId, now)
                gate.start()
                try {
                    block(fixture)
                } finally {
                    gate.stop()
                }
            }
        }

    private suspend fun <T : Any> PagingSource<Uuid, T>.loadRefresh(): List<T> {
        val result =
            load(
                PagingSource.LoadParams.Refresh(
                    key = null,
                    loadSize = 10,
                    placeholdersEnabled = false,
                ),
            )
        return (result as PagingSource.LoadResult.Page).data
    }

    private fun dbArticle(
        id: Uuid,
        authorCopy: Boolean,
        title: String,
        status: ArticleStatus,
        authorId: Uuid,
        now: Instant,
    ): DbArticle =
        DbArticle(
            id = id,
            is_author_copy = if (authorCopy) 1L else 0L,
            title = title,
            content = null,
            author_id = authorId,
            status = status,
            excerpt = null,
            created_at = now,
            updated_at = now,
            published_at = if (status == ArticleStatus.PUBLISHED) now else null,
            cover_image = null,
            deleted_at = null,
            slug = null,
            stats = null,
        )

    private fun domainArticle(
        id: Uuid,
        title: String,
        updatedAt: Instant,
        status: ArticleStatus = ArticleStatus.DRAFT,
    ): Article =
        Article(
            id = id,
            title = title,
            content = content,
            author = SimpleUser(authorId, "author", null, null, now, now, null, UserRole.MEMBER),
            status = status,
            createdAt = now,
            updatedAt = updatedAt,
            publishedAt = if (status == ArticleStatus.PUBLISHED) now else null,
        )

    private fun trashPage(
        id: Uuid,
        nextBeforeDeletedAt: Instant?,
        nextBeforeId: Uuid?,
    ): ArticleTrashPage =
        ArticleTrashPage(
            items =
                listOf(
                    ArticleTrashItem(
                        id = id,
                        title = "Deleted article",
                        excerpt = "Excerpt",
                        coverImage = null,
                        status = ArticleStatus.PUBLISHED,
                        deletedAt = now,
                        expiresAt = now + 30.days,
                        remainingDays = 30,
                    ),
                ),
            nextBeforeDeletedAt = nextBeforeDeletedAt,
            nextBeforeId = nextBeforeId,
        )

    private fun clientError(code: HttpStatusCode): ClientRequestException {
        val response = mockk<HttpResponse>(relaxed = true)
        every { response.status } returns code
        return ClientRequestException(response, code.description)
    }
}
