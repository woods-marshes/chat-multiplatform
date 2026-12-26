package com.github.woodsmarshes.chat.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAuthorDto
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticlePublicationReceipt
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.paging.ArticleRemoteMediator
import com.github.woodsmarshes.chat.core.database.dao.ArticleDaoImpl
import com.github.woodsmarshes.chat.core.database.dao.UserDaoImpl
import com.github.woodsmarshes.chat.core.database.di.DatabaseHolder
import com.github.woodsmarshes.chat.core.database.di.createDatabase
import com.github.woodsmarshes.chat.core.database.session.ManagedDatabaseSessionGate
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleApi
import io.github.woodsmarshes.chat.db.KeyedArticlesWithAuthor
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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalPagingApi::class, ExperimentalCoroutinesApi::class)
class ArticleCacheIsolationTest {
    @Test
    fun savesDraftAndRepublishesWithoutCrossingCacheViews() =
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
                val dispatchers = mockk<AppDispatchers> { every { io } returns dispatcher }
                val api = mockk<ArticleApi>()
                val dao = ArticleDaoImpl({ db }, dispatcher, gate)
                val users = UserDaoImpl({ db }, dispatcher, gate)

                fun mediator(mine: Boolean) = ArticleRemoteMediator(mine, null, api, dao, users, dispatchers, holder)
                val repo = OfflineFirstArticleRepositoryImpl(api, dao, holder) { mine, _ -> mediator(mine) }
                val id = Uuid.random()
                val now = Instant.fromEpochSeconds(1_700_000_000)
                val author = SimpleUser(Uuid.random(), "author", null, null, now, now, null, UserRole.MEMBER)
                val summary =
                    ArticleListResponse(
                        id = id,
                        title = "Published version",
                        author = ArticleAuthorDto(author.id, author.username, createdAt = now, updatedAt = now),
                        status = ArticleStatus.PUBLISHED,
                        createdAt = now,
                        updatedAt = now,
                    )
                coEvery { api.listArticles(null, 10, null) } returns listOf(summary)
                coEvery { api.listMyArticles(null, 10) } returns listOf(summary.copy(title = "Older author version"))
                val draft =
                    Article(
                        id,
                        "New draft",
                        JsonObject(emptyMap()),
                        author,
                        ArticleStatus.DRAFT,
                        createdAt = now,
                        updatedAt =
                            now + 1.seconds,
                    )
                val published = draft.copy(title = "Republished version", status = ArticleStatus.PUBLISHED, updatedAt = now + 2.seconds)
                val publication = PublishArticleRevisionRequest(Uuid.random(), Uuid.random())
                coEvery { api.getMyArticle(id) } returnsMany listOf(draft, published)
                coEvery { api.getArticle(id) } returns published
                coEvery { api.publish(id, publication) } returns ArticlePublicationReceipt(publication.revisionId, now)
                coEvery { api.deleteArticle(id) } returns Unit

                gate.start()
                try {
                    val state = PagingState<Uuid, KeyedArticlesWithAuthor>(emptyList(), null, PagingConfig(10), 0)

                    suspend fun refresh(mine: Boolean) {
                        assertIs<RemoteMediator.MediatorResult.Success>(mediator(mine).load(LoadType.REFRESH, state))
                    }

                    suspend fun titles(mine: Boolean): List<String> {
                        val page =
                            dao
                                .pagingSource(pageSize = 10, isAuthorCopy = mine)
                                .load(PagingSource.LoadParams.Refresh(null, 10, false))
                        return assertIs<PagingSource.LoadResult.Page<Uuid, KeyedArticlesWithAuthor>>(page).data.map { it.title }
                    }
                    refresh(false)
                    refresh(true)
                    assertEquals(listOf("Published version"), titles(false))
                    assertEquals(listOf("Older author version"), titles(true))

                    assertNull(repo.refreshAuthorArticle(id).getError())
                    refresh(false)
                    assertEquals(listOf("Published version"), titles(false))
                    assertEquals(listOf("New draft"), titles(true))

                    assertNull(repo.publish(id, publication).getError())
                    assertNull(repo.refreshAuthorArticle(id).getError())
                    refresh(true)
                    refresh(false)
                    assertEquals(listOf("Republished version"), titles(false))
                    assertEquals(listOf("Republished version"), titles(true))

                    assertNull(repo.deleteArticle(id).getError())
                    refresh(false)
                    assertEquals(emptyList(), titles(false))
                    assertEquals(emptyList(), titles(true))

                    // A stale cache row deleted remotely still clears locally on 404.
                    val notFound = mockk<HttpResponse>(relaxed = true) { every { status } returns HttpStatusCode.NotFound }
                    coEvery { api.deleteArticle(id) } throws ClientRequestException(notFound, "Not Found")
                    assertNull(repo.deleteArticle(id).getError())
                    assertEquals(emptyList(), titles(false))
                    assertEquals(emptyList(), titles(true))
                } finally {
                    gate.stop()
                }
            }
        }
}
