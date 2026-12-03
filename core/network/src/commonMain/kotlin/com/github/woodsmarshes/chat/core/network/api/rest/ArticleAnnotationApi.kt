package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.request.setBody

class ArticleAnnotationApi(
    private val client: HttpClient,
) {
    suspend fun list(target: AnnotationTarget): AnnotationView = client.get(target.resource()).body()

    suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ): AnnotationView = client.post(target.resource()) { setBody(command) }.body()
}

private fun AnnotationTarget.resource() =
    V1.Annotations(
        articleId = articleId,
        revisionId = revisionId,
        spaceId = spaceId,
        entryId = entryId,
        releaseId = releaseId,
        review = review,
    )
