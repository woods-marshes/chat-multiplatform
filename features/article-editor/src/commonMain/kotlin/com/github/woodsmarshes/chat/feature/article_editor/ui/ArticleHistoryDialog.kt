package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentLayout
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.put

@Composable
internal fun ArticleHistoryDialog(
    session: ArticleNativeEditorSession,
    onCreateProposal: (revisionId: String, revisionTitle: String) -> Unit,
    onClose: () -> Unit,
    onSwitchRoom: (roomUuid: String, mainRoom: Boolean) -> Unit,
) {
    val backDispatcher = remember { ArticleWorkspaceBackDispatcher() }
    val strings = LocalStrings.current
    ArticleWorkspaceShell(
        paneTitle = strings.articleHistoryWorkspaceTitle,
        onDismissRequest = { backDispatcher.dispatch(onClose) },
    ) { modifier ->
        ArticleHistoryWorkspace(
            session = session,
            onCreateProposal = onCreateProposal,
            onClose = onClose,
            onSwitchRoom = onSwitchRoom,
            backDispatcher = backDispatcher,
            modifier = modifier,
        )
    }
}

private enum class HistoryViewMode {
    DIFF,
    CONTENT,
    ;

    fun label(strings: Strings): String =
        when (this) {
            DIFF -> strings.articleHistoryViewDiff
            CONTENT -> strings.articleHistoryViewContent
        }
}

private sealed interface HistoryConfirmAction {
    val revision: RevisionSummary

    data class Restore(
        override val revision: RevisionSummary,
    ) : HistoryConfirmAction

    data class RevertMerge(
        override val revision: RevisionSummary,
    ) : HistoryConfirmAction
}

@Composable
private fun ArticleHistoryWorkspace(
    session: ArticleNativeEditorSession,
    onCreateProposal: (revisionId: String, revisionTitle: String) -> Unit,
    onClose: () -> Unit,
    onSwitchRoom: (roomUuid: String, mainRoom: Boolean) -> Unit,
    backDispatcher: ArticleWorkspaceBackDispatcher,
    modifier: Modifier = Modifier,
) {
    val currentOnSwitchRoom = rememberUpdatedState(onSwitchRoom)
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val strings = LocalStrings.current

    var loading by remember(session) { mutableStateOf(true) }
    var listData by remember(session) { mutableStateOf<ArticleHistoryList?>(null) }
    var listError by remember(session) { mutableStateOf<String?>(null) }
    var refreshToken by remember(session) { mutableIntStateOf(0) }
    var busy by remember(session) { mutableStateOf(false) }
    var actionError by remember(session) { mutableStateOf<String?>(null) }
    var selectedRevisionId by remember(session) { mutableStateOf<String?>(null) }
    var compactDetail by remember(session) { mutableStateOf(false) }
    var confirmAction by remember(session) { mutableStateOf<HistoryConfirmAction?>(null) }
    var snapshotRetryToken by remember(session) { mutableIntStateOf(0) }
    var viewMode by remember(session) { mutableStateOf(HistoryViewMode.CONTENT) }
    val snapshotLoads = remember(session) { mutableStateMapOf<String, SnapshotLoad>() }
    val listState = rememberLazyListState()
    val detailListState = rememberLazyListState()

    LaunchedEffect(session, refreshToken) {
        loading = true
        listError = null
        try {
            val data =
                session.historyCommand {
                    put("action", "list")
                }
            listData = parseArticleHistoryList(data)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            listError = friendlyHistoryError(failure, strings, strings.articleHistoryErrorLoad)
        } finally {
            loading = false
        }
    }

    val mainLineRevisions = remember(listData) { listData?.mainLineRevisions().orEmpty() }
    val mainLineIds = remember(mainLineRevisions) { mainLineRevisions.map { it.id } }
    val currentSnapshot = session.binding.snapshot
    val currentDocument = remember(currentSnapshot.document) { currentSnapshot.document.toTiptapDocument() }
    val currentRevision = currentSnapshot.revision
    val currentTitle = session.title

    LaunchedEffect(listData, mainLineRevisions) {
        val data = listData ?: return@LaunchedEffect
        val revisions = mainLineRevisions
        if (revisions.isEmpty()) {
            selectedRevisionId = null
            return@LaunchedEffect
        }
        if (revisions.none { it.id == selectedRevisionId }) {
            val head = data.mainHeadId
            val headParent = revisions.firstOrNull { it.id == head }?.parentId
            selectedRevisionId =
                headParent?.takeIf { parent -> revisions.any { it.id == parent } }
                    ?: revisions.firstOrNull { it.id != head }?.id
                    ?: head
                    ?: revisions.first().id
        }
    }

    suspend fun ensureSnapshotLoaded(revisionId: String?) {
        if (revisionId == null || snapshotLoads[revisionId] != null) return
        snapshotLoads[revisionId] = SnapshotLoad.Loading
        try {
            snapshotLoads[revisionId] = fetchRevisionSnapshotLoad(session, revisionId, strings)
        } catch (cancel: CancellationException) {
            if (snapshotLoads[revisionId] is SnapshotLoad.Loading) snapshotLoads.remove(revisionId)
            throw cancel
        }
    }

    LaunchedEffect(session, selectedRevisionId, snapshotRetryToken) {
        ensureSnapshotLoaded(selectedRevisionId)
    }

    LaunchedEffect(session, listState, mainLineIds, snapshotRetryToken) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }
            .collect { visibleIds ->
                visibleIds.forEach { id ->
                    if (id in mainLineIds) ensureSnapshotLoaded(id)
                }
            }
    }

    val selectedRevision = mainLineRevisions.firstOrNull { it.id == selectedRevisionId }
    val selectedSnapshotLoad = selectedRevisionId?.let { snapshotLoads[it] }
    val selectedSnapshot = (selectedSnapshotLoad as? SnapshotLoad.Loaded)?.snapshot
    val selectedTime =
        remember(selectedRevision?.createdAt, strings) {
            revisionTimeLabel(selectedRevision?.createdAt, strings)
        }
    val canCompareSelected = mainLineRevisions.size > 1 && selectedRevision?.id != listData?.mainHeadId
    LaunchedEffect(selectedRevisionId, mainLineRevisions, listData) {
        val revision = mainLineRevisions.firstOrNull { it.id == selectedRevisionId } ?: return@LaunchedEffect
        val canDiff = mainLineRevisions.size > 1 && revision.id != listData?.mainHeadId
        viewMode = if (canDiff) HistoryViewMode.DIFF else HistoryViewMode.CONTENT
    }

    val diffByData by
        produceState<RevisionDiffResult?>(
            initialValue = null,
            selectedSnapshot,
            selectedRevisionId,
            currentRevision,
            currentTitle,
            currentDocument,
            strings,
        ) {
            val snapshot = selectedSnapshot
            val currentDoc = currentDocument
            val currentDocTitle = currentTitle
            value =
                if (snapshot != null) {
                    withContext(AppDispatchers.default) {
                        buildRevisionDiff(
                            baseTitle = snapshot.title,
                            baseDocument = snapshot.document,
                            targetTitle = currentDocTitle,
                            targetDocument = currentDoc,
                            strings = strings,
                        )
                    }
                } else {
                    null
                }
        }

    fun retrySnapshot(revisionId: String) {
        snapshotLoads.remove(revisionId)
        snapshotRetryToken++
    }

    fun copyDiff(text: String) {
        scope.launch {
            try {
                clipboard.setPlainText(text)
                actionError = null
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                actionError = strings.articleHistoryErrorCopyDiff
            }
        }
    }

    fun switchSelection(
        revision: RevisionSummary,
        compact: Boolean,
    ) {
        selectedRevisionId = revision.id
        actionError = null
        if (compact) compactDetail = true
    }

    fun executeConfirmedAction(action: HistoryConfirmAction) {
        if (busy) return
        val data = listData ?: return
        val targetId = data.mainHeadId ?: return
        busy = true
        backDispatcher.isBusy = true
        actionError = null
        scope.launch {
            try {
                val result =
                    session.historyCommand {
                        put("action", if (action is HistoryConfirmAction.RevertMerge) "revert" else "restore")
                        put("revisionId", action.revision.id)
                        put("targetId", targetId)
                    }
                val roomId = result.stringOrNull("roomId")
                if (roomId.isNullOrBlank()) {
                    throw ArticleHistoryException(HistoryClientError.MISSING_DRAFT_ROOM)
                }
                confirmAction = null
                currentOnSwitchRoom.value(roomId, true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Throwable) {
                val raw = failure.message.orEmpty()
                actionError = friendlyHistoryError(failure, strings)
                if (raw.contains("Main changed", ignoreCase = true)) {
                    confirmAction = null
                    refreshToken++
                }
            } finally {
                busy = false
                backDispatcher.isBusy = false
            }
        }
    }

    val articleTitle = session.title.ifBlank { strings.unnamed }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val compact = maxWidth < 840.dp
        val singleRevision = mainLineRevisions.size == 1 && selectedRevision != null
        val showCompactDetail = compact && selectedRevision != null && (compactDetail || singleRevision)

        fun handleBack() {
            if (busy) return
            when {
                confirmAction != null -> {
                    confirmAction = null
                    actionError = null
                }

                compact && compactDetail && !singleRevision -> {
                    compactDetail = false
                }

                else -> {
                    onClose()
                }
            }
        }
        SideEffect {
            backDispatcher.onBack = ::handleBack
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(workspaceSheetColor())
                    .then(
                        if (confirmAction != null) {
                            Modifier.clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                    ),
        ) {
            ArticleWorkspaceHeader(
                title = strings.articleHistoryWorkspaceTitle,
                subtitle =
                    when {
                        listData != null -> {
                            strings.articleHistoryTitleWithCount(
                                articleTitle,
                                mainLineRevisions.size.toString(),
                            )
                        }

                        else -> {
                            strings.articleHistoryTitleOnly(articleTitle)
                        }
                    },
                leading =
                    if (compact && compactDetail && !singleRevision) {
                        {
                            BackHeaderButton(
                                enabled = !busy,
                                onClick = { compactDetail = false },
                                contentDescription = strings.articleHistoryBackToListCd,
                            )
                        }
                    } else {
                        null
                    },
                busy = busy,
                loading = loading && listData != null,
                onRefresh =
                    if (listData != null) {
                        {
                            actionError = null
                            refreshToken++
                        }
                    } else {
                        null
                    },
                onClose = { if (!busy) onClose() },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (!actionError.isNullOrBlank() && confirmAction == null) {
                StatusBanner(
                    message = actionError.orEmpty(),
                    isError = true,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
            if (!listError.isNullOrBlank() && listData != null) {
                StatusBanner(
                    message = listError.orEmpty(),
                    isError = true,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
            AppHorizontalDivider()
            val data = listData
            when {
                data == null && loading -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor())) {
                        HistoryLoadingSkeleton(modifier = Modifier.widthIn(max = 784.dp).align(Alignment.TopCenter).fillMaxWidth())
                    }
                }

                data == null && listError != null -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CenteredStatePane(
                            icon = Icons.Outlined.History,
                            title = strings.articleHistoryErrorLoadTitle,
                            message = listError.orEmpty(),
                            actionLabel = strings.retry,
                            onAction = { refreshToken++ },
                        )
                    }
                }

                data == null -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CenteredStatePane(
                            icon = Icons.Outlined.History,
                            title = strings.articleHistoryEmptyTitle,
                            message = strings.articleHistoryEmptyMessage,
                        )
                    }
                }

                mainLineRevisions.isEmpty() -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CenteredStatePane(
                            icon = Icons.Outlined.History,
                            title = strings.articleHistoryEmptyTitle,
                            message = strings.articleHistoryEmptyMessage,
                        )
                    }
                }

                else -> {
                    if (compact) {
                        if (showCompactDetail) {
                            RevisionDetailPane(
                                data = data,
                                revision = selectedRevision,
                                snapshotLoad = selectedSnapshotLoad,
                                diffResult = diffByData,
                                selectedTime = selectedTime,
                                viewMode = viewMode,
                                canDiff = canCompareSelected,
                                onViewModeChange = { viewMode = it },
                                listState = detailListState,
                                compact = true,
                                busy = busy,
                                onRestore = { confirmAction = HistoryConfirmAction.Restore(selectedRevision) },
                                onRevertMerge = { confirmAction = HistoryConfirmAction.RevertMerge(selectedRevision) },
                                onCreateProposal = {
                                    onCreateProposal(selectedRevision.id, selectedRevision.displayTitle(strings))
                                },
                                onRetrySnapshot = { retrySnapshot(selectedRevision.id) },
                                onCopyDiff = ::copyDiff,
                                modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor()),
                            )
                        } else {
                            RevisionListPane(
                                revisions = mainLineRevisions,
                                data = data,
                                selectedRevisionId = selectedRevisionId,
                                snapshotLoads = snapshotLoads,
                                listState = listState,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                onSelect = { switchSelection(it, compact = true) },
                            )
                        }
                    } else if (singleRevision) {
                        RevisionDetailPane(
                            data = data,
                            revision = selectedRevision,
                            snapshotLoad = selectedSnapshotLoad,
                            diffResult = diffByData,
                            selectedTime = selectedTime,
                            viewMode = viewMode,
                            canDiff = false,
                            onViewModeChange = { viewMode = it },
                            listState = detailListState,
                            compact = false,
                            busy = busy,
                            onRestore = { confirmAction = HistoryConfirmAction.Restore(selectedRevision) },
                            onRevertMerge = { confirmAction = HistoryConfirmAction.RevertMerge(selectedRevision) },
                            onCreateProposal = {
                                onCreateProposal(selectedRevision.id, selectedRevision.displayTitle(strings))
                            },
                            onRetrySnapshot = { retrySnapshot(selectedRevision.id) },
                            onCopyDiff = ::copyDiff,
                            modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor()),
                        )
                    } else {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            RevisionListPane(
                                revisions = mainLineRevisions,
                                data = data,
                                selectedRevisionId = selectedRevisionId,
                                snapshotLoads = snapshotLoads,
                                listState = listState,
                                modifier = Modifier.width(288.dp).fillMaxHeight(),
                                onSelect = { switchSelection(it, compact = false) },
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(workspaceBorderColor()),
                            )
                            if (selectedRevision != null) {
                                RevisionDetailPane(
                                    data = data,
                                    revision = selectedRevision,
                                    snapshotLoad = selectedSnapshotLoad,
                                    diffResult = diffByData,
                                    selectedTime = selectedTime,
                                    viewMode = viewMode,
                                    canDiff = canCompareSelected,
                                    onViewModeChange = { viewMode = it },
                                    listState = detailListState,
                                    compact = false,
                                    busy = busy,
                                    onRestore = { confirmAction = HistoryConfirmAction.Restore(selectedRevision) },
                                    onRevertMerge = { confirmAction = HistoryConfirmAction.RevertMerge(selectedRevision) },
                                    onCreateProposal = {
                                        onCreateProposal(selectedRevision.id, selectedRevision.displayTitle(strings))
                                    },
                                    onRetrySnapshot = { retrySnapshot(selectedRevision.id) },
                                    onCopyDiff = ::copyDiff,
                                    modifier = Modifier.weight(1f).fillMaxHeight().background(workspacePaperColor()),
                                )
                            }
                        }
                    }
                }
            }
        }
        val action = confirmAction
        if (action != null) {
            val time =
                remember(action.revision.createdAt, strings) {
                    revisionTimeLabel(action.revision.createdAt, strings)
                }
            val snapshot = snapshotLoads[action.revision.id]?.let { (it as? SnapshotLoad.Loaded)?.snapshot }
            val isRevert = action is HistoryConfirmAction.RevertMerge
            ArticleConfirmOverlay(
                title = if (isRevert) strings.articleHistoryRevertMergeTitle else strings.articleHistoryRestoreTitle,
                message =
                    if (isRevert) {
                        strings.articleHistoryRevertMergeMessage(time.absolute)
                    } else {
                        val wordText =
                            snapshot
                                ?.let {
                                    strings.articleHistoryWordCountParen(formatWordCount(it.wordCount, strings))
                                }.orEmpty()
                        strings.articleHistoryRestoreMessage(time.absolute, wordText)
                    },
                confirmLabel =
                    if (isRevert) {
                        strings.articleHistoryRevertMergeConfirm
                    } else {
                        strings.articleHistoryRestoreConfirm
                    },
                busy = busy,
                error = actionError,
                onConfirm = { executeConfirmedAction(action) },
                onDismiss = {
                    if (!busy) {
                        confirmAction = null
                        actionError = null
                    }
                },
            )
        }
    }
}

@Composable
private fun RevisionListPane(
    revisions: List<RevisionSummary>,
    data: ArticleHistoryList,
    selectedRevisionId: String?,
    snapshotLoads: Map<String, SnapshotLoad>,
    listState: LazyListState,
    onSelect: (RevisionSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(items = revisions, key = { it.id }) { revision ->
            val selected = revision.id == selectedRevisionId
            val load = snapshotLoads[revision.id]
            val snapshot = (load as? SnapshotLoad.Loaded)?.snapshot
            val time = remember(revision.createdAt, strings) { revisionTimeLabel(revision.createdAt, strings) }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) workspaceControlTrackColor() else Color.Transparent)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(revision) },
                        ).drawBehind {
                            if (selected) {
                                drawRect(
                                    color = colors.primary,
                                    topLeft = Offset.Zero,
                                    size = Size(3.dp.toPx(), size.height),
                                )
                            }
                        },
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = time.absolute,
                            style = workspaceLabelStyle(),
                            color = workspaceMutedColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        RevisionStateBadges(
                            revision = revision,
                            currentHeadId = data.mainHeadId,
                            publishedRevisionId = data.publishedRevisionId,
                            includeMerge = false,
                        )
                    }
                    when (load) {
                        is SnapshotLoad.Loaded -> {
                            Text(
                                text = load.snapshot.summary.ifBlank { strings.articleHistoryNoBody },
                                style = workspaceSmallStyle(),
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta =
                                buildList {
                                    revision.authorName?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    snapshot?.let { add(formatWordCount(it.wordCount, strings)) }
                                    time.relative.takeIf { it.isNotBlank() }?.let { add(it) }
                                }.joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = workspaceLabelStyle(),
                                    color = workspaceMutedColor(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        is SnapshotLoad.Error -> {
                            Text(
                                text = strings.articleHistoryReadRevisionFailedTitle,
                                style = workspaceSmallStyle(),
                                color = workspaceMutedColor(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        else -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(12.dp))
                                SkeletonBlock(Modifier.fillMaxWidth().height(12.dp))
                                SkeletonBlock(Modifier.fillMaxWidth(0.72f).height(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RevisionDetailPane(
    data: ArticleHistoryList,
    revision: RevisionSummary,
    snapshotLoad: SnapshotLoad?,
    diffResult: RevisionDiffResult?,
    selectedTime: RevisionTimeLabel,
    viewMode: HistoryViewMode,
    canDiff: Boolean,
    onViewModeChange: (HistoryViewMode) -> Unit,
    listState: LazyListState,
    compact: Boolean,
    busy: Boolean,
    onRestore: () -> Unit,
    onRevertMerge: () -> Unit,
    onCreateProposal: () -> Unit,
    onRetrySnapshot: () -> Unit,
    onCopyDiff: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val snapshot = (snapshotLoad as? SnapshotLoad.Loaded)?.snapshot
    val isCurrentHead = revision.id == data.mainHeadId
    val isMergeHead = isCurrentHead && revision.mergeParentId != null
    val initial = revision.parentId == null
    val effectiveMode = if (canDiff) viewMode else HistoryViewMode.CONTENT
    val diff = diffResult
    val historyVersionLabel = strings.articleHistoryVersionLabel(selectedTime.compact)
    LaunchedEffect(revision.id, effectiveMode) {
        listState.scrollToItem(0)
    }
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text =
                            if (isCurrentHead) {
                                strings.articleHistoryCurrentHeadTitle
                            } else {
                                strings.articleHistoryVersionTitle
                            },
                        style = workspaceSectionTitleStyle(),
                        color = colors.onSurface,
                    )
                    Text(
                        text =
                            buildList {
                                add(selectedTime.absolute)
                                revision.authorName?.takeIf { it.isNotBlank() }?.let { add(it) }
                                snapshot?.let { add(formatWordCount(it.wordCount, strings)) }
                                if (initial) add(strings.articleHistoryInitialVersion)
                                add(strings.articleHistoryReadonly)
                            }.joinToString(" · "),
                        style = workspaceSmallStyle(),
                        color = workspaceMutedColor(),
                    )
                }
                RevisionStateBadges(
                    revision = revision,
                    currentHeadId = data.mainHeadId,
                    publishedRevisionId = data.publishedRevisionId,
                    includeMerge = true,
                )
            }
            if (canDiff) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WorkspaceUnderlineTabs(
                        tabs = HistoryViewMode.entries.map { it.label(strings) },
                        selectedIndex = effectiveMode.ordinal,
                        onTabSelected = { index -> onViewModeChange(HistoryViewMode.entries[index]) },
                        fillWidth = false,
                    )
                    Spacer(Modifier.weight(1f))
                    if (effectiveMode == HistoryViewMode.DIFF && diff != null) {
                        AppTooltip(text = strings.articleHistoryCopyDiff, position = AppTooltipPosition.Below) {
                            WorkspaceIconButton(
                                icon = Icons.Outlined.ContentCopy,
                                contentDescription = strings.articleHistoryCopyDiff,
                                onClick = {
                                    onCopyDiff(
                                        diff.asClipboardText(
                                            baseLabel = historyVersionLabel,
                                            targetLabel = strings.articleHistoryDraftLabel,
                                            strings = strings,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = TiptapDocumentLayout.ComfortableMaxWidth + 48.dp)
                        .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (snapshotLoad) {
                    is SnapshotLoad.Error -> {
                        item(key = "snapshot-error") {
                            Surface(
                                color = colors.errorContainer,
                                contentColor = colors.onErrorContainer,
                                shape = MaterialTheme.shapes.medium,
                                tonalElevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = strings.articleHistoryReadRevisionFailedTitle,
                                        style = workspaceSectionTitleStyle(),
                                    )
                                    Text(
                                        text = snapshotLoad.message,
                                        style = workspaceSmallStyle(),
                                        color = colors.onErrorContainer,
                                    )
                                    ChatAppButton(
                                        onClick = onRetrySnapshot,
                                        label = strings.retry,
                                        style = ButtonStyle.TEXT,
                                        size = ButtonSize.SM,
                                    )
                                }
                            }
                        }
                    }

                    is SnapshotLoad.Loaded -> {
                        if (effectiveMode == HistoryViewMode.DIFF) {
                            item(key = "diff") {
                                if (diff == null) {
                                    SnapshotLoadingSkeleton()
                                } else {
                                    RevisionDiffContent(
                                        baseLabel = historyVersionLabel,
                                        targetLabel = strings.articleHistoryDraftLabel,
                                        lines = diff.lines,
                                        emptyText = strings.articleHistoryDiffEmpty,
                                    )
                                }
                            }
                        } else {
                            item(key = "content") {
                                RevisionSnapshotCard(snapshot = snapshotLoad.snapshot)
                            }
                        }
                    }

                    else -> {
                        item(key = "snapshot-loading") {
                            SnapshotLoadingSkeleton()
                        }
                    }
                }
            }
        }
        AppHorizontalDivider()
        RevisionDetailFooter(
            data = data,
            snapshotLoaded = snapshot != null,
            isCurrentHead = isCurrentHead,
            isMergeHead = isMergeHead,
            compact = compact,
            busy = busy,
            onRestore = onRestore,
            onRevertMerge = onRevertMerge,
            onCreateProposal = onCreateProposal,
        )
    }
}

@Composable
private fun RevisionDetailFooter(
    data: ArticleHistoryList,
    snapshotLoaded: Boolean,
    isCurrentHead: Boolean,
    isMergeHead: Boolean,
    compact: Boolean,
    busy: Boolean,
    onRestore: () -> Unit,
    onRevertMerge: () -> Unit,
    onCreateProposal: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val owner = data.owner
    val canRestore = owner && !isCurrentHead && snapshotLoaded && !busy && data.mainHeadId != null
    val canPropose = owner && !busy
    val canRevert = owner && isMergeHead && !busy && data.mainHeadId != null
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!owner) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = workspaceMutedColor(),
                )
                Text(
                    text = strings.articleHistoryReadonlyFooter,
                    style = workspaceSmallStyle(),
                    color = workspaceMutedColor(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                val buttonSize = if (compact) ButtonSize.MD else ButtonSize.SM
                if (isMergeHead) {
                    ChatAppButton(
                        onClick = onRevertMerge,
                        label = strings.articleHistoryRevertMergeConfirm,
                        style = ButtonStyle.SECONDARY,
                        size = buttonSize,
                        enabled = canRevert,
                        modifier = if (compact) Modifier.weight(1f) else Modifier,
                        fullWidth = compact,
                    )
                }
                if (!isCurrentHead) {
                    ChatAppButton(
                        onClick = onRestore,
                        label = strings.articleHistoryRestoreConfirm,
                        style = ButtonStyle.SECONDARY,
                        size = buttonSize,
                        enabled = canRestore,
                        modifier = if (compact) Modifier.weight(1f) else Modifier,
                        fullWidth = compact,
                    )
                }
                ChatAppButton(
                    onClick = onCreateProposal,
                    label = strings.articleHistoryActionCreateProposal,
                    style = ButtonStyle.PRIMARY,
                    size = buttonSize,
                    enabled = canPropose,
                    modifier = if (compact) Modifier.weight(1f) else Modifier,
                    fullWidth = compact,
                )
            }
            if (!snapshotLoaded && !isCurrentHead) {
                Text(
                    text = strings.articleHistorySnapshotNotReady,
                    style = workspaceLabelStyle(),
                    color = workspaceMutedColor(),
                )
            }
        }
    }
}
