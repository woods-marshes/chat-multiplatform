package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import io.github.woodsmarshes.chat.db.Article
import io.github.woodsmarshes.chat.db.KeyedArticlesWithAuthor
import kotlin.time.Instant
import kotlin.uuid.Uuid

interface ArticleDao {
    suspend fun upsert(article: Article)

    suspend fun upsertAll(articles: List<Article>)

    fun pagingSource(
        pageSize: Long,
        isAuthorCopy: Boolean,
        authorId: Uuid? = null,
    ): PagingSource<Uuid, KeyedArticlesWithAuthor>

    suspend fun softDelete(
        id: Uuid,
        deletedAt: Instant,
    )
}
