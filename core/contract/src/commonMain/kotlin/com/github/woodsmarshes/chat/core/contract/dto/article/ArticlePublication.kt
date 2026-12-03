package com.github.woodsmarshes.chat.core.contract.dto.article

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class PublishArticleRevisionRequest(
    @ProtoNumber(1) val revisionId: Uuid,
    @ProtoNumber(2) val requestId: Uuid,
    @ProtoNumber(3) val expectedPublishedRevisionId: Uuid? = null,
)

@Serializable
data class ArticlePublicationReceipt(
    @ProtoNumber(1) val revisionId: Uuid,
    @ProtoNumber(2) val publishedAt: Instant,
)
