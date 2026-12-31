package com.github.woodsmarshes.chat.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.coroutineBinding
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.model.toArticleListUiModel
import com.github.woodsmarshes.chat.core.data.model.toDBArticle
import com.github.woodsmarshes.chat.core.data.paging.ArticleMediatorFactory
import com.github.woodsmarshes.chat.core.database.dao.ArticleDao
import com.github.woodsmarshes.chat.core.database.di.DatabaseHolder
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleApi
import com.github.woodsmarshes.chat.core.network.api.rest.isRetryableArticleRead
import com.github.woodsmarshes.chat.core.network.ktor.bindApi
import com.github.woodsmarshes.chat.core.network.ktor.toDomainError
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.uuid.Uuid

class OfflineFirstArticleRepositoryImpl(
    private val articleApi: ArticleApi,
    private val articleDao: ArticleDao,
    private val databaseHolder: DatabaseHolder,
    private val mediatorFactory: ArticleMediatorFactory,
) : ArticleRepository {
    private suspend fun <T> sessionOperation(block: suspend () -> Result<T, ArticleError>): Result<T, ArticleError> =
        databaseHolder.sessionGate.executeResult(
            onStopped = { ArticleError.PermissionDenied },
            onFailure = { ArticleError.Unknown(it.message) },
            block,
        )

    private fun <T> sessionFlow(factory: suspend () -> Flow<T>): Flow<T> = databaseHolder.sessionGate.observeSession(factory)

    private suspend fun <T> trashCall(block: suspend () -> T): Result<T, ArticleError> =
        try {
            Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Err(e.toTrashError())
        }

    private fun Throwable.toTrashError(): ArticleError =
        when {
            this is ResponseException -> {
                val status = response.status.value
                when {
                    status == 410 -> ArticleError.TrashExpired
                    status == 401 || status == 403 -> ArticleError.PermissionDenied
                    status == 404 -> ArticleError.NotFound
                    isRetryableArticleRead(status) -> ArticleError.Unknown("Article request unavailable")
                    else -> ArticleError.OperationFailed
                }
            }

            else -> {
                ArticleError.Unknown("Article request unavailable")
            }
        }

    private val log = KotlinLogging.logger {}

    override suspend fun getArticle(
        getMyArticle: Boolean,
        articleId: Uuid,
    ): Flow<Result<Article?, ArticleError>> =
        sessionFlow {
            flow {
                try {
                    // A draft and its public snapshot share the same article ID.
                    val article = if (getMyArticle) articleApi.getMyArticle(articleId) else articleApi.getArticle(articleId)
                    emit(Ok(article))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ResponseException) {
                    val status = e.response.status.value
                    val error =
                        when {
                            isRetryableArticleRead(status) -> ArticleError.Unknown("Article request unavailable")
                            status == 401 || status == 403 -> ArticleError.PermissionDenied
                            status == 404 -> ArticleError.NotFound
                            else -> ArticleError.OperationFailed
                        }
                    emit(Err(error))
                } catch (_: Exception) {
                    emit(Err(ArticleError.Unknown("Article request unavailable")))
                }
            }
        }

    @OptIn(ExperimentalPagingApi::class)
    override fun getArticles(
        getMyArticle: Boolean,
        limit: Int,
        authorId: Uuid?,
    ): Flow<PagingData<ArticleListUiModel>> {
        val pagingDao = (articleDao as? com.github.woodsmarshes.chat.core.database.dao.ArticleDaoImpl)?.pinForPaging() ?: articleDao
        return Pager(
            config =
                PagingConfig(
                    pageSize = limit,
                    enablePlaceholders = false,
                ),
            remoteMediator = mediatorFactory.create(getMyArticle, authorId),
            pagingSourceFactory = {
                pagingDao.pagingSource(
                    pageSize = limit.toLong(),
                    authorId = authorId,
                    isAuthorCopy = getMyArticle,
                )
            },
        ).flow.map { pagingData ->
            pagingData.map { it.toArticleListUiModel() }
        }
    }

    override suspend fun publish(
        id: Uuid,
        request: PublishArticleRevisionRequest,
    ): Result<Unit, ArticleError> =
        sessionOperation {
            coroutineBinding {
                try {
                    articleApi.publish(id, request)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ResponseException) {
                    if (e.response.status.value == 409) Err(ArticleError.RevisionConflict).bind()
                    e.toDomainError<ArticleError>(ArticleError::Unknown).bind()
                }
                // The receipt is authoritative; a failed cache refresh is not a failed publication.
                try {
                    articleDao.upsertAll(listOf(articleApi.getArticle(id).toDBArticle(isAuthorCopy = false)))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.warn(e) { "Unable to refresh the published article $id" }
                }
            }
        }

    override suspend fun refreshAuthorArticle(id: Uuid): Result<Unit, ArticleError> =
        sessionOperation {
            coroutineBinding {
                val article = bindApi(ArticleError::Unknown) { articleApi.getMyArticle(id) }
                articleDao.upsertAll(listOf(article.toDBArticle(isAuthorCopy = true)))
            }
        }

    override suspend fun createBlankArticle(): Result<Article, ArticleError> =
        sessionOperation {
            coroutineBinding {
                bindApi(ArticleError::Unknown) {
                    articleApi.createBlank()
                }.also {
                    articleDao.upsertAll(listOf(it.toDBArticle(isAuthorCopy = true)))
                }
            }
        }

    override suspend fun deleteArticle(id: Uuid): Result<Unit, ArticleError> =
        sessionOperation {
            coroutineBinding {
                try {
                    articleApi.deleteArticle(id)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    // A missing remote article is already deleted; purge the stale cache row.
                    val alreadyGone = error is ResponseException && error.response.status.value == 404
                    if (!alreadyGone) {
                        error.toDomainError<ArticleError>(ArticleError::Unknown).bind()
                    }
                }
                articleDao.softDelete(
                    id = id,
                    deletedAt = Clock.System.now(),
                )
            }
        }

    override suspend fun listTrash(
        beforeDeletedAt: String?,
        beforeId: Uuid?,
        limit: Int,
    ): Result<ArticleTrashPage, ArticleError> =
        sessionOperation {
            // Trash is online-only; local tombstones must never masquerade as a trash listing.
            trashCall { articleApi.listTrash(beforeDeletedAt, beforeId, limit) }
        }

    override suspend fun restoreArticle(id: Uuid): Result<Article, ArticleError> =
        sessionOperation {
            coroutineBinding {
                val restored = trashCall { articleApi.restoreArticle(id) }.bind()
                // upsertArticle skips soft-deleted rows, so clear the tombstone first.
                articleDao.restoreArticle(id)
                articleDao.upsertAll(listOf(restored.toDBArticle(isAuthorCopy = true)))
                restored
            }
        }

    override suspend fun permanentlyDeleteArticle(id: Uuid): Result<Unit, ArticleError> =
        sessionOperation {
            coroutineBinding {
                val failure = trashCall { articleApi.permanentlyDeleteArticle(id) }.getError()
                // A missing trash entry is already permanently gone; purge the stale cache row.
                if (failure != null && failure != ArticleError.NotFound) {
                    Err(failure).bind()
                }
                articleDao.deleteArticle(id)
            }
        }

    override suspend fun emptyTrash(): Result<ArticleTrashPurgeResult, ArticleError> =
        sessionOperation {
            coroutineBinding {
                val result = trashCall { articleApi.emptyTrash() }.bind()
                articleDao.deleteSoftDeletedArticles()
                result
            }
        }
}
