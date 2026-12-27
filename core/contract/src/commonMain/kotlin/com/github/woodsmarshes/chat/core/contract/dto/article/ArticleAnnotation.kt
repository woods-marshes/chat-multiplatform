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
    @ProtoNumber(5) val endBlock: Int? = null,
)

@Serializable
data class TextAnchor(
    @ProtoNumber(1) val revisionId: Uuid,
    @ProtoNumber(2) val blockId: String? = null,
    @ProtoNumber(3) val selection: TextSelection,
    @ProtoNumber(4) val before: String = "",
    @ProtoNumber(5) val after: String = "",
    @ProtoNumber(6) val blockIds: List<String> = emptyList(),
    @ProtoNumber(7) val originRelease: Uuid? = null,
)

@Serializable
enum class AnnotationAction {
    HIGHLIGHT,
    DISCUSS,
    REPLY,
    DELETE,
    RESOLVE,
    REOPEN,
    REATTACH,
    COMMENT,
    LIKE,
    UNLIKE,
    SAVE,
    UNSAVE,
    REPORT,
    HIDE,
    RESTORE,
    FORWARD,
}

@Serializable
data class AnnotationCommand(
    @ProtoNumber(1) val requestId: Uuid,
    @ProtoNumber(2) val action: AnnotationAction,
    @ProtoNumber(3) val threadId: Uuid? = null,
    @ProtoNumber(4) val messageId: Uuid? = null,
    @ProtoNumber(5) val selection: TextSelection? = null,
    @ProtoNumber(6) val text: String? = null,
    @ProtoNumber(7) val conversationId: Uuid? = null,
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
    @ProtoNumber(10) val fullArticle: Boolean = false,
    @ProtoNumber(11) val hidden: Boolean = false,
    @ProtoNumber(12) val reportCount: Int = 0,
    @ProtoNumber(13) val messageCount: Int = 0,
    @ProtoNumber(14) val olderMessage: Uuid? = null,
    @ProtoNumber(15) val isMine: Boolean = false,
    @ProtoNumber(16) val commenters: List<Uuid> = emptyList(),
)

@Serializable
data class AnnotationView(
    @ProtoNumber(1) val annotations: List<ArticleAnnotation>,
    @ProtoNumber(2) val canWrite: Boolean = false,
    @ProtoNumber(3) val liked: Boolean = false,
    @ProtoNumber(4) val saved: Boolean = false,
    @ProtoNumber(5) val likes: Long = 0,
    @ProtoNumber(6) val saves: Long = 0,
    @ProtoNumber(7) val shareUrl: String? = null,
    @ProtoNumber(8) val canModerate: Boolean = false,
    @ProtoNumber(9) val older: Uuid? = null,
    @ProtoNumber(10) val conversations: List<ArticleShareConversation> = emptyList(),
)

@Serializable
data class ArticleShareConversation(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val title: String,
)

@Serializable
data class ArticleBookmark(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val spaceId: Uuid? = null,
    @ProtoNumber(5) val authorId: Uuid? = null,
    @ProtoNumber(4) val entryId: Uuid? = null,
    @ProtoNumber(6) val spaceTitle: String? = null,
    @ProtoNumber(7) val authorName: String? = null,
)

@Serializable
data class AnnotationReplies(
    @ProtoNumber(1) val messages: List<AnnotationMessage>,
    @ProtoNumber(2) val next: Uuid? = null,
)
