package com.github.woodsmarshes.chat.core.contract.dto.article

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.uuid.Uuid

@Serializable
data class AnnotationTarget(
    @ProtoNumber(1) val articleId: Uuid,
    @ProtoNumber(2) val revisionId: Uuid,
    @ProtoNumber(3) val spaceId: Uuid? = null,
    @ProtoNumber(4) val entryId: Uuid? = null,
    @ProtoNumber(5) val releaseId: Uuid? = null,
    @ProtoNumber(6) val review: Boolean = false,
)

@Serializable
data class TextSelection(
    @ProtoNumber(1) val block: Int,
    @ProtoNumber(2) val start: Int,
    @ProtoNumber(3) val end: Int,
    @ProtoNumber(4) val quote: String,
)

@Serializable
data class TextAnchor(
    @ProtoNumber(1) val revisionId: Uuid,
    @ProtoNumber(2) val blockId: String? = null,
    @ProtoNumber(3) val selection: TextSelection,
    @ProtoNumber(4) val before: String = "",
    @ProtoNumber(5) val after: String = "",
)

@Serializable
enum class AnnotationAction { HIGHLIGHT, DISCUSS, REPLY, DELETE, RESOLVE, REOPEN, REATTACH }

@Serializable
data class AnnotationCommand(
    @ProtoNumber(1) val requestId: Uuid,
    @ProtoNumber(2) val action: AnnotationAction,
    @ProtoNumber(3) val threadId: Uuid? = null,
    @ProtoNumber(4) val messageId: Uuid? = null,
    @ProtoNumber(5) val selection: TextSelection? = null,
    @ProtoNumber(6) val text: String? = null,
)

@Serializable
data class AnnotationMessage(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val author: String,
    @ProtoNumber(3) val text: String? = null,
    @ProtoNumber(4) val canDelete: Boolean = false,
)

@Serializable
data class ArticleAnnotation(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val author: String,
    @ProtoNumber(3) val original: TextAnchor,
    @ProtoNumber(4) val position: TextSelection? = null,
    @ProtoNumber(5) val discussion: Boolean = false,
    @ProtoNumber(6) val resolved: Boolean = false,
    @ProtoNumber(7) val canManage: Boolean = false,
    @ProtoNumber(8) val canDelete: Boolean = false,
    @ProtoNumber(9) val messages: List<AnnotationMessage> = emptyList(),
)

@Serializable
data class AnnotationView(
    @ProtoNumber(1) val annotations: List<ArticleAnnotation>,
    @ProtoNumber(2) val canWrite: Boolean = false,
)
