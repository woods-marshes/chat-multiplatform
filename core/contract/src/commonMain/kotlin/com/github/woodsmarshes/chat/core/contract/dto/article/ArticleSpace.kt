package com.github.woodsmarshes.chat.core.contract.dto.article

import com.github.woodsmarshes.chat.core.model.Article
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable enum class SpaceRole { OWNER, EDITOR, REVIEWER, READER }

@Serializable enum class SpaceReviewState { PENDING, APPROVED, CHANGES_REQUESTED, PUBLISHED }

@Serializable
data class SpaceEntry(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val label: String,
    @ProtoNumber(3) val parentId: Uuid? = null,
    @ProtoNumber(4) val articleId: Uuid? = null,
    @ProtoNumber(5) val revisionId: Uuid? = null,
    @ProtoNumber(6) val tags: List<String> = emptyList(),
)

@Serializable
data class SpaceManifest(
    @ProtoNumber(1) val title: String,
    @ProtoNumber(2) val isPublic: Boolean = false,
    @ProtoNumber(3) val discoverable: Boolean = false,
    @ProtoNumber(4) val entries: List<SpaceEntry> = emptyList(),
)

@Serializable
data class SpaceSummary(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val role: SpaceRole? = null,
)

@Serializable
data class SpaceRelease(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val manifest: SpaceManifest,
    @ProtoNumber(3) val state: SpaceReviewState,
)

@Serializable
data class SpaceWorkspace(
    @ProtoNumber(1) val role: SpaceRole,
    @ProtoNumber(2) val draft: SpaceManifest? = null,
    @ProtoNumber(3) val draftToken: Uuid? = null,
    @ProtoNumber(4) val review: SpaceRelease? = null,
    @ProtoNumber(5) val published: SpaceRelease? = null,
    @ProtoNumber(6) val members: List<SpaceMember> = emptyList(),
)

@Serializable data class SpaceMember(
    @ProtoNumber(1) val username: String,
    @ProtoNumber(2) val role: SpaceRole? = null,
)

@Serializable data class SpaceTitle(
    @ProtoNumber(1) val title: String,
)

@Serializable data class SaveSpaceDraft(
    @ProtoNumber(1) val token: Uuid,
    @ProtoNumber(2) val manifest: SpaceManifest,
)

@Serializable data class SpaceDraftToken(
    @ProtoNumber(1) val token: Uuid,
)

@Serializable data class SpaceReviewDecision(
    @ProtoNumber(1) val approved: Boolean,
)

@Serializable data class SpaceArticleChoice(
    @ProtoNumber(1) val articleId: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val revisionId: Uuid,
)

@Serializable data class SpaceChapter(
    @ProtoNumber(1) val release: SpaceRelease,
    @ProtoNumber(2) val article: Article,
)

@Serializable data class ArticleTags(
    @ProtoNumber(1) val tags: List<String>,
)

@Serializable data class ArticleFeedCursor(
    @ProtoNumber(1) val time: Instant,
    @ProtoNumber(2) val id: Uuid,
)

@Serializable
data class ArticleFeedItem(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val author: ArticleAuthorDto,
    @ProtoNumber(4) val publishedAt: Instant,
    @ProtoNumber(5) val tags: List<String> = emptyList(),
    @ProtoNumber(6) val spaceId: Uuid? = null,
    @ProtoNumber(7) val entryId: Uuid? = null,
)

@Serializable
data class ArticleFeedPage(
    @ProtoNumber(1) val items: List<ArticleFeedItem>,
    @ProtoNumber(2) val next: ArticleFeedCursor? = null,
)

fun SpaceManifest.outline(): List<Pair<Int, SpaceEntry>> {
    val children = entries.groupBy { it.parentId }
    return buildList {
        fun visit(
            parent: Uuid?,
            depth: Int,
        ) {
            for (entry in children[parent].orEmpty()) {
                add(depth to entry)
                visit(entry.id, depth + 1)
            }
        }
        visit(null, 0)
    }
}
