package com.github.woodsmarshes.chat.core.contract.dto.article

import com.github.woodsmarshes.chat.core.model.ArticleStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable
data class ArticleTrashItem(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val excerpt: String? = null,
    @ProtoNumber(4) val coverImage: String? = null,
    @ProtoNumber(5) val status: ArticleStatus,
    @ProtoNumber(6) val deletedAt: Instant,
    @ProtoNumber(7) val expiresAt: Instant,
    @ProtoNumber(8) val remainingDays: Int,
)

@Serializable
data class ArticleTrashPage(
    @ProtoNumber(1) val items: List<ArticleTrashItem>,
    @ProtoNumber(2) val nextBeforeDeletedAt: Instant? = null,
    @ProtoNumber(3) val nextBeforeId: Uuid? = null,
)

@Serializable
data class ArticleTrashPurgeResult(
    @ProtoNumber(1) val purgedCount: Int,
)
