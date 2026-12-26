package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.flattenedText
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentContent
import com.github.woodsmarshes.chat.core.document.ui.rememberTiptapDocumentStyle
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private data class NativeRevision(
    val id: String,
    val parentId: String?,
    val mergeParentId: String?,
    val createdAt: String,
    val authorName: String?,
    val title: String,
)

private data class NativeBranch(
    val id: String,
    val roomId: String,
    val name: String,
    val headRevisionId: String?,
    val reviewRevisionId: String?,
    val reviewStatus: String?,
    val reviewerId: String?,
    val editorId: String?,
    val reviewerUsername: String?,
)

private data class ConflictChoice(
    val side: String,
    val manualText: String = "",
)

@Composable
internal fun ArticleHistoryDialog(
    session: ArticleNativeEditorSession,
    onClose: () -> Unit,
    onSwitchRoom: (roomUuid: String, mainRoom: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var listData by remember { mutableStateOf<JsonObject?>(null) }
    var selectedRevisionId by remember { mutableStateOf<String?>(null) }
    var snapshots by remember { mutableStateOf<Map<String, JsonObject>>(emptyMap()) }
    var viewDiff by remember { mutableStateOf(true) }
    var forkName by remember { mutableStateOf("") }
    var inviteNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var reviewerNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var preview by remember { mutableStateOf<JsonObject?>(null) }
    var previewBranchId by remember { mutableStateOf<String?>(null) }
    var conflictChoices by remember { mutableStateOf<Map<String, ConflictChoice>>(emptyMap()) }
    var previewBaseId by remember { mutableStateOf<String?>(null) }

    fun runAction(block: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                block()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (failure: Throwable) {
                error = failure.message ?: "操作失败，请重试。"
            } finally {
                busy = false
                loading = false
            }
        }
    }

    suspend fun ensureSnapshot(revisionId: String): JsonObject {
        snapshots[revisionId]?.let { return it }
        val data =
            session.historyCommand {
                put("action", "revision")
                put("revisionId", revisionId)
            }
        snapshots = snapshots + (revisionId to data)
        return data
    }

    suspend fun refreshList() {
        val data = session.historyCommand { put("action", "list") }
        listData = data
        val revisions = data.arrayOrEmpty("revisions").mapNotNull { it as? JsonObject }
        val firstId = revisions.firstOrNull()?.textOrNull("id")
        if (selectedRevisionId == null) selectedRevisionId = firstId
        val selected = selectedRevisionId ?: firstId
        if (selected != null) ensureSnapshot(selected)
    }

    LaunchedEffect(session) {
        runAction { refreshList() }
    }

    val data = listData
    val articleId = data?.textOrNull("articleId")
    val publishedRevisionId = data?.textOrNull("publishedRevisionId")
    val owner = (data?.get("owner") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
    val branches = data?.arrayOrEmpty("branches")?.mapNotNull { it as? JsonObject }.orEmpty()
    val mainBranch = branches.firstOrNull { it.textOrNull("id") == articleId } ?: branches.firstOrNull { it.textOrNull("name") == "main" }
    val mainHeadId = mainBranch?.textOrNull("head_revision_id")
    val revisions =
        data
            ?.arrayOrEmpty("revisions")
            ?.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val id = obj.textOrNull("id") ?: return@mapNotNull null
                NativeRevision(
                    id = id,
                    parentId = obj.textOrNull("parent_id"),
                    mergeParentId = obj.textOrNull("merge_parent_id"),
                    createdAt = obj.textOrNull("created_at").orEmpty(),
                    authorName = obj.textOrNull("author_name"),
                    title = obj.textOrNull("title").orEmpty().ifBlank { "未命名" },
                )
            }.orEmpty()
    val proposalBranches =
        branches.mapNotNull { item ->
            val id = item.textOrNull("id") ?: return@mapNotNull null
            if (id == articleId) return@mapNotNull null
            val name = item.textOrNull("name") ?: return@mapNotNull null
            val roomId = item.textOrNull("room_id") ?: return@mapNotNull null
            NativeBranch(
                id = id,
                roomId = roomId,
                name = name,
                headRevisionId = item.textOrNull("head_revision_id"),
                reviewRevisionId = item.textOrNull("review_revision_id"),
                reviewStatus = item.textOrNull("review_status"),
                reviewerId = item.textOrNull("reviewer_id"),
                editorId = item.textOrNull("editor_id"),
                reviewerUsername = item.textOrNull("reviewer"),
            )
        }

    Dialog(onDismissRequest = { if (!busy) onClose() }) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.92f),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 4.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "版本与提案",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (busy) {
                        Text("处理中…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.weight(1f))
                    TextButton(onClick = { runAction { refreshList() } }, enabled = !busy) { Text("刷新") }
                    TextButton(onClick = onClose, enabled = !busy) { Text("关闭") }
                }
                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                notice?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                HorizontalDivider()
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("正在加载版本记录…") }
                } else {
                    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("版本记录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (revisions.isEmpty()) {
                                Text(
                                    "还没有保存的版本。点击顶部的保存按钮保存一个版本后，就可以在这里比较差异或创建提案。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            for (revision in revisions) {
                                val isSelected = selectedRevisionId == revision.id
                                Surface(
                                    modifier =
                                        Modifier.fillMaxWidth().clickable {
                                            selectedRevisionId = revision.id
                                            viewDiff = true
                                            scope.launch {
                                                try {
                                                    ensureSnapshot(revision.id)
                                                    revision.parentId?.let { parentId ->
                                                        if (parentId != revision.id) ensureSnapshot(parentId)
                                                    }
                                                } catch (failure: Throwable) {
                                                    error = failure.message ?: "加载版本失败"
                                                }
                                            }
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color =
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                revision.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (revision.id == publishedRevisionId) Badge("已发布")
                                            if (revision.id == mainHeadId) Badge("当前")
                                            if (revision.mergeParentId != null) Badge("合并")
                                        }
                                        Text(
                                            buildString {
                                                append(revision.id.take(8))
                                                revision.authorName?.let { append(" · $it") }
                                                if (revision.createdAt.isNotBlank()) append(" · ${revision.createdAt}")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (owner && mainHeadId != null) {
                                                TextButton(
                                                    enabled = !busy,
                                                    onClick = {
                                                        runAction {
                                                            val result =
                                                                session.historyCommand {
                                                                    put("action", "restore")
                                                                    put("revisionId", revision.id)
                                                                    put("targetId", mainHeadId)
                                                                }
                                                            result.textOrNull("roomId")?.let { onSwitchRoom(it, true) }
                                                        }
                                                    },
                                                ) { Text("恢复此版本") }
                                                if (revision.mergeParentId != null && revision.id == mainHeadId) {
                                                    TextButton(
                                                        enabled = !busy,
                                                        onClick = {
                                                            runAction {
                                                                val result =
                                                                    session.historyCommand {
                                                                        put("action", "revert")
                                                                        put("revisionId", revision.id)
                                                                        put("targetId", mainHeadId)
                                                                    }
                                                                result.textOrNull("roomId")?.let { onSwitchRoom(it, true) }
                                                            }
                                                        },
                                                    ) { Text("撤销合并") }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (owner) {
                                HorizontalDivider()
                                Text("创建协作提案", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = forkName,
                                        onValueChange = { forkName = it.take(80) },
                                        singleLine = true,
                                        label = { Text("提案名称") },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        enabled = !busy && forkName.isNotBlank() && selectedRevisionId != null,
                                        onClick = {
                                            val revisionId = selectedRevisionId ?: return@Button
                                            runAction {
                                                val result =
                                                    session.historyCommand {
                                                        put("action", "fork")
                                                        put("revisionId", revisionId)
                                                        put("name", forkName.trim())
                                                    }
                                                val roomId = result.textOrNull("roomId")
                                                if (roomId != null) {
                                                    forkName = ""
                                                    onSwitchRoom(roomId, false)
                                                }
                                            }
                                        },
                                    ) { Text("从所选版本创建提案") }
                                }
                            }

                            HorizontalDivider()
                            Text("协作提案", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (proposalBranches.isEmpty()) {
                                Text(
                                    "还没有协作提案。可以从已保存的版本创建提案。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            for (branch in proposalBranches) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                branch.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Badge(reviewStatusLabel(branch.reviewStatus))
                                        }
                                        Text(
                                            buildString {
                                                branch.headRevisionId?.let { append("版本 ${it.take(8)}") }
                                                branch.reviewerUsername?.let { append(" · 审阅者 $it") }
                                                branch.editorId?.let { append(" · 编辑者 ${it.take(8)}") }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (owner) {
                                            val inviteValue = inviteNames[branch.id].orEmpty()
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                OutlinedTextField(
                                                    value = inviteValue,
                                                    onValueChange = { inviteNames = inviteNames + (branch.id to it) },
                                                    singleLine = true,
                                                    label = { Text("编辑者用户名") },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                TextButton(
                                                    enabled = !busy,
                                                    onClick = {
                                                        runAction {
                                                            session.historyCommand {
                                                                put("action", "invite")
                                                                put("branchId", branch.id)
                                                                put("username", inviteValue.trim())
                                                            }
                                                            refreshList()
                                                            notice = if (inviteValue.isBlank()) "已移除提案编辑者" else "已邀请编辑者"
                                                        }
                                                    },
                                                ) { Text(if (inviteValue.isBlank()) "移除编辑" else "邀请编辑") }
                                            }
                                            val reviewerValue = reviewerNames[branch.id].orEmpty()
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                OutlinedTextField(
                                                    value = reviewerValue,
                                                    onValueChange = { reviewerNames = reviewerNames + (branch.id to it) },
                                                    singleLine = true,
                                                    label = { Text("审阅者用户名（可选）") },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                TextButton(
                                                    enabled = !busy && branch.headRevisionId != null,
                                                    onClick = {
                                                        runAction {
                                                            session.historyCommand {
                                                                put("action", "submit")
                                                                put("branchId", branch.id)
                                                                put("username", reviewerValue.trim())
                                                            }
                                                            refreshList()
                                                        }
                                                    },
                                                ) { Text("送审") }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(
                                                    enabled = !busy && branch.reviewStatus != "merged",
                                                    onClick = {
                                                        runAction {
                                                            session.historyCommand {
                                                                put("action", "withdraw")
                                                                put("branchId", branch.id)
                                                            }
                                                            refreshList()
                                                        }
                                                    },
                                                ) { Text("撤回审阅") }
                                            }
                                        }
                                        val reviewable =
                                            branch.headRevisionId != null &&
                                                branch.reviewRevisionId == branch.headRevisionId &&
                                                branch.reviewStatus == "pending"
                                        if (reviewable) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Button(
                                                    enabled = !busy && branch.headRevisionId != null,
                                                    onClick = {
                                                        val revisionId = branch.headRevisionId
                                                        if (revisionId != null) {
                                                            runAction {
                                                                session.historyCommand {
                                                                    put("action", "review")
                                                                    put("branchId", branch.id)
                                                                    put("revisionId", revisionId)
                                                                    put("approve", true)
                                                                }
                                                                refreshList()
                                                            }
                                                        }
                                                    },
                                                ) { Text("通过审阅") }
                                                OutlinedButton(
                                                    enabled = !busy && branch.headRevisionId != null,
                                                    onClick = {
                                                        val revisionId = branch.headRevisionId
                                                        if (revisionId != null) {
                                                            runAction {
                                                                session.historyCommand {
                                                                    put("action", "review")
                                                                    put("branchId", branch.id)
                                                                    put("revisionId", revisionId)
                                                                    put("approve", false)
                                                                }
                                                                refreshList()
                                                            }
                                                        }
                                                    },
                                                ) { Text("要求修改") }
                                            }
                                        }
                                        Button(
                                            enabled = !busy && branch.headRevisionId != null && branch.reviewStatus != "merged",
                                            onClick = {
                                                runAction {
                                                    val result =
                                                        session.historyCommand {
                                                            put("action", "preview")
                                                            put("branchId", branch.id)
                                                        }
                                                    preview = result
                                                    previewBranchId = branch.id
                                                    previewBaseId = null
                                                    conflictChoices = emptyMap()
                                                    selectedRevisionId = null
                                                }
                                            },
                                        ) { Text("预览合并") }
                                    }
                                }
                            }
                        }

                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val currentPreview = preview
                            if (currentPreview != null && previewBranchId != null) {
                                MergePreviewPane(
                                    session = session,
                                    preview = currentPreview,
                                    branchId = previewBranchId!!,
                                    choices = conflictChoices,
                                    onChoicesChange = { conflictChoices = it },
                                    onPreviewUpdate = { preview = it },
                                    onDone = { roomId -> onSwitchRoom(roomId, true) },
                                    onCancel = {
                                        preview = null
                                        previewBranchId = null
                                        conflictChoices = emptyMap()
                                    },
                                    setError = { error = it },
                                    setNotice = { notice = it },
                                    runAction = ::runAction,
                                )
                            } else {
                                val selectedId = selectedRevisionId
                                if (selectedId == null) {
                                    Text(
                                        "选择一个版本查看内容或与上一版本比较差异。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    val revision = revisions.firstOrNull { it.id == selectedId }
                                    val snapshot = snapshots[selectedId]
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            snapshot?.textOrNull("title")?.ifBlank { "未命名" } ?: revision?.title ?: "版本",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (revision?.parentId != null) {
                                            TextButton(onClick = { viewDiff = true }) { Text(if (viewDiff) "● 差异" else "差异") }
                                        }
                                        TextButton(onClick = { viewDiff = false }) { Text(if (!viewDiff) "● 内容" else "内容") }
                                    }
                                    if (snapshot == null) {
                                        Text("正在加载版本…", style = MaterialTheme.typography.bodySmall)
                                    } else if (viewDiff && revision?.parentId != null) {
                                        val parentSnapshot = snapshots[revision.parentId]
                                        if (parentSnapshot == null) {
                                            LaunchedEffect(revision.parentId) {
                                                runAction { ensureSnapshot(revision.parentId) }
                                            }
                                            Text("正在读取上一个版本…", style = MaterialTheme.typography.bodySmall)
                                        } else {
                                            RevisionDiffView(base = parentSnapshot, target = snapshot)
                                        }
                                    } else {
                                        RevisionSnapshotView(snapshot = snapshot)
                                    }
                                    if (snapshot != null) {
                                        Text(
                                            "版本 ID：$selectedId",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
}

@Composable
private fun Badge(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MergePreviewPane(
    session: ArticleNativeEditorSession,
    preview: JsonObject,
    branchId: String,
    choices: Map<String, ConflictChoice>,
    onChoicesChange: (Map<String, ConflictChoice>) -> Unit,
    onPreviewUpdate: (JsonObject) -> Unit,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
    setError: (String?) -> Unit,
    setNotice: (String?) -> Unit,
    runAction: (suspend () -> Unit) -> Unit,
) {
    val alternatives = preview.arrayOrEmpty("alternatives").mapNotNull { it as? JsonObject }
    val conflicts = preview.arrayOrEmpty("conflicts").mapNotNull { it as? JsonObject }
    val snapshot = preview["snapshot"] as? JsonObject
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("合并预览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        TextButton(onClick = onCancel) { Text("取消预览") }
    }
    if (alternatives.isNotEmpty()) {
        Text("请选择要比较的共同基础版本：", style = MaterialTheme.typography.bodySmall)
        for (alternative in alternatives) {
            val id = alternative.textOrNull("id") ?: continue
            OutlinedButton(
                onClick = {
                    runAction {
                        val result =
                            session.historyCommand {
                                put("action", "preview")
                                put("branchId", branchId)
                                put("baseId", id)
                            }
                        onPreviewUpdate(result)
                        onChoicesChange(emptyMap())
                    }
                },
            ) { Text("选择 ${alternative.textOrNull("title").orEmpty().ifBlank { id.take(8) }}") }
        }
        return
    }

    fun buildResolutions(): Map<String, JsonElement> {
        val result = LinkedHashMap<String, JsonElement>()
        for ((key, choice) in choices) {
            result[key] =
                buildJsonObject {
                    put("side", choice.side)
                    if (choice.side == "manual") {
                        val parsed =
                            runCatching {
                                kotlinx.serialization.json.Json
                                    .parseToJsonElement(choice.manualText)
                            }.getOrElse { throw IllegalArgumentException("手动解决值不是有效的 JSON：$key") }
                        put("value", parsed)
                    }
                }
        }
        return result
    }
    if (conflicts.isNotEmpty()) {
        Text(
            "存在 ${conflicts.size} 处冲突，请逐项选择保留主线、提案或手动编辑 JSON 值。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        for (conflict in conflicts) {
            val key = conflict.textOrNull("key") ?: continue
            val choice = choices[key]
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(key, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "基础：${conflict["base"]?.toString() ?: "null"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "主线：${conflict["main"]?.toString() ?: "null"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "提案：${conflict["proposal"]?.toString() ?: "null"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onChoicesChange(choices + (key to ConflictChoice("main"))) }) {
                            Text(if (choice?.side == "main") "● 使用主线" else "使用主线")
                        }
                        TextButton(onClick = { onChoicesChange(choices + (key to ConflictChoice("proposal"))) }) {
                            Text(if (choice?.side == "proposal") "● 使用提案" else "使用提案")
                        }
                        TextButton(
                            onClick = {
                                val defaultText =
                                    choice?.manualText?.takeIf { it.isNotBlank() }
                                        ?: conflict["main"]?.toString()
                                        ?: conflict["proposal"]?.toString()
                                        ?: "null"
                                onChoicesChange(choices + (key to ConflictChoice("manual", defaultText)))
                            },
                        ) {
                            Text(if (choice?.side == "manual") "● 手动编辑" else "手动编辑")
                        }
                    }
                    if (choice?.side == "manual") {
                        OutlinedTextField(
                            value = choice.manualText,
                            onValueChange = { onChoicesChange(choices + (key to ConflictChoice("manual", it))) },
                            singleLine = false,
                            label = { Text("手动解决 JSON") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        Button(
            onClick = {
                runAction {
                    val resolutions =
                        buildJsonObject {
                            for ((key, value) in buildResolutions()) {
                                put(key, value)
                            }
                        }
                    val result =
                        session.historyCommand {
                            put("action", "preview")
                            put("branchId", branchId)
                            preview.textOrNull("baseId")?.let { put("baseId", it) }
                            preview.textOrNull("sourceId")?.let { put("sourceId", it) }
                            preview.textOrNull("targetId")?.let { put("targetId", it) }
                            put("resolutions", resolutions)
                        }
                    onPreviewUpdate(result)
                    setNotice(null)
                }
            },
        ) { Text("应用冲突处理并重新预览") }
        return
    }
    val mergedSnapshot = snapshot
    if (mergedSnapshot != null) {
        Text(
            "合并结果：${mergedSnapshot.textOrNull("title").orEmpty().ifBlank { "未命名" }}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        RevisionSnapshotView(snapshot = mergedSnapshot)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                runAction {
                    val result =
                        session.historyCommand {
                            put("action", "merge")
                            put("branchId", branchId)
                            preview.textOrNull("baseId")?.let { put("baseId", it) }
                            preview.textOrNull("sourceId")?.let { put("sourceId", it) }
                            preview.textOrNull("targetId")?.let { put("targetId", it) }
                            put(
                                "resolutions",
                                buildJsonObject {
                                    for ((key, value) in buildResolutions()) put(key, value)
                                },
                            )
                        }
                    val roomId = result.textOrNull("roomId")
                    if (roomId != null) {
                        onDone(roomId)
                    } else {
                        setError("合并未返回新的草稿房间")
                    }
                }
            },
        ) { Text("合并到主线") }
    }
    Text(
        "合并只更新主线草稿，不会直接发布文章。",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RevisionSnapshotView(snapshot: JsonObject) {
    val style = rememberTiptapDocumentStyle()
    val document =
        remember(snapshot) {
            runCatching { TiptapCodec.decode(snapshot["content"] ?: JsonNull) }.getOrNull()
        }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        snapshot.textOrNull("title")?.takeIf { it.isNotBlank() }?.let { title ->
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        if (document != null) {
            TiptapDocumentContent(
                document = document,
                style = style,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(10.dp))
                        .padding(12.dp),
            )
        } else {
            Text("此版本内容为空或无法解析。", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private sealed interface DiffOp {
    data class Equal(
        val text: String,
    ) : DiffOp

    data class Removed(
        val text: String,
    ) : DiffOp

    data class Added(
        val text: String,
    ) : DiffOp

    data class Changed(
        val before: String,
        val after: String,
    ) : DiffOp
}

@Composable
private fun RevisionDiffView(
    base: JsonObject,
    target: JsonObject,
) {
    val ops = remember(base, target) { buildRevisionDiff(base, target) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(10.dp))
                .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (ops.isEmpty()) {
            Text("这两个版本没有可见差异。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (op in ops) {
            when (op) {
                is DiffOp.Equal -> {
                    Text(op.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                is DiffOp.Removed -> {
                    DiffLine("- ${op.text}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                }

                is DiffOp.Added -> {
                    DiffLine("+ ${op.text}", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }

                is DiffOp.Changed -> {
                    DiffLine("- ${op.before}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                    DiffLine("+ ${op.after}", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable
private fun DiffLine(
    text: String,
    background: androidx.compose.ui.graphics.Color,
    foreground: androidx.compose.ui.graphics.Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = foreground,
        modifier = Modifier.fillMaxWidth().background(background, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

private fun buildRevisionDiff(
    base: JsonObject,
    target: JsonObject,
): List<DiffOp> {
    val ops = mutableListOf<DiffOp>()
    val baseTitle = base.textOrNull("title").orEmpty()
    val targetTitle = target.textOrNull("title").orEmpty()
    if (baseTitle != targetTitle) {
        ops += DiffOp.Changed("标题：$baseTitle", "标题：$targetTitle")
    }
    val baseDoc = runCatching { TiptapCodec.decode(base["content"] ?: JsonNull) }.getOrNull()
    val targetDoc = runCatching { TiptapCodec.decode(target["content"] ?: JsonNull) }.getOrNull()
    if (baseDoc == null || targetDoc == null) {
        if (baseDoc != targetDoc) ops += DiffOp.Changed(base["content"]?.toString() ?: "", target["content"]?.toString() ?: "")
        return ops
    }
    val beforeBlocks = baseDoc.blocks
    val afterBlocks = targetDoc.blocks
    val beforeKeys = beforeBlocks.mapIndexed { index, block -> blockKey(block, index) }
    val afterKeys = afterBlocks.mapIndexed { index, block -> blockKey(block, index) }
    val dp = Array(beforeKeys.size + 1) { IntArray(afterKeys.size + 1) }
    for (i in beforeKeys.lastIndex downTo 0) {
        for (j in afterKeys.lastIndex downTo 0) {
            dp[i][j] =
                if (beforeKeys[i] == afterKeys[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
        }
    }
    var i = 0
    var j = 0
    while (i < beforeBlocks.size || j < afterBlocks.size) {
        when {
            i < beforeBlocks.size && j < afterBlocks.size && beforeKeys[i] == afterKeys[j] -> {
                if (beforeBlocks[i] != afterBlocks[j]) {
                    ops += DiffOp.Changed(summarizeBlock(beforeBlocks[i]), summarizeBlock(afterBlocks[j]))
                } else {
                    ops += DiffOp.Equal(summarizeBlock(afterBlocks[j]))
                }
                i++
                j++
            }

            i < beforeBlocks.size && (j >= afterBlocks.size || dp[i + 1][j] >= dp[i][j + 1]) -> {
                ops += DiffOp.Removed(summarizeBlock(beforeBlocks[i]))
                i++
            }

            else -> {
                ops += DiffOp.Added(summarizeBlock(afterBlocks[j]))
                j++
            }
        }
    }
    return ops
}

private fun blockKey(
    block: com.github.woodsmarshes.chat.core.document.TiptapBlock,
    index: Int,
): String = block.blockId ?: "fallback:$index:${summarizeBlock(block)}"

private fun summarizeBlock(block: com.github.woodsmarshes.chat.core.document.TiptapBlock): String {
    val text =
        block
            .flattenedText()
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    val prefix =
        when (block) {
            is com.github.woodsmarshes.chat.core.document.TiptapHeading -> "H${block.level} "
            is com.github.woodsmarshes.chat.core.document.TiptapBlockquote -> "引用 "
            is com.github.woodsmarshes.chat.core.document.TiptapBulletList -> "列表 "
            is com.github.woodsmarshes.chat.core.document.TiptapOrderedList -> "有序列表 "
            is com.github.woodsmarshes.chat.core.document.TiptapTaskList -> "任务 "
            is com.github.woodsmarshes.chat.core.document.TiptapCodeBlock -> "代码 "
            is com.github.woodsmarshes.chat.core.document.TiptapImage -> "图片 ${block.alt.orEmpty()} "
            is com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule -> "分割线"
            else -> ""
        }
    return (prefix + text).take(200).ifBlank { "（空段落）" }
}

private fun reviewStatusLabel(status: String?): String =
    when (status) {
        "pending" -> "待审阅"
        "approved" -> "已通过"
        "changes_requested" -> "需修改"
        "merged" -> "已合并"
        "withdrawn" -> "已撤回"
        null, "" -> "草稿"
        else -> status
    }

private fun JsonObject.textOrNull(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return (element as? JsonPrimitive)?.content
}

private fun JsonObject.arrayOrEmpty(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())
