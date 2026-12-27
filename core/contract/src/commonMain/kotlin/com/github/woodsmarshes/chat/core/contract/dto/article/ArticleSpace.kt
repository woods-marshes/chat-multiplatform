package com.github.woodsmarshes.chat.core.contract.dto.article

import com.github.woodsmarshes.chat.core.model.Article
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

@Serializable enum class SpaceRole { OWNER, EDITOR, REVIEWER, READER }

@Serializable enum class SpaceReviewState { PENDING, APPROVED, CHANGES_REQUESTED, PUBLISHED }

/** Effective lifecycle of a book, derived by the server from draft, review and publish state. */
@Serializable
enum class SpaceStatus {
    DRAFT,
    IN_REVIEW,
    CHANGES_REQUESTED,
    APPROVED,
    PUBLISHED,
    UPDATED,
}

/**
 * Encodes [SpaceMode] as its lowercase wire name.
 *
 * `ArticleSpaceNavKey.mode` used to be a plain `String`, and navigation keys are persisted in
 * saved state. Keeping the exact same string form means a back stack saved by an older build
 * still restores, and unknown values fall back to [SpaceMode.LIST] instead of throwing.
 */
object SpaceModeSerializer : KSerializer<SpaceMode> {
    override val descriptor = PrimitiveSerialDescriptor("SpaceMode", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: SpaceMode,
    ) = encoder.encodeString(value.name.lowercase())

    override fun deserialize(decoder: Decoder): SpaceMode = SpaceMode.fromWire(decoder.decodeString())
}

/**
 * Which face of a space the client is showing. Replaces the free-form mode strings that
 * used to be compared by hand in every branch.
 */
@Serializable(with = SpaceModeSerializer::class)
enum class SpaceMode {
    /** Space list: my spaces, public spaces, bookmarks. */
    LIST,

    /** Discoverable articles across spaces. */
    FEED,

    /** Directory workspace for owners and editors. */
    MANAGE,

    /** Published release, readable by anyone when it is public. */
    PUBLIC,

    /** Published release, readable only by members. */
    RESTRICTED,

    /** The release currently awaiting review. */
    REVIEW,
    ;

    /** True when the mode reads a release instead of editing a draft. */
    val reads: Boolean get() = this == PUBLIC || this == RESTRICTED || this == REVIEW

    /** True when the request must go through the member-only endpoints. */
    val restricted: Boolean get() = this == RESTRICTED || this == REVIEW

    companion object {
        fun fromWire(value: String): SpaceMode = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LIST
    }
}

@Serializable
data class SpaceEntry(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val label: String,
    @ProtoNumber(3) val parentId: Uuid? = null,
    @ProtoNumber(4) val articleId: Uuid? = null,
    @ProtoNumber(5) val revisionId: Uuid? = null,
    @ProtoNumber(6) val tags: List<String> = emptyList(),
    /** Chapters and whole volumes can opt out of automatic chapter numbering. */
    @ProtoNumber(7) val numbered: Boolean = true,
)

@Serializable
data class SpaceManifest(
    @ProtoNumber(1) val title: String,
    @ProtoNumber(2) val isPublic: Boolean = false,
    @ProtoNumber(3) val discoverable: Boolean = false,
    @ProtoNumber(4) val entries: List<SpaceEntry> = emptyList(),
    @ProtoNumber(5) val description: String = "",
)

@Serializable
data class SpaceSummary(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val role: SpaceRole? = null,
    @ProtoNumber(4) val description: String = "",
    @ProtoNumber(5) val owner: ArticleAuthorDto? = null,
    @ProtoNumber(6) val chapterCount: Int = 0,
    @ProtoNumber(7) val volumeCount: Int = 0,
    @ProtoNumber(8) val updatedAt: Instant? = null,
    @ProtoNumber(9) val status: SpaceStatus = SpaceStatus.DRAFT,
    @ProtoNumber(10) val isPublic: Boolean = false,
    @ProtoNumber(11) val discoverable: Boolean = false,
)

@Serializable
data class SpaceRelease(
    @ProtoNumber(1) val id: Uuid,
    @ProtoNumber(2) val manifest: SpaceManifest,
    @ProtoNumber(3) val state: SpaceReviewState,
    @ProtoNumber(4) val author: ArticleAuthorDto? = null,
)

@Serializable
data class SpaceWorkspace(
    @ProtoNumber(1) val role: SpaceRole,
    @ProtoNumber(2) val draft: SpaceManifest? = null,
    @ProtoNumber(3) val draftToken: Uuid? = null,
    @ProtoNumber(4) val review: SpaceRelease? = null,
    @ProtoNumber(5) val published: SpaceRelease? = null,
    @ProtoNumber(6) val members: List<SpaceMember> = emptyList(),
    /** True when the review was made for an older draft and must be resubmitted. */
    @ProtoNumber(7) val reviewStale: Boolean = false,
    /** True when the draft differs from the active published release. */
    @ProtoNumber(8) val hasUnpublishedChanges: Boolean = false,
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

@Serializable
data class SpaceArticleChoice(
    @ProtoNumber(1) val articleId: Uuid,
    @ProtoNumber(2) val title: String,
    @ProtoNumber(3) val revisionId: Uuid,
    /** When this version was saved, so the picker can label versions without showing raw ids. */
    @ProtoNumber(4) val createdAt: Instant? = null,
    /** True when this version is the article's currently published one. */
    @ProtoNumber(5) val published: Boolean = false,
)

@Serializable data class SpaceChapter(
    @ProtoNumber(1) val release: SpaceRelease,
    @ProtoNumber(2) val article: Article,
)

/** Preview of a chapter in the current saved draft, available to owners and editors. */
@Serializable
data class SpaceDraftChapter(
    @ProtoNumber(1) val entry: SpaceEntry,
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

/**
 * Sequential chapter numbers derived from directory order.
 *
 * Chapters inside an unnumbered volume and chapters marked unnumbered are skipped and do not
 * consume a number. Numbers are display-only and never written into labels.
 */
fun SpaceManifest.chapterNumbers(): Map<Uuid, Int> {
    val indexed = entries.associateBy(SpaceEntry::id)

    fun counts(entry: SpaceEntry): Boolean {
        var current: SpaceEntry? = entry
        val seen = mutableSetOf<Uuid>()
        while (current != null) {
            if (!current.numbered || !seen.add(current.id)) return false
            current = current.parentId?.let(indexed::get)
        }
        return true
    }
    var next = 1
    val numbers = linkedMapOf<Uuid, Int>()
    outline().forEach { (_, entry) ->
        if (entry.articleId != null && counts(entry)) numbers[entry.id] = next++
    }
    return numbers
}
