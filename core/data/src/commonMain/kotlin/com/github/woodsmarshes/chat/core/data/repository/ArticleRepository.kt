package com.github.woodsmarshes.chat.core.data.repository

import androidx.paging.PagingData
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

interface ArticleRepository {
    //    val invalidationEvents: Flow<Unit>

    suspend fun getArticle(
        getMyArticle: Boolean,
        articleId: Uuid,
    ): Flow<Result<Article?, ArticleError>>

    fun getArticles(
        getMyArticle: Boolean,
        limit: Int = 20,
        authorId: Uuid? = null,
    ): Flow<PagingData<ArticleListUiModel>>

    suspend fun publish(
        id: Uuid,
        request: PublishArticleRevisionRequest,
    ): Result<Unit, ArticleError>

    suspend fun refreshAuthorArticle(id: Uuid): Result<Unit, ArticleError>

    suspend fun createBlankArticle(): Result<Article, ArticleError>

    suspend fun deleteArticle(id: Uuid): Result<Unit, ArticleError>
}
