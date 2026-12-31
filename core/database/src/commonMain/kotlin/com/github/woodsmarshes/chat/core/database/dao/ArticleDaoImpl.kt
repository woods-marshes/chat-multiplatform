package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.paging3.QueryPagingSource
import com.github.woodsmarshes.chat.core.database.dao.write.deleteArticlesByIdIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.deleteSoftDeletedArticlesIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.restoreArticleIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.softDeleteArticleIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.upsertArticleIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.upsertArticlesIfChanged
import com.github.woodsmarshes.chat.core.database.di.BoundDatabaseElement
import com.github.woodsmarshes.chat.core.database.session.DatabaseSessionGate
import com.github.woodsmarshes.chat.core.database.session.DirectDatabaseSessionGate
import com.github.woodsmarshes.chat.core.database.session.SessionBoundPagingSource
import io.github.woodsmarshes.chat.db.Article
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.KeyedArticlesWithAuthor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleDaoImpl(
    private val dbProvider: () -> ChatDatabase,
    private val ioContext: CoroutineContext,
    private val sessionGate: DatabaseSessionGate = DirectDatabaseSessionGate(dbProvider),
) : ArticleDao {
    private suspend fun writeQueries() =
        (currentCoroutineContext()[BoundDatabaseElement]?.database ?: dbProvider())
            .also {
                currentCoroutineContext().ensureActive()
            }.articleQueries

    fun pinForPaging(): ArticleDaoImpl {
        val db = dbProvider()
        return ArticleDaoImpl(
            { db },
            ioContext,
            com.github.woodsmarshes.chat.core.database.session
                .PinnedDatabaseSessionGate(db, sessionGate),
        )
    }

    override suspend fun upsert(article: Article) {
        writeQueries().upsertArticleIfChanged(article)
    }

    override suspend fun upsertAll(articles: List<Article>) {
        writeQueries().upsertArticlesIfChanged(articles)
    }

    override fun pagingSource(
        pageSize: Long,
        isAuthorCopy: Boolean,
        authorId: Uuid?,
    ): PagingSource<Uuid, KeyedArticlesWithAuthor> =
        SessionBoundPagingSource(sessionGate, sessionGate.boundDatabase, sessionGate.currentGeneration) { db ->
            val queries = db.articleQueries
            QueryPagingSource(
                transacter = queries,
                context = ioContext,
                pageBoundariesProvider = { anchorId, limit ->
                    queries.articleBoundaries(
                        limit = limit,
                        referenceId = anchorId,
                        authorId = authorId,
                        isAuthorCopy = if (isAuthorCopy) 1L else 0L,
                    )
                },
                queryProvider = { beginInclusive, endExclusive ->
                    queries.keyedArticlesWithAuthor(
                        beginInclusive = beginInclusive,
                        endExclusive = endExclusive,
                        authorId = authorId,
                        isAuthorCopy = if (isAuthorCopy) 1L else 0L,
                    )
                },
            )
        }

    override suspend fun softDelete(
        id: Uuid,
        deletedAt: Instant,
    ) {
        writeQueries().softDeleteArticleIfChanged(id, deletedAt)
    }

    override suspend fun restoreArticle(id: Uuid) {
        writeQueries().restoreArticleIfChanged(id)
    }

    override suspend fun deleteArticle(id: Uuid) {
        writeQueries().deleteArticlesByIdIfChanged(id)
    }

    override suspend fun deleteSoftDeletedArticles() {
        writeQueries().deleteSoftDeletedArticlesIfChanged()
    }
}
