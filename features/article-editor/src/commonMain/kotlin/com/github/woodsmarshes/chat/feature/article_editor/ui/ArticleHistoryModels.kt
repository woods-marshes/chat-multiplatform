package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.document.TiptapBlock
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapInline
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Instant

private val WHITESPACE_REGEX = Regex("\\s+")

@Immutable
internal data class RevisionSummary(
    val id: String,
    val parentId: String?,
    val mergeParentId: String?,
    val createdAt: String,
    val authorName: String?,
    val title: String,
) {
    fun displayTitle(strings: Strings): String = title.ifBlank { strings.unnamed }
}

@Immutable
internal data class ProposalBranch(
    val id: String,
    val roomId: String,
    val name: String,
    val headRevisionId: String?,
    val reviewRevisionId: String?,
    val reviewStatus: String?,
    val reviewerId: String?,
    val editorId: String?,
    val reviewerUsername: String?,
) {
    fun displayName(strings: Strings): String = name.ifBlank { strings.articleHistoryUnnamedProposal }

    val reviewIsCurrent: Boolean
        get() = headRevisionId != null && reviewRevisionId == headRevisionId

    val reviewHasEverBeenSubmitted: Boolean
        get() = reviewRevisionId != null

    fun status(): ProposalStatus {
        val raw = reviewStatus.orEmpty()
        return when {
            raw == "merged" -> {
                ProposalStatus.MERGED
            }

            raw == "withdrawn" -> {
                ProposalStatus.WITHDRAWN
            }

            raw == "outdated" ||
                (reviewRevisionId != null && headRevisionId != null && reviewRevisionId != headRevisionId) -> {
                ProposalStatus.OUTDATED
            }

            raw == "pending" -> {
                ProposalStatus.PENDING
            }

            raw == "changes_requested" -> {
                ProposalStatus.CHANGES_REQUESTED
            }

            raw == "approved" -> {
                ProposalStatus.APPROVED
            }

            else -> {
                ProposalStatus.DRAFT
            }
        }
    }
}

@Immutable
internal data class ArticleHistoryList(
    val owner: Boolean,
    val canEdit: Boolean,
    val articleId: String?,
    val publishedRevisionId: String?,
    val branches: List<ProposalBranch>,
    val revisions: List<RevisionSummary>,
) {
    val mainBranch: ProposalBranch?
        get() = branches.firstOrNull { it.id == articleId } ?: branches.firstOrNull { it.name == "main" }

    val mainHeadId: String?
        get() = mainBranch?.headRevisionId

    val proposals: List<ProposalBranch>
        get() = branches.filterNot { it.id == articleId || it.name == "main" }

    /** Revisions on the main first-parent chain, newest first. */
    fun mainLineRevisions(): List<RevisionSummary> {
        val head = mainHeadId ?: return emptyList()
        val byId = revisions.associateBy { it.id }
        val chain = mutableListOf<RevisionSummary>()
        val seen = mutableSetOf<String>()
        var current: String? = head
        while (current != null && seen.add(current)) {
            val revision = byId[current] ?: break
            chain += revision
            current = revision.parentId
        }
        return chain
    }

    /**
     * Returns the revision whose content this viewer is allowed to inspect. Reviewers only receive
     * the submitted review revision, even after the author saved a newer proposal version.
     */
    fun visibleProposalRevision(
        branch: ProposalBranch,
        currentUserId: String?,
    ): RevisionSummary? {
        val head = branch.headRevisionId?.let { id -> revisions.firstOrNull { it.id == id } }
        if (owner) return head
        if (isProposalReviewer(branch, currentUserId)) {
            return branch.reviewRevisionId?.let { id -> revisions.firstOrNull { it.id == id } } ?: head
        }
        return head
    }

    fun revisionTitle(
        revisionId: String?,
        strings: Strings,
    ): String? = revisionId?.let { id -> revisions.firstOrNull { it.id == id }?.displayTitle(strings) }

    fun findProposalForRoom(activeRoomId: String): ProposalBranch? {
        val roomUuid = activeRoomId.removePrefix("draft:")
        return proposals.firstOrNull { it.roomId == roomUuid }
    }

    fun findProposalForReviewRoom(activeRoomId: String): ProposalBranch? {
        val revisionId = activeRoomId.removePrefix("review:")
        return proposals.firstOrNull { it.reviewRevisionId == revisionId }
    }
}

internal enum class ProposalStatus {
    DRAFT,
    PENDING,
    CHANGES_REQUESTED,
    APPROVED,
    OUTDATED,
    WITHDRAWN,
    MERGED,
    ;

    fun label(strings: Strings): String =
        when (this) {
            DRAFT -> strings.articleStatusDraft
            PENDING -> strings.spacePending
            CHANGES_REQUESTED -> strings.spaceRequestChanges
            APPROVED -> strings.spaceApproved
            OUTDATED -> strings.articleProposalStatusOutdated
            WITHDRAWN -> strings.articleProposalStatusWithdrawn
            MERGED -> strings.articleProposalStatusMerged
        }

    val isClosed: Boolean
        get() = this == MERGED || this == WITHDRAWN
}

@Immutable
internal data class RevisionSnapshot(
    val title: String,
    val document: TiptapDocument,
    val wordCount: Int,
    val summary: String,
)

@Immutable
internal sealed interface SnapshotLoad {
    data object Loading : SnapshotLoad

    @Immutable
    data class Loaded(
        val snapshot: RevisionSnapshot,
    ) : SnapshotLoad

    @Immutable
    data class Error(
        val message: String,
    ) : SnapshotLoad
}

@Immutable
internal data class RevisionTimeLabel(
    val absolute: String,
    val compact: String,
    val relative: String,
) {
    fun listMeta(
        wordCount: Int?,
        strings: Strings,
    ): String =
        buildList {
            add(compact)
            if (relative.isNotBlank()) add(relative)
            if (wordCount != null) add(formatWordCount(wordCount, strings))
        }.joinToString(" · ")
}

internal fun formatWordCount(
    count: Int,
    strings: Strings,
): String = strings.articleHistoryWordCount(count.toString())

internal fun countEditorWords(text: String): Int {
    var count = 0
    var inWord = false
    for (char in text) {
        when {
            char.isWhitespace() -> {
                inWord = false
            }

            isCjkCharacter(char) -> {
                count++
                inWord = false
            }

            char.isLetterOrDigit() -> {
                if (!inWord) {
                    count++
                    inWord = true
                }
            }

            else -> {
                inWord = false
            }
        }
    }
    return count
}

private fun isCjkCharacter(char: Char): Boolean =
    char in '\u4E00'..'\u9FFF' || char in '\u3400'..'\u4DBF' || char in '\u3040'..'\u30FF' || char in '\uAC00'..'\uD7AF'

internal fun parseArticleHistoryList(data: JsonObject): ArticleHistoryList {
    val articleId = data.stringOrNull("articleId")
    val branches =
        data.arrayOrEmpty("branches").mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.stringOrNull("id") ?: return@mapNotNull null
            ProposalBranch(
                id = id,
                roomId = obj.stringOrNull("room_id").orEmpty(),
                name = obj.stringOrNull("name").orEmpty(),
                headRevisionId = obj.stringOrNull("head_revision_id"),
                reviewRevisionId = obj.stringOrNull("review_revision_id"),
                reviewStatus = obj.stringOrNull("review_status"),
                reviewerId = obj.stringOrNull("reviewer_id"),
                editorId = obj.stringOrNull("editor_id"),
                reviewerUsername = obj.stringOrNull("reviewer"),
            )
        }
    val revisions =
        data.arrayOrEmpty("revisions").mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.stringOrNull("id") ?: return@mapNotNull null
            RevisionSummary(
                id = id,
                parentId = obj.stringOrNull("parent_id"),
                mergeParentId = obj.stringOrNull("merge_parent_id"),
                createdAt = obj.stringOrNull("created_at").orEmpty(),
                authorName = obj.stringOrNull("author_name"),
                title = obj.stringOrNull("title").orEmpty(),
            )
        }
    return ArticleHistoryList(
        owner = data.booleanOrNullValue("owner") ?: false,
        canEdit = data.booleanOrNullValue("canEdit") ?: false,
        articleId = articleId,
        publishedRevisionId = data.stringOrNull("publishedRevisionId"),
        branches = branches,
        revisions = revisions,
    )
}

internal fun parseRevisionSnapshot(data: JsonObject): RevisionSnapshot {
    val title = data.stringOrNull("title").orEmpty()
    val document = TiptapCodec.decode(data["content"] ?: JsonNull)
    val plainText = editableDocumentText(document)
    val normalized = plainText.replace(WHITESPACE_REGEX, " ").trim()
    val summary =
        if (normalized.length <= 72) {
            normalized
        } else {
            normalized.take(72).trimEnd() + "…"
        }
    return RevisionSnapshot(
        title = title,
        document = document,
        wordCount = countEditorWords(plainText),
        summary = summary,
    )
}

/**
 * Flattens the document the same way the editor does: only editable leaves contribute text, in
 * document order, separated by a single line feed. This keeps history summaries and word counts in
 * sync with the editor status bar for nested lists and blockquotes.
 */
internal fun editableDocumentText(document: TiptapDocument): String {
    val lines = mutableListOf<String>()

    fun appendInline(
        inline: List<TiptapInline>,
        builder: StringBuilder,
    ) {
        inline.forEach { node ->
            when (node) {
                is TiptapText -> builder.append(node.text)
                is TiptapHardBreak -> builder.append('\n')
            }
        }
    }

    fun appendBlocks(blocks: List<TiptapBlock>) {
        for (block in blocks) {
            when (block) {
                is TiptapParagraph -> {
                    lines += buildString { appendInline(block.content, this) }
                }

                is TiptapHeading -> {
                    lines += buildString { appendInline(block.content, this) }
                }

                is TiptapCodeBlock -> {
                    lines += block.text
                }

                is TiptapBlockquote -> {
                    appendBlocks(block.content)
                }

                is TiptapBulletList -> {
                    block.items.forEach { item -> appendBlocks(item.content) }
                }

                is TiptapOrderedList -> {
                    block.items.forEach { item -> appendBlocks(item.content) }
                }

                is TiptapTaskList -> {
                    block.items.forEach { item -> appendBlocks(item.content) }
                }

                is TiptapImage, is TiptapHorizontalRule -> {}
            }
        }
    }
    appendBlocks(document.blocks)
    return lines.joinToString("\n")
}

internal suspend fun fetchRevisionSnapshotLoad(
    session: ArticleNativeEditorSession,
    revisionId: String,
    strings: Strings,
): SnapshotLoad {
    val data =
        try {
            session.historyCommand {
                put("action", "revision")
                put("revisionId", revisionId)
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            return SnapshotLoad.Error(
                friendlyHistoryError(failure, strings, strings.articleHistoryErrorReadRevision),
            )
        }
    val snapshot =
        try {
            withContext(AppDispatchers.default) { parseRevisionSnapshot(data) }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            return SnapshotLoad.Error(strings.articleHistoryErrorParseRevision)
        }
    return SnapshotLoad.Loaded(snapshot)
}

internal fun revisionTimeLabel(
    raw: String?,
    strings: Strings,
    now: Instant = Clock.System.now(),
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): RevisionTimeLabel {
    val value = raw?.trim().orEmpty()
    val instant =
        value
            .takeIf { it.isNotEmpty() }
            ?.let { text ->
                try {
                    Instant.parse(text)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            ?: return RevisionTimeLabel(
                absolute = strings.articleHistoryTimeUnknown,
                compact = strings.articleHistoryTimeUnknown,
                relative = "",
            )
    val local = instant.toLocalDateTime(timeZone)
    val nowYear = now.toLocalDateTime(timeZone).year
    val month =
        local.month.number
            .toString()
            .padStart(2, '0')
    val day = local.day.toString().padStart(2, '0')
    val hour = local.hour.toString().padStart(2, '0')
    val minute = local.minute.toString().padStart(2, '0')
    val absolute = "${local.year}-$month-$day $hour:$minute"
    val compact =
        if (local.year == nowYear) {
            "$month-$day $hour:$minute"
        } else {
            absolute
        }
    val elapsed = now - instant
    val relative =
        when {
            elapsed.inWholeSeconds < -60 -> ""
            elapsed.inWholeSeconds < 60 -> strings.justNow
            elapsed.inWholeMinutes < 60 -> strings.articleHistoryMinutesAgo(elapsed.inWholeMinutes.toString())
            elapsed.inWholeHours < 24 -> strings.articleHistoryHoursAgo(elapsed.inWholeHours.toString())
            elapsed.inWholeDays < 7 -> strings.articleHistoryDaysAgo(elapsed.inWholeDays.toString())
            else -> ""
        }
    return RevisionTimeLabel(absolute = absolute, compact = compact, relative = relative)
}

internal fun isProposalReviewer(
    branch: ProposalBranch,
    currentUserId: String?,
): Boolean = currentUserId != null && branch.reviewerId == currentUserId

internal fun canReviewProposal(
    branch: ProposalBranch,
    owner: Boolean,
    currentUserId: String?,
): Boolean {
    if (branch.status() != ProposalStatus.PENDING || !branch.reviewIsCurrent) return false
    return if (branch.reviewerId != null) {
        isProposalReviewer(branch, currentUserId)
    } else {
        owner
    }
}

internal fun canPreviewMergeProposal(
    branch: ProposalBranch,
    owner: Boolean,
    mainHeadId: String?,
): Boolean =
    owner &&
        branch.status() == ProposalStatus.APPROVED &&
        branch.reviewIsCurrent &&
        branch.headRevisionId != null &&
        mainHeadId != null

internal fun proposalNeedsAction(
    branch: ProposalBranch,
    owner: Boolean,
    currentUserId: String?,
): Boolean {
    if (branch.status() == ProposalStatus.MERGED) return false
    if (canReviewProposal(branch, owner, currentUserId)) return true
    return if (owner) {
        when (branch.status()) {
            ProposalStatus.CHANGES_REQUESTED,
            ProposalStatus.OUTDATED,
            ProposalStatus.APPROVED,
            -> true

            else -> false
        }
    } else {
        currentUserId != null &&
            branch.editorId == currentUserId &&
            branch.status() == ProposalStatus.CHANGES_REQUESTED
    }
}

internal fun proposalAttentionCount(
    data: ArticleHistoryList,
    currentUserId: String?,
): Int = data.proposals.count { proposalNeedsAction(it, data.owner, currentUserId) }

internal fun roleLabel(
    branch: ProposalBranch,
    owner: Boolean,
    currentUserId: String?,
    strings: Strings,
): String =
    when {
        owner -> strings.articleHistoryRoleOwner
        currentUserId != null && branch.reviewerId == currentUserId -> strings.articleHistoryRoleReviewer
        currentUserId != null && branch.editorId == currentUserId -> strings.articleHistoryRoleEditor
        else -> strings.articleHistoryRoleReadonly
    }

internal enum class HistoryClientError {
    EDITOR_CLOSED,
    NOT_SYNCED,
    HISTORY_TIMEOUT,
    MISSING_DRAFT_ROOM,
    MISSING_PROPOSAL_ROOM,
    MERGE_PREVIEW_MISSING_SNAPSHOT,
    MERGE_PREVIEW_INVALID_SNAPSHOT,
    ;

    fun message(strings: Strings): String =
        when (this) {
            EDITOR_CLOSED -> strings.articleHistoryErrorEditorClosed
            NOT_SYNCED -> strings.articleHistoryErrorNotSynced
            HISTORY_TIMEOUT -> strings.articleHistoryErrorTimeout
            MISSING_DRAFT_ROOM -> strings.articleHistoryErrorMissingDraftRoom
            MISSING_PROPOSAL_ROOM -> strings.articleHistoryErrorMissingProposalRoom
            MERGE_PREVIEW_MISSING_SNAPSHOT -> strings.articleHistoryErrorMergePreviewMissingSnapshot
            MERGE_PREVIEW_INVALID_SNAPSHOT -> strings.articleHistoryErrorMergePreviewInvalidSnapshot
        }
}

@Stable
internal class ArticleHistoryException(
    val kind: HistoryClientError,
) : IllegalStateException(kind.name)

internal fun isProposalNameConflict(failure: Throwable?): Boolean =
    failure?.message?.contains("Choose a distinct proposal name", ignoreCase = true) == true

internal fun friendlyHistoryError(
    error: Throwable?,
    strings: Strings,
    fallback: String = strings.articleHistoryErrorGeneric,
): String =
    when (error) {
        is ArticleHistoryException -> error.kind.message(strings)
        else -> friendlyHistoryError(error?.message, strings, fallback)
    }

internal fun friendlyHistoryError(
    raw: String?,
    strings: Strings,
    fallback: String = strings.articleHistoryErrorGeneric,
): String {
    val message = raw?.trim().orEmpty()
    if (message.isEmpty()) return fallback
    val branchInCommitError =
        Regex("Commit unsubmitted edits in (.+?) before retrying\\.").find(message)?.groupValues?.getOrNull(1)
    return when {
        message.contains("Draft room changed", ignoreCase = true) -> {
            strings.articleHistoryErrorDraftRoomChanged
        }

        message.contains("Draft exceeds its size limit", ignoreCase = true) -> {
            strings.articleHistoryErrorDraftTooLarge
        }

        message.contains("Inactive article draft", ignoreCase = true) ||
            message.contains("Inactive article branch", ignoreCase = true) ||
            message.contains("Checkpoint precedes the branch head", ignoreCase = true) -> {
            strings.articleHistoryErrorInactiveState
        }

        message.contains("Commit a main version first", ignoreCase = true) -> {
            strings.articleHistoryErrorNoMainVersion
        }

        message.contains("History request is too large", ignoreCase = true) -> {
            strings.articleHistoryErrorRequestTooLarge
        }

        message.contains("Invalid history request", ignoreCase = true) ||
            message.contains("Unknown article history action", ignoreCase = true) -> {
            strings.articleHistoryErrorInvalidRequest
        }

        message.contains("History request failed", ignoreCase = true) -> {
            strings.articleHistoryErrorRequestFailed
        }

        message.contains("Order must be a list of block IDs", ignoreCase = true) -> {
            strings.articleHistoryErrorOrderInvalid
        }

        message.contains("Missing revision", ignoreCase = true) -> {
            strings.articleHistoryErrorMissingRevision
        }

        message.contains("Only the author", ignoreCase = true) -> {
            strings.articleHistoryErrorOwnerOnly
        }

        message.contains("Choose a distinct proposal name", ignoreCase = true) -> {
            strings.articleHistoryErrorProposalNameTaken
        }

        message.contains("Choose an open proposal", ignoreCase = true) -> {
            strings.articleHistoryErrorProposalClosed
        }

        message.contains("Choose a valid common base", ignoreCase = true) ||
            message.contains("no common base", ignoreCase = true) -> {
            strings.articleHistoryErrorNoCommonBase
        }

        message.contains("Commit unsubmitted edits", ignoreCase = true) -> {
            strings.articleHistoryErrorUncommittedEdits(branchInCommitError ?: strings.spaceChapter)
        }

        message.contains("Main changed", ignoreCase = true) -> {
            strings.articleHistoryErrorMainChanged
        }

        message.contains("Invalid article metadata", ignoreCase = true) -> {
            strings.articleHistoryErrorInvalidMetadata
        }

        message.contains("Unsupported document field or type", ignoreCase = true) ||
            message.contains("Expected a document", ignoreCase = true) -> {
            strings.articleHistoryErrorUnsupportedDocument
        }

        message.contains("Unsupported document attribute", ignoreCase = true) -> {
            strings.articleHistoryErrorUnsupportedAttribute
        }

        message.contains("Unexpected text or content", ignoreCase = true) -> {
            strings.articleHistoryErrorUnexpectedContent
        }

        message.contains("Expected arrays for marks and content", ignoreCase = true) -> {
            strings.articleHistoryErrorMarksContentArrays
        }

        message.contains("Unsupported image source", ignoreCase = true) -> {
            strings.articleHistoryErrorUnsafeImage
        }

        message.contains("Unsupported link destination", ignoreCase = true) -> {
            strings.articleHistoryErrorUnsafeLink
        }

        message.contains("Invalid block identity", ignoreCase = true) -> {
            strings.articleHistoryErrorInvalidBlockId
        }

        message.contains("Unsupported draft metadata", ignoreCase = true) -> {
            strings.articleHistoryErrorInvalidDraftMetadata
        }

        message.contains("current proposal version needs approval", ignoreCase = true) -> {
            strings.articleHistoryErrorProposalNotApproved
        }

        message.contains("Reopen the merge preview", ignoreCase = true) -> {
            strings.articleHistoryErrorMergePreviewExpired
        }

        message.contains("Reviewer not found", ignoreCase = true) -> {
            strings.articleHistoryErrorReviewerNotFound
        }

        message.contains("Editor not found", ignoreCase = true) -> {
            strings.articleHistoryErrorEditorNotFound
        }

        message.contains("no longer awaiting your review", ignoreCase = true) -> {
            strings.articleHistoryErrorNotAwaitingReview
        }

        message.contains("Choose a review decision", ignoreCase = true) -> {
            strings.articleHistoryErrorChooseReviewDecision
        }

        message.contains("Select a proposal with a saved version", ignoreCase = true) -> {
            strings.articleHistoryErrorSaveProposalFirst
        }

        message.contains("Create a new checkpoint", ignoreCase = true) -> {
            strings.articleHistoryErrorCheckpointIncomplete
        }

        message.contains("Select a revision first", ignoreCase = true) -> {
            strings.articleHistoryErrorSelectRevision
        }

        message.contains("Revision unavailable", ignoreCase = true) -> {
            strings.articleHistoryErrorRevisionUnavailable
        }

        message.contains("Article unavailable", ignoreCase = true) -> {
            strings.articleHistoryErrorArticleUnavailable
        }

        message.contains("Only the current merge", ignoreCase = true) -> {
            strings.articleHistoryErrorRevertOnlyLatestMerge
        }

        else -> {
            fallback
        }
    }
}

internal fun JsonObject.stringOrNull(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return (element as? JsonPrimitive)?.contentOrNull
}

internal fun JsonObject.booleanOrNullValue(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.arrayOrEmpty(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())
