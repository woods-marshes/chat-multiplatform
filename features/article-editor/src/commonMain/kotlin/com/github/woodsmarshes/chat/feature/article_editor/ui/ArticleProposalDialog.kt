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
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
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
    ArticleWorkspaceShell(
        paneTitle = "协作提案",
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

private enum class ProposalFilter(
    val label: String,
) {
    ACTIVE("进行中"),
    ATTENTION("待我处理"),
    CLOSED("已结束"),
}

private enum class ProposalDetailTab(
    val label: String,
) {
    CONTENT("当前正文"),
    DIFF("与上一版本差异"),
}

internal data class ConflictChoice(
    val side: String,
    val manualText: String = "",
)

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
    var createName by remember(session) { mutableStateOf("") }
    var createBaseId by remember(session) { mutableStateOf(initialBaseRevisionId) }
    var createNameError by remember(session) { mutableStateOf<String?>(null) }
    var createError by remember(session) { mutableStateOf<String?>(null) }

    var detailTab by remember(session) { mutableStateOf(ProposalDetailTab.CONTENT) }
    var snapshotRetryToken by remember(session) { mutableIntStateOf(0) }
    val snapshotLoads = remember(session) { mutableStateMapOf<String, SnapshotLoad>() }
    var inviteFormOpen by remember(session) { mutableStateOf(false) }
    var inviteName by remember(session) { mutableStateOf("") }
    var submitOverlayOpen by remember(session) { mutableStateOf(false) }
    var submitReviewerName by remember(session) { mutableStateOf("") }
    var submitError by remember(session) { mutableStateOf<String?>(null) }
    var pendingWithdrawId by remember(session) { mutableStateOf<String?>(null) }
    var pendingEditBranchId by remember(session) { mutableStateOf<String?>(null) }

    var mergeActive by remember(session) { mutableStateOf(false) }
    var mergePreview by remember(session) { mutableStateOf<JsonObject?>(null) }
    var mergeChoices by remember(session) { mutableStateOf<Map<String, ConflictChoice>>(emptyMap()) }
    var mergeManualErrors by remember(session) { mutableStateOf<Map<String, String>>(emptyMap()) }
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
            listError = friendlyHistoryError(failure.message, "无法加载协作提案，请检查网络后重试。")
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
        inviteName = ""
        submitOverlayOpen = false
        submitReviewerName = ""
        submitError = null
        mergeActive = false
        mergePreview = null
        mergeChoices = emptyMap()
        mergeManualErrors = emptyMap()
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
            snapshotLoads[id] = fetchRevisionSnapshotLoad(session, id)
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
                    failure.message,
                    "操作已提交，但刷新提案列表失败，请点击刷新后重试。",
                )
            listStale = true
            false
        }

    fun runAction(
        onSuccess: () -> Unit = {},
        errorTarget: ((String) -> Unit)? = null,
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
                val message = friendlyHistoryError(failure.message)
                if (errorTarget != null) errorTarget(message) else actionError = message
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
            throw IllegalStateException("合并预览结果缺少文档内容，请重试。")
        }
        val valid =
            try {
                parseRevisionSnapshot(snapshot)
                true
            } catch (_: Exception) {
                false
            }
        if (!valid) {
            throw IllegalStateException("合并结果无法生成合法文档，请调整冲突处理方式。")
        }
    }

    fun exitMerge() {
        mergeActive = false
        mergePreview = null
        mergeChoices = emptyMap()
        mergeManualErrors = emptyMap()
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
        createName = ""
        createNameError = null
        createError = null
        actionError = null
        notice = null
        showCreate = true
    }

    fun submitCreateProposal() {
        if (busy || listStale) return
        val name = createName.trim()
        val baseId = createBaseId
        createNameError =
            when {
                name.isEmpty() -> "请输入提案名称。"
                name.length > 80 -> "提案名称不能超过 80 字。"
                else -> null
            }
        createError = if (baseId == null) "请先选择一个基线版本。" else null
        if (createNameError != null || baseId == null) return
        runAction(
            errorTarget = { message ->
                if (message.contains("名称")) {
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
            val roomId = result.stringOrNull("roomId") ?: throw IllegalStateException("服务器未返回提案房间")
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
            onSuccess = { notice = if (approve) "已通过审阅" else "已要求修改" },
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
                inviteName = ""
                notice = if (username.isBlank()) "已移除提案编辑者" else "已邀请提案编辑者"
            },
            errorTarget = { actionError = it },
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
                notice = "已送审当前版本"
            },
            errorTarget = { submitError = it },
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
                notice = "已撤回审阅"
            },
            errorTarget = { actionError = it },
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
        mergeChoices = emptyMap()
        mergeManualErrors = emptyMap()
        mergeResolutions = null
        runAction {
            val result =
                session.historyCommand {
                    put("action", "preview")
                    put("branchId", branch.id)
                }
            validatePreviewResult(result)
            mergePreview = result
            mergeChoices = emptyMap()
            mergeManualErrors = emptyMap()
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
            mergeChoices = emptyMap()
            mergeManualErrors = emptyMap()
            mergeResolutions = null
        }
    }

    fun applyMergeResolutions(branch: ProposalBranch) {
        if (busy || listStale || !writable) return
        val preview = mergePreview ?: return
        val conflicts = preview.arrayOrEmpty("conflicts").mapNotNull { it as? JsonObject }
        val validation = validateConflictResolutions(conflicts, mergeChoices)
        mergeManualErrors = validation.errors
        if (validation.errors.isNotEmpty()) return
        if (!validation.allChosen || validation.resolutions == null) {
            actionError = "请为全部冲突选择处理方式后再重新预览。"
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
            mergeChoices = emptyMap()
            mergeManualErrors = emptyMap()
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
            actionError = "合并信息不完整，请重新预览。"
            return
        }
        if (preview.arrayOrEmpty("conflicts").isNotEmpty()) {
            actionError = "仍有未处理的冲突，请解决后重新预览。"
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
            val roomId = result.stringOrNull("roomId") ?: throw IllegalStateException("服务器未返回新的草稿房间")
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
            notice = if (copied) successNotice else "复制失败，请稍后重试。"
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
        val articleTitle = session.title.ifBlank { "未命名" }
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
                        mergeActive -> "合并预览"
                        showCreate -> "新建协作提案"
                        compact && compactDetail && currentSelected != null -> currentSelected.displayName
                        else -> "协作提案"
                    },
                subtitle =
                    when {
                        mergeActive -> currentSelected?.displayName ?: "合并预览"
                        showCreate -> "基于已保存的主线版本创建独立分支"
                        compact && compactDetail -> "《$articleTitle》"
                        else -> "《$articleTitle》"
                    },
                leading =
                    if (compact && (showCreate || mergeActive || compactDetail)) {
                        {
                            BackHeaderButton(
                                enabled = !busy,
                                onClick = { handleBack() },
                                contentDescription =
                                    when {
                                        showCreate -> "返回提案列表"
                                        mergeActive -> "返回提案详情"
                                        else -> "返回提案列表"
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
                                label = if (compact) "新建" else "新建提案",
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
                            title = "无法加载协作提案",
                            message = listError.orEmpty(),
                            actionLabel = "重试",
                            onAction = { refreshToken++ },
                        )
                    }
                }

                data == null -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CenteredStatePane(
                            icon = Icons.AutoMirrored.Outlined.AltRoute,
                            title = "正在加载协作提案",
                            message = "请稍候…",
                        )
                    }
                }

                else -> {
                    if (compact) {
                        when {
                            showCreate -> {
                                CreateProposalPane(
                                    data = data,
                                    name = createName,
                                    onNameChange = {
                                        createName = it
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
                                    choices = mergeChoices,
                                    manualErrors = mergeManualErrors,
                                    busy = busy,
                                    compact = true,
                                    actionsEnabled = !actionsBlocked,
                                    onBack = { exitMerge() },
                                    onRetryPreview = { beginMergePreview(currentSelected) },
                                    onSelectBase = { baseId -> selectMergeBase(currentSelected, baseId) },
                                    onChoiceChange = { key, choice ->
                                        mergeChoices = mergeChoices + (key to choice)
                                        mergeManualErrors = mergeManualErrors - key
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
                                    inviteName = inviteName,
                                    onInviteNameChange = { inviteName = it },
                                    onToggleInviteForm = {
                                        inviteFormOpen = !inviteFormOpen
                                        if (!inviteFormOpen) inviteName = ""
                                    },
                                    onInviteEditor = {
                                        val name = inviteName.trim()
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
                                            name = createName,
                                            onNameChange = {
                                                createName = it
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
                                            choices = mergeChoices,
                                            manualErrors = mergeManualErrors,
                                            busy = busy,
                                            compact = false,
                                            actionsEnabled = !actionsBlocked,
                                            onBack = { exitMerge() },
                                            onRetryPreview = { beginMergePreview(currentSelected) },
                                            onSelectBase = { baseId -> selectMergeBase(currentSelected, baseId) },
                                            onChoiceChange = { key, choice ->
                                                mergeChoices = mergeChoices + (key to choice)
                                                mergeManualErrors = mergeManualErrors - key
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
                                            inviteName = inviteName,
                                            onInviteNameChange = { inviteName = it },
                                            onToggleInviteForm = {
                                                inviteFormOpen = !inviteFormOpen
                                                if (!inviteFormOpen) inviteName = ""
                                            },
                                            onInviteEditor = {
                                                if (!actionsBlocked) inviteEditor(currentSelected, inviteName.trim())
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
                                                text = "从左侧选择一个提案查看详情。",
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
                title = "撤回审阅？",
                message = "撤回后审阅链接将失效，审阅者将无法再查看该提案。提案仍可编辑并重新送审。",
                confirmLabel = "撤回审阅",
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
                title = "继续编辑提案？",
                message = "保存新版本会使当前审阅结果失效，需要重新送审。",
                confirmLabel = "继续编辑",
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
                title = "合并到主线？",
                message =
                    "将把《${currentSelected.displayName}》合并到主线并创建新的主线版本。提案分支会归档，文章不会自动发布。",
                confirmLabel = "确认合并",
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
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!owner) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = workspaceMutedColor(),
            )
            Text(
                text = "无法查看此提案",
                style = workspaceLargeTitleStyle(),
                color = colors.onSurface,
            )
            Text(
                text = "审阅可能已撤回，或你已不再是该提案的审阅者/编辑者。请联系作者重新发送链接。",
                style = workspaceBodyStyle(),
                color = workspaceMutedColor(),
            )
            ChatAppButton(
                onClick = onReturnToEditor,
                label = "关闭",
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
            text = if (hasMainVersion) "创建第一个协作提案" else "先保存一个主线版本",
            style = workspaceLargeTitleStyle(),
            color = colors.onSurface,
        )
        Text(
            text =
                if (hasMainVersion) {
                    "从已保存的主线版本创建独立分支，邀请编辑者修改并送审；通过后再合并回主线，不会影响原文。"
                } else {
                    "协作提案需要已保存的主线版本作为基线。请返回编辑器保存版本后再创建。"
                },
            style = workspaceBodyStyle(),
            color = workspaceMutedColor(),
        )
        if (hasMainVersion) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProposalEmptyStep(1, "从主线版本创建提案")
                ProposalEmptyStep(2, "邀请编辑者修改并送审")
                ProposalEmptyStep(3, "审阅通过，预览合并回主线")
            }
            Spacer(Modifier.height(2.dp))
            ChatAppButton(
                onClick = onNewProposal,
                label = "新建提案",
                style = ButtonStyle.PRIMARY,
                size = ButtonSize.MD,
                enabled = !busy,
                modifier = if (compact) Modifier.fillMaxWidth() else Modifier,
            )
        } else {
            ChatAppButton(
                onClick = onReturnToEditor,
                label = "返回编辑器保存版本",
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
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 400.dp).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text =
                    when (filter) {
                        ProposalFilter.ACTIVE -> "没有进行中的提案"
                        ProposalFilter.ATTENTION -> "没有需要你处理的提案"
                        ProposalFilter.CLOSED -> "还没有已结束的提案"
                    },
                style = workspaceSectionTitleStyle(),
                color = colors.onSurface,
            )
            Text(
                text =
                    when (filter) {
                        ProposalFilter.ACTIVE -> "可以切换到已结束查看已合并或已撤回的提案。"
                        ProposalFilter.ATTENTION -> "目前没有等待你审阅或处理的事项。"
                        ProposalFilter.CLOSED -> "合并或撤回的提案会归档到这里。"
                    },
                style = workspaceSmallStyle(),
                color = workspaceMutedColor(),
            )
            ChatAppButton(
                onClick = {
                    onFilterChange(if (filter == ProposalFilter.ACTIVE) ProposalFilter.CLOSED else ProposalFilter.ACTIVE)
                },
                label = if (filter == ProposalFilter.ACTIVE) "查看已结束" else "查看进行中",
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
    val activeCount = data.proposals.count { it.status() != ProposalStatus.MERGED && it.status() != ProposalStatus.WITHDRAWN }
    val closedCount = data.proposals.count { it.status() == ProposalStatus.MERGED || it.status() == ProposalStatus.WITHDRAWN }
    val tabs = listOf("进行中 $activeCount", "待我处理 $attentionCount", "已结束 $closedCount")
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
                                hasNoProposalsAtAll -> "还没有协作提案"
                                filter == ProposalFilter.ATTENTION -> "没有需要你处理的提案"
                                filter == ProposalFilter.ACTIVE -> "没有进行中的提案"
                                else -> "还没有已结束的提案"
                            },
                        style = workspaceSectionTitleStyle(),
                        color = colors.onSurface,
                    )
                    Text(
                        text =
                            when {
                                hasNoProposalsAtAll -> "在右侧创建第一个协作提案。"
                                filter == ProposalFilter.ATTENTION -> "目前没有等待你审阅或处理的事项。"
                                filter == ProposalFilter.ACTIVE -> "已合并或已撤回的提案会归档到已结束。"
                                else -> "合并或撤回的提案会归档到这里。"
                            },
                        style = workspaceSmallStyle(),
                        color = workspaceMutedColor(),
                    )
                    if (!hasNoProposalsAtAll && filter == ProposalFilter.ATTENTION) {
                        ChatAppButton(
                            onClick = { onFilterChange(ProposalFilter.ACTIVE) },
                            label = "查看进行中",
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
                    val nextStep = proposalNextStep(branch, data.owner, currentUserId, data.mainHeadId != null)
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
                                    text = branch.displayName,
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
                                    branch.reviewerUsername?.takeIf { it.isNotBlank() }?.let { add("审阅 @$it") }
                                        ?: add("未指定审阅者")
                                    if (branch.editorId != null) add("已邀请编辑者")
                                    displayRevision?.createdAt?.takeIf { it.isNotBlank() }?.let { raw ->
                                        add(revisionTimeLabel(raw).compact)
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
    name: String,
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
    val mainRevisions = remember(data) { data.mainLineRevisions() }
    var baseMenuExpanded by remember { mutableStateOf(false) }
    val selectedBase = mainRevisions.firstOrNull { it.id == baseId }
    val selectedBaseLabel = selectedBase?.displayTitle ?: baseTitle?.ifBlank { null } ?: "尚未选择基线版本"
    val selectedBaseTime = selectedBase?.let { revisionTimeLabel(it.createdAt).compact }.orEmpty()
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
                    text = "提案会从所选主线版本创建一个独立分支；提案中的修改不会影响主线，直到作者将其合并。",
                    style = workspaceBodyStyle(),
                    color = workspaceMutedColor(),
                )
                if (!error.isNullOrBlank()) {
                    StatusBanner(message = error.orEmpty(), isError = true)
                }
                val effectiveNameError =
                    nameError ?: if (name.length > 80) "提案名称不能超过 80 字。" else null
                AppTextField(
                    value = name,
                    onValueChange = onNameChange,
                    label = "提案名称（必填）",
                    placeholder = "例如：精简开头、补充案例",
                    singleLine = true,
                    enabled = !busy,
                    isError = effectiveNameError != null,
                    errorText = effectiveNameError,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "已输入 ${name.length}/80 字；给提案起一个容易辨认的名字，不能与已有提案或「main」重名。",
                    style = workspaceLabelStyle(),
                    color = workspaceMutedColor(),
                )
                Text(
                    text = "基线版本（必填）",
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
                                contentDescription = "选择基线版本",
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
                                text = revision.displayTitle,
                                subtitle = revisionTimeLabel(revision.createdAt).compact,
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
                        text = "还没有可用的主线版本，请先回到编辑器保存版本，再创建协作提案。",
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
                        label = "取消",
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.MD,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChatAppButton(
                        onClick = onCreate,
                        label = if (busy) "创建中…" else "创建提案",
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled =
                            !busy &&
                                canSubmit &&
                                name.trim().isNotEmpty() &&
                                name.length <= 80 &&
                                baseId != null &&
                                mainRevisions.isNotEmpty(),
                        isLoading = busy,
                    )
                }
            } else {
                CenteredStatePane(
                    icon = Icons.Outlined.Lock,
                    title = "只有文章作者可以创建协作提案",
                    message = "你可以查看并审阅已分享给你的提案。",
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
    inviteName: String,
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
    val owner = data.owner
    val status = branch.status()
    val headRevision = data.visibleProposalRevision(branch, currentUserId)
    val reviewerVersion = !owner && isProposalReviewer(branch, currentUserId)
    val versionLabel = if (reviewerVersion) "审阅版本" else "当前版本"
    val parentRevisionId = if (canCompareParent) headRevision?.parentId else null
    val parentRevision = parentRevisionId?.let { id -> data.revisions.firstOrNull { it.id == id } }
    val headSnapshot = (headSnapshotLoad as? SnapshotLoad.Loaded)?.snapshot
    val parentSnapshot = (parentSnapshotLoad as? SnapshotLoad.Loaded)?.snapshot
    val headTime = remember(headRevision?.createdAt) { revisionTimeLabel(headRevision?.createdAt) }
    val parentTime =
        remember(parentRevision?.createdAt) {
            parentRevision?.let { revisionTimeLabel(it.createdAt) }
                ?: RevisionTimeLabel(absolute = "上一版本", compact = "上一版本", relative = "")
        }
    val parentLabel = parentRevision?.let { "上一版本 ${parentTime.compact}" } ?: "上一版本"
    val headLabel = "$versionLabel ${headTime.compact}"
    val canReview = canReviewProposal(branch, owner, currentUserId)
    val isEditor = currentUserId != null && branch.editorId == currentUserId
    val canEditBranch = writable && status != ProposalStatus.MERGED && (owner || isEditor)
    val showDiffTab = parentRevisionId != null
    val nextStep = proposalNextStep(branch, owner, currentUserId, data.mainHeadId != null)
    val diffResult by
        produceState<RevisionDiffResult?>(initialValue = null, parentSnapshot, headSnapshot) {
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
                        text = branch.displayName,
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
                            add(roleLabel(branch, owner, currentUserId))
                            headRevision?.let { add("$versionLabel：${it.displayTitle}") }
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
                    message = "作者已在提案分支保存新版本，正在等待重新送审；以下为你上次审阅的版本。",
                    isError = false,
                )
            }

            if (showDiffTab) {
                WorkspaceUnderlineTabs(
                    tabs = ProposalDetailTab.entries.map { it.label },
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
                    onCopyDiff = { text -> onCopyLink(text, "已复制差异") },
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
                                Text("无法读取提案版本内容", style = workspaceSectionTitleStyle())
                                Text(headSnapshotLoad.message, style = workspaceSmallStyle())
                                ChatAppButton(
                                    onClick = onRetrySnapshot,
                                    label = "重试",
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
                StatusBanner(message = "该提案还没有保存的版本；请先进入提案编辑分支并保存版本。", isError = false)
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
                    text = "你是提案编辑者；送审、审阅与合并由作者处理。",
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
                Text("无法读取用于对比的版本内容", style = workspaceSectionTitleStyle())
                Text(failure, style = workspaceSmallStyle())
                ChatAppButton(
                    onClick = onRetrySnapshot,
                    label = "重试",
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
    val clipboardText =
        remember(diffResult, parentLabel, headLabel) {
            diffResult.asClipboardText(
                baseLabel = parentLabel,
                targetLabel = headLabel,
            )
        }
    RevisionDiffContent(
        baseLabel = parentLabel,
        targetLabel = headLabel,
        lines = diffResult.lines,
        emptyText = "当前提案版本与上一版本没有差异。",
        action = {
            AppTooltip(text = "复制差异", position = AppTooltipPosition.Below) {
                WorkspaceIconButton(
                    icon = Icons.Outlined.ContentCopy,
                    contentDescription = "复制差异",
                    onClick = { onCopyDiff(clipboardText) },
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
    inviteName: String,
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
            text = "参与者与送审",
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
                Text("提案编辑者", style = workspaceLabelStyle(), color = workspaceMutedColor())
                Text(
                    text = if (branch.editorId != null) "已邀请编辑者" else "未邀请编辑者",
                    style = workspaceBodyStyle(),
                    color = colors.onSurface,
                )
            }
            ChatAppButton(
                onClick = onToggleInviteForm,
                label = if (branch.editorId != null) "更换编辑者" else "邀请编辑者",
                style = ButtonStyle.TEXT,
                size = ButtonSize.SM,
                enabled = manageEnabled,
            )
            if (branch.editorId != null) {
                ChatAppButton(
                    onClick = onRemoveEditor,
                    label = "移除",
                    style = ButtonStyle.TEXT_DANGER,
                    size = ButtonSize.SM,
                    enabled = manageEnabled,
                )
            }
        }
        if (inviteFormOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTextField(
                    value = inviteName,
                    onValueChange = onInviteNameChange,
                    label = "编辑者用户名",
                    placeholder = "输入对方的用户名",
                    singleLine = true,
                    enabled = manageEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "邀请后对方可从「协作提案」进入此分支共同编辑；保存新版本后需要作者重新送审。",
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
                        label = "取消",
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(6.dp))
                    ChatAppButton(
                        onClick = onInviteEditor,
                        label = "邀请",
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.SM,
                        enabled = manageEnabled && inviteName.trim().isNotEmpty(),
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
                Text("审阅者", style = workspaceLabelStyle(), color = workspaceMutedColor())
                Text(
                    text = branch.reviewerUsername?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "未指定（可由作者自行审阅）",
                    style = workspaceBodyStyle(),
                    color = colors.onSurface,
                )
            }
            if (canWithdraw) {
                ChatAppButton(
                    onClick = onWithdraw,
                    label = "撤回审阅",
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                    enabled = manageEnabled,
                )
            }
        }
        AppHorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("协作链接", style = workspaceLabelStyle(), color = workspaceMutedColor())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChatAppButton(
                    onClick = { onCopyLink("draft:${branch.roomId}", "已复制提案链接") },
                    label = "复制提案链接",
                    style = ButtonStyle.SECONDARY,
                    size = ButtonSize.SM,
                    enabled = !busy && branch.roomId.isNotBlank(),
                    modifier = if (compact) Modifier.weight(1f) else Modifier,
                )
                if (branch.reviewerId != null && branch.reviewRevisionId != null) {
                    ChatAppButton(
                        onClick = { onCopyLink("review:${branch.reviewRevisionId}", "已复制审阅链接") },
                        label = "复制审阅链接",
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                        enabled = !busy,
                        modifier = if (compact) Modifier.weight(1f) else Modifier,
                    )
                }
            }
            Text(
                text = "分享提案链接可邀请共同编辑；复制审阅链接仅对指定审阅者有效，未指定审阅者时请由作者在此弹窗内审阅。",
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
    val actions: @Composable () -> Unit = {
        when {
            canReview -> {
                if (compact) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatAppButton(
                            onClick = { onReview(true) },
                            label = "通过审阅",
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = { onReview(false) },
                            label = "要求修改",
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.MD,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }
                } else {
                    ChatAppButton(
                        onClick = { onReview(false) },
                        label = "要求修改",
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.MD,
                        enabled = !busy,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChatAppButton(
                        onClick = { onReview(true) },
                        label = "通过审阅",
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
                            label = "预览合并",
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && writable && canPreviewMerge,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = onOpenEditor,
                            label = "继续编辑提案",
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.MD,
                            enabled = !busy && canEditBranch,
                            fullWidth = true,
                        )
                    }
                } else {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = "继续编辑",
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = !busy && canEditBranch,
                    )
                    ChatAppButton(
                        onClick = onPreviewMerge,
                        label = "预览合并",
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && writable && canPreviewMerge,
                    )
                }
            }

            owner && canSubmit -> {
                val primaryIsSubmit = status == ProposalStatus.OUTDATED || status == ProposalStatus.WITHDRAWN
                val submitLabel = if (status == ProposalStatus.DRAFT) "送审" else "重新送审"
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
                                label = "继续编辑提案",
                                style = ButtonStyle.SECONDARY,
                                size = ButtonSize.MD,
                                enabled = !busy && canEditBranch,
                                fullWidth = true,
                            )
                        } else {
                            ChatAppButton(
                                onClick = onOpenEditor,
                                label = "继续编辑提案",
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
                        label = "继续编辑提案",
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
                        label = "继续编辑提案",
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
                        label = "继续编辑提案",
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                        fullWidth = true,
                    )
                } else {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = "继续编辑提案",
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
                        label = "继续编辑提案",
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                        enabled = !busy && canEditBranch,
                        fullWidth = true,
                    )
                } else {
                    ChatAppButton(
                        onClick = onOpenEditor,
                        label = "继续编辑提案",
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
    choices: Map<String, ConflictChoice>,
    manualErrors: Map<String, String>,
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
            conflicts.all { conflict -> conflict.stringOrNull("key")?.let { it in choices } == true }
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
                    label = "返回提案",
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                    enabled = !busy,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "合并预览 · ${branch.displayName}",
                    style = workspaceLargeTitleStyle(),
                    color = colors.onSurface,
                )
                Text(
                    text = "合并会创建新的主线草稿并归档提案分支，不会自动发布文章。",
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
                        title = "无法加载合并预览",
                        message = "请检查网络或冲突状态后重试。",
                        actionLabel = "重试",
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
                                text = "选择共同基础版本",
                                style = workspaceSectionTitleStyle(),
                                color = colors.onSurface,
                            )
                            Text(
                                text = "主线与提案有多个共同基础版本，请选择一个用于合并比较。",
                                style = workspaceSmallStyle(),
                                color = workspaceMutedColor(),
                            )
                            alternatives.forEach { alternative ->
                                val id = alternative.stringOrNull("id") ?: return@forEach
                                val title = alternative.stringOrNull("title").orEmpty().ifBlank { "未命名版本" }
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
                        text = "还有 ${conflicts.size} 处冲突需要处理",
                        style = workspaceSectionTitleStyle(),
                        color = colors.onSurface,
                    )
                    Text(
                        text = "请为每处冲突选择保留主线、提案或手动 JSON 值；处理完必须重新预览，确认无剩余冲突后才能合并。",
                        style = workspaceSmallStyle(),
                        color = workspaceMutedColor(),
                    )
                    if (!allChosen) {
                        Text(
                            text = "请先为全部冲突选择处理方式。",
                            style = workspaceLabelStyle(),
                            color = colors.error,
                        )
                    }
                    for (conflict in conflicts) {
                        val key = conflict.stringOrNull("key") ?: continue
                        ConflictCard(
                            conflictKey = key,
                            conflict = conflict,
                            choice = choices[key],
                            manualError = manualErrors[key],
                            busy = busy,
                            actionsEnabled = actionsEnabled,
                            onChoiceChange = { choice -> onChoiceChange(key, choice) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (conflicts.any { conflict -> conflict.stringOrNull("key")?.let { it in manualErrors } == true }) {
                        Text(
                            text = "部分手动输入不是合法的 JSON，请修正后再重新预览。",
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
                                text = "合并结果无法解析",
                                style = workspaceSectionTitleStyle(),
                            )
                            Text(
                                text = "请调整冲突处理方式（尤其是手动 JSON 值）后重新预览。",
                                style = workspaceSmallStyle(),
                            )
                        }
                    }
                }

                parsedSnapshot != null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "合并结果",
                            style = workspaceSectionTitleStyle(),
                            color = colors.onSurface,
                        )
                        Text(
                            text = "主线与提案已无剩余冲突。确认合并后会创建新的主线版本，提案分支将归档。",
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
                            label = "应用冲突处理并重新预览",
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled && allChosen,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = onBack,
                            label = "取消预览",
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }

                    mergeReady -> {
                        ChatAppButton(
                            onClick = onRequestMerge,
                            label = "合并到主线",
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled,
                            fullWidth = true,
                        )
                        ChatAppButton(
                            onClick = onBack,
                            label = "取消",
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                            fullWidth = true,
                        )
                    }

                    else -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = "取消预览",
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
                            label = "取消预览",
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                        )
                        ChatAppButton(
                            onClick = onApplyResolutions,
                            label = "应用冲突处理并重新预览",
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled && allChosen,
                        )
                    }

                    mergeReady -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = "取消",
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !busy,
                        )
                        ChatAppButton(
                            onClick = onRequestMerge,
                            label = "合并到主线",
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.MD,
                            enabled = !busy && actionsEnabled,
                        )
                    }

                    else -> {
                        ChatAppButton(
                            onClick = onBack,
                            label = "取消预览",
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
    val conflictLabel =
        when {
            conflictKey == "title" -> "标题冲突"
            conflictKey == "excerpt" -> "摘要冲突"
            conflictKey == "coverImage" -> "封面图冲突"
            conflictKey.startsWith("text:") -> "正文文本冲突"
            conflictKey.startsWith("block:") -> "段落块冲突"
            conflictKey.startsWith("attr:") -> "属性冲突"
            conflictKey.startsWith("marks:") -> "格式冲突"
            conflictKey.startsWith("order:") -> "段落顺序冲突"
            conflictKey == "structure:document" -> "文档结构冲突"
            else -> "内容冲突"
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
                ConflictValueRow("基础", conflict["base"])
                ConflictValueRow("主线", conflict["main"])
                ConflictValueRow("提案", conflict["proposal"])
            }
            WorkspaceSegmentedControl(
                options = listOf("使用主线", "使用提案", "手动 JSON"),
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
                    label = "手动 JSON 值",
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
): String? =
    when {
        key == "title" -> {
            val valid = parsed is JsonPrimitive && parsed.isString && parsed.content.length <= 512
            if (valid) null else "标题必须是长度不超过 512 的文本。"
        }

        key == "excerpt" -> {
            val valid =
                parsed is JsonNull ||
                    (parsed is JsonPrimitive && parsed.isString && parsed.content.length <= 2000)
            if (valid) null else "摘要必须是长度不超过 2000 的文本或 null。"
        }

        key == "coverImage" -> {
            val valid =
                parsed is JsonNull ||
                    (parsed is JsonPrimitive && parsed.isString && parsed.content.length <= 1024)
            if (valid) null else "封面图必须是长度不超过 1024 的文本或 null。"
        }

        key.startsWith("block:") -> {
            if (parsed is JsonObject || parsed is JsonNull) null else "段落块冲突的值必须是块节点对象或 null。"
        }

        key.startsWith("text:") -> {
            val validArray = parsed is JsonArray && parsed.all { element -> element is JsonObject }
            if (parsed is JsonNull || validArray) null else "正文冲突的值必须是节点数组或 null。"
        }

        key.startsWith("marks:") -> {
            val validArray = parsed is JsonArray && parsed.all { element -> element is JsonObject }
            if (parsed is JsonNull || validArray) null else "格式冲突的值必须是格式对象数组或 null。"
        }

        key.startsWith("order:") -> {
            val validOrder = parsed is JsonArray && parsed.all { element -> element is JsonPrimitive && element.isString }
            if (validOrder) null else "段落顺序必须是块 ID 字符串组成的 JSON 数组。"
        }

        key.startsWith("structure:") -> {
            val validBlocks = parsed is JsonArray && parsed.all { element -> element is JsonObject }
            if (validBlocks) null else "文档结构冲突的值必须是块节点对象数组。"
        }

        else -> {
            null
        }
    }

internal fun validateConflictResolutions(
    conflicts: List<JsonObject>,
    choices: Map<String, ConflictChoice>,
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
                                errors[key] = "请输入合法的 JSON 值。"
                                continue
                            }
                        val shapeError = manualConflictValueError(key, parsed)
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
                        errors[key] = "请选择处理方式。"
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
    ArticleConfirmOverlay(
        title = if (branch.reviewHasEverBeenSubmitted) "重新送审当前版本" else "送审当前版本",
        message = "送审版本：${if (branch.headRevisionId != null) "已保存的当前版本" else "尚未保存版本"}",
        confirmLabel = "送审",
        busy = busy,
        error = error,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        formContent = {
            AppTextField(
                value = reviewerName,
                onValueChange = onReviewerNameChange,
                label = "审阅者用户名（可选）",
                placeholder = "留空则由你（作者）自行审阅",
                singleLine = true,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "留空则由你（作者）在提案详情中自行审阅；指定用户名后，可在提案详情复制审阅链接发给对方。",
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
): ProposalNextStep {
    val status = branch.status()
    val canReview = canReviewProposal(branch, owner, currentUserId)
    val isEditor = currentUserId != null && branch.editorId == currentUserId
    return when (status) {
        ProposalStatus.MERGED -> {
            ProposalNextStep(
                title = "已合并并归档",
                detail = "合并只更新主线草稿，不会自动发布文章。",
            )
        }

        ProposalStatus.WITHDRAWN -> {
            if (owner || isEditor) {
                ProposalNextStep("审阅已撤回", "提案仍可编辑并重新送审。")
            } else {
                ProposalNextStep("审阅已撤回", "等待作者编辑或重新送审。")
            }
        }

        ProposalStatus.DRAFT -> {
            if (owner || isEditor) {
                ProposalNextStep("提案尚未送审", "可以先进入提案分支编辑并保存版本，准备好后送审。")
            } else {
                ProposalNextStep("等待作者送审", "提案尚未送审，等待作者准备好后送审。")
            }
        }

        ProposalStatus.PENDING -> {
            when {
                canReview -> {
                    ProposalNextStep("等待你审阅", "通过后由作者合并；要求修改会退回作者处理。")
                }

                branch.reviewerId == null -> {
                    ProposalNextStep("已送审，未指定审阅者", "可由作者自行审阅或撤回。")
                }

                else -> {
                    ProposalNextStep(
                        "等待 @${branch.reviewerUsername ?: "审阅者"} 审阅",
                        "审阅者完成审阅前，你可以继续编辑或撤回审阅。",
                    )
                }
            }
        }

        ProposalStatus.CHANGES_REQUESTED -> {
            if (owner || isEditor) {
                ProposalNextStep("审阅者要求修改", "保存新版本后需要重新送审。")
            } else {
                ProposalNextStep("等待作者或编辑者更新", "审阅者已要求修改，等待保存新版本并重新送审。")
            }
        }

        ProposalStatus.APPROVED -> {
            if (owner) {
                if (hasMainHead) {
                    ProposalNextStep("已通过审阅，可以预览合并", "预览合并结果并处理冲突后再合并到主线，不会自动发布文章。")
                } else {
                    ProposalNextStep("已通过审阅", "主线还没有保存版本，请先回到主线保存版本后再合并。")
                }
            } else {
                ProposalNextStep("已通过审阅，等待作者合并", "合并只更新主线草稿，不会自动发布文章。")
            }
        }

        ProposalStatus.OUTDATED -> {
            if (owner || isEditor) {
                ProposalNextStep("原审阅结论已失效", "请重新送审当前版本。")
            } else {
                ProposalNextStep("等待作者重新送审", "你看到的是上次送审的版本；新版本保存后需等待作者重新送审。")
            }
        }
    }
}
