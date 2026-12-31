package com.github.woodsmarshes.chat.feature.articleeditor.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.components.AppTooltipPosition
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
internal fun ArticleProposalDialog(
    session: ArticleNativeEditorSession,
    currentUserId: String?,
    initialBaseRevisionId: String? = null,
    initialBaseTitle: String? = null,
    initialBranchId: String? = null,
    initialRoomId: String? = null,
    onClose: () -> Unit,
    onSwitchRoom: (roomUuid: String, mainRoom: Boolean) -> Unit,
) {
    val backDispatcher = remember { ArticleWorkspaceBackDispatcher() }
    val strings = LocalStrings.current
    ArticleWorkspaceShell(
        paneTitle = strings.articleProposalWorkspaceTitle,
        onDismissRequest = { backDispatcher.dispatch(onClose) },
    ) { modifier ->
        ArticleProposalWorkspace(
            session = session,
            currentUserId = currentUserId,
            initialBaseRevisionId = initialBaseRevisionId,
            initialBaseTitle = initialBaseTitle,
            initialBranchId = initialBranchId,
            initialRoomId = initialRoomId,
            onClose = onClose,
            onSwitchRoom = onSwitchRoom,
            backDispatcher = backDispatcher,
            modifier = modifier,
        )
    }
}

private enum class ProposalFilter {
    ACTIVE,
    ATTENTION,
    CLOSED,
}

private fun ProposalFilter.label(strings: Strings): String =
    when (this) {
        ProposalFilter.ACTIVE -> strings.articleProposalFilterActive
        ProposalFilter.ATTENTION -> strings.articleProposalFilterAttention
        ProposalFilter.CLOSED -> strings.articleProposalFilterClosed
    }

private enum class ProposalDetailTab {
    CONTENT,
    DIFF,
    ;

    fun label(strings: Strings): String =
        when (this) {
            CONTENT -> strings.articleProposalTabContent
            DIFF -> strings.articleProposalTabDiff
        }
}

internal data class ConflictChoice(
    val side: String,
    val manualText: String = "",
)

@Immutable
internal data class ResolutionValidation(
    val resolutions: JsonObject?,
    val errors: Map<String, String>,
    val allChosen: Boolean,
)

@Composable
private fun ArticleProposalWorkspace(
    session: ArticleNativeEditorSession,
    currentUserId: String?,
    initialBaseRevisionId: String?,
    initialBaseTitle: String?,
    initialBranchId: String?,
    initialRoomId: String?,
    onClose: () -> Unit,
    onSwitchRoom: (roomUuid: String, mainRoom: Boolean) -> Unit,
    backDispatcher: ArticleWorkspaceBackDispatcher,
    modifier: Modifier = Modifier,
) {
    val currentOnSwitchRoom = rememberUpdatedState(onSwitchRoom)
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val strings = LocalStrings.current
    val online = session.isAuthenticated && !session.isRevoked
    val writable = session.isWritable && online

    var loading by remember(session) { mutableStateOf(true) }
    var listData by remember(session) { mutableStateOf<ArticleHistoryList?>(null) }
    var listError by remember(session) { mutableStateOf<String?>(null) }
    var listStale by remember(session) { mutableStateOf(false) }
    var refreshToken by remember(session) { mutableIntStateOf(0) }
    var busy by remember(session) { mutableStateOf(false) }
    var actionError by remember(session) { mutableStateOf<String?>(null) }
    var notice by remember(session) { mutableStateOf<String?>(null) }
    var selectedBranchId by remember(session) { mutableStateOf(initialBranchId) }
    var initialSelectionApplied by remember(session) { mutableStateOf(false) }
    var compactDetail by remember(session) { mutableStateOf(false) }
    var filter by remember(session) { mutableStateOf(ProposalFilter.ACTIVE) }
    val listState = rememberLazyListState()
    val detailScrollState = rememberScrollState()

    var showCreate by remember(session) { mutableStateOf(initialBaseRevisionId != null) }
    val createNameState = remember(session) { mutableStateOf("") }
    var createBaseId by remember(session) { mutableStateOf(initialBaseRevisionId) }
    var createNameError by remember(session) { mutableStateOf<String?>(null) }
    var createError by remember(session) { mutableStateOf<String?>(null) }

    var detailTab by remember(session) { mutableStateOf(ProposalDetailTab.CONTENT) }
    var snapshotRetryToken by remember(session) { mutableIntStateOf(0) }
    val snapshotLoads = remember(session) { mutableStateMapOf<String, SnapshotLoad>() }
    var inviteFormOpen by remember(session) { mutableStateOf(false) }
    val inviteNameState = remember(session) { mutableStateOf("") }
    var submitOverlayOpen by remember(session) { mutableStateOf(false) }
    var submitReviewerName by remember(session) { mutableStateOf("") }
    var submitError by remember(session) { mutableStateOf<String?>(null) }
    var pendingWithdrawId by remember(session) { mutableStateOf<String?>(null) }
    var pendingEditBranchId by remember(session) { mutableStateOf<String?>(null) }

    var mergeActive by remember(session) { mutableStateOf(false) }
    var mergePreview by remember(session) { mutableStateOf<JsonObject?>(null) }
    val mergeChoicesState = remember(session) { mutableStateOf<Map<String, ConflictChoice>>(emptyMap()) }
    val mergeManualErrorsState = remember(session) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var mergeResolutions by remember(session) { mutableStateOf<JsonObject?>(null) }
    var mergeConfirmOpen by remember(session) { mutableStateOf(false) }

    LaunchedEffect(session, refreshToken) {
        loading = true
        listError = null
        try {
            val data =
                session.historyCommand {
                    put("action", "list")
                }
            listData = parseArticleHistoryList(data)
            listStale = false
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            listError = friendlyHistoryError(failure, strings, strings.articleProposalErrorLoad)
            if (listData != null) listStale = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(listData) {
        val data = listData ?: return@LaunchedEffect
        val proposals = data.proposals
        if (data.owner && showCreate) {
            val mainRevisions = data.mainLineRevisions()
            if (createBaseId == null || mainRevisions.none { it.id == createBaseId }) {
                createBaseId =
                    initialBaseRevisionId?.takeIf { id -> mainRevisions.any { it.id == id } }
                        ?: data.mainHeadId?.takeIf { id -> mainRevisions.any { it.id == id } }
                        ?: mainRevisions.firstOrNull()?.id
            }
        }
        if (!data.owner && showCreate) {
            showCreate = false
            createError = null
        }
        val namedInitial =
            initialBranchId?.let { id -> proposals.firstOrNull { it.id == id } }
        val roomInitial =
            if (!initialSelectionApplied && namedInitial == null) {
                initialRoomId?.let { room ->
                    data.findProposalForRoom(room) ?: data.findProposalForReviewRoom(room)
                }
            } else {
                null
            }
        val preferred = namedInitial ?: roomInitial
        if (!initialSelectionApplied) {
            if (preferred != null) {
                selectedBranchId = preferred.id
                filter =
                    if (preferred.status().isClosed) {
                        ProposalFilter.CLOSED
                    } else {
                        ProposalFilter.ACTIVE
                    }
                compactDetail = true
            } else if (!data.owner && proposals.size == 1) {
                selectedBranchId = proposals.single().id
                compactDetail = true
            }
            initialSelectionApplied = true
        }
        if (selectedBranchId == null || proposals.none { it.id == selectedBranchId }) {
            selectedBranchId = preferred?.id ?: proposals.firstOrNull()?.id
        }
    }

    LaunchedEffect(selectedBranchId) {
        detailTab = ProposalDetailTab.CONTENT
        inviteFormOpen = false
        inviteNameState.value = ""
        submitOverlayOpen = false
        submitReviewerName = ""
        submitError = null
        mergeActive = false
        mergePreview = null
        mergeChoicesState.value = emptyMap()
        mergeManualErrorsState.value = emptyMap()
        mergeResolutions = null
        mergeConfirmOpen = false
        actionError = null
        notice = null
        detailScrollState.scrollTo(0)
    }

    val data = listData
    val proposals = data?.proposals.orEmpty()
    val mainLineRevisions = remember(data) { data?.mainLineRevisions().orEmpty() }
    val selectedBranch = proposals.firstOrNull { it.id == selectedBranchId }
    val selectedVisibleRevision =
        selectedBranch?.let { branch -> data?.visibleProposalRevision(branch, currentUserId) }
    val selectedReviewer = selectedBranch != null && isProposalReviewer(selectedBranch, currentUserId)
    val visibleRevisionId = selectedVisibleRevision?.id
    val canCompareParent =
        selectedBranch != null &&
            (
                data?.owner == true ||
                    (
                        selectedReviewer &&
                            selectedBranch.reviewRevisionId != null &&
                            selectedBranch.reviewRevisionId == visibleRevisionId
                    )
            )
    val selectedParentRevisionId = if (canCompareParent) selectedVisibleRevision?.parentId else null
    val neededSnapshotIds =
        listOfNotNull(
            visibleRevisionId,
            selectedParentRevisionId,
        )

    LaunchedEffect(session, selectedBranchId, neededSnapshotIds, snapshotRetryToken) {
        for (id in neededSnapshotIds) {
            val existing = snapshotLoads[id]
            if (existing is SnapshotLoad.Loaded || existing is SnapshotLoad.Error) continue
            snapshotLoads[id] = SnapshotLoad.Loading
            try {
                snapshotLoads[id] = fetchRevisionSnapshotLoad(session, id, strings)
            } catch (cancel: CancellationException) {
                if (snapshotLoads[id] is SnapshotLoad.Loading) snapshotLoads.remove(id)
                throw cancel
            }
        }
    }

    fun retryNeededSnapshots() {
        neededSnapshotIds.forEach { id ->
            if (snapshotLoads[id] !is SnapshotLoad.Loaded) snapshotLoads.remove(id)
        }
        snapshotRetryToken++
    }

    suspend fun reloadListAfterAction(): Boolean =
        try {
            val updated =
                session.historyCommand {
                    put("action", "list")
                }
            listData = parseArticleHistoryList(updated)
            listError = null
            listStale = false
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            listError =
                friendlyHistoryError(
                    failure,
                    strings,
                    strings.articleProposalErrorReloadList,
                )
            listStale = true
            false
        }

    fun runAction(
        onSuccess: () -> Unit = {},
        errorTarget: ((Throwable) -> Unit)? = null,
        block: suspend () -> Unit,
    ) {
        if (busy || listStale || !online) return
        busy = true
        backDispatcher.isBusy = true
        actionError = null
        notice = null
        scope.launch {
            try {
                block()
                onSuccess()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Throwable) {
                if (errorTarget != null) {
                    errorTarget(failure)
                } else {
                    actionError = friendlyHistoryError(failure, strings)
                }
            } finally {
                busy = false
                backDispatcher.isBusy = false
            }
        }
    }

    fun validatePreviewResult(result: JsonObject) {
        if (
            result.arrayOrEmpty("alternatives").isNotEmpty() ||
            result.arrayOrEmpty("conflicts").isNotEmpty()
        ) {
            return
        }
        val snapshot = result["snapshot"] as? JsonObject
        if (snapshot == null) {
            throw ArticleHistoryException(HistoryClientError.MERGE_PREVIEW_MISSING_SNAPSHOT)
        }
        val valid =
            try {
                parseRevisionSnapshot(snapshot)
                true
            } catch (_: Exception) {
                false
            }
        if (!valid) {
            throw ArticleHistoryException(HistoryClientError.MERGE_PREVIEW_INVALID_SNAPSHOT)
        }
    }

    fun exitMerge() {
        mergeActive = false
        mergePreview = null
        mergeChoicesState.value = emptyMap()
        mergeManualErrorsState.value = emptyMap()
        mergeResolutions = null
        mergeConfirmOpen = false
        actionError = null
    }

    fun openCreateForm() {
        if (busy || listStale || !writable) return
        val current = listData
        val mainRevisions = current?.mainLineRevisions().orEmpty()
        createBaseId =
            current?.mainHeadId?.takeIf { id -> mainRevisions.any { it.id == id } }
                ?: mainRevisions.firstOrNull()?.id
        createNameState.value = ""
        createNameError = null
        createError = null
        actionError = null
        notice = null
        showCreate = true
    }

    fun submitCreateProposal() {
        if (busy || listStale) return
        val name = createNameState.value.trim()
        val baseId = createBaseId
        createNameError =
            when {
                name.isEmpty() -> strings.articleProposalErrorNameRequired
                name.length > 80 -> strings.articleProposalErrorNameTooLong
                else -> null
            }
        createError = if (baseId == null) strings.articleProposalErrorBaseRequired else null
        if (createNameError != null || baseId == null) return
        runAction(
            errorTarget = { failure ->
                val message = friendlyHistoryError(failure, strings)
                if (isProposalNameConflict(failure)) {
                    createNameError = message
                } else {
                    createError = message
                }
            },
        ) {
            val result =
                session.historyCommand {
                    put("action", "fork")
                    put("revisionId", baseId)
                    put("name", name)
                }
            val roomId =
                result.stringOrNull("roomId")
                    ?: throw ArticleHistoryException(HistoryClientError.MISSING_PROPOSAL_ROOM)
            currentOnSwitchRoom.value(roomId, false)
        }
    }

    fun requestOpenEditor(branch: ProposalBranch) {
        if (busy || listStale) return
        val status = branch.status()
        if (status == ProposalStatus.PENDING || status == ProposalStatus.APPROVED) {
            pendingEditBranchId = branch.id
        } else {
            currentOnSwitchRoom.value(branch.roomId, false)
        }
    }

    fun reviewProposal(
        branch: ProposalBranch,
        approve: Boolean,
    ) {
        val revisionId = branch.reviewRevisionId ?: return
        runAction(
            onSuccess = {
                notice =
                    if (approve) {
                        strings.articleProposalNoticeApproved
                    } else {
                        strings.articleProposalNoticeChangesRequested
                    }
            },
        ) {
            session.historyCommand {
                put("action", "review")
                put("branchId", branch.id)
                put("revisionId", revisionId)
                put("approve", approve)
            }
            reloadListAfterAction()
        }
    }

    fun inviteEditor(
        branch: ProposalBranch,
        username: String,
    ) {
        if (!writable) return
        runAction(
            onSuccess = {
                inviteFormOpen = false
                inviteNameState.value = ""
                notice =
                    if (username.isBlank()) {
                        strings.articleProposalNoticeEditorRemoved
                    } else {
                        strings.articleProposalNoticeEditorInvited
                    }
            },
            errorTarget = { actionError = friendlyHistoryError(it, strings) },
        ) {
            session.historyCommand {
                put("action", "invite")
                put("branchId", branch.id)
                put("username", username)
            }
            reloadListAfterAction()
        }
    }

    fun submitReview(branch: ProposalBranch) {
        if (!writable) return
        val reviewer = submitReviewerName.trim()
        runAction(
            onSuccess = {
                submitOverlayOpen = false
                submitReviewerName = ""
                submitError = null
                notice = strings.articleProposalNoticeSubmitted
            },
            errorTarget = { submitError = friendlyHistoryError(it, strings) },
        ) {
            session.historyCommand {
                put("action", "submit")
                put("branchId", branch.id)
                if (reviewer.isNotEmpty()) put("username", reviewer)
            }
            reloadListAfterAction()
        }
    }

    fun withdrawProposal(branch: ProposalBranch) {
        if (!writable) return
        runAction(
            onSuccess = {
                pendingWithdrawId = null
                notice = strings.articleProposalNoticeWithdrawn
            },
            errorTarget = { actionError = friendlyHistoryError(it, strings) },
        ) {
            session.historyCommand {
                put("action", "withdraw")
                put("branchId", branch.id)
            }
            reloadListAfterAction()
        }
    }

    fun beginMergePreview(branch: ProposalBranch) {
        if (busy || listStale || !writable) return
        actionError = null
        notice = null
        mergeActive = true
        mergePreview = null
        mergeChoicesState.value = emptyMap()
        mergeManualErrorsState.value = emptyMap()
        mergeResolutions = null
        runAction {
            val result =
                session.historyCommand {
                    put("action", "preview")
                    put("branchId", branch.id)
                }
            validatePreviewResult(result)
            mergePreview = result
            mergeChoicesState.value = emptyMap()
            mergeManualErrorsState.value = emptyMap()
            mergeResolutions = null
        }
    }

    fun selectMergeBase(
        branch: ProposalBranch,
        baseId: String,
    ) {
        if (busy || listStale || !writable) return
        runAction {
            val result =
                session.historyCommand {
                    put("action", "preview")
                    put("branchId", branch.id)
                    put("baseId", baseId)
                }
            validatePreviewResult(result)
            mergePreview = result
            mergeChoicesState.value = emptyMap()
            mergeManualErrorsState.value = emptyMap()
            mergeResolutions = null
        }
    }

    fun applyMergeResolutions(branch: ProposalBranch) {
        if (busy || listStale || !writable) return
        val preview = mergePreview ?: return
        val conflicts = preview.arrayOrEmpty("conflicts").mapNotNull { it as? JsonObject }
        val validation = validateConflictResolutions(conflicts, mergeChoicesState.value, strings)
        mergeManualErrorsState.value = validation.errors
        if (validation.errors.isNotEmpty()) return
        if (!validation.allChosen || validation.resolutions == null) {
            actionError = strings.articleProposalErrorSelectConflictResolution
            return
        }
        val resolutions = validation.resolutions
        runAction {
            val result =
                session.historyCommand {
                    put("action", "preview")
                    put("branchId", branch.id)
                    preview.stringOrNull("baseId")?.let { put("baseId", it) }
                    put("resolutions", resolutions)
                }
            validatePreviewResult(result)
            mergePreview = result
            mergeChoicesState.value = emptyMap()
            mergeManualErrorsState.value = emptyMap()
            mergeResolutions = if (result.arrayOrEmpty("conflicts").isEmpty()) resolutions else null
        }
    }

    fun requestMerge(branch: ProposalBranch) {
        if (busy || listStale || !writable) return
        val preview = mergePreview ?: return
        if (
            preview.stringOrNull("targetId") == null ||
            preview.stringOrNull("sourceId") == null ||
            preview.stringOrNull("baseId") == null
        ) {
            actionError = strings.articleProposalErrorMergeInfoIncomplete
            return
        }
        if (preview.arrayOrEmpty("conflicts").isNotEmpty()) {
            actionError = strings.articleProposalErrorUnresolvedConflicts
            return
        }
        actionError = null
        mergeConfirmOpen = true
    }

    fun confirmMerge(branch: ProposalBranch) {
        if (busy || listStale || !writable) return
        val preview = mergePreview ?: return
        val targetId = preview.stringOrNull("targetId") ?: return
        val sourceId = preview.stringOrNull("sourceId") ?: return
        val baseId = preview.stringOrNull("baseId") ?: return
        runAction(
            onSuccess = {
                mergeConfirmOpen = false
            },
        ) {
            val resolutions = mergeResolutions ?: buildJsonObject {}
            val result =
                session.historyCommand {
                    put("action", "merge")
                    put("branchId", branch.id)
                    put("targetId", targetId)
                    put("sourceId", sourceId)
                    put("baseId", baseId)
                    put("resolutions", resolutions)
                }
            val roomId =
                result.stringOrNull("roomId")
                    ?: throw ArticleHistoryException(HistoryClientError.MISSING_DRAFT_ROOM)
            currentOnSwitchRoom.value(roomId, true)
        }
    }

    fun copyLink(
        text: String,
        successNotice: String,
    ) {
        scope.launch {
            val copied =
                try {
                    clipboard.setPlainText(text)
                    true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    false
                }
            if (copied) {
                actionError = null
                notice = successNotice
            } else {
                notice = null
                actionError = strings.articleProposalErrorCopyFailed
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val compact = maxWidth < 840.dp
        val attentionCount = remember(data, currentUserId) { data?.let { proposalAttentionCount(it, currentUserId) } ?: 0 }
        val locked = busy || listStale || !online
        val actionsBlocked = busy || listStale || !writable
        val filteredProposals =
            remember(data, filter, currentUserId) {
                val all = data?.proposals.orEmpty()
                val owner = data?.owner == true
                when (filter) {
                    ProposalFilter.ACTIVE -> {
                        all.filter { it.status() != ProposalStatus.MERGED && it.status() != ProposalStatus.WITHDRAWN }
                    }

                    ProposalFilter.ATTENTION -> {
                        all.filter { proposalNeedsAction(it, owner, currentUserId) }
                    }

                    ProposalFilter.CLOSED -> {
                        all.filter { it.status() == ProposalStatus.MERGED || it.status() == ProposalStatus.WITHDRAWN }
                    }
                }.sortedWith(
                    compareByDescending<ProposalBranch> { proposalNeedsAction(it, owner, currentUserId) }
                        .thenByDescending { branch ->
                            data?.visibleProposalRevision(branch, currentUserId)?.createdAt.orEmpty()
                        },
                )
            }
        val overlayOpen =
            pendingWithdrawId != null ||
                pendingEditBranchId != null ||
                mergeConfirmOpen ||
                submitOverlayOpen
        val currentSelected =
            if (compact) {
                selectedBranch
            } else {
                filteredProposals.firstOrNull { it.id == selectedBranchId } ?: filteredProposals.firstOrNull()
            }
        LaunchedEffect(notice) {
            val message = notice
            if (!message.isNullOrBlank()) {
                delay(3000)
                if (notice == message) notice = null
            }
        }
        LaunchedEffect(filter) { listState.scrollToItem(0) }
        LaunchedEffect(filter, compact, data?.proposals) {
            if (!compact && data != null && filteredProposals.none { it.id == selectedBranchId }) {
                selectedBranchId = filteredProposals.firstOrNull()?.id
            }
        }
        val articleTitle = session.title.ifBlank { strings.unnamed }
        val showHeaderNew =
            data?.owner == true &&
                data.proposals.isNotEmpty() &&
                !showCreate &&
                !mergeActive &&
                !(compact && compactDetail)

        fun handleBack() {
            if (busy) return
            when {
                mergeConfirmOpen -> {
                    mergeConfirmOpen = false
                    actionError = null
                }

                submitOverlayOpen -> {
                    submitOverlayOpen = false
                    submitError = null
                }

                pendingWithdrawId != null -> {
                    pendingWithdrawId = null
                    actionError = null
                }

                pendingEditBranchId != null -> {
                    pendingEditBranchId = null
                }

                showCreate -> {
                    showCreate = false
                    createError = null
                    createNameError = null
                }

                mergeActive -> {
                    exitMerge()
                }

                compact && compactDetail -> {
                    compactDetail = false
                }

                else -> {
                    onClose()
                }
            }
        }
        SideEffect { backDispatcher.onBack = ::handleBack }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(workspaceSheetColor())
                    .then(
                        if (overlayOpen) {
                            Modifier.clearAndSetSemantics {}
                        } else {
                            Modifier
                        },
                    ),
        ) {
            ArticleWorkspaceHeader(
                title =
                    when {
                        mergeActive -> strings.articleProposalTitleMergePreview
                        showCreate -> strings.articleProposalTitleNew
                        compact && compactDetail && currentSelected != null -> currentSelected.displayName(strings)
                        else -> strings.articleProposalWorkspaceTitle
                    },
                subtitle =
                    when {
                        mergeActive -> {
                            currentSelected?.displayName(strings) ?: strings.articleProposalTitleMergePreview
                        }

                        showCreate -> {
                            strings.articleProposalSubtitleNew
                        }

                        compact && compactDetail -> {
                            strings.articleHistoryTitleOnly(articleTitle)
                        }

                        else -> {
                            strings.articleHistoryTitleOnly(articleTitle)
                        }
                    },
                leading =
                    if (compact && (showCreate || mergeActive || compactDetail)) {
                        {
                            BackHeaderButton(
                                enabled = !busy,
                                onClick = { handleBack() },
                                contentDescription =
                                    when {
                                        showCreate -> strings.articleProposalBackToProposals
                                        mergeActive -> strings.articleProposalBackToDetail
                                        else -> strings.articleProposalBackToProposals
                                    },
                            )
                        }
                    } else {
                        null
                    },
                busy = busy,
                loading = loading && data != null,
                onRefresh =
                    if (data != null && !showCreate && !mergeActive) {
                        {
                            actionError = null
                            notice = null
                            refreshToken++
                        }
                    } else {
                        null
                    },
                actions =
                    if (showHeaderNew) {
                        {
                            ChatAppButton(
                                onClick = ::openCreateForm,
                                label = if (compact) strings.articleProposalNewShort else strings.articleProposalNew,
                                style = ButtonStyle.PRIMARY,
                                size = ButtonSize.SM,
                                enabled = !locked && data.mainLineRevisions().isNotEmpty(),
                            )
                        }
                    } else {
                        null
                    },
                onClose = { if (!busy) onClose() },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (!actionError.isNullOrBlank() && !overlayOpen) {
                StatusBanner(
                    message = actionError.orEmpty(),
                    isError = true,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
            if (!notice.isNullOrBlank() && !overlayOpen) {
                StatusBanner(
                    message = notice.orEmpty(),
                    isError = false,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
            if (!listError.isNullOrBlank() && data != null) {
                StatusBanner(
                    message = listError.orEmpty(),
                    isError = true,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                )
            }
            AppHorizontalDivider()
            when {
                data == null && loading -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor())) {
                        HistoryLoadingSkeleton(
                            modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 784.dp).fillMaxWidth(),
                        )
                    }
                }

                data == null && listError != null -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CenteredStatePane(
                            icon = Icons.AutoMirrored.Outlined.AltRoute,
                            title = strings.articleProposalErrorLoadTitle,
                            message = listError.orEmpty(),
                            actionLabel = strings.retry,
                            onAction = { refreshToken++ },
                        )
                    }
                }

                data == null -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CenteredStatePane(
                            icon = Icons.AutoMirrored.Outlined.AltRoute,
                            title = strings.articleProposalLoadingTitle,
                            message = strings.articleProposalLoadingMessage,
                        )
                    }
                }

                else -> {
                    if (compact) {
                        when {
                            showCreate -> {
                                CreateProposalPane(
                                    data = data,
                                    name = createNameState,
                                    onNameChange = {
                                        createNameState.value = it
                                        createNameError = null
                                        createError = null
                                    },
                                    nameError = createNameError,
                                    baseId = createBaseId,
                                    baseTitle = initialBaseTitle,
                                    onBaseChange = {
                                        createBaseId = it
                                        createError = null
                                    },
                                    error = createError,
                                    busy = busy,
                                    canSubmit = writable && !listStale,
                                    onCancel = {
                                        if (!busy) {
                                            showCreate = false
                                            createError = null
                                            createNameError = null
                                        }
                                    },
                                    onCreate = ::submitCreateProposal,
                                    modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor()),
                                )
                            }

                            mergeActive && currentSelected != null -> {
                                MergePreviewPane(
                                    branch = currentSelected,
                                    preview = mergePreview,
                                    choices = mergeChoicesState,
                                    manualErrors = mergeManualErrorsState,
                                    busy = busy,
                                    compact = true,
                                    actionsEnabled = !actionsBlocked,
                                    onBack = { exitMerge() },
                                    onRetryPreview = { beginMergePreview(currentSelected) },
                                    onSelectBase = { baseId -> selectMergeBase(currentSelected, baseId) },
                                    onChoiceChange = { key, choice ->
                                        mergeChoicesState.value = mergeChoicesState.value + (key to choice)
                                        mergeManualErrorsState.value = mergeManualErrorsState.value - key
                                        actionError = null
                                    },
                                    onApplyResolutions = { applyMergeResolutions(currentSelected) },
                                    onRequestMerge = { requestMerge(currentSelected) },
                                    modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor()),
                                )
                            }

                            compactDetail && currentSelected != null -> {
                                ProposalDetailPane(
                                    data = data,
                                    branch = currentSelected,
                                    currentUserId = currentUserId,
                                    writable = writable,
                                    headSnapshotLoad = visibleRevisionId?.let { snapshotLoads[it] },
                                    parentSnapshotLoad = selectedParentRevisionId?.let { snapshotLoads[it] },
                                    canCompareParent = canCompareParent,
                                    detailTab = detailTab,
                                    onDetailTabChange = {
                                        detailTab = it
                                        scope.launch { detailScrollState.scrollTo(0) }
                                    },
                                    inviteFormOpen = inviteFormOpen,
                                    inviteName = inviteNameState,
                                    onInviteNameChange = { inviteNameState.value = it },
                                    onToggleInviteForm = {
                                        inviteFormOpen = !inviteFormOpen
                                        if (!inviteFormOpen) inviteNameState.value = ""
                                    },
                                    onInviteEditor = {
                                        val name = inviteNameState.value.trim()
                                        if (!actionsBlocked && name.isNotEmpty()) inviteEditor(currentSelected, name)
                                    },
                                    onRemoveEditor = {
                                        if (!actionsBlocked) inviteEditor(currentSelected, "")
                                    },
                                    onWithdraw = {
                                        actionError = null
                                        pendingWithdrawId = currentSelected.id
                                    },
                                    onSubmit = {
                                        submitReviewerName = currentSelected.reviewerUsername.orEmpty()
                                        submitError = null
                                        actionError = null
                                        submitOverlayOpen = true
                                    },
                                    onOpenEditor = { requestOpenEditor(currentSelected) },
                                    onReview = { approve -> reviewProposal(currentSelected, approve) },
                                    onPreviewMerge = { beginMergePreview(currentSelected) },
                                    onRetrySnapshot = ::retryNeededSnapshots,
                                    onCopyLink = ::copyLink,
                                    busy = locked,
                                    compact = true,
                                    scrollState = detailScrollState,
                                    modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor()),
                                )
                            }

                            proposals.isEmpty() && !showCreate -> {
                                ProposalEmptyPane(
                                    owner = data.owner,
                                    hasMainVersion = mainLineRevisions.isNotEmpty(),
                                    busy = locked,
                                    onNewProposal = ::openCreateForm,
                                    onReturnToEditor = onClose,
                                    modifier = Modifier.weight(1f).fillMaxWidth().background(workspacePaperColor()),
                                )
                            }

                            else -> {
                                ProposalListPane(
                                    data = data,
                                    proposals = filteredProposals,
                                    selectedBranchId = selectedBranchId,
                                    filter = filter,
                                    onFilterChange = { filter = it },
                                    attentionCount = attentionCount,
                                    currentUserId = currentUserId,
                                    busy = locked,
                                    onSelect = { branch ->
                                        selectedBranchId = branch.id
                                        compactDetail = true
                                    },
                                    listState = listState,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            ProposalListPane(
                                data = data,
                                proposals = filteredProposals,
                                selectedBranchId = currentSelected?.id ?: selectedBranchId,
                                filter = filter,
                                onFilterChange = { filter = it },
                                attentionCount = attentionCount,
                                currentUserId = currentUserId,
                                busy = locked,
                                onSelect = { branch ->
                                    selectedBranchId = branch.id
                                    actionError = null
                                    notice = null
                                },
                                listState = listState,
                                modifier = Modifier.width(312.dp).fillMaxHeight(),
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(workspaceBorderColor()),
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(workspacePaperColor()),
                            ) {
                                when {
                                    showCreate -> {
                                        CreateProposalPane(
                                            data = data,
                                            name = createNameState,
                                            onNameChange = {
                                                createNameState.value = it
                                                createNameError = null
                                                createError = null
                                            },
                                            nameError = createNameError,
                                            baseId = createBaseId,
                                            baseTitle = initialBaseTitle,
                                            onBaseChange = {
                                                createBaseId = it
                                                createError = null
                                            },
                                            error = createError,
                                            busy = busy,
                                            canSubmit = writable && !listStale,
                                            onCancel = {
                                                if (!busy) {
                                                    showCreate = false
                                                    createError = null
                                                    createNameError = null
                                                }
                                            },
                                            onCreate = ::submitCreateProposal,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }

                                    mergeActive && currentSelected != null -> {
                                        MergePreviewPane(
                                            branch = currentSelected,
                                            preview = mergePreview,
                                            choices = mergeChoicesState,
                                            manualErrors = mergeManualErrorsState,
                                            busy = busy,
                                            compact = false,
                                            actionsEnabled = !actionsBlocked,
                                            onBack = { exitMerge() },
                                            onRetryPreview = { beginMergePreview(currentSelected) },
                                            onSelectBase = { baseId -> selectMergeBase(currentSelected, baseId) },
                                            onChoiceChange = { key, choice ->
                                                mergeChoicesState.value = mergeChoicesState.value + (key to choice)
                                                mergeManualErrorsState.value = mergeManualErrorsState.value - key
                                                actionError = null
                                            },
                                            onApplyResolutions = { applyMergeResolutions(currentSelected) },
                                            onRequestMerge = { requestMerge(currentSelected) },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }

                                    data.proposals.isEmpty() -> {
                                        ProposalEmptyGuidePane(
                                            owner = data.owner,
                                            hasMainVersion = mainLineRevisions.isNotEmpty(),
                                            busy = locked,
                                            onNewProposal = ::openCreateForm,
                                            onReturnToEditor = onClose,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }

                                    filteredProposals.isEmpty() -> {
                                        ProposalFilterEmptyPane(
                                            filter = filter,
                                            onFilterChange = { filter = it },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }

                                    currentSelected != null -> {
                                        ProposalDetailPane(
                                            data = data,
                                            branch = currentSelected,
                                            currentUserId = currentUserId,
                                            writable = writable,
                                            headSnapshotLoad = visibleRevisionId?.let { snapshotLoads[it] },
                                            parentSnapshotLoad = selectedParentRevisionId?.let { snapshotLoads[it] },
                                            canCompareParent = canCompareParent,
                                            detailTab = detailTab,
                                            onDetailTabChange = {
                                                detailTab = it
                                                scope.launch { detailScrollState.scrollTo(0) }
                                            },
                                            inviteFormOpen = inviteFormOpen,
                                            inviteName = inviteNameState,
                                            onInviteNameChange = { inviteNameState.value = it },
                                            onToggleInviteForm = {
                                                inviteFormOpen = !inviteFormOpen
                                                if (!inviteFormOpen) inviteNameState.value = ""
                                            },
                                            onInviteEditor = {
                                                if (!actionsBlocked) inviteEditor(currentSelected, inviteNameState.value.trim())
                                            },
                                            onRemoveEditor = {
                                                if (!actionsBlocked) inviteEditor(currentSelected, "")
                                            },
                                            onWithdraw = {
                                                actionError = null
                                                pendingWithdrawId = currentSelected.id
                                            },
                                            onSubmit = {
                                                submitReviewerName = currentSelected.reviewerUsername.orEmpty()
                                                submitError = null
                                                actionError = null
                                                submitOverlayOpen = true
                                            },
                                            onOpenEditor = { requestOpenEditor(currentSelected) },
                                            onReview = { approve -> reviewProposal(currentSelected, approve) },
                                            onPreviewMerge = { beginMergePreview(currentSelected) },
                                            onRetrySnapshot = ::retryNeededSnapshots,
                                            onCopyLink = ::copyLink,
                                            busy = locked,
                                            compact = false,
                                            scrollState = detailScrollState,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }

                                    else -> {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = strings.articleProposalSelectHint,
                                                style = workspaceBodyStyle(),
                                                color = workspaceMutedColor(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val withdrawBranch = pendingWithdrawId?.let { id -> proposals.firstOrNull { it.id == id } }
        if (withdrawBranch != null) {
            ArticleConfirmOverlay(
                title = strings.articleProposalWithdrawTitle,
                message = strings.articleProposalWithdrawMessage,
                confirmLabel = strings.articleProposalWithdrawConfirm,
                busy = busy,
                error = actionError,
                onConfirm = { withdrawProposal(withdrawBranch) },
                onDismiss = {
                    if (!busy) {
                        pendingWithdrawId = null
                        actionError = null
                    }
                },
            )
        }
        val editBranch = pendingEditBranchId?.let { id -> proposals.firstOrNull { it.id == id } }
        if (editBranch != null) {
            ArticleConfirmOverlay(
                title = strings.articleProposalEditConfirmTitle,
                message = strings.articleProposalEditConfirmMessage,
                confirmLabel = strings.articleProposalEditConfirmAction,
                busy = false,
                error = null,
                onConfirm = {
                    pendingEditBranchId = null
                    if (online && !listStale) {
                        currentOnSwitchRoom.value(editBranch.roomId, false)
                    }
                },
                onDismiss = { pendingEditBranchId = null },
            )
        }
        if (submitOverlayOpen && currentSelected != null) {
            SubmitReviewOverlay(
                branch = currentSelected,
                reviewerName = submitReviewerName,
                onReviewerNameChange = {
                    submitReviewerName = it
                    submitError = null
                },
                error = submitError,
                busy = busy,
                onConfirm = { submitReview(currentSelected) },
                onDismiss = {
                    if (!busy) {
                        submitOverlayOpen = false
                        submitError = null
                    }
                },
            )
        }
        if (mergeConfirmOpen && currentSelected != null) {
            ArticleConfirmOverlay(
                title = strings.articleProposalMergeConfirmTitle,
                message =
                    strings.articleProposalMergeConfirmMessage(
                        currentSelected.displayName(strings),
                    ),
                confirmLabel = strings.articleProposalMergeConfirmAction,
                busy = busy,
                error = actionError,
                onConfirm = { confirmMerge(currentSelected) },
                onDismiss = {
                    if (!busy) {
                        mergeConfirmOpen = false
                        actionError = null
                    }
                },
            )
        }
    }
}

@Composable
private fun ProposalEmptyPane(
    owner: Boolean,
    hasMainVersion: Boolean,
    busy: Boolean,
    onNewProposal: () -> Unit,
    onReturnToEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        ProposalEmptyContent(
            owner = owner,
            hasMainVersion = hasMainVersion,
            busy = busy,
            compact = true,
            onNewProposal = onNewProposal,
            onReturnToEditor = onReturnToEditor,
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun ProposalEmptyGuidePane(
    owner: Boolean,
    hasMainVersion: Boolean,
    busy: Boolean,
    onNewProposal: () -> Unit,
    onReturnToEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        ProposalEmptyContent(
            owner = owner,
            hasMainVersion = hasMainVersion,
            busy = busy,
            compact = false,
            onNewProposal = onNewProposal,
            onReturnToEditor = onReturnToEditor,
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 24.dp),
        )
    }
}

@Composable
internal fun ProposalEmptyContent(
    owner: Boolean,
    hasMainVersion: Boolean,
    busy: Boolean,
    compact: Boolean,
    onNewProposal: () -> Unit,
    onReturnToEditor: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!owner) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = workspaceMutedColor(),
            )
            Text(
                text = strings.articleProposalCannotViewTitle,
                style = workspaceLargeTitleStyle(),
                color = colors.onSurface,
            )
            Text(
                text = strings.articleProposalCannotViewMessage,
                style = workspaceBodyStyle(),
                color = workspaceMutedColor(),
            )
            ChatAppButton(
                onClick = onReturnToEditor,
                label = strings.dismiss,
                style = ButtonStyle.SECONDARY,
                size = ButtonSize.MD,
                modifier = if (compact) Modifier.fillMaxWidth() else Modifier,
            )
            return@Column
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.AltRoute,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = colors.primary,
        )
        Text(
            text =
                if (hasMainVersion) {
                    strings.articleProposalEmptyCreateTitle
                } else {
                    strings.articleProposalEmptySaveFirstTitle
                },
            style = workspaceLargeTitleStyle(),
            color = colors.onSurface,
        )
        Text(
            text =
                if (hasMainVersion) {
                    strings.articleProposalEmptyCreateMessage
                } else {
                    strings.articleProposalEmptySaveFirstMessage
                },
            style = workspaceBodyStyle(),
            color = workspaceMutedColor(),
        )
        if (hasMainVersion) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProposalEmptyStep(1, strings.articleProposalEmptyStepCreate)
                ProposalEmptyStep(2, strings.articleProposalEmptyStepInvite)
                ProposalEmptyStep(3, strings.articleProposalEmptyStepMerge)
            }
            Spacer(Modifier.height(2.dp))
            ChatAppButton(
                onClick = onNewProposal,
                label = strings.articleProposalNew,
                style = ButtonStyle.PRIMARY,
                size = ButtonSize.MD,
                enabled = !busy,
                modifier = if (compact) Modifier.fillMaxWidth() else Modifier,
            )
        } else {
            ChatAppButton(
                onClick = onReturnToEditor,
                label = strings.articleProposalEmptyReturnToEditor,
                style = ButtonStyle.PRIMARY,
                size = ButtonSize.MD,
                enabled = !busy,
                modifier = if (compact) Modifier.fillMaxWidth() else Modifier,
            )
        }
    }
}

@Composable
private fun ProposalEmptyStep(
    index: Int,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(workspaceControlTrackColor()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = index.toString(),
                style = workspaceLabelStyle(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = label,
            style = workspaceSmallStyle(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ProposalFilterEmptyPane(
    filter: ProposalFilter,
    onFilterChange: (ProposalFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 400.dp).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text =
                    when (filter) {
                        ProposalFilter.ACTIVE -> strings.articleProposalFilterEmptyActiveTitle
                        ProposalFilter.ATTENTION -> strings.articleProposalFilterEmptyAttentionTitle
                        ProposalFilter.CLOSED -> strings.articleProposalFilterEmptyClosedTitle
                    },
                style = workspaceSectionTitleStyle(),
                color = colors.onSurface,
            )
            Text(
                text =
                    when (filter) {
                        ProposalFilter.ACTIVE -> strings.articleProposalFilterEmptyActiveMessage
                        ProposalFilter.ATTENTION -> strings.articleProposalFilterEmptyAttentionMessage
                        ProposalFilter.CLOSED -> strings.articleProposalFilterEmptyClosedMessage
                    },
                style = workspaceSmallStyle(),
                color = workspaceMutedColor(),
            )
            ChatAppButton(
                onClick = {
                    onFilterChange(if (filter == ProposalFilter.ACTIVE) ProposalFilter.CLOSED else ProposalFilter.ACTIVE)
                },
                label =
                    if (filter == ProposalFilter.ACTIVE) {
                        strings.articleProposalShowClosed
                    } else {
                        strings.articleProposalShowActive
                    },
                style = ButtonStyle.TEXT,
                size = ButtonSize.SM,
            )
        }
    }
}

@Composable
private fun ProposalListPane(
    data: ArticleHistoryList,
    proposals: List<ProposalBranch>,
    selectedBranchId: String?,
    filter: ProposalFilter,
    onFilterChange: (ProposalFilter) -> Unit,
    attentionCount: Int,
    currentUserId: String?,
    busy: Boolean,
    onSelect: (ProposalBranch) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val activeCount = data.proposals.count { it.status() != ProposalStatus.MERGED && it.status() != ProposalStatus.WITHDRAWN }
    val closedCount = data.proposals.count { it.status() == ProposalStatus.MERGED || it.status() == ProposalStatus.WITHDRAWN }
    val tabs =
        listOf(
            strings.articleProposalTabLabelActive(activeCount.toString()),
            strings.articleProposalTabLabelAttention(attentionCount.toString()),
            strings.articleProposalTabLabelClosed(closedCount.toString()),
        )
    Column(modifier = modifier.background(workspaceSheetColor())) {
        WorkspaceUnderlineTabs(
            tabs = tabs,
            selectedIndex = filter.ordinal,
            onTabSelected = { index -> onFilterChange(ProposalFilter.entries[index]) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        AppHorizontalDivider()
        if (proposals.isEmpty()) {
            val hasNoProposalsAtAll = data.proposals.isEmpty()
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text =
                            when {
                                hasNoProposalsAtAll -> strings.articleProposalListEmptyTitle
                                filter == ProposalFilter.ATTENTION -> strings.articleProposalFilterEmptyAttentionTitle
                                filter == ProposalFilter.ACTIVE -> strings.articleProposalFilterEmptyActiveTitle
                                else -> strings.articleProposalFilterEmptyClosedTitle
                            },
                        style = workspaceSectionTitleStyle(),
                        color = colors.onSurface,
                    )
                    Text(
                        text =
                            when {
                                hasNoProposalsAtAll -> strings.articleProposalListEmptyMessage
                                filter == ProposalFilter.ATTENTION -> strings.articleProposalFilterEmptyAttentionMessage
                                filter == ProposalFilter.ACTIVE -> strings.articleProposalListEmptyActiveMessage
                                else -> strings.articleProposalFilterEmptyClosedMessage
                            },
                        style = workspaceSmallStyle(),
                        color = workspaceMutedColor(),
                    )
                    if (!hasNoProposalsAtAll && filter == ProposalFilter.ATTENTION) {
                        ChatAppButton(
                            onClick = { onFilterChange(ProposalFilter.ACTIVE) },
                            label = strings.articleProposalShowActive,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(items = proposals, key = { it.id }) { branch ->
                    val selected = branch.id == selectedBranchId
                    val status = branch.status()
                    val displayRevision = data.visibleProposalRevision(branch, currentUserId)
                    val attention = proposalNeedsAction(branch, data.owner, currentUserId)
                    val nextStep =
                        proposalNextStep(branch, data.owner, currentUserId, data.mainHeadId != null, strings)
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) workspaceControlTrackColor() else Color.Transparent)
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(branch) },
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
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (attention) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(colors.primary),
                                    )
                                }
                                Text(
                                    text = branch.displayName(strings),
                                    style = workspaceItemTitleStyle(),
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                ProposalStatusBadge(status)
                            }
                            Text(
                                text = nextStep.title,
                                style = workspaceSmallStyle(),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta =
                                buildList {
                                    branch.reviewerUsername?.takeIf { it.isNotBlank() }?.let {
                                        add(strings.articleProposalMetaReviewer(it))
                                    } ?: add(strings.articleProposalMetaNoReviewer)
                                    if (branch.editorId != null) add(strings.articleProposalMetaEditorInvited)
                                    displayRevision?.createdAt?.takeIf { it.isNotBlank() }?.let { raw ->
                                        add(revisionTimeLabel(raw, strings).compact)
                                    }
                                }.joinToString(" · ")
                            Text(
                                text = meta,
                                style = workspaceLabelStyle(),
                                color = workspaceMutedColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateProposalPane(
    data: ArticleHistoryList,
    name: State<String>,
    onNameChange: (String) -> Unit,
    nameError: String?,
    baseId: String?,
    baseTitle: String?,
    onBaseChange: (String) -> Unit,
    error: String?,
    busy: Boolean,
    canSubmit: Boolean = true,
    onCancel: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val mainRevisions = remember(data) { data.mainLineRevisions() }
    var baseMenuExpanded by remember { mutableStateOf(false) }
    val selectedBase = mainRevisions.firstOrNull { it.id == baseId }
    val selectedBaseLabel =
        selectedBase?.displayTitle(strings)
            ?: baseTitle?.ifBlank { null }
            ?: strings.articleProposalBaseNone
    val selectedBaseTime = selectedBase?.let { revisionTimeLabel(it.createdAt, strings).compact }.orEmpty()
    Box(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .widthIn(max = 688.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (data.owner) {
                Text(
                    text = strings.articleProposalCreateHint,
                    style = workspaceBodyStyle(),
                    color = workspaceMutedColor(),
                )
                if (!error.isNullOrBlank()) {
                    StatusBanner(message = error.orEmpty(), isError = true)
                }
                val effectiveNameError =
                    nameError ?: if (name.value.length > 80) strings.articleProposalErrorNameTooLong else null
                AppTextField(
                    value = name.value,
                    onValueChange = onNameChange,
                    label = strings.articleProposalNameLabel,
                    placeholder = strings.articleProposalNamePlaceholder,
                    singleLine = true,
                    enabled = !busy,
                    isError = effectiveNameError != null,
                    errorText = effectiveNameError,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = strings.articleProposalNameCounter(name.value.length.toString()),
                    style = workspaceLabelStyle(),
                    color = workspaceMutedColor(),
                )
                Text(
                    text = strings.articleProposalBaseLabel,
                    style = workspaceSectionTitleStyle(),
                    color = colors.onSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
                val canSelectBase = !busy && mainRevisions.isNotEmpty()
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = workspaceControlTrackColor(),
                        contentColor = colors.onSurface,
                        tonalElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        enabled = canSelectBase,
                                        role = Role.DropdownList,
                                        onClick = { baseMenuExpanded = true },
                                    ).padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = workspaceMutedColor(),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedBaseLabel,
                                    style = workspaceItemTitleStyle(),
                                    color = if (canSelectBase) colors.onSurface else colors.onSurface.copy(alpha = 0.5f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (selectedBaseTime.isNotBlank()) {
                                    Text(
                                        text = selectedBaseTime,
                                        style = workspaceLabelStyle(),
                                        color = workspaceMutedColor(),
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = strings.articleProposalBaseSelectCd,
                                modifier = Modifier.size(20.dp),
                                tint = workspaceMutedColor(),
                            )
                        }
                    }
                    AppDropdownMenu(
                        expanded = baseMenuExpanded,
                        onDismissRequest = { baseMenuExpanded = false },
                        modifier = Modifier.widthIn(min = 280.dp),
                    ) {
                        mainRevisions.forEach { revision ->
                            val selected = revision.id == baseId
                            AppDropdownMenuItem(
                                text = revision.displayTitle(strings),
                                subtitle = revisionTimeLabel(revision.createdAt, strings).compact,
                                leadingIcon = if (selected) Icons.Filled.Check else null,
                                onClick = {
                                    onBaseChange(revision.id)
                                    baseMenuExpanded = false
                                },
                            )
                        }
                    }
                }
                if (mainRevisions.isEmpty()) {
                    Text(
                        text = strings.articleProposalBaseEmpty,
                        style = workspaceSmallStyle(),
                        color = workspaceMutedColor(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAppButton(
                        onClick = onCancel,
                        label = strings.cancel,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.MD,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChatAppButton(
                        onClick = onCreate,
                        label = if (busy) strings.articleProposalCreating else strings.articleProposalCreateAction,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled =
                            !busy &&
                                canSubmit &&
                                name.value.trim().isNotEmpty() &&
                                name.value.length <= 80 &&
                                baseId != null &&
                                mainRevisions.isNotEmpty(),
                        isLoading = busy,
                    )
                }
            } else {
                CenteredStatePane(
                    icon = Icons.Outlined.Lock,
                    title = strings.articleProposalOwnerOnlyTitle,
                    message = strings.articleProposalOwnerOnlyMessage,
                )
            }
        }
    }
}

@Composable
private fun ProposalDetailPane(
    data: ArticleHistoryList,
    branch: ProposalBranch,
    currentUserId: String?,
    writable: Boolean,
    headSnapshotLoad: SnapshotLoad?,
    parentSnapshotLoad: SnapshotLoad?,
    canCompareParent: Boolean,
    detailTab: ProposalDetailTab,
    onDetailTabChange: (ProposalDetailTab) -> Unit,
    inviteFormOpen: Boolean,
    inviteName: State<String>,
    onInviteNameChange: (String) -> Unit,
    onToggleInviteForm: () -> Unit,
    onInviteEditor: () -> Unit,
    onRemoveEditor: () -> Unit,
    onWithdraw: () -> Unit,
    onSubmit: () -> Unit,
    onOpenEditor: () -> Unit,
    onReview: (Boolean) -> Unit,
    onPreviewMerge: () -> Unit,
    onRetrySnapshot: () -> Unit,
    onCopyLink: (text: String, successNotice: String) -> Unit,
    busy: Boolean,
    compact: Boolean,
    scrollState: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val owner = data.owner
    val status = branch.status()
    val headRevision = data.visibleProposalRevision(branch, currentUserId)
    val reviewerVersion = !owner && isProposalReviewer(branch, currentUserId)
    val versionLabel =
        if (reviewerVersion) {
            strings.articleProposalVersionReview
        } else {
            strings.articleProposalVersionCurrent
        }
    val parentRevisionId = if (canCompareParent) headRevision?.parentId else null
    val parentRevision = parentRevisionId?.let { id -> data.revisions.firstOrNull { it.id == id } }
    val headSnapshot = (headSnapshotLoad as? SnapshotLoad.Loaded)?.snapshot
    val parentSnapshot = (parentSnapshotLoad as? SnapshotLoad.Loaded)?.snapshot
    val headTime =
        remember(headRevision?.createdAt, strings) {
            revisionTimeLabel(headRevision?.createdAt, strings)
        }
    val parentTime =
        remember(parentRevision?.createdAt, strings) {
            parentRevision?.let { revisionTimeLabel(it.createdAt, strings) }
                ?: RevisionTimeLabel(
                    absolute = strings.articleProposalPreviousVersion,
                    compact = strings.articleProposalPreviousVersion,
                    relative = "",
                )
        }
    val parentLabel =
        parentRevision?.let {
            strings.articleProposalPreviousVersionLabel(parentTime.compact)
        } ?: strings.articleProposalPreviousVersion
    val headLabel = "$versionLabel ${headTime.compact}"
    val canReview = canReviewProposal(branch, owner, currentUserId)
    val isEditor = currentUserId != null && branch.editorId == currentUserId
    val canEditBranch = writable && status != ProposalStatus.MERGED && (owner || isEditor)
    val showDiffTab = parentRevisionId != null
    val nextStep = proposalNextStep(branch, owner, currentUserId, data.mainHeadId != null, strings)
    val diffResult by
        produceState<RevisionDiffResult?>(initialValue = null, parentSnapshot, headSnapshot, strings) {
            val base = parentSnapshot
            val target = headSnapshot
            value =
                if (base != null && target != null) {
                    withContext(AppDispatchers.default) {
                        buildRevisionDiff(
                            baseTitle = base.title,
                            baseDocument = base.document,
                            targetTitle = target.title,
                            targetDocument = target.document,
                            strings = strings,
                        )
                    }
                } else {
                    null
                }
        }
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = branch.displayName(strings),
                        style = workspaceLargeTitleStyle(),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    ProposalStatusBadge(status)
                }
                Text(
                    text =
                        buildList {
                            add(roleLabel(branch, owner, currentUserId, strings))
                            headRevision?.let { add("$versionLabel：${it.displayTitle(strings)}") }
                            if (headTime.absolute.isNotBlank() && headRevision?.createdAt?.isNotBlank() == true) {
                                add(headTime.compact)
                            }
                        }.joinToString(" · "),
                    style = workspaceSmallStyle(),
                    color = workspaceMutedColor(),
                )
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = workspaceControlTrackColor(),
                contentColor = colors.onSurface,
                tonalElevation = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.padding(top = 1.dp).size(16.dp),
                        tint = colors.primary,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = nextStep.title,
                            style = workspaceItemTitleStyle(),
                            color = colors.onSurface,
                        )
                        Text(
                            text = nextStep.detail,
                            style = workspaceSmallStyle(),
                            color = workspaceMutedColor(),
                        )
                    }
                }
            }

            if (reviewerVersion && status == ProposalStatus.OUTDATED) {
                StatusBanner(
                    message = strings.articleProposalOutdatedNotice,
                    isError = false,
                )
            }

            if (showDiffTab) {
                WorkspaceUnderlineTabs(
                    tabs = ProposalDetailTab.entries.map { it.label(strings) },
                    selectedIndex = detailTab.ordinal,
                    onTabSelected = { index -> onDetailTabChange(ProposalDetailTab.entries[index]) },
                    modifier = Modifier.fillMaxWidth(),
                    fillWidth = false,
                )
            }

            if (detailTab == ProposalDetailTab.DIFF && showDiffTab) {
                ProposalRevisionDiffSection(
                    parentSnapshotLoad = parentSnapshotLoad,
                    headSnapshotLoad = headSnapshotLoad,
                    parentLabel = parentLabel,
                    headLabel = headLabel,
                    diffResult = diffResult,
                    onRetrySnapshot = onRetrySnapshot,
                    onCopyDiff = { text -> onCopyLink(text, strings.articleProposalCopiedDiff) },
                )
            } else {
                when (headSnapshotLoad) {
                    is SnapshotLoad.Loaded -> {
                        RevisionSnapshotCard(snapshot = headSnapshotLoad.snapshot)
                    }

                    is SnapshotLoad.Error -> {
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
                                Text(strings.articleProposalErrorReadVersionTitle, style = workspaceSectionTitleStyle())
                                Text(headSnapshotLoad.message, style = workspaceSmallStyle())
                                ChatAppButton(
                                    onClick = onRetrySnapshot,
                                    label = strings.retry,
                                    style = ButtonStyle.TEXT,
                                    size = ButtonSize.SM,
                                )
                            }
                        }
                    }

                    else -> {
                        SnapshotLoadingSkeleton()
                    }
                }
            }

            if (branch.headRevisionId == null) {
                StatusBanner(message = strings.articleProposalNoVersionSaved, isError = false)
            }

            if (owner && status != ProposalStatus.MERGED) {
                ProposalParticipantsCard(
                    branch = branch,
                    status = status,
                    busy = busy,
                    canManage = writable,
                    inviteFormOpen = inviteFormOpen,
                    inviteName = inviteName,
                    onInviteNameChange = onInviteNameChange,
                    onToggleInviteForm = onToggleInviteForm,
                    onInviteEditor = onInviteEditor,
                    onRemoveEditor = onRemoveEditor,
                    onWithdraw = onWithdraw,
                    onOpenEditor = onOpenEditor,
                    canEditBranch = canEditBranch,
                    onCopyLink = onCopyLink,
                    compact = compact,
                )
            }
            if (!owner && canEditBranch && !canReview) {
                Text(
                    text = strings.articleProposalEditorHint,
                    style = workspaceLabelStyle(),
                    color = workspaceMutedColor(),
                )
            }
        }
        AppHorizontalDivider()
        ProposalFooter(
            data = data,
            branch = branch,
            status = status,
            owner = owner,
            currentUserId = currentUserId,
            writable = writable,
            canReview = canReview,
            canEditBranch = canEditBranch,
            busy = busy,
            compact = compact,
            onOpenEditor = onOpenEditor,
            onReview = onReview,
            onPreviewMerge = onPreviewMerge,
            onSubmit = onSubmit,
            onWithdraw = onWithdraw,
        )
    }
}

@Composable
private fun ProposalRevisionDiffSection(
    parentSnapshotLoad: SnapshotLoad?,
    headSnapshotLoad: SnapshotLoad?,
    parentLabel: String,
    headLabel: String,
    diffResult: RevisionDiffResult?,
    onRetrySnapshot: () -> Unit,
    onCopyDiff: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val failure =
        (parentSnapshotLoad as? SnapshotLoad.Error)?.message
            ?: (headSnapshotLoad as? SnapshotLoad.Error)?.message
    if (failure != null) {
        Surface(
            color = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.articleProposalErrorCompareVersionsTitle, style = workspaceSectionTitleStyle())
                Text(failure, style = workspaceSmallStyle())
                ChatAppButton(
                    onClick = onRetrySnapshot,
                    label = strings.retry,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                )
            }
        }
        return
    }
    if (parentSnapshotLoad !is SnapshotLoad.Loaded || headSnapshotLoad !is SnapshotLoad.Loaded || diffResult == null) {
        SnapshotLoadingSkeleton()
        return
    }
    RevisionDiffContent(
        baseLabel = parentLabel,
        targetLabel = headLabel,
        lines = diffResult.lines,
        emptyText = strings.articleProposalDiffEmpty,
        action = {
            AppTooltip(text = strings.articleProposalCopyDiff, position = AppTooltipPosition.Below) {
                WorkspaceIconButton(
                    icon = Icons.Outlined.ContentCopy,
                    contentDescription = strings.articleProposalCopyDiff,
                    onClick = {
                        onCopyDiff(
                            diffResult.asClipboardText(
                                baseLabel = parentLabel,
                                targetLabel = headLabel,
                                strings = strings,
                            ),
                        )
                    },
                )
            }
        },
    )
}

@Composable
private fun ProposalParticipantsCard(
    branch: ProposalBranch,
    status: ProposalStatus,
    busy: Boolean,
    canManage: Boolean,
    inviteFormOpen: Boolean,
    inviteName: State<String>,
    onInviteNameChange: (String) -> Unit,
    onToggleInviteForm: () -> Unit,
    onInviteEditor: () -> Unit,
    onRemoveEditor: () -> Unit,
    onWithdraw: () -> Unit,
    onOpenEditor: () -> Unit,
    canEditBranch: Boolean,
    onCopyLink: (text: String, successNotice: String) -> Unit,
    compact: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val canWithdraw =
        branch.reviewHasEverBeenSubmitted &&
            status != ProposalStatus.MERGED &&
            status != ProposalStatus.WITHDRAWN
    val manageEnabled = !busy && canManage
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppHorizontalDivider()
        Text(
            text = strings.articleProposalParticipantsTitle,
            style = workspaceSectionTitleStyle(),
            color = colors.onSurface,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(strings.articleProposalEditorLabel, style = workspaceLabelStyle(), color = workspaceMutedColor())
                Text(
                    text =
                        if (branch.editorId != null) {
                            strings.articleProposalEditorInvited
                        } else {
                            strings.articleProposalEditorNotInvited
                        },
                    style = workspaceBodyStyle(),
                    color = colors.onSurface,
                )
            }
            ChatAppButton(
                onClick = onToggleInviteForm,
                label =
                    if (branch.editorId != null) {
                        strings.articleProposalEditorChange
                    } else {
                        strings.articleProposalEditorInvite
                    },
                style = ButtonStyle.TEXT,
                size = ButtonSize.SM,
                enabled = manageEnabled,
            )
            if (branch.editorId != null) {
                ChatAppButton(
                    onClick = onRemoveEditor,
                    label = strings.articleProposalRemove,
                    style = ButtonStyle.TEXT_DANGER,
                    size = ButtonSize.SM,
                    enabled = manageEnabled,
                )
            }
        }
        if (inviteFormOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTextField(
                    value = inviteName.value,
                    onValueChange = onInviteNameChange,
                    label = strings.articleProposalEditorUsernameLabel,
                    placeholder = strings.articleProposalEditorUsernamePlaceholder,
                    singleLine = true,
                    enabled = manageEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = strings.articleProposalInviteHint,
                    style = workspaceLabelStyle(),
                    color = workspaceMutedColor(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAppButton(
                        onClick = onToggleInviteForm,
                        label = strings.cancel,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(6.dp))
                    ChatAppButton(
                        onClick = onInviteEditor,
                        label = strings.articleProposalInviteAction,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.SM,
                        enabled = manageEnabled && inviteName.value.trim().isNotEmpty(),
                    )
                }
            }
        }
        AppHorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(strings.articleProposalReviewerLabel, style = workspaceLabelStyle(), color = workspaceMutedColor())
                Text(
                    text =
                        branch.reviewerUsername?.takeIf { it.isNotBlank() }?.let { "@$it" }
                            ?: strings.articleProposalReviewerNone,
                    style = workspaceBodyStyle(),
                    color = colors.onSurface,
                )
            }
            if (canWithdraw) {
                ChatAppButton(
                    onClick = onWithdraw,
                    label = strings.articleProposalWithdrawConfirm,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                    enabled = manageEnabled,
                )
            }
        }
        AppHorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(strings.articleProposalLinksTitle, style = workspaceLabelStyle(), color = workspaceMutedColor())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChatAppButton(
                    onClick = {
                        onCopyLink("draft:${branch.roomId}", strings.articleProposalCopiedProposalLink)
                    },
                    label = strings.articleProposalCopyProposalLink,
                    style = ButtonStyle.SECONDARY,
                    size = ButtonSize.SM,
                    enabled = !busy && branch.roomId.isNotBlank(),
                    modifier = if (compact) Modifier.weight(1f) else Modifier,
                )
                if (branch.reviewerId != null && branch.reviewRevisionId != null) {
                    ChatAppButton(
                        onClick = {
                            onCopyLink(
                                "review:${branch.reviewRevisionId}",
                                strings.articleProposalCopiedReviewLink,
                            )
                        },
                        label = strings.articleProposalCopyReviewLink,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                        enabled = !busy,
                        modifier = if (compact) Modifier.weight(1f) else Modifier,
                    )
                }
            }
            Text(
                text = strings.articleProposalLinksHint,
                style = workspaceLabelStyle(),
                color = workspaceMutedColor(),
            )
        }
    }
}

@Composable
private fun ProposalFooter(
    data: ArticleHistoryList,
    branch: ProposalBranch,
    status: ProposalStatus,
    owner: Boolean,
    currentUserId: String?,
    writable: Boolean,
    canReview: Boolean,
    canEditBranch: Boolean,
    busy: Boolean,
    compact: Boolean,
    onOpenEditor: () -> Unit,
    onReview: (Boolean) -> Unit,
    onPreviewMerge: () -> Unit,
    onSubmit: () -> Unit,
    onWithdraw: () -> Unit,
) {
    val canPreviewMerge = canPreviewMergeProposal(branch, owner, data.mainHeadId)
    val isEditor = currentUserId != null && branch.editorId == currentUserId
    val canSubmit =
        owner && branch.headRevisionId != null && status in
            setOf(
                ProposalStatus.DRAFT,
                ProposalStatus.CHANGES_REQUESTED,
                ProposalStatus.OUTDATED,
                ProposalStatus.WITHDRAWN,
            )
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 10.dp),
    ) {
        ProposalFooterButtons(
            owner = owner,
            status = status,
            canReview = canReview,
            canEditBranch = canEditBranch,
            writable = writable,
            canPreviewMerge = canPreviewMerge,
            canSubmit = canSubmit,
            isEditor = isEditor,
            busy = busy,
            compact = compact,
            onOpenEditor = onOpenEditor,
            onReview = onReview,
            onPreviewMerge = onPreviewMerge,
            onSubmit = onSubmit,
            onWithdraw = onWithdraw,
        )
    }
}

@Composable
private fun ProposalFooterButtons(
    owner: Boolean,
    status: ProposalStatus,
    canReview: Boolean,
    canEditBranch: Boolean,
    writable: Boolean,
    canPreviewMerge: Boolean,
    canSubmit: Boolean,
    isEditor: Boolean,
    busy: Boolean,
    compact: Boolean,
    onOpenEditor: () -> Unit,
    onReview: (Boolean) -> Unit,
    onPreviewMerge: () -> Unit,
    onSubmit: () -> Unit,
    onWithdraw: () -> Unit,
) {
    val strings = LocalStrings.current
    val actions: @Composable () -> Unit = {
        when {
            canReview -> {
                if (compact) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatAppButton(
                            onClick = { onReview(true) },
                            label = strings.articleProposalReviewApprove,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = { onReview(false) },
                            label = strings.articleProposalReviewRequestChanges,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.MD,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }
                } else {
                    ChatAppButton(
                        onClick = { onReview(false) },
                        label = strings.articleProposalReviewRequestChanges,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.MD,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChatAppButton(
                        onClick = { onReview(true) },
                        label = strings.articleProposalReviewApprove,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy,
                    )
                }
            }

            owner && status == ProposalStatus.APPROVED -> {
                if (compact) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatAppButton(
                            onClick = onPreviewMerge,
                            label = strings.articleProposalPreviewMerge,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && writable && canPreviewMerge,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = onOpenEditor,
                            label = strings.articleProposalContinueEdit,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.MD,
                            enabled = !busy && canEditBranch,
                            fullWidth = true,
                        )
                    }
                } else {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEditShort,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = !busy && canEditBranch,
                    )
                    ChatAppButton(
                        onClick = onPreviewMerge,
                        label = strings.articleProposalPreviewMerge,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && writable && canPreviewMerge,
                    )
                }
            }

            owner && canSubmit -> {
                val primaryIsSubmit = status == ProposalStatus.OUTDATED || status == ProposalStatus.WITHDRAWN
                val submitLabel =
                    if (status == ProposalStatus.DRAFT) {
                        strings.articleProposalSubmit
                    } else {
                        strings.articleProposalResubmit
                    }
                if (compact) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (primaryIsSubmit) {
                            ChatAppButton(
                                onClick = onSubmit,
                                label = submitLabel,
                                style = ButtonStyle.PRIMARY,
                                size = ButtonSize.MD,
                                enabled = !busy && writable,
                                fullWidth = true,
                            )
                            ChatAppButton(
                                onClick = onOpenEditor,
                                label = strings.articleProposalContinueEdit,
                                style = ButtonStyle.SECONDARY,
                                size = ButtonSize.MD,
                                enabled = !busy && canEditBranch,
                                fullWidth = true,
                            )
                        } else {
                            ChatAppButton(
                                onClick = onOpenEditor,
                                label = strings.articleProposalContinueEdit,
                                style = ButtonStyle.PRIMARY,
                                size = ButtonSize.MD,
                                enabled = !busy && canEditBranch,
                                fullWidth = true,
                            )
                            ChatAppButton(
                                onClick = onSubmit,
                                label = submitLabel,
                                style = ButtonStyle.SECONDARY,
                                size = ButtonSize.MD,
                                enabled = !busy && writable,
                                fullWidth = true,
                            )
                        }
                    }
                } else if (primaryIsSubmit) {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEdit,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = !busy && canEditBranch,
                    )
                    ChatAppButton(
                        onClick = onSubmit,
                        label = submitLabel,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && writable,
                    )
                } else {
                    ChatAppButton(
                        onClick = onSubmit,
                        label = submitLabel,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = !busy && writable,
                    )
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEdit,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                    )
                }
            }

            owner && canEditBranch && status != ProposalStatus.MERGED -> {
                if (compact) {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEdit,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                        fullWidth = true,
                    )
                } else {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEdit,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                    )
                }
            }

            !owner && isEditor && writable && canEditBranch -> {
                if (compact) {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEdit,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                        fullWidth = true,
                    )
                } else {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = strings.articleProposalContinueEdit,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                    )
                }
            }
        }
    }
    if (compact) {
        actions()
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            actions()
        }
    }
}

@Composable
private fun MergePreviewPane(
    branch: ProposalBranch,
    preview: JsonObject?,
    choices: State<Map<String, ConflictChoice>>,
    manualErrors: State<Map<String, String>>,
    busy: Boolean,
    compact: Boolean,
    actionsEnabled: Boolean = true,
    onBack: () -> Unit,
    onRetryPreview: () -> Unit,
    onSelectBase: (String) -> Unit,
    onChoiceChange: (String, ConflictChoice) -> Unit,
    onApplyResolutions: () -> Unit,
    onRequestMerge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val alternatives = preview?.arrayOrEmpty("alternatives")?.mapNotNull { it as? JsonObject }.orEmpty()
    val conflicts = preview?.arrayOrEmpty("conflicts")?.mapNotNull { it as? JsonObject }.orEmpty()
    val snapshotJson = preview?.get("snapshot") as? JsonObject
    val parsedSnapshot =
        remember(snapshotJson) {
            snapshotJson?.let { json ->
                try {
                    parseRevisionSnapshot(json)
                } catch (_: Exception) {
                    null
                }
            }
        }
    val mergeReady =
        snapshotJson != null &&
            parsedSnapshot != null &&
            conflicts.isEmpty() &&
            alternatives.isEmpty()
    val allChosen =
        conflicts.isNotEmpty() &&
            conflicts.all { conflict -> conflict.stringOrNull("key")?.let { it in choices.value } == true }
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!compact) {
                ChatAppButton(
                    onClick = onBack,
                    label = strings.articleProposalBackToProposal,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                    enabled = !busy,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strings.articleProposalMergePreviewTitle(branch.displayName(strings)),
                    style = workspaceLargeTitleStyle(),
                    color = colors.onSurface,
                )
                Text(
                    text = strings.articleProposalMergePreviewHint,
                    style = workspaceSmallStyle(),
                    color = workspaceMutedColor(),
                )
            }
            when {
                preview == null && busy -> {
                    SnapshotLoadingSkeleton()
                }

                preview == null -> {
                    CenteredStatePane(
                        icon = Icons.Outlined.ErrorOutline,
                        title = strings.articleProposalMergePreviewLoadFailedTitle,
                        message = strings.articleProposalMergePreviewLoadFailedMessage,
                        actionLabel = strings.retry,
                        actionEnabled = !busy && actionsEnabled,
                        onAction = onRetryPreview,
                    )
                }

                alternatives.isNotEmpty() -> {
                    Surface(
                        color = workspaceControlTrackColor(),
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = strings.articleProposalMergeBaseTitle,
                                style = workspaceSectionTitleStyle(),
                                color = colors.onSurface,
                            )
                            Text(
                                text = strings.articleProposalMergeBaseMessage,
                                style = workspaceSmallStyle(),
                                color = workspaceMutedColor(),
                            )
                            alternatives.forEach { alternative ->
                                val id = alternative.stringOrNull("id") ?: return@forEach
                                val title =
                                    alternative
                                        .stringOrNull("title")
                                        .orEmpty()
                                        .ifBlank { strings.articleProposalUnnamedVersion }
                                ChatAppButton(
                                    onClick = { onSelectBase(id) },
                                    label = "$title · ${id.take(8)}",
                                    style = ButtonStyle.SECONDARY,
                                    size = ButtonSize.MD,
                                    enabled = !busy && actionsEnabled,
                                    fullWidth = true,
                                )
                            }
                        }
                    }
                }

                conflicts.isNotEmpty() -> {
                    Text(
                        text = strings.articleProposalConflictsCount(conflicts.size.toString()),
                        style = workspaceSectionTitleStyle(),
                        color = colors.onSurface,
                    )
                    Text(
                        text = strings.articleProposalConflictsHint,
                        style = workspaceSmallStyle(),
                        color = workspaceMutedColor(),
                    )
                    if (!allChosen) {
                        Text(
                            text = strings.articleProposalConflictsUnselected,
                            style = workspaceLabelStyle(),
                            color = colors.error,
                        )
                    }
                    for (conflict in conflicts) {
                        val key = conflict.stringOrNull("key") ?: continue
                        ConflictCard(
                            conflictKey = key,
                            conflict = conflict,
                            choice = choices.value[key],
                            manualError = manualErrors.value[key],
                            busy = busy,
                            actionsEnabled = actionsEnabled,
                            onChoiceChange = { choice -> onChoiceChange(key, choice) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (conflicts.any { conflict -> conflict.stringOrNull("key")?.let { it in manualErrors.value } == true }) {
                        Text(
                            text = strings.articleProposalConflictsInvalidJson,
                            style = workspaceLabelStyle(),
                            color = colors.error,
                        )
                    }
                }

                snapshotJson != null && parsedSnapshot == null -> {
                    Surface(
                        color = colors.errorContainer,
                        contentColor = colors.onErrorContainer,
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 0.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = strings.articleProposalMergeResultInvalidTitle,
                                style = workspaceSectionTitleStyle(),
                            )
                            Text(
                                text = strings.articleProposalMergeResultInvalidMessage,
                                style = workspaceSmallStyle(),
                            )
                        }
                    }
                }

                parsedSnapshot != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = strings.articleProposalMergeResultTitle,
                            style = workspaceSectionTitleStyle(),
                            color = colors.onSurface,
                        )
                        Text(
                            text = strings.articleProposalMergeResultMessage,
                            style = workspaceSmallStyle(),
                            color = workspaceMutedColor(),
                        )
                        RevisionSnapshotCard(snapshot = parsedSnapshot)
                    }
                }

                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SkeletonBlock(Modifier.fillMaxWidth(0.45f).height(18.dp))
                        SkeletonBlock(Modifier.fillMaxWidth().height(14.dp))
                    }
                }
            }
        }
        AppHorizontalDivider()
        val footerModifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = 10.dp)
        if (compact) {
            Column(
                modifier = footerModifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when {
                    conflicts.isNotEmpty() -> {
                        ChatAppButton(
                            onClick = onApplyResolutions,
                            label = strings.articleProposalApplyResolutions,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled && allChosen,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = onBack,
                            label = strings.articleProposalCancelPreview,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }

                    mergeReady -> {
                        ChatAppButton(
                            onClick = onRequestMerge,
                            label = strings.articleProposalMergeAction,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = onBack,
                            label = strings.cancel,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }

                    else -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = strings.articleProposalCancelPreview,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = footerModifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                when {
                    conflicts.isNotEmpty() -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = strings.articleProposalCancelPreview,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                        )
                        ChatAppButton(
                            onClick = onApplyResolutions,
                            label = strings.articleProposalApplyResolutions,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled && allChosen,
                        )
                    }

                    mergeReady -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = strings.cancel,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                        )
                        ChatAppButton(
                            onClick = onRequestMerge,
                            label = strings.articleProposalMergeAction,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled,
                        )
                    }

                    else -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = strings.articleProposalCancelPreview,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictCard(
    conflictKey: String,
    conflict: JsonObject,
    choice: ConflictChoice?,
    manualError: String?,
    busy: Boolean,
    actionsEnabled: Boolean = true,
    onChoiceChange: (ConflictChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    val conflictLabel =
        when {
            conflictKey == "title" -> strings.articleProposalConflictTitle
            conflictKey == "excerpt" -> strings.articleProposalConflictExcerpt
            conflictKey == "coverImage" -> strings.articleProposalConflictCoverImage
            conflictKey.startsWith("text:") -> strings.articleProposalConflictText
            conflictKey.startsWith("block:") -> strings.articleProposalConflictBlock
            conflictKey.startsWith("attr:") -> strings.articleProposalConflictAttr
            conflictKey.startsWith("marks:") -> strings.articleProposalConflictMarks
            conflictKey.startsWith("order:") -> strings.articleProposalConflictOrder
            conflictKey == "structure:document" -> strings.articleProposalConflictStructure
            else -> strings.articleProposalConflictGeneric
        }
    val side = choice?.side
    val optionSides = listOf("main", "proposal", "manual")
    Surface(
        color = workspaceControlTrackColor(),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 0.dp,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = conflictLabel,
                    style = workspaceSectionTitleStyle(),
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = conflictKey,
                    style = workspaceLabelStyle().copy(fontFamily = FontFamily.Monospace),
                    color = workspaceMutedColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ConflictValueRow(strings.articleProposalConflictBase, conflict["base"])
                ConflictValueRow(strings.articleProposalConflictMain, conflict["main"])
                ConflictValueRow(strings.articleProposalConflictProposal, conflict["proposal"])
            }
            WorkspaceSegmentedControl(
                options =
                    listOf(
                        strings.articleProposalConflictUseMain,
                        strings.articleProposalConflictUseProposal,
                        strings.articleProposalConflictUseManual,
                    ),
                selectedIndex = optionSides.indexOf(side).takeIf { it >= 0 },
                onSelect = { index ->
                    val optionSide = optionSides[index]
                    if (optionSide == "manual") {
                        val defaultText =
                            choice?.manualText?.takeIf { side == "manual" && it.isNotBlank() }
                                ?: conflict["main"]?.toString()
                                ?: conflict["proposal"]?.toString()
                                ?: "null"
                        onChoiceChange(ConflictChoice("manual", defaultText))
                    } else {
                        onChoiceChange(ConflictChoice(optionSide))
                    }
                },
                enabled = !busy && actionsEnabled,
                modifier = Modifier.fillMaxWidth(),
            )
            if (side == "manual") {
                AppTextField(
                    value = choice.manualText,
                    onValueChange = { value -> onChoiceChange(ConflictChoice("manual", value)) },
                    label = strings.articleProposalConflictManualLabel,
                    enabled = !busy && actionsEnabled,
                    isError = manualError != null,
                    errorText = manualError,
                    singleLine = false,
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ConflictValueRow(
    label: String,
    value: JsonElement?,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = workspaceLabelStyle(),
            color = workspaceMutedColor(),
            modifier = Modifier.width(36.dp),
        )
        Text(
            text = formatConflictValue(value),
            style = workspaceSmallStyle().copy(fontFamily = FontFamily.Monospace),
            color = colors.onSurface,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun formatConflictValue(value: JsonElement?): String =
    when (value) {
        null, JsonNull -> "null"
        is JsonPrimitive -> if (value.isString) value.content else value.toString()
        else -> value.toString()
    }

private fun manualConflictValueError(
    key: String,
    parsed: JsonElement,
    strings: Strings,
): String? =
    when {
        key == "title" -> {
            val valid = parsed is JsonPrimitive && parsed.isString && parsed.content.length <= 512
            if (valid) null else strings.articleProposalConflictErrorTitle
        }

        key == "excerpt" -> {
            val valid =
                parsed is JsonNull ||
                    (parsed is JsonPrimitive && parsed.isString && parsed.content.length <= 2000)
            if (valid) null else strings.articleProposalConflictErrorExcerpt
        }

        key == "coverImage" -> {
            val valid =
                parsed is JsonNull ||
                    (parsed is JsonPrimitive && parsed.isString && parsed.content.length <= 1024)
            if (valid) null else strings.articleProposalConflictErrorCoverImage
        }

        key.startsWith("block:") -> {
            if (parsed is JsonObject || parsed is JsonNull) {
                null
            } else {
                strings.articleProposalConflictErrorBlock
            }
        }

        key.startsWith("text:") -> {
            val validArray = parsed is JsonArray && parsed.all { element -> element is JsonObject }
            if (parsed is JsonNull || validArray) null else strings.articleProposalConflictErrorText
        }

        key.startsWith("marks:") -> {
            val validArray = parsed is JsonArray && parsed.all { element -> element is JsonObject }
            if (parsed is JsonNull || validArray) null else strings.articleProposalConflictErrorMarks
        }

        key.startsWith("order:") -> {
            val validOrder = parsed is JsonArray && parsed.all { element -> element is JsonPrimitive && element.isString }
            if (validOrder) null else strings.articleProposalConflictErrorOrder
        }

        key.startsWith("structure:") -> {
            val validBlocks = parsed is JsonArray && parsed.all { element -> element is JsonObject }
            if (validBlocks) null else strings.articleProposalConflictErrorStructure
        }

        key.startsWith("attr:") -> {
            val validAttr = parsed is JsonNull || parsed is JsonPrimitive
            if (validAttr) null else strings.articleProposalConflictErrorAttr
        }

        else -> {
            null
        }
    }

internal fun validateConflictResolutions(
    conflicts: List<JsonObject>,
    choices: Map<String, ConflictChoice>,
    strings: Strings,
): ResolutionValidation {
    val errors = mutableMapOf<String, String>()
    var allChosen = true
    val resolutions =
        buildJsonObject {
            for (conflict in conflicts) {
                val key = conflict.stringOrNull("key") ?: continue
                val choice = choices[key]
                if (choice == null) {
                    allChosen = false
                    continue
                }
                when (choice.side) {
                    "main", "proposal" -> {
                        put(
                            key,
                            buildJsonObject {
                                put("side", choice.side)
                            },
                        )
                    }

                    "manual" -> {
                        val parsed =
                            try {
                                Json.parseToJsonElement(choice.manualText)
                            } catch (_: Exception) {
                                errors[key] = strings.articleProposalConflictErrorInvalidJson
                                continue
                            }
                        val shapeError = manualConflictValueError(key, parsed, strings)
                        if (shapeError != null) {
                            errors[key] = shapeError
                            continue
                        }
                        put(
                            key,
                            buildJsonObject {
                                put("side", "manual")
                                put("value", parsed)
                            },
                        )
                    }

                    else -> {
                        errors[key] = strings.articleProposalConflictErrorChooseSide
                    }
                }
            }
        }
    return ResolutionValidation(
        resolutions = if (allChosen && errors.isEmpty()) resolutions else null,
        errors = errors,
        allChosen = allChosen,
    )
}

@Composable
private fun SubmitReviewOverlay(
    branch: ProposalBranch,
    reviewerName: String,
    onReviewerNameChange: (String) -> Unit,
    error: String?,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    ArticleConfirmOverlay(
        title =
            if (branch.reviewHasEverBeenSubmitted) {
                strings.articleProposalResubmitOverlayTitle
            } else {
                strings.articleProposalSubmitOverlayTitle
            },
        message =
            strings.articleProposalSubmitVersionMessage(
                if (branch.headRevisionId != null) {
                    strings.articleProposalSubmitVersionSaved
                } else {
                    strings.articleProposalSubmitVersionUnsaved
                },
            ),
        confirmLabel = strings.articleProposalSubmit,
        busy = busy,
        error = error,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        formContent = {
            AppTextField(
                value = reviewerName,
                onValueChange = onReviewerNameChange,
                label = strings.articleProposalReviewerUsernameLabel,
                placeholder = strings.articleProposalReviewerPlaceholder,
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = strings.articleProposalReviewerHint,
                style = workspaceLabelStyle(),
                color = workspaceMutedColor(),
            )
        },
    )
}

private data class ProposalNextStep(
    val title: String,
    val detail: String,
)

private fun proposalNextStep(
    branch: ProposalBranch,
    owner: Boolean,
    currentUserId: String?,
    hasMainHead: Boolean = true,
    strings: Strings,
): ProposalNextStep {
    val status = branch.status()
    val canReview = canReviewProposal(branch, owner, currentUserId)
    val isEditor = currentUserId != null && branch.editorId == currentUserId
    return when (status) {
        ProposalStatus.MERGED -> {
            ProposalNextStep(
                title = strings.articleProposalStepMergedTitle,
                detail = strings.articleProposalStepMergedDetail,
            )
        }

        ProposalStatus.WITHDRAWN -> {
            if (owner || isEditor) {
                ProposalNextStep(
                    strings.articleProposalStepWithdrawnTitle,
                    strings.articleProposalStepWithdrawnEditableDetail,
                )
            } else {
                ProposalNextStep(
                    strings.articleProposalStepWithdrawnTitle,
                    strings.articleProposalStepWithdrawnWaitingDetail,
                )
            }
        }

        ProposalStatus.DRAFT -> {
            if (owner || isEditor) {
                ProposalNextStep(
                    strings.articleProposalStepDraftEditableTitle,
                    strings.articleProposalStepDraftEditableDetail,
                )
            } else {
                ProposalNextStep(
                    strings.articleProposalStepDraftWaitingTitle,
                    strings.articleProposalStepDraftWaitingDetail,
                )
            }
        }

        ProposalStatus.PENDING -> {
            when {
                canReview -> {
                    ProposalNextStep(
                        strings.articleProposalStepPendingYouTitle,
                        strings.articleProposalStepPendingYouDetail,
                    )
                }

                branch.reviewerId == null -> {
                    ProposalNextStep(
                        strings.articleProposalStepPendingNoReviewerTitle,
                        strings.articleProposalStepPendingNoReviewerDetail,
                    )
                }

                else -> {
                    ProposalNextStep(
                        strings.articleProposalStepPendingWaitingTitle(
                            branch.reviewerUsername ?: strings.articleProposalReviewerFallback,
                        ),
                        strings.articleProposalStepPendingWaitingDetail,
                    )
                }
            }
        }

        ProposalStatus.CHANGES_REQUESTED -> {
            if (owner || isEditor) {
                ProposalNextStep(
                    strings.articleProposalStepChangesOwnerTitle,
                    strings.articleProposalStepChangesOwnerDetail,
                )
            } else {
                ProposalNextStep(
                    strings.articleProposalStepChangesWaitingTitle,
                    strings.articleProposalStepChangesWaitingDetail,
                )
            }
        }

        ProposalStatus.APPROVED -> {
            if (owner) {
                if (hasMainHead) {
                    ProposalNextStep(
                        strings.articleProposalStepApprovedOwnerTitle,
                        strings.articleProposalStepApprovedOwnerDetail,
                    )
                } else {
                    ProposalNextStep(
                        strings.articleProposalStepApprovedNoMainTitle,
                        strings.articleProposalStepApprovedNoMainDetail,
                    )
                }
            } else {
                ProposalNextStep(
                    strings.articleProposalStepApprovedWaitingTitle,
                    strings.articleProposalStepApprovedWaitingDetail,
                )
            }
        }

        ProposalStatus.OUTDATED -> {
            if (owner || isEditor) {
                ProposalNextStep(
                    strings.articleProposalStepOutdatedOwnerTitle,
                    strings.articleProposalStepOutdatedOwnerDetail,
                )
            } else {
                ProposalNextStep(
                    strings.articleProposalStepOutdatedWaitingTitle,
                    strings.articleProposalStepOutdatedWaitingDetail,
                )
            }
        }
    }
}
