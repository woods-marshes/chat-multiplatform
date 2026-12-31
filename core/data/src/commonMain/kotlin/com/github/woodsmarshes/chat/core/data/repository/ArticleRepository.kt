package com.github.woodsmarshes.chat.core.data.repository

import androidx.paging.PagingData
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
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

    // Trash operations default to failure so lightweight test fakes keep compiling until they override them.
    suspend fun listTrash(
        beforeDeletedAt: String? = null,
        beforeId: Uuid? = null,
        limit: Int = 50,
    ): Result<ArticleTrashPage, ArticleError> = Err(ArticleError.OperationFailed)

    suspend fun restoreArticle(id: Uuid): Result<Article, ArticleError> = Err(ArticleError.OperationFailed)

    suspend fun permanentlyDeleteArticle(id: Uuid): Result<Unit, ArticleError> = Err(ArticleError.OperationFailed)

    suspend fun emptyTrash(): Result<ArticleTrashPurgeResult, ArticleError> = Err(ArticleError.OperationFailed)
}
