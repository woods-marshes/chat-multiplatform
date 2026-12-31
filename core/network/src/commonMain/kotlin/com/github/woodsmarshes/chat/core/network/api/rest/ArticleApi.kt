package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticlePublicationReceipt
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.model.Article
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.delete
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.request.setBody
import kotlin.uuid.Uuid

fun isRetryableArticleRead(status: Int): Boolean = status == 408 || status == 429 || status in 500..599

class ArticleApi(
    private val client: HttpClient,
) {
    suspend fun listArticles(
        beforeId: Uuid? = null,
        limit: Int = 50,
        authorId: Uuid? = null,
    ): List<ArticleListResponse> =
        client
            .get(
                V1.Articles(
                    beforeId = beforeId,
                    limit = limit,
                    authorId = authorId,
                ),
            ).body()

    suspend fun getArticle(id: Uuid): Article = client.get(V1.Articles.Id(id = id)).body()

    suspend fun listMyArticles(
        beforeId: Uuid? = null,
        limit: Int = 50,
    ): List<ArticleListResponse> = client.get(V1.Articles.My(parent = V1.Articles(beforeId = beforeId, limit = limit))).body()

    suspend fun getMyArticle(id: Uuid): Article = client.get(V1.Articles.My.Id(id = id)).body()

    suspend fun publish(
        id: Uuid,
        request: PublishArticleRevisionRequest,
    ): ArticlePublicationReceipt = client.post(V1.Articles.Publish(id = id)) { setBody(request) }.body()

    suspend fun createBlank(): Article = client.post(V1.Articles.CreateBlank()).body()

    suspend fun deleteArticle(id: Uuid) {
        client.delete(V1.Articles.Id(id = id))
    }

    suspend fun listTrash(
        beforeDeletedAt: String? = null,
        beforeId: Uuid? = null,
        limit: Int = 50,
    ): ArticleTrashPage =
        client
            .get(
                V1.Articles.Trash(
                    beforeDeletedAt = beforeDeletedAt,
                    beforeId = beforeId,
                    limit = limit,
                ),
            ).body()

    suspend fun restoreArticle(id: Uuid): Article =
        client
            .post(
                V1.Articles.Trash.Id.Restore(
                    parent = V1.Articles.Trash.Id(id = id),
                ),
            ).body()

    suspend fun permanentlyDeleteArticle(id: Uuid) {
        client.delete(V1.Articles.Trash.Id(id = id))
    }

    suspend fun emptyTrash(): ArticleTrashPurgeResult = client.delete(V1.Articles.Trash()).body()
}
