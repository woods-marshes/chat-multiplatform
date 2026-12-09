package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.article.changes
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.withEntry
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

private enum class SpaceStage { DRAFT, IN_REVIEW, APPROVED, PUBLISHED }

private val SpaceWorkspace.stage: SpaceStage
    get() =
        when (review?.state) {
            SpaceReviewState.PENDING -> SpaceStage.IN_REVIEW
            SpaceReviewState.APPROVED -> SpaceStage.APPROVED
            SpaceReviewState.PUBLISHED -> SpaceStage.PUBLISHED
            else -> SpaceStage.DRAFT
        }

/**
 * The book builder.
 *
 * The previous screen mixed editing, reviewing, publishing and member management into one
 * column of identical text buttons, so nobody could tell which step they were on. The
 * pipeline is now explicit, and every stage exposes exactly one primary action.
 */
@Composable
internal fun SpaceWorkspace(
    spaceId: Uuid,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    onOpen: (SpaceMode, Uuid?, Uuid?) -> Unit,
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val workspace = state.workspace
    val error = state.error
    var editor by remember { mutableStateOf<EntryEditor?>(null) }

    if (workspace == null) {
        if (error != null) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                SpaceNotice(
                    text = strings.errorLabel(error),
                    isError = true,
                    actionLabel = strings.retry,
                    onAction = { scope.launch { controller.manage(spaceId) } },
                )
            }
        } else {
            LoadingContent(modifier = Modifier.fillMaxSize())
        }
        return
    }

    val draft = state.draft
    val dirty = draft != null && draft != workspace.draft
    val canAddArticles = workspace.role == SpaceRole.OWNER

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SpacePipelineCard(workspace = workspace, dirty = dirty) }

        if (error != null) {
            item { SpaceCard { SpaceNotice(text = strings.errorLabel(error), isError = true) } }
        }

        if (draft == null) {
            item { SpaceCard { SpaceNotice(text = strings.spaceNoEditPermission) } }
        } else {
            item {
                SpaceCard {
                    SpaceSectionHeader(
                        title = strings.spaceDirectoryTitle,
                        trailing = {
                            SpaceBadge(
                                text = if (dirty) strings.spaceUnsavedChanges else strings.spaceAllSaved,
                                emphasized = dirty,
                            )
                        },
                    )
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = { controller.change(draft.copy(title = it)) },
                        label = { Text(strings.spaceSpaceTitle) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (workspace.role == SpaceRole.OWNER) {
                        SpaceSwitchRow(
                            label = if (draft.isPublic) strings.spacePublic else strings.spacePrivate,
                            hint = strings.spaceVisibilityHint,
                            checked = draft.isPublic,
                            onCheckedChange = {
                                controller.change(
                                    draft.copy(isPublic = it, discoverable = if (it) draft.discoverable else false),
                                )
                            },
                        )
                        SpaceSwitchRow(
                            label = if (draft.discoverable) strings.spaceInFeed else strings.spaceNotInFeed,
                            hint = strings.spaceDiscoverableHint,
                            checked = draft.discoverable,
                            enabled = draft.isPublic,
                            onCheckedChange = { controller.change(draft.copy(discoverable = it)) },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChatAppButton(
                            onClick = { editor = EntryEditor(SpaceEntry(Uuid.random(), ""), chapter = false) },
                            label = strings.spaceAddGroup,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.SM,
                        )
                        ChatAppButton(
                            onClick = { editor = EntryEditor(SpaceEntry(Uuid.random(), ""), chapter = true) },
                            label = strings.spaceAddChapter,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.SM,
                            enabled = canAddArticles && state.choices.isNotEmpty(),
                        )
                    }
                    if (!canAddArticles) {
                        SpaceNotice(text = strings.spaceEditorCannotAdd)
                    }
                    if (draft.entries.isEmpty()) {
                        SpaceNotice(text = strings.spaceDirectoryEmpty)
                    }
                }
            }

            items(draft.outline(), key = { it.second.id.toString() }) { (depth, entry) ->
                SpaceDirectoryRow(
                    depth = depth,
                    entry = entry,
                    draft = draft,
                    onEdit = { editor = EntryEditor(entry, chapter = entry.articleId != null) },
                    onUp = { controller.change(draft.moveEntry(entry.id, -1)) },
                    onDown = { controller.change(draft.moveEntry(entry.id, 1)) },
                    onRemove = { controller.change(draft.copy(entries = draft.entries.filterNot { it.id == entry.id })) },
                )
            }

            item {
                SpaceCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChatAppButton(
                            onClick = { scope.launch { controller.save(spaceId) } },
                            label = strings.spaceSaveDirectory,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.SM,
                            enabled = dirty && !state.busy,
                            isLoading = state.busy && dirty,
                        )
                        ChatAppButton(
                            onClick = { scope.launch { controller.submit(spaceId) } },
                            label = strings.spaceSubmitDirectoryForReview,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.SM,
                            enabled = !state.busy,
                        )
                    }
                    if (workspace.published != null) {
                        ChatAppButton(
                            onClick = { onOpen(SpaceMode.RESTRICTED, null, null) },
                            label = strings.spaceReadPublishedSpace,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                        )
                    }
                }
            }
        }

        workspace.review?.let { review ->
            item {
                SpaceCard {
                    SpaceSectionHeader(
                        title = strings.spaceReview,
                        trailing = { SpaceBadge(text = strings.reviewLabel(review.state), emphasized = true) },
                    )
                    val differences = review.changes(workspace.published)
                    if (differences.isEmpty()) {
                        SpaceNotice(text = strings.spaceReviewNoChanges)
                    } else {
                        Text(strings.spaceReviewChanges, style = MaterialTheme.typography.labelLarge, color = spaceMuted())
                        differences.forEach { change ->
                            Text(strings.changeLabel(change), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    review.manifest.outline().filter { it.second.articleId != null }.forEach { (depth, item) ->
                        Text(
                            text = "— ".repeat(depth) + item.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = spaceAccent(),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(SpaceMode.REVIEW, item.id, review.id) }
                                    .padding(vertical = 4.dp),
                        )
                    }
                    val canReview =
                        review.state != SpaceReviewState.PUBLISHED &&
                            (
                                workspace.role == SpaceRole.REVIEWER ||
                                    (workspace.role == SpaceRole.OWNER && workspace.members.none { it.role == SpaceRole.REVIEWER })
                            )
                    if (canReview) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChatAppButton(
                                onClick = { scope.launch { controller.decide(spaceId, true) } },
                                label = strings.spaceApprove,
                                style = ButtonStyle.PRIMARY,
                                size = ButtonSize.SM,
                                enabled = !state.busy,
                            )
                            ChatAppButton(
                                onClick = { scope.launch { controller.decide(spaceId, false) } },
                                label = strings.spaceRequestChanges,
                                style = ButtonStyle.DANGER,
                                size = ButtonSize.SM,
                                enabled = !state.busy,
                            )
                        }
                    }
                    if (workspace.role == SpaceRole.OWNER && review.state == SpaceReviewState.APPROVED) {
                        ChatAppButton(
                            onClick = { scope.launch { controller.publish(spaceId) } },
                            label = strings.spacePublishSpace,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.SM,
                            enabled = !state.busy && !dirty,
                            fullWidth = true,
                        )
                        if (dirty) SpaceNotice(text = strings.spacePublishNeedsSave)
                    }
                }
            }
        }

        if (workspace.role == SpaceRole.OWNER) {
            item { SpaceMembersCard(spaceId = spaceId, state = state, controller = controller) }
        }
    }

    editor?.let { current ->
        if (draft != null) {
            SpaceEntryDialog(
                draft = draft,
                editor = current,
                choices = state.choices,
                onChange = { editor = it },
                onConfirm = {
                    controller.change(draft.withEntry(current.entry))
                    editor = null
                },
                onDismiss = { editor = null },
            )
        }
    }
}

@Composable
private fun SpacePipelineCard(
    workspace: SpaceWorkspace,
    dirty: Boolean,
) {
    val strings = LocalStrings.current
    val stage = workspace.stage
    val labels =
        listOf(
            strings.spaceStageDraft,
            strings.spaceStageReview,
            strings.spaceStageApproved,
            strings.spaceStagePublished,
        )
    SpaceCard {
        SpaceSectionHeader(title = strings.spacePipelineTitle)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { index, label ->
                val reached = index <= stage.ordinal
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (reached) spaceAccent() else spaceMuted().copy(alpha = 0.25f),
                        modifier = Modifier.size(22.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = (index + 1).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (reached) spaceSurface() else spaceMuted(),
                            )
                        }
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (index == stage.ordinal) spaceOnSurface() else spaceMuted(),
                        fontWeight = if (index == stage.ordinal) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        val hint =
            when {
                workspace.review?.state == SpaceReviewState.CHANGES_REQUESTED -> strings.spaceStageChangesHint
                stage == SpaceStage.IN_REVIEW -> strings.spaceStageReviewHint
                stage == SpaceStage.APPROVED -> strings.spaceStageApprovedHint
                stage == SpaceStage.PUBLISHED -> strings.spaceStagePublishedHint
                else -> strings.spaceStageDraftHint
            }
        SpaceNotice(text = hint)
        if (dirty) SpaceBadge(text = strings.spaceUnsavedChanges, emphasized = true)
    }
}

@Composable
private fun SpaceSwitchRow(
    label: String,
    hint: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = spaceMuted())
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
private fun SpaceDirectoryRow(
    depth: Int,
    entry: SpaceEntry,
    draft: SpaceManifest,
    onEdit: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val strings = LocalStrings.current
    var menu by remember(entry.id) { mutableStateOf(false) }
    val hasChildren = draft.entries.any { it.parentId == entry.id }
    SpaceCard(modifier = Modifier.padding(start = (depth * 16).dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpaceBadge(text = if (entry.articleId == null) strings.spaceGroup else strings.spaceChapter)
            Text(
                text = entry.label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = strings.spaceMoreActions)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(strings.articleEditFab) },
                        onClick = {
                            menu = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(strings.spaceUp) },
                        onClick = {
                            menu = false
                            onUp()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(strings.spaceDown) },
                        onClick = {
                            menu = false
                            onDown()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(strings.spaceRemove) },
                        enabled = !hasChildren,
                        onClick = {
                            menu = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SpaceMembersCard(
    spaceId: Uuid,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var role by remember { mutableStateOf<SpaceRole?>(SpaceRole.EDITOR) }
    val workspace = state.workspace ?: return

    SpaceCard {
        SpaceSectionHeader(title = strings.spaceMembers)
        if (workspace.members.isEmpty()) {
            SpaceNotice(text = strings.spaceMembersEmpty)
        }
        workspace.members.forEach { member ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(member.username, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                SpaceDropdown(
                    label = strings.roleLabel(member.role),
                    options =
                        listOf<Pair<SpaceRole?, String>>(null to strings.spaceRemoveAccess) +
                            listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER).map { it to strings.roleLabel(it) },
                    onSelect = { next -> scope.launch { controller.member(spaceId, member.username, next) } },
                )
            }
        }
        Text(strings.spaceMembersHint, style = MaterialTheme.typography.bodySmall, color = spaceMuted())
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text(strings.spaceUsername) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SpaceDropdown(
                label = strings.roleLabel(role),
                options =
                    listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER).map<SpaceRole, Pair<SpaceRole?, String>> {
                        it to strings.roleLabel(it)
                    },
                onSelect = { role = it },
            )
            ChatAppButton(
                onClick = {
                    scope.launch {
                        if (controller.member(spaceId, username.trim(), role) != null) username = ""
                    }
                },
                label = strings.spaceAddMember,
                style = ButtonStyle.SECONDARY,
                size = ButtonSize.SM,
                enabled = username.isNotBlank() && !state.busy,
            )
        }
    }
}
