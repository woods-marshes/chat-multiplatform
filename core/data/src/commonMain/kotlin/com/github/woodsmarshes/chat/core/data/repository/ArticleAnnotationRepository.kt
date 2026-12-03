package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleAnnotationApi

interface ArticleAnnotationRepository {
    suspend fun list(target: AnnotationTarget): AnnotationView

    suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ): AnnotationView
}

class NetworkArticleAnnotationRepository(
    private val api: ArticleAnnotationApi,
) : ArticleAnnotationRepository {
    override suspend fun list(target: AnnotationTarget) = api.list(target)

    override suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ) = api.apply(target, command)
}
