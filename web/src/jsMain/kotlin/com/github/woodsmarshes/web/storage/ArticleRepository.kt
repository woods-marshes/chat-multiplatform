package com.github.woodsmarshes.web.storage

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleApi
import com.github.woodsmarshes.web.koinInject
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import kotlin.uuid.Uuid

/**
 * Article data access layer. Delegates to the Ktor-based API client.
 * Request failures are propagated so pages can distinguish an error from an empty result;
 * only a missing (or forbidden) article is mapped to null.
 */
object ArticleRepository {
    suspend fun listAll(
        beforeId: Uuid? = null,
        limit: Int = 20,
    ): List<ArticleListResponse> =
        koinInject<ArticleApi>().listArticles(
            beforeId = beforeId,
            limit = limit,
        )

    /** Lists articles of the signed-in user (relies on the JWT carried by the client). */
    suspend fun listMy(
        beforeId: Uuid? = null,
        limit: Int = 20,
    ): List<ArticleListResponse> =
        koinInject<ArticleApi>().listMyArticles(
            beforeId = beforeId,
            limit = limit,
        )

    /** Lists articles by [authorId]. */
    suspend fun listByAuthor(
        authorId: Uuid,
        beforeId: Uuid? = null,
        limit: Int = 20,
    ): List<ArticleListResponse> =
        koinInject<ArticleApi>().listArticles(
            authorId = authorId,
            beforeId = beforeId,
            limit = limit,
        )

    /** Returns the article, or null when the server reports it missing. */
    suspend fun getById(id: Uuid): Article? =
        try {
            koinInject<ArticleApi>().getArticle(id)
        } catch (e: ResponseException) {
            if (e.isMissing()) null else throw e
        }

    /** Returns the signed-in user's own article, or null when it is missing or not theirs. */
    suspend fun getMy(id: Uuid): Article? =
        try {
            koinInject<ArticleApi>().getMyArticle(id)
        } catch (e: ResponseException) {
            if (e.isMissing()) null else throw e
        }

    suspend fun createBlank(): Article = koinInject<ArticleApi>().createBlank()

    suspend fun delete(id: Uuid) {
        koinInject<ArticleApi>().deleteArticle(id)
    }

    /** Lists the signed-in user's trashed articles, newest deletion first. */
    suspend fun listTrash(
        beforeDeletedAt: String? = null,
        beforeId: Uuid? = null,
        limit: Int = 20,
    ): ArticleTrashPage =
        koinInject<ArticleApi>().listTrash(
            beforeDeletedAt = beforeDeletedAt,
            beforeId = beforeId,
            limit = limit,
        )

    suspend fun restore(id: Uuid): Article = koinInject<ArticleApi>().restoreArticle(id)

    suspend fun permanentlyDelete(id: Uuid) {
        koinInject<ArticleApi>().permanentlyDeleteArticle(id)
    }

    suspend fun emptyTrash(): ArticleTrashPurgeResult = koinInject<ArticleApi>().emptyTrash()
}

private fun ResponseException.isMissing(): Boolean =
    response.status == HttpStatusCode.NotFound || response.status == HttpStatusCode.Forbidden
