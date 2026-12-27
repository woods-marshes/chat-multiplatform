package com.github.woodsmarshes.chat.feature.article.ui.space

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAuthorDto
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChange
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChangeKind
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal fun ArticleAuthorDto.displayNameOrUsername(): String = displayName?.takeIf { it.isNotBlank() } ?: username

internal fun SimpleUser.displayNameOrUsername(): String = displayName?.takeIf { it.isNotBlank() } ?: username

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

internal fun Strings.statusLabel(value: SpaceStatus): String =
    when (value) {
        SpaceStatus.DRAFT -> spaceStatusDraft
        SpaceStatus.IN_REVIEW -> spaceStatusInReview
        SpaceStatus.CHANGES_REQUESTED -> spaceStatusChangesRequested
        SpaceStatus.APPROVED -> spaceStatusApproved
        SpaceStatus.PUBLISHED -> spaceStatusPublished
        SpaceStatus.UPDATED -> spaceStatusUpdated
    }

internal fun spaceStatusTone(value: SpaceStatus): SpaceBadgeTone =
    when (value) {
        SpaceStatus.DRAFT -> SpaceBadgeTone.NEUTRAL
        SpaceStatus.IN_REVIEW -> SpaceBadgeTone.WARNING
        SpaceStatus.CHANGES_REQUESTED -> SpaceBadgeTone.DANGER
        SpaceStatus.APPROVED -> SpaceBadgeTone.SUCCESS
        SpaceStatus.PUBLISHED -> SpaceBadgeTone.SUCCESS
        SpaceStatus.UPDATED -> SpaceBadgeTone.ACCENT
    }

internal fun Strings.bookVisibilityLabel(
    isPublic: Boolean,
    discoverable: Boolean,
): String =
    when {
        !isPublic -> spacePrivate
        discoverable -> spacePublicDiscoverable
        else -> spacePublic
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
        SpaceRequestError.LoadChapter -> spaceErrorLoadChapter
    }

/** Renders one structured difference; the contract no longer ships English sentences. */
internal fun Strings.changeLabel(change: SpaceChange): String =
    when (change.kind) {
        SpaceChangeKind.TITLE -> {
            spaceChangeTitleFormat(
                change.before ?: SPACE_PLACEHOLDER,
                change.after ?: change.label,
            )
        }

        SpaceChangeKind.DESCRIPTION -> {
            spaceChangeDescriptionFormat(change.after?.ifBlank { SPACE_PLACEHOLDER } ?: SPACE_PLACEHOLDER)
        }

        SpaceChangeKind.VISIBILITY -> {
            if (change.after == "true") spaceChangeVisibilityPublic else spaceChangeVisibilityPrivate
        }

        SpaceChangeKind.DISCOVERABLE -> {
            if (change.after == "true") spaceChangeDiscoverableOn else spaceChangeDiscoverableOff
        }

        SpaceChangeKind.ADDED -> {
            spaceChangeAdded(change.label)
        }

        SpaceChangeKind.REMOVED -> {
            spaceChangeRemoved(change.label)
        }

        SpaceChangeKind.RENAMED -> {
            spaceChangeRenamedFormat(
                change.before ?: SPACE_PLACEHOLDER,
                change.after ?: change.label,
            )
        }

        SpaceChangeKind.MOVED -> {
            spaceChangeMoved(change.label)
        }

        SpaceChangeKind.VERSION -> {
            spaceChangeVersion(change.label)
        }

        SpaceChangeKind.TAGS -> {
            spaceChangeTagsFormat(change.after?.ifEmpty { SPACE_PLACEHOLDER } ?: SPACE_PLACEHOLDER)
        }

        SpaceChangeKind.NUMBERING -> {
            if (change.after == "true") {
                spaceChangeNumberingOn(change.label)
            } else {
                spaceChangeNumberingOff(change.label)
            }
        }
    }

private const val SPACE_PLACEHOLDER = "—"

/** A version is identified by when it was saved, never by a truncated UUID. */
internal fun Strings.versionLabel(choice: SpaceArticleChoice): String {
    val time = choice.createdAt?.let { spaceVersionSavedAt(formatSpaceDate(it)) } ?: spaceVersionUnknownTime
    return if (choice.published) {
        spaceVersionPublishedFormat(time)
    } else {
        time
    }
}

internal fun formatSpaceDate(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())

    fun Int.two() = toString().padStart(2, '0')
    return "${local.year}-${local.month.number.two()}-${local.day.two()} ${local.hour.two()}:${local.minute.two()}"
}
