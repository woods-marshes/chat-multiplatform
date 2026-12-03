package com.github.woodsmarshes.chat.core.contract.dto.article

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class CreateArticleBranchRequest(
    @ProtoNumber(1) val baseRevisionId: Uuid,
    @ProtoNumber(2) val name: String,
)

@Serializable
data class ArticleBranch(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val roomId: Uuid,
    @ProtoNumber(3) val name: String,
    @ProtoNumber(4) val headRevisionId: Uuid? = null,
)

@Serializable
data class ArticleRevision(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val authorId: Uuid,
    @ProtoNumber(3) val createdAt: Instant,
    @ProtoNumber(4) val title: String,
    @Contextual @ProtoNumber(5) val content: JsonElement,
    @ProtoNumber(6) val parentId: Uuid? = null,
    @ProtoNumber(7) val mergeParentId: Uuid? = null,
)
