package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.SuspendingTransactionWithoutReturn
import com.github.woodsmarshes.chat.core.model.MessageStatus
import io.github.woodsmarshes.chat.db.GetLatestMessage
import io.github.woodsmarshes.chat.db.GetLatestMessages
import io.github.woodsmarshes.chat.db.GetMessageById
import io.github.woodsmarshes.chat.db.GetMessagesWithAllRelationsByIds
import io.github.woodsmarshes.chat.db.GetMessagesWithAllRelationsByPage
import io.github.woodsmarshes.chat.db.KeyedMessagesWithRelations
import io.github.woodsmarshes.chat.db.MessageEntity
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant
import kotlin.uuid.Uuid

interface MessageDao {
    suspend fun transaction(body: suspend SuspendingTransactionWithoutReturn.() -> Unit)

    // 写入
    suspend fun insertMessage(message: MessageEntity)

    suspend fun insertMessages(messages: List<MessageEntity>)

    // 查询 - 基础分页
    fun getMessagesPaged(
        conversationId: Uuid,
        beforeTimestamp: Instant,
        limit: Long,
    ): Flow<List<MessageEntity>>

    fun pagingSource(
        conversationId: Uuid,
        pageSize: Long,
    ): PagingSource<Uuid, KeyedMessagesWithRelations>

    // 查询 - 核心关联分页 (带发送者信息)
    fun getMessagesWithRelationsByPage(
        conversationId: Uuid,
        beforeId: Uuid?,
        limit: Long,
    ): Flow<List<GetMessagesWithAllRelationsByPage>>

    // 查询 - 批量补全回复引用
    fun getMessagesWithRelationsByIds(ids: List<Uuid>): Flow<List<GetMessagesWithAllRelationsByIds>>

    // 获取单个会话的最后一条消息
    fun getLatestMessage(conversationId: Uuid): Flow<GetLatestMessage?>

    // 批量获取多个会话的最后一条消息
    fun getLatestMessages(conversationIds: List<Uuid>): Flow<List<GetLatestMessages>>

    fun getMessageById(id: Uuid): Flow<GetMessageById?>

    /** One-shot query; does not collect an observation flow or change dispatchers. */
    suspend fun findMessageById(id: Uuid): GetMessageById?

    fun getRepliesToMessage(messageId: Uuid): Flow<List<MessageEntity>>

    // 更新与状态管理
    suspend fun updateMessageStatus(
        oldId: Uuid,
        newId: Uuid,
        createdAt: Instant,
        status: MessageStatus,
    )

    /**
     * Marks the message revoked. Returns false for an already-revoked row so
     * duplicate withdraw events do not retract the unread badge twice.
     */
    suspend fun revokeMessage(
        id: Uuid,
        revokedAt: Instant,
    ): Boolean

    /**
     * Demotes confirmed messages older than [windowOldestId] to
     * [MessageEntity.in_timeline] = false (window jump) and increments the
     * persistent timeline window generation for [conversationId] in the same
     * transaction so in-flight history page loads can detect and discard stale
     * responses. Outbox rows (SENDING/FAILED) are never demoted so their reply
     * targets survive; demoted rows stay on disk for reply-preview joins.
     */
    suspend fun demoteTimelineBefore(
        conversationId: Uuid,
        windowOldestId: Uuid,
    )

    /**
     * Demotes all confirmed messages in [conversationId] to
     * [MessageEntity.in_timeline] = false and increments the persistent
     * timeline window generation in the same transaction (used when a
     * conversation snapshot is empty).
     */
    suspend fun demoteAllTimelineMessages(conversationId: Uuid)

    /**
     * Increments the persistent timeline window generation for [conversationId].
     */
    suspend fun advanceWindowGeneration(conversationId: Uuid)

    /**
     * Returns the persistent timeline window generation for [conversationId]
     * (0 when the conversation has never experienced a window demotion).
     */
    suspend fun getWindowGeneration(conversationId: Uuid): Long

    /**
     * Returns the oldest confirmed (`local_send_status IS NULL` or `SENT`)
     * message ID currently in the active timeline (`in_timeline = true`), or
     * null when no confirmed timeline rows exist. Outbox placeholders
     * (`SENDING`/`FAILED`) and hidden reply/preview seeds (`in_timeline = false`)
     * are excluded.
     */
    suspend fun getOldestConfirmedTimelineMessageId(conversationId: Uuid): Uuid?

    suspend fun getRetryableMessages(retryAfter: Instant): List<MessageEntity>

    /** Returns whether any outbox row is old enough for [failStaleMessages] to affect. */
    suspend fun hasStaleMessages(giveUpBefore: Instant): Boolean

    suspend fun failStaleMessages(giveUpBefore: Instant)

    suspend fun startAttempt(
        id: Uuid,
        now: Instant,
    )

    suspend fun claimFailedMessage(
        id: Uuid,
        now: Instant,
    ): Boolean

    suspend fun recordAttempt(
        id: Uuid,
        createdAt: Instant,
        now: Instant,
    )

    suspend fun mergeServerMessage(
        message: MessageEntity,
        localId: Uuid?,
    )

    /**
     * Event/preview seed: INSERT OR IGNORE with [MessageEntity.in_timeline]
     * carried by the entity — never downgrades an existing timeline row.
     */
    suspend fun seedMessage(message: MessageEntity)

    suspend fun seedMessages(messages: List<MessageEntity>)

    suspend fun getScopeCursor(
        scope: String,
        id: Uuid,
    ): Long?

    suspend fun setScopeCursor(
        scope: String,
        id: Uuid,
        revision: Long,
    )

    /**
     * Crash-safe unread recovery task for a conversation, kept separate from
     * the sync cursor (a pending task must not make an uninitialized
     * conversation look initialized). [markUnreadRefreshPending] increments a
     * monotonic generation; [confirmUnreadRefreshPending] retires the task
     * only when the generation still matches the one the request read.
     */
    suspend fun markUnreadRefreshPending(conversationId: Uuid)

    suspend fun getUnreadRefreshPendingConversations(): List<Uuid>

    suspend fun getUnreadRefreshPendingGeneration(conversationId: Uuid): Long?

    suspend fun confirmUnreadRefreshPending(
        conversationId: Uuid,
        expectedGeneration: Long,
    )

    // 删除
    suspend fun deleteMessage(id: Uuid)

    suspend fun clearConversationHistory(conversationId: Uuid)
}
