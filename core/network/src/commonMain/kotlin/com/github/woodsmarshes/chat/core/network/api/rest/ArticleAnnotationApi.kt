package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleShareConversation
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.request.setBody
import kotlin.uuid.Uuid

class ArticleAnnotationApi(
    private val client: HttpClient,
) {
    suspend fun list(
        target: AnnotationTarget,
        before: Uuid? = null,
    ): AnnotationView = client.get(target.resource(before)).body()

    suspend fun replies(
        target: AnnotationTarget,
        id: Uuid,
        cursor: Uuid,
    ): AnnotationReplies = client.get(V1.Annotations.Replies(target.resource(), id, cursor)).body()

    suspend fun bookmarks(): List<ArticleBookmark> = client.get(V1.ArticleBookmarks()).body()

    suspend fun conversations(): List<ArticleShareConversation> = client.get(V1.ArticleShareConversations()).body()

    suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ): AnnotationView = client.post(target.resource()) { setBody(command) }.body()
}

private fun AnnotationTarget.resource(before: Uuid? = null) =
    V1.Annotations(
        articleId = articleId,
        revisionId = revisionId,
        spaceId = spaceId,
        entryId = entryId,
        releaseId = releaseId,
        review = review,
        before = before,
    )
