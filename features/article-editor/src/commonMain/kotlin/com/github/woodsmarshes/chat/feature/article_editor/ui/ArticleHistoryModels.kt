package com.github.woodsmarshes.chat.feature.articleeditor.ui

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

internal data class RevisionSummary(
    val id: String,
    val parentId: String?,
    val mergeParentId: String?,
    val createdAt: String,
    val authorName: String?,
    val title: String,
) {
    val displayTitle: String
        get() = title.ifBlank { "未命名" }
}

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
    val displayName: String
        get() = name.ifBlank { "未命名提案" }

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

    fun revisionTitle(revisionId: String?): String? = revisionId?.let { id -> revisions.firstOrNull { it.id == id }?.displayTitle }

    fun findProposalForRoom(activeRoomId: String): ProposalBranch? {
        val roomUuid = activeRoomId.removePrefix("draft:")
        return proposals.firstOrNull { it.roomId == roomUuid }
    }

    fun findProposalForReviewRoom(activeRoomId: String): ProposalBranch? {
        val revisionId = activeRoomId.removePrefix("review:")
        return proposals.firstOrNull { it.reviewRevisionId == revisionId }
    }
}

internal enum class ProposalStatus(
    val label: String,
) {
    DRAFT("草稿"),
    PENDING("待审阅"),
    CHANGES_REQUESTED("要求修改"),
    APPROVED("已通过"),
    OUTDATED("待重新送审"),
    WITHDRAWN("已撤回"),
    MERGED("已合并"),
    ;

    val isClosed: Boolean
        get() = this == MERGED || this == WITHDRAWN
}

internal data class RevisionSnapshot(
    val title: String,
    val document: TiptapDocument,
    val wordCount: Int,
    val summary: String,
)

internal sealed interface SnapshotLoad {
    data object Loading : SnapshotLoad

    data class Loaded(
        val snapshot: RevisionSnapshot,
    ) : SnapshotLoad

    data class Error(
        val message: String,
    ) : SnapshotLoad
}

internal data class RevisionTimeLabel(
    val absolute: String,
    val compact: String,
    val relative: String,
) {
    fun listMeta(wordCount: Int?): String =
        buildList {
            add(compact)
            if (relative.isNotBlank()) add(relative)
            if (wordCount != null) add(formatWordCount(wordCount))
        }.joinToString(" · ")
}

internal fun formatWordCount(count: Int): String = "$count 字"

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
    val normalized = plainText.replace(Regex("\\s+"), " ").trim()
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
            return SnapshotLoad.Error(friendlyHistoryError(failure.message, "无法读取此版本内容。"))
        }
    val snapshot =
        try {
            parseRevisionSnapshot(data)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            return SnapshotLoad.Error("此版本内容无法解析，无法显示正文与差异。")
        }
    return SnapshotLoad.Loaded(snapshot)
}

internal fun revisionTimeLabel(
    raw: String?,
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
                absolute = "时间未知",
                compact = "时间未知",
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
            elapsed.inWholeSeconds < 60 -> "刚刚"
            elapsed.inWholeMinutes < 60 -> "${elapsed.inWholeMinutes} 分钟前"
            elapsed.inWholeHours < 24 -> "${elapsed.inWholeHours} 小时前"
            elapsed.inWholeDays < 7 -> "${elapsed.inWholeDays} 天前"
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
): String =
    when {
        owner -> "你是作者"
        currentUserId != null && branch.reviewerId == currentUserId -> "你是审阅者"
        currentUserId != null && branch.editorId == currentUserId -> "你是提案编辑者"
        else -> "只读访问"
    }

internal fun friendlyHistoryError(
    raw: String?,
    fallback: String = "操作失败，请重试。",
): String {
    val message = raw?.trim().orEmpty()
    if (message.isEmpty()) return fallback
    val branchInCommitError =
        Regex("Commit unsubmitted edits in (.+?) before retrying\\.").find(message)?.groupValues?.getOrNull(1)
    return when {
        message.contains("Draft room changed", ignoreCase = true) -> {
            "草稿房间已更新，请关闭并重新打开编辑器。"
        }

        message.contains("Draft exceeds its size limit", ignoreCase = true) -> {
            "文章草稿内容过大，无法执行此操作。"
        }

        message.contains("Inactive article draft", ignoreCase = true) ||
            message.contains("Inactive article branch", ignoreCase = true) ||
            message.contains("Checkpoint precedes the branch head", ignoreCase = true) -> {
            "当前文章版本状态已失效，请关闭并重新打开编辑器。"
        }

        message.contains("Commit a main version first", ignoreCase = true) -> {
            "主线上还没有已保存的版本，请先保存主线版本后再试。"
        }

        message.contains("History request is too large", ignoreCase = true) -> {
            "历史请求数据过大，请稍后重试。"
        }

        message.contains("Invalid history request", ignoreCase = true) ||
            message.contains("Unknown article history action", ignoreCase = true) -> {
            "历史请求无效，请更新应用后重试。"
        }

        message.contains("History request failed", ignoreCase = true) -> {
            "历史记录操作失败，请稍后重试。"
        }

        message.contains("Order must be a list of block IDs", ignoreCase = true) -> {
            "段落顺序必须是块 ID 字符串列表。"
        }

        message.contains("Missing revision", ignoreCase = true) -> {
            "找不到相关版本，请刷新列表后重试。"
        }

        message.contains("Only the author", ignoreCase = true) -> {
            "只有文章作者可以执行此操作。"
        }

        message.contains("Choose a distinct proposal name", ignoreCase = true) -> {
            "提案名称已存在或不可用，请换一个名称。"
        }

        message.contains("Choose an open proposal", ignoreCase = true) -> {
            "该提案已合并或当前不可操作。"
        }

        message.contains("Choose a valid common base", ignoreCase = true) ||
            message.contains("no common base", ignoreCase = true) -> {
            "主线与提案没有共同基础版本，无法自动合并。"
        }

        message.contains("Commit unsubmitted edits", ignoreCase = true) -> {
            "「${branchInCommitError ?: "章节"}」还有未提交的修改，请先回到编辑器保存版本。"
        }

        message.contains("Main changed", ignoreCase = true) -> {
            "主线已有新版本，请刷新列表后重新操作。"
        }

        message.contains("Invalid article metadata", ignoreCase = true) -> {
            "版本元数据无效，请检查标题、摘要和封面图。"
        }

        message.contains("Unsupported document field or type", ignoreCase = true) ||
            message.contains("Expected a document", ignoreCase = true) -> {
            "版本正文包含不支持的字段或节点类型。"
        }

        message.contains("Unsupported document attribute", ignoreCase = true) -> {
            "版本正文包含不支持的属性。"
        }

        message.contains("Unexpected text or content", ignoreCase = true) -> {
            "版本正文节点结构不正确。"
        }

        message.contains("Expected arrays for marks and content", ignoreCase = true) -> {
            "版本正文的 marks 和 content 必须是数组。"
        }

        message.contains("Unsupported image source", ignoreCase = true) -> {
            "版本正文包含不安全的图片地址。"
        }

        message.contains("Unsupported link destination", ignoreCase = true) -> {
            "版本正文包含不安全的链接地址。"
        }

        message.contains("Invalid block identity", ignoreCase = true) -> {
            "版本正文的段落 ID 无效或重复。"
        }

        message.contains("Unsupported draft metadata", ignoreCase = true) -> {
            "文章草稿元数据无效。"
        }

        message.contains("current proposal version needs approval", ignoreCase = true) -> {
            "当前提案版本尚未通过审阅，或通过后又有新提交，请重新送审。"
        }

        message.contains("Reopen the merge preview", ignoreCase = true) -> {
            "合并信息已过期，请重新预览并处理冲突。"
        }

        message.contains("Reviewer not found", ignoreCase = true) -> {
            "未找到该审阅者用户名，请确认后重试。"
        }

        message.contains("Editor not found", ignoreCase = true) -> {
            "未找到该编辑者用户名，请确认后重试。"
        }

        message.contains("no longer awaiting your review", ignoreCase = true) -> {
            "此版本已不是待审版本，请刷新最新状态。"
        }

        message.contains("Choose a review decision", ignoreCase = true) -> {
            "请选择审阅结论。"
        }

        message.contains("Select a proposal with a saved version", ignoreCase = true) -> {
            "请先保存提案版本，再送审。"
        }

        message.contains("Create a new checkpoint", ignoreCase = true) -> {
            "该版本尚未完成保存，暂时无法创建提案。"
        }

        message.contains("Select a revision first", ignoreCase = true) -> {
            "请先选择一个版本。"
        }

        message.contains("Revision unavailable", ignoreCase = true) -> {
            "无法读取此版本内容，可能没有权限或版本已不可用。"
        }

        message.contains("Article unavailable", ignoreCase = true) -> {
            "无法访问此文章的历史记录。"
        }

        message.contains("Only the current merge", ignoreCase = true) -> {
            "只能撤销当前最新一次合并；更早的合并请通过恢复对应版本处理。"
        }

        message.any { char -> char in '\u4E00'..'\u9FFF' } -> {
            message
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
