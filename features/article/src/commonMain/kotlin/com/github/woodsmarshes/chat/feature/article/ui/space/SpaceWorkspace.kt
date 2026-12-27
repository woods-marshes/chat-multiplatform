package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.chapterNumbers
import com.github.woodsmarshes.chat.core.contract.dto.article.insertEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntryTo
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.withEntry
import com.github.woodsmarshes.chat.core.data.repository.SpaceErrorScope
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppTabRow
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.article.ui.ArticleReader
import kotlin.uuid.Uuid

private enum class WorkspaceTab { DIRECTORY, PREVIEW, PUBLISH, MEMBERS }

@Immutable
private sealed interface WorkspaceDialog {
    data class VolumeEdit(
        val entry: SpaceEntry?,
        val beforeId: Uuid? = null,
        val afterId: Uuid? = null,
        val parentId: Uuid? = null,
    ) : WorkspaceDialog

    data class DeleteVolume(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class RemoveChapter(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class PickChapter(
        val parentId: Uuid?,
        val beforeId: Uuid? = null,
        val afterId: Uuid? = null,
    ) : WorkspaceDialog

    data class EditChapter(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class Version(
        val entry: SpaceEntry,
    ) : WorkspaceDialog

    data class MoveChapter(
        val entry: SpaceEntry,
    ) : WorkspaceDialog
}

@Immutable
private sealed interface DirectoryRow {
    data object Unnumbered : DirectoryRow

    data class Volume(
        val entry: SpaceEntry,
        val collapsed: Boolean,
        val hasChildren: Boolean,
        val depth: Int,
    ) : DirectoryRow

    data class Chapter(
        val entry: SpaceEntry,
        val depth: Int,
    ) : DirectoryRow

    data class EmptyVolume(
        val entry: SpaceEntry,
        val depth: Int,
    ) : DirectoryRow
}

/** Book page inside a book: directory, reader preview, publish and members. */
@Composable
internal fun SpaceWorkspace(
    spaceId: Uuid,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    onOpen: (SpaceMode, Uuid?, Uuid?) -> Unit,
) {
    val strings = LocalStrings.current
    val workspace = state.workspace
    val error = state.errorFor(SpaceErrorScope.Workspace)
    if (workspace == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error != null) {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = strings.spaceErrorOpenWorkspace,
                    body = strings.errorLabel(error),
                    actionLabel = strings.retry,
                    onAction = { runAction { controller.manage(spaceId) } },
                )
            } else {
                AppProgressIndicator(size = 28.dp)
            }
        }
        return
    }
    if (workspace.role == SpaceRole.READER) {
        val published = workspace.published
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (published != null) {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = published.manifest.title,
                    body = strings.spaceNoEditPermission,
                    actionLabel = strings.spaceTabPreview,
                    onAction = { onOpen(SpaceMode.RESTRICTED, null, null) },
                )
            } else {
                SpaceNotice(text = strings.spaceNoEditPermission)
            }
        }
        return
    }
    val draft = state.draft
    val editable = draft != null
    val dirty = remember(draft, workspace.draft) { draft != null && draft != workspace.draft }
    val tabs =
        remember(workspace.role, editable) {
            buildList {
                if (editable) add(WorkspaceTab.DIRECTORY)
                add(WorkspaceTab.PREVIEW)
                add(WorkspaceTab.PUBLISH)
                if (workspace.role == SpaceRole.OWNER) add(WorkspaceTab.MEMBERS)
            }
        }
    var selectedTabName by rememberSaveable(workspace.role, editable) {
        mutableStateOf(if (editable) WorkspaceTab.DIRECTORY.name else WorkspaceTab.PUBLISH.name)
    }
    val selectedTab = tabs.firstOrNull { it.name == selectedTabName } ?: tabs.first()
    val currentTab = if (selectedTab in tabs) selectedTab else tabs.first()
    var selectedEntryIdValue by rememberSaveable(spaceId) { mutableStateOf<String?>(null) }
    val selectedEntryId = selectedEntryIdValue?.let(Uuid::parseOrNull)
    var dialog by remember { mutableStateOf<WorkspaceDialog?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(spacePageColor())) {
        AppTabRow(
            tabs = tabs.map { workspaceTabLabel(it, strings) },
            selectedTabIndex = tabs.indexOf(currentTab),
            onTabSelected = { selectedTabName = tabs[it].name },
        )
        AppHorizontalDivider()
        if (error != null) {
            SpaceNotice(
                text = strings.errorLabel(error),
                isError = true,
                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 10.dp),
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (currentTab) {
                WorkspaceTab.DIRECTORY -> {
                    if (draft != null) {
                        DirectoryTab(
                            spaceId = spaceId,
                            workspace = workspace,
                            draft = draft,
                            dirty = dirty,
                            state = state,
                            controller = controller,
                            runAction = runAction,
                            selectedEntryId = selectedEntryId,
                            onSelectEntry = { selectedEntryIdValue = it?.toString() },
                            onDialog = { dialog = it },
                        )
                    }
                }

                WorkspaceTab.PREVIEW -> {
                    val shownReview = workspace.review?.takeIf { it.state != SpaceReviewState.PUBLISHED }
                    val manifest = draft ?: shownReview?.manifest ?: workspace.published?.manifest
                    if (manifest != null) {
                        val previewButton =
                            when {
                                draft != null && workspace.published != null -> {
                                    PreviewAction(strings.spaceReadPublishedSpace) {
                                        onOpen(SpaceMode.RESTRICTED, null, null)
                                    }
                                }

                                draft != null && shownReview != null -> {
                                    PreviewAction(strings.spaceReviewPreview) {
                                        onOpen(SpaceMode.REVIEW, null, shownReview.id)
                                    }
                                }

                                draft == null && shownReview != null -> {
                                    PreviewAction(strings.spaceReviewPreview) {
                                        onOpen(SpaceMode.REVIEW, null, shownReview.id)
                                    }
                                }

                                workspace.published != null -> {
                                    PreviewAction(strings.spaceReadPublishedSpace) {
                                        onOpen(SpaceMode.RESTRICTED, null, null)
                                    }
                                }

                                else -> {
                                    null
                                }
                            }
                        val published = workspace.published
                        val draftMatchesPublished =
                            draft != null &&
                                published != null &&
                                draft == published.manifest &&
                                !workspace.hasUnpublishedChanges
                        val showsPublished =
                            draftMatchesPublished ||
                                (
                                    draft == null &&
                                        shownReview == null &&
                                        published != null &&
                                        manifest == published.manifest
                                )
                        val badgeText =
                            when {
                                showsPublished -> strings.spacePublishedVersionBadge
                                draft != null -> strings.spaceDraftVersionBadge
                                shownReview != null -> strings.spaceReviewVersionBadge
                                else -> strings.spacePublishedVersionBadge
                            }
                        val badgeTone =
                            when {
                                showsPublished -> SpaceBadgeTone.SUCCESS
                                draft != null -> SpaceBadgeTone.NEUTRAL
                                shownReview != null -> SpaceBadgeTone.WARNING
                                else -> SpaceBadgeTone.SUCCESS
                            }
                        SpaceWorkspacePreviewTab(
                            workspace = workspace,
                            manifest = manifest,
                            badgeText = badgeText,
                            badgeTone = badgeTone,
                            previewAction = previewButton,
                            onChapterClick = { entry ->
                                when {
                                    draft != null -> {
                                        selectedEntryIdValue = entry.id.toString()
                                        selectedTabName = WorkspaceTab.DIRECTORY.name
                                    }

                                    shownReview != null -> {
                                        onOpen(SpaceMode.REVIEW, entry.id, shownReview.id)
                                    }

                                    else -> {
                                        onOpen(SpaceMode.RESTRICTED, entry.id, null)
                                    }
                                }
                            },
                        )
                    }
                }

                WorkspaceTab.PUBLISH -> {
                    SpaceWorkspacePublishTab(
                        spaceId = spaceId,
                        state = state,
                        workspace = workspace,
                        draft = draft,
                        dirty = dirty,
                        controller = controller,
                        runAction = runAction,
                        onOpen = onOpen,
                    )
                }

                WorkspaceTab.MEMBERS -> {
                    SpaceWorkspaceMembersTab(
                        spaceId = spaceId,
                        workspace = workspace,
                        state = state,
                        controller = controller,
                        runAction = runAction,
                    )
                }
            }
        }
    }

    if (dialog != null && draft != null) {
        WorkspaceDialogs(
            dialog = dialog!!,
            draft = draft,
            spaceId = spaceId,
            state = state,
            controller = controller,
            onDismiss = { dialog = null },
            onSelected = { selectedEntryIdValue = it?.toString() },
            onDialogChange = { dialog = it },
        )
    }
}

private fun workspaceTabLabel(
    tab: WorkspaceTab,
    strings: com.github.woodsmarshes.chat.lyricist.Strings,
): String =
    when (tab) {
        WorkspaceTab.DIRECTORY -> strings.spaceTabDirectory
        WorkspaceTab.PREVIEW -> strings.spaceTabPreview
        WorkspaceTab.PUBLISH -> strings.spaceTabPublish
        WorkspaceTab.MEMBERS -> strings.spaceTabMembers
    }

@Composable
private fun WorkspaceDialogs(
    dialog: WorkspaceDialog,
    draft: SpaceManifest,
    spaceId: Uuid,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    onDismiss: () -> Unit,
    onSelected: (Uuid?) -> Unit,
    onDialogChange: (WorkspaceDialog?) -> Unit,
) {
    val strings = LocalStrings.current
    when (dialog) {
        is WorkspaceDialog.VolumeEdit -> {
            SpaceTextInputDialog(
                title = if (dialog.entry == null) strings.spaceNewVolume else strings.spaceRenameVolume,
                label = strings.spaceVolumeName,
                confirmLabel = strings.spaceApply,
                initialValue = dialog.entry?.label.orEmpty(),
                onConfirm = { label ->
                    val next =
                        if (dialog.entry != null) {
                            draft.withEntry(dialog.entry.copy(label = label))
                        } else {
                            draft.insertEntry(
                                SpaceEntry(id = Uuid.random(), label = label, parentId = dialog.parentId),
                                beforeId = dialog.beforeId,
                                afterId = dialog.afterId,
                            )
                        }
                    controller.change(next)
                    onDialogChange(null)
                },
                onDismiss = onDismiss,
            )
        }

        is WorkspaceDialog.DeleteVolume -> {
            SpaceDialog(
                title = strings.spaceDeleteVolumeConfirm,
                summary = strings.spaceDeleteVolumeConfirmBody,
                onDismiss = onDismiss,
                confirmLabel = strings.spaceDeleteVolume,
                onConfirm = {
                    controller.change(draft.copy(entries = draft.entries.filterNot { it.id == dialog.entry.id }))
                    onDialogChange(null)
                },
                confirmDanger = true,
                dismissLabel = strings.cancel,
            )
        }

        is WorkspaceDialog.RemoveChapter -> {
            SpaceDialog(
                title = strings.spaceRemoveChapterTitle,
                summary = strings.spaceRemoveChapterConfirm,
                onDismiss = onDismiss,
                confirmLabel = strings.spaceRemoveFromBook,
                onConfirm = {
                    controller.change(draft.copy(entries = draft.entries.filterNot { it.id == dialog.entry.id }))
                    onDialogChange(null)
                },
                confirmDanger = true,
                dismissLabel = strings.cancel,
            )
        }

        is WorkspaceDialog.PickChapter -> {
            SpaceArticlePickerDialog(
                draft = draft,
                choices = state.choices,
                onSelect = { choice ->
                    val entry =
                        SpaceEntry(
                            id = Uuid.random(),
                            label = choice.title,
                            parentId = dialog.parentId,
                            articleId = choice.articleId,
                            revisionId = choice.revisionId,
                            numbered = true,
                        )
                    controller.change(draft.insertEntry(entry, beforeId = dialog.beforeId, afterId = dialog.afterId))
                    onSelected(entry.id)
                    onDialogChange(null)
                },
                onDismiss = onDismiss,
            )
        }

        is WorkspaceDialog.EditChapter -> {
            SpaceChapterEditDialog(
                entry = dialog.entry,
                busy = false,
                onSave = { label, tags ->
                    controller.change(draft.withEntry(dialog.entry.copy(label = label, tags = tags)))
                    onDialogChange(null)
                },
                onDismiss = onDismiss,
            )
        }

        is WorkspaceDialog.Version -> {
            SpaceVersionPickerDialog(
                entry = dialog.entry,
                versions = state.choices.filter { it.articleId == dialog.entry.articleId },
                onSelect = { choice ->
                    controller.change(draft.withEntry(dialog.entry.copy(revisionId = choice.revisionId)))
                    onDialogChange(null)
                },
                onDismiss = onDismiss,
            )
        }

        is WorkspaceDialog.MoveChapter -> {
            SpaceMoveChapterDialog(
                entry = dialog.entry,
                draft = draft,
                onMove = { parentId ->
                    controller.change(draft.moveEntryTo(dialog.entry.id, parentId))
                    onDialogChange(null)
                },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun DirectoryTab(
    spaceId: Uuid,
    workspace: SpaceWorkspace,
    draft: SpaceManifest,
    dirty: Boolean,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    selectedEntryId: Uuid?,
    onSelectEntry: (Uuid?) -> Unit,
    onDialog: (WorkspaceDialog) -> Unit,
) {
    val strings = LocalStrings.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 760.dp
        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                DirectoryPane(
                    spaceId = spaceId,
                    workspace = workspace,
                    draft = draft,
                    dirty = dirty,
                    state = state,
                    controller = controller,
                    runAction = runAction,
                    selectedEntryId = selectedEntryId,
                    onSelectEntry = onSelectEntry,
                    onDialog = onDialog,
                    modifier = Modifier.weight(0.44f).fillMaxHeight(),
                )
                Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(spaceBorderColor()))
                ChapterPreviewPane(
                    spaceId = spaceId,
                    workspace = workspace,
                    draft = draft,
                    state = state,
                    controller = controller,
                    runAction = runAction,
                    selectedEntryId = selectedEntryId,
                    modifier = Modifier.weight(0.56f).fillMaxHeight(),
                )
            }
        } else {
            val selected = selectedEntryId?.let { id -> draft.entries.firstOrNull { it.id == id && it.articleId != null } }
            if (selected != null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChatAppButton(
                            onClick = { onSelectEntry(null) },
                            label = strings.spaceBackToDirectory,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                        )
                    }
                    ChapterPreviewPane(
                        spaceId = spaceId,
                        workspace = workspace,
                        draft = draft,
                        state = state,
                        controller = controller,
                        runAction = runAction,
                        selectedEntryId = selectedEntryId,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            } else {
                DirectoryPane(
                    spaceId = spaceId,
                    workspace = workspace,
                    draft = draft,
                    dirty = dirty,
                    state = state,
                    controller = controller,
                    runAction = runAction,
                    selectedEntryId = selectedEntryId,
                    onSelectEntry = onSelectEntry,
                    onDialog = onDialog,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun DirectoryPane(
    spaceId: Uuid,
    workspace: SpaceWorkspace,
    draft: SpaceManifest,
    dirty: Boolean,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    selectedEntryId: Uuid?,
    onSelectEntry: (Uuid?) -> Unit,
    onDialog: (WorkspaceDialog) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val canAddArticles = workspace.role == SpaceRole.OWNER
    var collapsedValues by rememberSaveable(spaceId) { mutableStateOf(listOf<String>()) }
    val collapsed = remember(collapsedValues) { collapsedValues.mapNotNull(Uuid::parseOrNull).toSet() }
    val outline = remember(draft.entries) { draft.outline() }
    val numbers = remember(draft.entries) { draft.chapterNumbers() }
    val hasVolumes = outline.any { it.second.articleId == null }
    val visibleVolumeCount = remember(outline) { outline.count { it.second.articleId == null } }
    val visibleChapterCount = remember(outline) { outline.count { it.second.articleId != null } }
    val childrenByParent = remember(draft.entries) { draft.entries.filter { it.parentId != null }.groupBy { it.parentId } }
    val rows =
        remember(outline, collapsed, hasVolumes, childrenByParent) {
            buildList {
                var unnumberedAdded = false
                outline.forEach { (depth, entry) ->
                    val ancestors = draft.breadcrumb(entry.id).dropLast(1)
                    if (ancestors.any { it.id in collapsed }) return@forEach
                    if (entry.articleId == null) {
                        val children = childrenByParent[entry.id].orEmpty()
                        add(DirectoryRow.Volume(entry, entry.id in collapsed, children.isNotEmpty(), depth))
                        if (entry.id !in collapsed && children.isEmpty()) {
                            add(DirectoryRow.EmptyVolume(entry, depth))
                        }
                    } else {
                        if (hasVolumes && depth == 0 && !unnumberedAdded) {
                            unnumberedAdded = true
                            add(DirectoryRow.Unnumbered)
                        }
                        add(DirectoryRow.Chapter(entry, depth))
                    }
                }
            }
        }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "toolbar") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text =
                            if (visibleVolumeCount > 0) {
                                strings.spaceVolumeCount(visibleVolumeCount.toString(), visibleChapterCount.toString())
                            } else {
                                strings.spaceChapterCount(visibleChapterCount.toString())
                            },
                        style = spaceSectionStyle(),
                        color = spaceOnSurfaceColor(),
                        modifier = Modifier.weight(1f),
                    )
                    if (dirty) {
                        SpaceBadge(text = strings.spaceUnsavedChanges, tone = SpaceBadgeTone.WARNING)
                    }
                    val saving = state.isPending(SpaceRequestError.SaveDirectory)
                    ChatAppButton(
                        onClick = { runAction { controller.save(spaceId) } },
                        label = strings.spaceSave,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                        enabled = dirty && !saving,
                        isLoading = saving,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canAddArticles) {
                        ChatAppButton(
                            onClick = { onDialog(WorkspaceDialog.PickChapter(parentId = null)) },
                            label = strings.spaceAddChapter,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.SM,
                        )
                    }
                    ChatAppButton(
                        onClick = { onDialog(WorkspaceDialog.VolumeEdit(entry = null)) },
                        label = strings.spaceNewVolume,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                    )
                }
                if (!canAddArticles) {
                    SpaceNotice(text = strings.spaceEditorCannotAdd)
                }
            }
        }

        if (draft.entries.isEmpty()) {
            item(key = "empty") {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = strings.spaceDirectoryEmptyTitle,
                    body = if (canAddArticles) strings.spaceDirectoryEmpty else strings.spaceEditorCannotAdd,
                )
            }
        }

        items(
            items = rows,
            key = { row ->
                when (row) {
                    DirectoryRow.Unnumbered -> "unnumbered"
                    is DirectoryRow.Volume -> "volume-${row.entry.id}"
                    is DirectoryRow.Chapter -> "chapter-${row.entry.id}"
                    is DirectoryRow.EmptyVolume -> "empty-volume-${row.entry.id}"
                }
            },
            contentType = { row ->
                when (row) {
                    DirectoryRow.Unnumbered -> "unnumbered"
                    is DirectoryRow.Volume, is DirectoryRow.EmptyVolume -> "volume"
                    is DirectoryRow.Chapter -> "chapter"
                }
            },
        ) { row ->
            when (row) {
                DirectoryRow.Unnumbered -> {
                    Text(
                        text = strings.spaceUnnumbered,
                        style = spaceLabelStyle().copy(fontWeight = FontWeight.Medium),
                        color = spaceMutedColor(),
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }

                is DirectoryRow.Volume -> {
                    val volume = row.entry
                    var menu by remember(volume.id) { mutableStateOf(false) }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    collapsedValues =
                                        if (row.collapsed) {
                                            collapsedValues.filterNot { it == volume.id.toString() }
                                        } else {
                                            collapsedValues + volume.id.toString()
                                        }
                                }.semantics {
                                    stateDescription =
                                        if (row.collapsed) {
                                            strings.spaceStateCollapsed
                                        } else {
                                            strings.spaceStateExpanded
                                        }
                                    role = Role.Button
                                }.heightIn(min = 48.dp)
                                .padding(start = (row.depth * 16).dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = spaceMutedColor(),
                            modifier =
                                Modifier
                                    .size(20.dp)
                                    .graphicsLayer { rotationZ = if (row.collapsed) -90f else 0f },
                        )
                        Text(
                            text = volume.label,
                            style = spaceItemStyle(),
                            color = spaceOnSurfaceColor(),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!volume.numbered) {
                            SpaceBadge(text = strings.spaceOptOutNumbering, tone = SpaceBadgeTone.NEUTRAL)
                        }
                        if (canAddArticles) {
                            SpaceIconButton(
                                icon = Icons.Filled.Add,
                                contentDescription = strings.spaceAddChapterToVolume,
                                onClick = { onDialog(WorkspaceDialog.PickChapter(parentId = volume.id)) },
                            )
                        }
                        Box {
                            SpaceIconButton(
                                icon = Icons.Filled.MoreVert,
                                contentDescription = strings.spaceMoreActions,
                                onClick = { menu = true },
                            )
                            AppDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (canAddArticles) {
                                    AppDropdownMenuItem(
                                        text = strings.spaceAddChapterToVolume,
                                        onClick = {
                                            menu = false
                                            collapsedValues = collapsedValues.filterNot { it == volume.id.toString() }
                                            onDialog(WorkspaceDialog.PickChapter(parentId = volume.id))
                                        },
                                    )
                                }
                                AppDropdownMenuItem(
                                    text = strings.spaceRenameVolume,
                                    onClick = {
                                        menu = false
                                        onDialog(WorkspaceDialog.VolumeEdit(entry = volume))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceInsertVolumeAbove,
                                    onClick = {
                                        menu = false
                                        onDialog(
                                            WorkspaceDialog.VolumeEdit(
                                                entry = null,
                                                beforeId = volume.id,
                                                parentId = volume.parentId,
                                            ),
                                        )
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceInsertVolumeBelow,
                                    onClick = {
                                        menu = false
                                        onDialog(
                                            WorkspaceDialog.VolumeEdit(
                                                entry = null,
                                                afterId = volume.id,
                                                parentId = volume.parentId,
                                            ),
                                        )
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceUp,
                                    enabled = canMoveEntry(draft, volume.id, -1),
                                    onClick = {
                                        menu = false
                                        controller.change(draft.moveEntry(volume.id, -1))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceDown,
                                    enabled = canMoveEntry(draft, volume.id, 1),
                                    onClick = {
                                        menu = false
                                        controller.change(draft.moveEntry(volume.id, 1))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = if (volume.numbered) strings.spaceOptOutNumbering else strings.spaceOptInNumbering,
                                    onClick = {
                                        menu = false
                                        controller.change(draft.withEntry(volume.copy(numbered = !volume.numbered)))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceDeleteVolume,
                                    enabled = !row.hasChildren,
                                    subtitle = if (row.hasChildren) strings.spaceDeleteVolumeNonempty else null,
                                    danger = true,
                                    onClick = {
                                        menu = false
                                        onDialog(WorkspaceDialog.DeleteVolume(volume))
                                    },
                                )
                            }
                        }
                    }
                }

                is DirectoryRow.Chapter -> {
                    val entry = row.entry
                    var menu by remember(entry.id) { mutableStateOf(false) }
                    val selected = selectedEntryId == entry.id
                    val canMove = entry.parentId != null || draft.entries.any { it.articleId == null && it.id != entry.parentId }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = (row.depth * 16).dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) spaceSelectedColor() else androidx.compose.ui.graphics.Color.Transparent)
                                .selectable(
                                    selected = selected,
                                    role = Role.Button,
                                    onClick = { onSelectEntry(entry.id) },
                                ).heightIn(min = 48.dp)
                                .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val number = numbers[entry.id]
                        Text(
                            text = if (number != null) strings.spaceChapterPrefix(number.toString()) else "—",
                            style = spaceLabelStyle(),
                            color = if (selected) spaceOnSelectedColor() else spaceMutedColor(),
                            modifier = Modifier.width(50.dp),
                            maxLines = 1,
                        )
                        Text(
                            text = entry.label.ifBlank { strings.spaceChapterUntitled },
                            style = spaceBodyStyle().copy(fontWeight = FontWeight.Medium),
                            color = if (selected) spaceOnSelectedColor() else spaceOnSurfaceColor(),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box {
                            SpaceIconButton(
                                icon = Icons.Filled.MoreVert,
                                contentDescription = strings.spaceMoreActions,
                                onClick = { menu = true },
                                tint = if (selected) spaceOnSelectedColor() else spaceMutedColor(),
                            )
                            AppDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                AppDropdownMenuItem(
                                    text = strings.spaceEditChapter,
                                    onClick = {
                                        menu = false
                                        onDialog(WorkspaceDialog.EditChapter(entry))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceChangeVersionAction,
                                    onClick = {
                                        menu = false
                                        onDialog(WorkspaceDialog.Version(entry))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceMoveTo,
                                    enabled = canMove,
                                    onClick = {
                                        menu = false
                                        onDialog(WorkspaceDialog.MoveChapter(entry))
                                    },
                                )
                                if (canAddArticles) {
                                    AppDropdownMenuItem(
                                        text = strings.spaceInsertChapterAbove,
                                        onClick = {
                                            menu = false
                                            onDialog(
                                                WorkspaceDialog.PickChapter(
                                                    parentId = entry.parentId,
                                                    beforeId = entry.id,
                                                ),
                                            )
                                        },
                                    )
                                    AppDropdownMenuItem(
                                        text = strings.spaceInsertChapterBelow,
                                        onClick = {
                                            menu = false
                                            onDialog(
                                                WorkspaceDialog.PickChapter(
                                                    parentId = entry.parentId,
                                                    afterId = entry.id,
                                                ),
                                            )
                                        },
                                    )
                                }
                                AppDropdownMenuItem(
                                    text = strings.spaceUp,
                                    enabled = canMoveEntry(draft, entry.id, -1),
                                    onClick = {
                                        menu = false
                                        controller.change(draft.moveEntry(entry.id, -1))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceDown,
                                    enabled = canMoveEntry(draft, entry.id, 1),
                                    onClick = {
                                        menu = false
                                        controller.change(draft.moveEntry(entry.id, 1))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = if (entry.numbered) strings.spaceOptOutNumbering else strings.spaceOptInNumbering,
                                    onClick = {
                                        menu = false
                                        controller.change(draft.withEntry(entry.copy(numbered = !entry.numbered)))
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.spaceRemoveFromBook,
                                    danger = true,
                                    onClick = {
                                        menu = false
                                        onDialog(WorkspaceDialog.RemoveChapter(entry))
                                    },
                                )
                            }
                        }
                    }
                }

                is DirectoryRow.EmptyVolume -> {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = ((row.depth + 1) * 16).dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = strings.spaceVolumeEmpty,
                            style = spaceSmallStyle(),
                            color = spaceMutedColor(),
                            modifier = Modifier.weight(1f),
                        )
                        if (canAddArticles) {
                            ChatAppButton(
                                onClick = { onDialog(WorkspaceDialog.PickChapter(parentId = row.entry.id)) },
                                label = strings.spaceAddChapter,
                                style = ButtonStyle.TEXT,
                                size = ButtonSize.SM,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun canMoveEntry(
    manifest: SpaceManifest,
    id: Uuid,
    offset: Int,
): Boolean {
    val entry = manifest.entries.firstOrNull { it.id == id } ?: return false
    val siblings = manifest.entries.filter { it.parentId == entry.parentId }
    val index = siblings.indexOfFirst { it.id == id }
    return index >= 0 && siblings.getOrNull(index + offset) != null
}

@Composable
private fun ChapterPreviewPane(
    spaceId: Uuid,
    workspace: SpaceWorkspace,
    draft: SpaceManifest,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    selectedEntryId: Uuid?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val selected = selectedEntryId?.let { id -> draft.entries.firstOrNull { it.id == id && it.articleId != null } }
    if (selected == null) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            SpaceEmptyState(
                icon = Icons.Outlined.CollectionsBookmark,
                title = strings.spacePreviewChapterTitle,
                body = strings.spacePreviewSelectChapter,
            )
        }
        return
    }
    val savedEntry =
        workspace.draft?.entries?.firstOrNull {
            it.id == selected.id && it.articleId == selected.articleId && it.revisionId == selected.revisionId
        }
    LaunchedEffect(spaceId, selected.id, selected.revisionId, savedEntry != null) {
        if (savedEntry != null) {
            controller.loadDraftChapter(spaceId, selected.id)
        } else {
            controller.clearDraftChapter()
        }
    }
    val preview =
        state.draftChapter?.takeIf {
            it.entry.id == selected.id && it.entry.revisionId == selected.revisionId
        }
    val source = state.choices.firstOrNull { it.articleId == selected.articleId && it.revisionId == selected.revisionId }
    val number = remember(draft.entries, selected.id) { draft.chapterNumbers()[selected.id] }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpaceBadge(
                    text = number?.let { strings.spaceChapterPrefix(it.toString()) } ?: strings.spaceUnnumbered,
                    tone = if (number != null) SpaceBadgeTone.ACCENT else SpaceBadgeTone.NEUTRAL,
                )
                if (!selected.numbered) {
                    SpaceBadge(text = strings.spaceOptOutNumbering, tone = SpaceBadgeTone.NEUTRAL)
                }
            }
            Text(
                text = selected.label.ifBlank { strings.spaceChapterUntitled },
                style = spaceTitleStyle(),
                color = spaceOnSurfaceColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            source?.let { choice ->
                Text(
                    text = strings.spaceLabelWithValue(choice.title, strings.versionLabel(choice)),
                    style = spaceSmallStyle(),
                    color = spaceMutedColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected.tags.isNotEmpty()) {
                Text(
                    text = selected.tags.joinToString("  ") { "#$it" },
                    style = spaceLabelStyle(),
                    color = spaceAccentColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected != savedEntry) {
                SpaceNotice(text = strings.spacePreviewUnsavedEntry, isWarning = true)
            }
        }
        AppHorizontalDivider()
        when {
            savedEntry == null -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SpaceEmptyState(
                        icon = Icons.Outlined.CollectionsBookmark,
                        title = strings.spacePreviewChapterTitle,
                        body = strings.spacePreviewUnsavedEntry,
                    )
                }
            }

            preview != null -> {
                ArticleReader(
                    content = preview.article.content,
                    target = null,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    title = selected.label,
                    author = preview.article.author.displayNameOrUsername(),
                    date = null,
                )
            }

            state.errorFor(SpaceErrorScope.Chapter) == SpaceRequestError.LoadChapter -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SpaceEmptyState(
                        icon = Icons.Outlined.CollectionsBookmark,
                        title = strings.spaceErrorLoadChapter,
                        body = strings.spaceErrorLoadChapterBody,
                        actionLabel = strings.retry,
                        onAction = { runAction { controller.loadDraftChapter(spaceId, selected.id) } },
                    )
                }
            }

            else -> {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppProgressIndicator(size = 26.dp)
                        Text(
                            text = strings.spaceLoadingChapter,
                            style = spaceSmallStyle(),
                            color = spaceMutedColor(),
                        )
                    }
                }
            }
        }
    }
}

private data class PreviewAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
private fun SpaceWorkspacePreviewTab(
    workspace: SpaceWorkspace,
    manifest: SpaceManifest,
    badgeText: String,
    badgeTone: SpaceBadgeTone,
    previewAction: PreviewAction?,
    onChapterClick: (SpaceEntry) -> Unit,
) {
    val strings = LocalStrings.current
    val author = workspace.review?.author ?: workspace.published?.author
    Box(modifier = Modifier.fillMaxSize()) {
        SpaceBookPage(
            manifest = manifest,
            authorName = author?.displayNameOrUsername(),
            badgeText = badgeText,
            badgeTone = badgeTone,
            onChapterClick = onChapterClick,
            onStartReading = null,
            topContent = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpaceNotice(text = strings.spacePreviewReadingTip)
                    if (previewAction != null) {
                        ChatAppButton(
                            onClick = previewAction.onClick,
                            label = previewAction.label,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.SM,
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
