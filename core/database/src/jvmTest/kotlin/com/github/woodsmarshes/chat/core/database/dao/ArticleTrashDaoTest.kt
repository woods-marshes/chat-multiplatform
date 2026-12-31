package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.github.woodsmarshes.chat.core.database.di.createDatabase
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.UserRole
import io.github.woodsmarshes.chat.db.Article
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleTrashDaoTest {
    private val authorId = Uuid.parse("00000000-0000-0000-0000-0000000000a1")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    @Test
    fun softDeleteHidesBothCopiesAndRestoreRevealsThemAgain() =
        runBlocking {
            withDao { db, dao ->
                val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
                val deletedOtherId = Uuid.parse("00000000-0000-0000-0000-000000000003")
                db.articleQueries.upsertArticle(article("000000000001", authorCopy = false, title = "Published snapshot"))
                db.articleQueries.upsertArticle(
                    article("000000000001", authorCopy = true, status = ArticleStatus.DRAFT, title = "Draft copy"),
                )
                db.articleQueries.upsertArticle(article("000000000002", authorCopy = false, title = "Other live"))
                db.articleQueries.upsertArticle(
                    article("000000000002", authorCopy = true, status = ArticleStatus.DRAFT, title = "Other draft"),
                )
                db.articleQueries.upsertArticle(
                    article("000000000003", authorCopy = true, status = ArticleStatus.DRAFT, title = "Still deleted"),
                )

                dao.softDelete(id, now)
                dao.softDelete(deletedOtherId, now)
                assertEquals(listOf("Other live"), feedTitles(dao))
                assertEquals(listOf("Other draft"), mineTitles(dao))

                dao.restoreArticle(id)
                assertEquals(listOf("Other live", "Published snapshot"), feedTitles(dao))
                assertEquals(listOf("Other draft", "Draft copy"), mineTitles(dao))
                assertTrue(
                    db.articleQueries
                        .getArticlesByIds(listOf(id))
                        .executeAsList()
                        .all { it.deleted_at == null },
                )
                assertTrue(
                    db.articleQueries
                        .getArticlesByIds(listOf(deletedOtherId))
                        .executeAsList()
                        .all { it.deleted_at != null },
                )

                // Restoring an already-live article is a no-op.
                dao.restoreArticle(id)
                assertEquals(listOf("Other live", "Published snapshot"), feedTitles(dao))
                assertEquals(listOf("Other draft", "Draft copy"), mineTitles(dao))
            }
        }

    @Test
    fun permanentDeleteRemovesBothCopiesWithoutTouchingOtherRows() =
        runBlocking {
            withDao { db, dao ->
                val id = Uuid.parse("00000000-0000-0000-0000-000000000001")
                val survivorId = Uuid.parse("00000000-0000-0000-0000-000000000002")
                db.articleQueries.upsertArticle(article("000000000001", authorCopy = false, title = "Feed target"))
                db.articleQueries.upsertArticle(
                    article("000000000001", authorCopy = true, status = ArticleStatus.DRAFT, title = "Mine target"),
                )
                db.articleQueries.upsertArticle(article("000000000002", authorCopy = false, title = "Feed survivor"))
                db.articleQueries.upsertArticle(
                    article("000000000002", authorCopy = true, status = ArticleStatus.DRAFT, title = "Mine survivor"),
                )
                dao.softDelete(id, now)

                dao.deleteArticle(id)

                assertTrue(
                    db.articleQueries
                        .getArticlesByIds(listOf(id))
                        .executeAsList()
                        .isEmpty(),
                )
                assertEquals(listOf("Feed survivor"), feedTitles(dao))
                assertEquals(listOf("Mine survivor"), mineTitles(dao))
                // Deleting an absent row is a no-op and leaves unrelated rows intact.
                dao.deleteArticle(id)
                assertEquals(
                    2,
                    db.articleQueries
                        .getArticlesByIds(listOf(survivorId))
                        .executeAsList()
                        .size,
                )
            }
        }

    @Test
    fun clearingSoftDeletedRowsRemovesOnlyTombstones() =
        runBlocking {
            withDao { db, dao ->
                val liveId = Uuid.parse("00000000-0000-0000-0000-000000000001")
                val deletedId = Uuid.parse("00000000-0000-0000-0000-000000000002")
                db.articleQueries.upsertArticle(article("000000000001", authorCopy = false, title = "Live feed"))
                db.articleQueries.upsertArticle(
                    article("000000000001", authorCopy = true, status = ArticleStatus.DRAFT, title = "Live draft"),
                )
                db.articleQueries.upsertArticle(article("000000000002", authorCopy = false, title = "Deleted feed"))
                db.articleQueries.upsertArticle(
                    article("000000000002", authorCopy = true, status = ArticleStatus.DRAFT, title = "Deleted draft"),
                )
                dao.softDelete(deletedId, now)

                dao.deleteSoftDeletedArticles()

                assertTrue(
                    db.articleQueries
                        .getArticlesByIds(listOf(deletedId))
                        .executeAsList()
                        .isEmpty(),
                )
                assertEquals(listOf("Live feed"), feedTitles(dao))
                assertEquals(listOf("Live draft"), mineTitles(dao))
                assertEquals(
                    2,
                    db.articleQueries
                        .getArticlesByIds(listOf(liveId))
                        .executeAsList()
                        .size,
                )

                // Cleanup with no tombstones left is a no-op.
                dao.deleteSoftDeletedArticles()
                assertEquals(listOf("Live feed"), feedTitles(dao))
                assertEquals(listOf("Live draft"), mineTitles(dao))
            }
        }

    private suspend fun withDao(block: suspend (ChatDatabase, ArticleDaoImpl) -> Unit) {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
            val database =
                createDatabase { schema ->
                    schema.create(driver).await()
                    driver
                }
            val dao = ArticleDaoImpl(dbProvider = { database }, ioContext = Dispatchers.IO)
            val userDao = UserDaoImpl(dbProvider = { database }, ioContext = Dispatchers.IO)
            userDao.insertUser(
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
            block(database, dao)
        }
    }

    private suspend fun feedTitles(dao: ArticleDaoImpl): List<String> =
        dao.pagingSource(pageSize = 10, isAuthorCopy = false).loadRefresh().map { it.title }

    private suspend fun mineTitles(dao: ArticleDaoImpl): List<String> =
        dao.pagingSource(pageSize = 10, isAuthorCopy = true).loadRefresh().map { it.title }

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

    private fun article(
        idSuffix: String,
        authorCopy: Boolean,
        status: ArticleStatus = ArticleStatus.PUBLISHED,
        title: String = "title-$idSuffix-$authorCopy",
    ): Article =
        Article(
            id = Uuid.parse("00000000-0000-0000-0000-$idSuffix"),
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
}
