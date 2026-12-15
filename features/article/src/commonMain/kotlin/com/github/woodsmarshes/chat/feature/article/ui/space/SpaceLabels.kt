package com.github.woodsmarshes.chat.feature.article.ui.space

import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChange
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChangeKind
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal fun Strings.roleLabel(value: SpaceRole?): String =
    when (value) {
        null -> "—"
        SpaceRole.OWNER -> spaceOwner
        SpaceRole.EDITOR -> spaceEditor
        SpaceRole.REVIEWER -> spaceReviewer
        SpaceRole.READER -> spaceReader
    }

internal fun Strings.reviewLabel(value: SpaceReviewState): String =
    when (value) {
        SpaceReviewState.PENDING -> spacePending
        SpaceReviewState.APPROVED -> spaceApproved
        SpaceReviewState.CHANGES_REQUESTED -> spaceChangesRequested
        SpaceReviewState.PUBLISHED -> spacePublished
    }

internal fun Strings.errorLabel(value: SpaceRequestError): String =
    when (value) {
        SpaceRequestError.LoadSpaces -> spaceErrorLoadSpaces
        SpaceRequestError.CreateSpace -> spaceErrorCreateSpace
        SpaceRequestError.DeleteSpace -> spaceErrorDeleteSpace
        SpaceRequestError.OpenWorkspace -> spaceErrorOpenWorkspace
        SpaceRequestError.SaveDirectory -> spaceErrorSaveDirectory
        SpaceRequestError.SubmitDirectory -> spaceErrorSubmitDirectory
        SpaceRequestError.ReviewChanged -> spaceErrorReviewChanged
        SpaceRequestError.PublishSpace -> spaceErrorPublishSpace
        SpaceRequestError.UpdateMember -> spaceErrorUpdateMember
        SpaceRequestError.Unavailable -> spaceErrorUnavailable
        SpaceRequestError.LoadFeed -> spaceErrorLoadFeed
        SpaceRequestError.LoadTags -> spaceErrorLoadTags
        SpaceRequestError.SaveTags -> spaceErrorSaveTags
    }

/** Renders one structured difference; the contract no longer ships English sentences. */
internal fun Strings.changeLabel(change: SpaceChange): String =
    when (change.kind) {
        SpaceChangeKind.TITLE -> "$spaceChangeTitle：${change.before ?: "—"} → ${change.after ?: change.label}"
        SpaceChangeKind.VISIBILITY -> if (change.after == "true") spaceChangeVisibilityPublic else spaceChangeVisibilityPrivate
        SpaceChangeKind.DISCOVERABLE -> if (change.after == "true") spaceChangeDiscoverableOn else spaceChangeDiscoverableOff
        SpaceChangeKind.ADDED -> spaceChangeAdded(change.label)
        SpaceChangeKind.REMOVED -> spaceChangeRemoved(change.label)
        SpaceChangeKind.RENAMED -> "$spaceChangeRenamed：${change.before ?: "—"} → ${change.after ?: change.label}"
        SpaceChangeKind.MOVED -> spaceChangeMoved(change.label)
        SpaceChangeKind.VERSION -> spaceChangeVersion(change.label)
        SpaceChangeKind.TAGS -> "$spaceChangeTags：${change.after?.ifEmpty { "—" } ?: "—"}"
    }

/** A version is identified by when it was saved, never by a truncated UUID. */
internal fun Strings.versionLabel(choice: SpaceArticleChoice): String {
    val time = choice.createdAt?.let { spaceVersionSavedAt(formatSpaceInstant(it)) } ?: spaceVersionUnknownTime
    return if (choice.published) "$time · $spaceVersionPublished" else time
}

private fun formatSpaceInstant(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())

    fun Int.two() = toString().padStart(2, '0')
    return "${local.year}-${local.month.number.two()}-${local.day.two()} ${local.hour.two()}:${local.minute.two()}"
}
