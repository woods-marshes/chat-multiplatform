package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleShareConversation
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleAnnotationApi
import kotlin.uuid.Uuid

interface ArticleAnnotationRepository {
    suspend fun replies(
        target: AnnotationTarget,
        id: Uuid,
        cursor: Uuid,
    ): AnnotationReplies

    suspend fun bookmarks(): List<ArticleBookmark>

    suspend fun conversations(): List<ArticleShareConversation>

    suspend fun list(
        target: AnnotationTarget,
        before: Uuid? = null,
    ): AnnotationView

    suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ): AnnotationView
}

class NetworkArticleAnnotationRepository(
    private val api: ArticleAnnotationApi,
) : ArticleAnnotationRepository {
    override suspend fun list(
        target: AnnotationTarget,
        before: Uuid?,
    ) = api.list(target, before)

    override suspend fun replies(
        target: AnnotationTarget,
        id: Uuid,
        cursor: Uuid,
    ) = api.replies(target, id, cursor)

    override suspend fun bookmarks() = api.bookmarks()

    override suspend fun conversations() = api.conversations()

    override suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ) = api.apply(target, command)
}
