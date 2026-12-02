package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.db.QueryResult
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleDaoPagingTest {
    private val authorId = Uuid.parse("00000000-0000-0000-0000-0000000000a1")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    @Test
    fun bothPagingViewsKeepTheirOwnVersionOfTheSameId() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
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
            database.articleQueries.upsertArticle(article("000000000001", ArticleStatus.PUBLISHED))
            database.articleQueries.upsertArticle(article("000000000001", ArticleStatus.DRAFT).copy(title = "Draft title"))
            database.articleQueries.upsertArticle(article("000000000003", ArticleStatus.PUBLISHED))

            suspend fun feed() = dao.pagingSource(pageSize = 10, isAuthorCopy = false).loadRefresh()

            suspend fun mine() = dao.pagingSource(pageSize = 10, isAuthorCopy = true).loadRefresh()
            assertEquals(listOf("title 000000000003", "title 000000000001"), feed().map { it.title })
            assertEquals(listOf("Draft title"), mine().map { it.title })

            val republished = article("000000000001", ArticleStatus.PUBLISHED).copy(title = "New version", updated_at = now + 1.seconds)
            dao.upsertAll(listOf(republished, republished.copy(is_author_copy = 1)))
            dao.upsertAll(listOf(article("000000000001", ArticleStatus.PUBLISHED)))
            assertEquals(listOf("title 000000000003", "New version"), feed().map { it.title })
            assertEquals(listOf("New version"), mine().map { it.title })

            dao.softDelete(republished.id, now + 2.seconds)
            dao.upsertAll(listOf(republished, republished.copy(is_author_copy = 1)))
            assertEquals(listOf("title 000000000003"), feed().map { it.title })
            assertTrue(mine().isEmpty())
            driver.close()
        }

    @Test
    fun publicPagingCanStillFilterByAuthor() =
        runBlocking {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            val database =
                createDatabase { schema ->
                    schema.create(driver).await()
                    driver
                }
            val dao = ArticleDaoImpl(dbProvider = { database }, ioContext = Dispatchers.IO)
            val userDao = UserDaoImpl(dbProvider = { database }, ioContext = Dispatchers.IO)

            val otherAuthor = Uuid.parse("00000000-0000-0000-0000-0000000000b2")
            for (id in listOf(authorId, otherAuthor)) {
                userDao.insertUser(
                    UserEntity(
                        id = id,
                        username = "user-$id",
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
            }
            database.articleQueries.upsertArticle(article("000000000001", ArticleStatus.PUBLISHED))
            database.articleQueries.upsertArticle(article("000000000002", ArticleStatus.PUBLISHED, otherAuthor))

            val mine =
                dao
                    .pagingSource(pageSize = 10, isAuthorCopy = false, authorId = authorId)
                    .loadRefresh()

            assertEquals(listOf("0001"), mine.map { it.id.toString().takeLast(4) })
            driver.close()
        }

    @Test
    fun migrationKeepsDraftsAndTombstonesButRefetchesAmbiguousPublicRows() =
        runBlocking {
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { driver ->
                val database =
                    createDatabase { schema ->
                        schema.create(driver).await()
                        driver
                    }
                val schema = ChatDatabase.Schema
                assertEquals(8L, schema.version)
                driver.execute(null, "DROP TABLE Article", 0).await()
                schema.migrate(driver, 1, 2).await()
                driver
                    .execute(
                        null,
                        "INSERT INTO UserEntity (id, username, created_at, updated_at, role) VALUES (zeroblob(16), 'legacy', 1, 1, 'MEMBER')",
                        0,
                    ).await()
                driver
                    .execute(
                        null,
                        """
                        INSERT INTO Article (id, title, author_id, status, created_at, updated_at, deleted_at)
                        VALUES (x'00000000000000000000000000000001', 'Known draft', zeroblob(16), 'DRAFT', 1, 1, NULL),
                               (x'00000000000000000000000000000002', 'Ambiguous', zeroblob(16), 'PUBLISHED', 1, 1, NULL),
                               (x'00000000000000000000000000000003', 'Deleted', zeroblob(16), 'PUBLISHED', 1, 1, 2)
                        """.trimIndent(),
                        0,
                    ).await()
                schema.migrate(driver, 7, 8).await()
                val dao = ArticleDaoImpl({ database }, Dispatchers.IO)
                assertEquals(listOf("Known draft"), dao.pagingSource(10, true).loadRefresh().map { it.title })
                assertTrue(dao.pagingSource(10, false).loadRefresh().isEmpty())
                val tombstones =
                    driver
                        .executeQuery(null, "SELECT count(*) FROM Article WHERE deleted_at IS NOT NULL", { cursor ->
                            check(cursor.next().value)
                            QueryResult.Value(cursor.getLong(0))
                        }, 0)
                        .await()
                assertEquals(2L, tombstones)
            }
        }

    private fun article(
        idSuffix: String,
        status: ArticleStatus,
        author: Uuid = authorId,
    ): Article =
        Article(
            id = Uuid.parse("00000000-0000-0000-0000-$idSuffix"),
            is_author_copy = if (status == ArticleStatus.DRAFT) 1L else 0L,
            title = "title $idSuffix",
            content = null,
            author_id = author,
            status = status,
            excerpt = null,
            created_at = now,
            updated_at = now,
            published_at = null,
            cover_image = null,
            deleted_at = null,
            slug = null,
            stats = null,
        )

    private suspend fun <T : Any> androidx.paging.PagingSource<Uuid, T>.loadRefresh(): List<T> {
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
}
