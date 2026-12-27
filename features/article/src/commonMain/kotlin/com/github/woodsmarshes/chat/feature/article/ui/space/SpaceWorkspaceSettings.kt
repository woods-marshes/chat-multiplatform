package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.article.changes
import com.github.woodsmarshes.chat.core.contract.dto.article.chapterNumbers
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlin.uuid.Uuid

@Composable
internal fun SpaceWorkspacePublishTab(
    spaceId: Uuid,
    state: SpaceScreenState,
    workspace: SpaceWorkspace,
    draft: SpaceManifest?,
    dirty: Boolean,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    onOpen: (SpaceMode, Uuid?, Uuid?) -> Unit,
) {
    val strings = LocalStrings.current
    val role = workspace.role
    val owner = role == SpaceRole.OWNER
    val submitting = state.isPending(SpaceRequestError.SubmitDirectory)
    val reviewing = state.isPending(SpaceRequestError.ReviewChanged)
    val publishing = state.isPending(SpaceRequestError.PublishSpace)
    val fieldsLocked = submitting || publishing
    val published = workspace.published
    val review = workspace.review
    val shownReview = remember(review) { review?.takeIf { it.state != SpaceReviewState.PUBLISHED } }
    val reviewStale = workspace.reviewStale
    val activeReview = shownReview?.takeIf { !reviewStale }
    val hasUnpublished = workspace.hasUnpublishedChanges || dirty
    val draftMatchesPublished = remember(draft, published?.manifest) { draft == published?.manifest }
    val status =
        when {
            activeReview?.state == SpaceReviewState.PENDING -> SpaceStatus.IN_REVIEW
            activeReview?.state == SpaceReviewState.CHANGES_REQUESTED -> SpaceStatus.CHANGES_REQUESTED
            activeReview?.state == SpaceReviewState.APPROVED -> SpaceStatus.APPROVED
            published != null && (draft == null || draftMatchesPublished) && !dirty -> SpaceStatus.PUBLISHED
            published != null -> SpaceStatus.UPDATED
            else -> SpaceStatus.DRAFT
        }
    val hint =
        when {
            reviewStale -> strings.spaceReviewStaleNotice
            activeReview?.state == SpaceReviewState.PENDING -> strings.spaceStageReviewHint
            activeReview?.state == SpaceReviewState.CHANGES_REQUESTED -> strings.spaceStageChangesHint
            activeReview?.state == SpaceReviewState.APPROVED -> strings.spaceStageApprovedHint
            published != null && (draft == null || draftMatchesPublished) && !dirty -> strings.spaceStagePublishedHint
            published != null -> strings.spaceStageUpdatedHint
            else -> strings.spaceStageDraftHint
        }
    val canReview =
        activeReview?.state == SpaceReviewState.PENDING &&
            (
                role == SpaceRole.REVIEWER ||
                    (role == SpaceRole.OWNER && workspace.members.none { it.role == SpaceRole.REVIEWER })
            )
    val canEdit = draft != null
    val titleValid = draft?.title?.isNotBlank() == true
    val canSubmit =
        canEdit &&
            titleValid &&
            activeReview?.state != SpaceReviewState.PENDING &&
            (
                activeReview?.state == SpaceReviewState.CHANGES_REQUESTED ||
                    activeReview == null ||
                    (activeReview.state == SpaceReviewState.APPROVED && dirty)
            ) &&
            (dirty || reviewStale || !draftMatchesPublished)
    val canPublish =
        owner &&
            activeReview?.state == SpaceReviewState.APPROVED &&
            !dirty &&
            !reviewStale
    val submitLabel =
        if (review != null || published != null) strings.spaceResubmitForReview else strings.spaceSubmitForReview

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (draft != null) {
            item(key = "info") {
                SpaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = strings.spacePublishBookInfo,
                            style = spaceSectionStyle(),
                            color = spaceOnSurfaceColor(),
                        )
                        AppTextField(
                            value = draft.title,
                            onValueChange = { controller.change(draft.copy(title = it)) },
                            label = strings.spaceSpaceTitle,
                            singleLine = true,
                            enabled = !fieldsLocked,
                            isError = draft.title.isBlank(),
                            errorText = if (draft.title.isBlank()) strings.spaceFieldsRequiredError else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AppTextField(
                            value = draft.description,
                            onValueChange = { controller.change(draft.copy(description = it)) },
                            label = strings.spaceBookDescriptionLabel,
                            placeholder = strings.spaceBookDescriptionPlaceholder,
                            maxLines = 3,
                            enabled = !fieldsLocked,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = strings.spaceBookInfoUpdatedUnsaved,
                            style = spaceLabelStyle(),
                            color = spaceMutedColor(),
                        )
                    }
                }
            }
            if (owner) {
                item(key = "visibility") {
                    SpaceCard {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = strings.spacePublishVisibility,
                                style = spaceSectionStyle(),
                                color = spaceOnSurfaceColor(),
                            )
                            SpaceSwitchRow(
                                label = if (draft.isPublic) strings.spacePublic else strings.spacePrivate,
                                hint =
                                    if (draft.isPublic) {
                                        strings.spaceVisibilityHint
                                    } else {
                                        strings.spacePublishVisibilityHint
                                    },
                                checked = draft.isPublic,
                                enabled = !fieldsLocked,
                                onCheckedChange = {
                                    controller.change(
                                        draft.copy(
                                            isPublic = it,
                                            discoverable = if (it) draft.discoverable else false,
                                        ),
                                    )
                                },
                            )
                            AppHorizontalDivider()
                            SpaceSwitchRow(
                                label = strings.spaceInFeed,
                                hint = strings.spaceDiscoverableHint,
                                checked = draft.discoverable,
                                enabled = !fieldsLocked && draft.isPublic,
                                onCheckedChange = { controller.change(draft.copy(discoverable = it)) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "status") {
            SpaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = strings.spacePublishStatus,
                            style = spaceSectionStyle(),
                            color = spaceOnSurfaceColor(),
                            modifier = Modifier.weight(1f),
                        )
                        SpaceBadge(text = strings.statusLabel(status), tone = spaceStatusTone(status))
                    }
                    Text(
                        text = hint,
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                    )
                    if (dirty) {
                        SpaceNotice(text = strings.spaceUnsavedChanges, isWarning = true)
                    }
                    if (reviewStale) {
                        SpaceNotice(text = strings.spaceReviewStaleNotice, isWarning = true)
                    }
                    if (!owner && draft != null) {
                        Text(
                            text =
                                strings.bookVisibilityLabel(
                                    draft.isPublic,
                                    draft.discoverable,
                                ),
                            style = spaceLabelStyle(),
                            color = spaceMutedColor(),
                        )
                    }
                    if (activeReview?.state == SpaceReviewState.APPROVED && !canReview && !owner) {
                        Text(
                            text = strings.spaceWaitingPublisher,
                            style = spaceSmallStyle(),
                            color = spaceMutedColor(),
                        )
                    }
                    if (activeReview?.state == SpaceReviewState.PENDING &&
                        role == SpaceRole.OWNER &&
                        workspace.members.any { it.role == SpaceRole.REVIEWER }
                    ) {
                        Text(
                            text = strings.spaceWaitingReviewer,
                            style = spaceSmallStyle(),
                            color = spaceMutedColor(),
                        )
                    }
                    val hasAction = canReview || canPublish || canSubmit
                    if (hasAction) {
                        AppHorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (canReview) {
                                ChatAppButton(
                                    onClick = { runAction { controller.decide(spaceId, false) } },
                                    label = strings.spaceRequestChanges,
                                    style = ButtonStyle.SECONDARY,
                                    size = ButtonSize.SM,
                                    enabled = !reviewing,
                                    isLoading = reviewing,
                                )
                                ChatAppButton(
                                    onClick = { runAction { controller.decide(spaceId, true) } },
                                    label = strings.spaceApprove,
                                    style = ButtonStyle.PRIMARY,
                                    size = ButtonSize.SM,
                                    enabled = !reviewing,
                                    isLoading = reviewing,
                                )
                            }
                            if (canSubmit) {
                                ChatAppButton(
                                    onClick = { runAction { controller.submit(spaceId) } },
                                    label = submitLabel,
                                    style = ButtonStyle.PRIMARY,
                                    size = ButtonSize.SM,
                                    enabled = !submitting && titleValid,
                                    isLoading = submitting,
                                )
                            }
                            if (canPublish) {
                                ChatAppButton(
                                    onClick = { runAction { controller.publish(spaceId) } },
                                    label = strings.spacePublishBook,
                                    style = ButtonStyle.PRIMARY,
                                    size = ButtonSize.SM,
                                    enabled = !publishing,
                                    isLoading = publishing,
                                )
                            }
                        }
                    } else if (published != null && owner && activeReview == null && !hasUnpublished) {
                        AppHorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            ChatAppButton(
                                onClick = { onOpen(SpaceMode.RESTRICTED, null, null) },
                                label = strings.spaceReadPublishedSpace,
                                style = ButtonStyle.SECONDARY,
                                size = ButtonSize.SM,
                            )
                        }
                    }
                }
            }
        }

        if (published != null && owner && activeReview != null) {
            item(key = "read-published") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    ChatAppButton(
                        onClick = { onOpen(SpaceMode.RESTRICTED, null, null) },
                        label = strings.spaceReadPublishedSpace,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                    )
                }
            }
        }

        if (shownReview != null) {
            item(key = "review") {
                val differences = remember(shownReview, published) { shownReview.changes(published) }
                val numberedChapters =
                    remember(shownReview.manifest) {
                        val numbers = shownReview.manifest.chapterNumbers()
                        shownReview.manifest
                            .outline()
                            .map { it.second }
                            .filter { it.articleId != null }
                            .map { it to numbers[it.id] }
                    }
                SpaceCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.spaceReviewChangesTitle,
                                style = spaceSectionStyle(),
                                color = spaceOnSurfaceColor(),
                                modifier = Modifier.weight(1f),
                            )
                            SpaceBadge(text = strings.reviewLabel(shownReview.state), tone = SpaceBadgeTone.ACCENT)
                        }
                        if (differences.isEmpty()) {
                            Text(
                                text = strings.spaceNoChangesSincePublish,
                                style = spaceSmallStyle(),
                                color = spaceMutedColor(),
                            )
                        } else {
                            differences.forEach { change ->
                                Text(
                                    text = "· ${strings.changeLabel(change)}",
                                    style = spaceSmallStyle(),
                                    color = spaceOnSurfaceColor(),
                                )
                            }
                        }
                        AppHorizontalDivider()
                        Text(
                            text = strings.spaceReviewChaptersTitle,
                            style = spaceItemStyle(),
                            color = spaceOnSurfaceColor(),
                        )
                        if (numberedChapters.isEmpty()) {
                            Text(
                                text = strings.spaceDirectoryEmpty,
                                style = spaceSmallStyle(),
                                color = spaceMutedColor(),
                            )
                        } else {
                            numberedChapters.forEach { (entry, number) ->
                                ReviewChapterRow(
                                    entry = entry,
                                    number = number,
                                    onClick = { onOpen(SpaceMode.REVIEW, entry.id, shownReview.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewChapterRow(
    entry: SpaceEntry,
    number: Int?,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = number?.let { strings.spaceChapterPrefix(it.toString()) } ?: "—",
            style = spaceLabelStyle(),
            color = spaceMutedColor(),
            modifier = Modifier.width(52.dp),
            maxLines = 1,
        )
        Text(
            text = entry.label.ifBlank { strings.spaceChapterUntitled },
            style = spaceBodyStyle(),
            color = spaceAccentColor(),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SpaceWorkspaceMembersTab(
    spaceId: Uuid,
    workspace: SpaceWorkspace,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
) {
    val strings = LocalStrings.current
    var username by rememberSaveable { mutableStateOf("") }
    var roleName by rememberSaveable { mutableStateOf(SpaceRole.EDITOR.name) }
    val role = SpaceRole.entries.firstOrNull { it.name == roleName } ?: SpaceRole.EDITOR
    val roles = listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER)
    val updatingMember = state.isPending(SpaceRequestError.UpdateMember)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "members") {
            SpaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.spaceMembers,
                        style = spaceSectionStyle(),
                        color = spaceOnSurfaceColor(),
                    )
                    if (workspace.members.isEmpty()) {
                        Text(
                            text = strings.spaceMembersEmpty,
                            style = spaceSmallStyle(),
                            color = spaceMutedColor(),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    workspace.members.forEachIndexed { index, member ->
                        if (index > 0) AppHorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = member.username,
                                style = spaceBodyStyle().copy(fontWeight = FontWeight.Medium),
                                color = spaceOnSurfaceColor(),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            SpaceDropdown(
                                label = strings.roleLabel(member.role),
                                options =
                                    (listOf<SpaceRole?>(null) + roles).map { next ->
                                        next to if (next == null) strings.spaceRemoveAccess else strings.roleLabel(next)
                                    },
                                selected = member.role,
                                onSelect = { next -> runAction { controller.member(spaceId, member.username, next) } },
                                enabled = !updatingMember,
                                modifier = Modifier.widthIn(min = 120.dp, max = 200.dp),
                            )
                        }
                    }
                    AppHorizontalDivider()
                    Text(
                        text = strings.spaceMembersHint,
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                    )
                }
            }
        }
        item(key = "invite") {
            SpaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.spaceMembersInviteTitle,
                        style = spaceSectionStyle(),
                        color = spaceOnSurfaceColor(),
                    )
                    AppTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = strings.spaceUsername,
                        singleLine = true,
                        enabled = !updatingMember,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SpaceDropdown(
                        label = strings.spaceMembersRoleValue(strings.roleLabel(role)),
                        options = roles.map { it to strings.roleLabel(it) },
                        selected = role,
                        onSelect = { roleName = it.name },
                        enabled = !updatingMember,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        ChatAppButton(
                            onClick = {
                                runAction {
                                    if (controller.member(spaceId, username.trim(), role) != null) username = ""
                                }
                            },
                            label = strings.spaceAddMember,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.SM,
                            enabled = username.isNotBlank() && !updatingMember,
                            isLoading = updatingMember,
                        )
                    }
                    Text(
                        text = strings.spaceMemberAddedRemoved,
                        style = spaceLabelStyle(),
                        color = spaceMutedColor(),
                    )
                }
            }
        }
    }
}
