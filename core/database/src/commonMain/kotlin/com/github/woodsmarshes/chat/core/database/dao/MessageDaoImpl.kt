package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.SuspendingTransactionWithoutReturn
import com.github.woodsmarshes.chat.core.database.dao.write.inDaoTransaction
import com.github.woodsmarshes.chat.core.database.dao.write.revokeMessageIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.seedMessageIfMissing
import com.github.woodsmarshes.chat.core.database.dao.write.seedMessagesIfMissing
import com.github.woodsmarshes.chat.core.database.dao.write.updateMessageStatusIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.upsertMessageIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.upsertMessagesIfChanged
import com.github.woodsmarshes.chat.core.database.dao.write.withDaoTransaction
import com.github.woodsmarshes.chat.core.database.dao.write.wouldChangeOnUpsert
import com.github.woodsmarshes.chat.core.database.di.BoundDatabaseElement
import com.github.woodsmarshes.chat.core.database.paging.KeyedQueryPagingSource
import com.github.woodsmarshes.chat.core.database.session.DatabaseSessionGate
import com.github.woodsmarshes.chat.core.database.session.DirectDatabaseSessionGate
import com.github.woodsmarshes.chat.core.database.session.SessionBoundPagingSource
import com.github.woodsmarshes.chat.core.database.session.sessionBoundQueryFlow
import com.github.woodsmarshes.chat.core.model.MessageStatus
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.GetLatestMessage
import io.github.woodsmarshes.chat.db.GetLatestMessages
import io.github.woodsmarshes.chat.db.GetMessageById
import io.github.woodsmarshes.chat.db.GetMessagesWithAllRelationsByIds
import io.github.woodsmarshes.chat.db.GetMessagesWithAllRelationsByPage
import io.github.woodsmarshes.chat.db.KeyedMessagesWithRelations
import io.github.woodsmarshes.chat.db.MessageEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

class MessageDaoImpl(
    private val dbProvider: () -> ChatDatabase,
    private val ioContext: CoroutineContext,
    private val sessionGate: DatabaseSessionGate = DirectDatabaseSessionGate(dbProvider),
) : MessageDao {
    private suspend fun writeQueries() =
        (currentCoroutineContext()[BoundDatabaseElement]?.database ?: dbProvider())
            .also {
                currentCoroutineContext().ensureActive()
            }.messagesQueries

    fun pinForPaging(): MessageDaoImpl {
        val db = dbProvider()
        return MessageDaoImpl(
            { db },
            ioContext,
            com.github.woodsmarshes.chat.core.database.session
                .PinnedDatabaseSessionGate(db, sessionGate),
        )
    }

    private val queries
        get() = dbProvider().messagesQueries

    override suspend fun transaction(body: suspend SuspendingTransactionWithoutReturn.() -> Unit) {
        withDaoTransaction {
            writeQueries().transaction(body = body)
        }
    }

    override suspend fun findMessageById(id: Uuid): GetMessageById? = writeQueries().getMessageById(id).executeAsOneOrNull()

    override suspend fun insertMessage(message: MessageEntity) {
        writeQueries().upsertMessageIfChanged(message)
    }

    override suspend fun insertMessages(messages: List<MessageEntity>) {
        writeQueries().upsertMessagesIfChanged(messages)
    }

    override fun getMessagesPaged(
        conversationId: Uuid,
        beforeTimestamp: Instant,
        limit: Long,
    ): Flow<List<MessageEntity>> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db ->
            db.messagesQueries.getMessagesPaged(
                conversationId,
                beforeTimestamp,
                limit,
            )
        }, {
            it.executeAsList()
        })

    override fun pagingSource(
        conversationId: Uuid,
        pageSize: Long,
    ): PagingSource<Uuid, KeyedMessagesWithRelations> =
        SessionBoundPagingSource(
            gate = sessionGate,
            boundDatabase = sessionGate.boundDatabase,
            boundGeneration = sessionGate.currentGeneration,
        ) { db ->
            val queries = db.messagesQueries
            KeyedQueryPagingSource(
                transacter = queries,
                context = ioContext,
                pageBoundariesProvider = { anchorId, limit ->
                    queries.messageBoundaries(
                        limit = limit,
                        referenceId = anchorId ?: Uuid.NIL,
                        conversationId = conversationId,
                    )
                },
                queryProvider = { beginInclusive, endExclusive ->
                    queries.keyedMessagesWithRelations(
                        conversationId = conversationId,
                        beginInclusive = beginInclusive,
                        endExclusive = endExclusive,
                    )
                },
                keyOfRow = { it.id },
            )
        }

    override fun getMessagesWithRelationsByPage(
        conversationId: Uuid,
        beforeId: Uuid?,
        limit: Long,
    ): Flow<List<GetMessagesWithAllRelationsByPage>> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db ->
            db.messagesQueries.getMessagesWithAllRelationsByPage(
                conversationId,
                beforeId,
                limit,
            )
        }, {
            it.executeAsList()
        })

    override fun getMessagesWithRelationsByIds(ids: List<Uuid>): Flow<List<GetMessagesWithAllRelationsByIds>> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db -> db.messagesQueries.getMessagesWithAllRelationsByIds(ids) }, {
            it.executeAsList()
        })

    override fun getLatestMessage(conversationId: Uuid): Flow<GetLatestMessage?> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db -> db.messagesQueries.getLatestMessage(conversationId) }, {
            it.executeAsOneOrNull()
        })

    override fun getLatestMessages(conversationIds: List<Uuid>): Flow<List<GetLatestMessages>> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db -> db.messagesQueries.getLatestMessages(conversationIds) }, {
            it.executeAsList()
        })

    override fun getMessageById(id: Uuid): Flow<GetMessageById?> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db -> db.messagesQueries.getMessageById(id) }, {
            it.executeAsOneOrNull()
        })

    override fun getRepliesToMessage(messageId: Uuid): Flow<List<MessageEntity>> =
        sessionBoundQueryFlow(sessionGate, ioContext, { db -> db.messagesQueries.getRepliesToMessage(messageId) }, {
            it.executeAsList()
        })

    override suspend fun updateMessageStatus(
        oldId: Uuid,
        newId: Uuid,
        createdAt: Instant,
        status: MessageStatus,
    ) {
        writeQueries().updateMessageStatusIfChanged(oldId, newId, createdAt, status)
    }

    override suspend fun revokeMessage(
        id: Uuid,
        revokedAt: Instant,
    ): Boolean = writeQueries().revokeMessageIfChanged(id, revokedAt)

    override suspend fun getRetryableMessages(retryAfter: Instant): List<MessageEntity> =
        writeQueries().getRetryableMessages(retryAfter.toEpochMilliseconds()).executeAsList()

    override suspend fun hasStaleMessages(giveUpBefore: Instant): Boolean =
        writeQueries().hasStaleMessages(giveUpBefore.toEpochMilliseconds()).executeAsOneOrNull() != null

    override suspend fun failStaleMessages(giveUpBefore: Instant) {
        // Generated as a suspend statement (UPDATE), executes directly.
        writeQueries().failStaleMessages(giveUpBefore.toEpochMilliseconds())
    }

    private fun Uuid.storageKey(): String = toString().replace("-", "")

    override suspend fun startAttempt(
        id: Uuid,
        now: Instant,
    ) {
        writeQueries().startAttempt(id.storageKey(), now.toEpochMilliseconds())
    }

    override suspend fun claimFailedMessage(
        id: Uuid,
        now: Instant,
    ): Boolean {
        val q = writeQueries()
        var claimed = false
        q.transaction {
            val row = q.getMessageById(id).executeAsOneOrNull()
            if (row?.local_send_status == MessageStatus.FAILED) {
                q.updateMessageStatus(MessageStatus.SENDING, row.created_at, id, id)
                q.startAttempt(id.storageKey(), now.toEpochMilliseconds())
                claimed = true
            }
        }
        return claimed
    }

    override suspend fun recordAttempt(
        id: Uuid,
        createdAt: Instant,
        now: Instant,
    ) {
        writeQueries().recordAttempt(id.storageKey(), createdAt.toEpochMilliseconds(), now.toEpochMilliseconds())
    }

    override suspend fun mergeServerMessage(
        message: MessageEntity,
        localId: Uuid?,
    ) {
        val q = writeQueries()
        val target = message.copy(local_send_status = MessageStatus.SENT)
        val shouldWrite =
            if (inDaoTransaction()) {
                true
            } else {
                val existing = q.getMessageEntityById(target.id).executeAsOneOrNull()
                existing == null || target.wouldChangeOnUpsert(existing)
            }
        q.transaction {
            if (shouldWrite) {
                q.upsertMessage(target)
            }
            if (localId != null && localId != message.id) {
                q.replaceReplyReferences(message.id, localId)
                q.replaceConversationReferences(message.id, localId)
                q.replaceReadReferences(message.id, localId)
                q.deleteMessage(localId)
                q.clearAttempt(localId.storageKey())
            }
            q.clearAttempt(message.id.storageKey())
        }
    }

    override suspend fun getScopeCursor(
        scope: String,
        id: Uuid,
    ): Long? = writeQueries().getScopeCursor(scope, id.toString()).executeAsOneOrNull()

    override suspend fun setScopeCursor(
        scope: String,
        id: Uuid,
        revision: Long,
    ) {
        writeQueries().setScopeCursor(scope, id.toString(), revision)
    }

    override suspend fun markUnreadRefreshPending(conversationId: Uuid) {
        writeQueries().markUnreadRefreshPending(conversationId.toString())
    }

    override suspend fun getUnreadRefreshPendingConversations(): List<Uuid> =
        writeQueries().getUnreadRefreshPendingConversations().executeAsList().map(Uuid::parse)

    override suspend fun getUnreadRefreshPendingGeneration(conversationId: Uuid): Long? =
        writeQueries().getUnreadRefreshPendingGeneration(conversationId.toString()).executeAsOneOrNull()

    override suspend fun confirmUnreadRefreshPending(
        conversationId: Uuid,
        expectedGeneration: Long,
    ) {
        writeQueries().confirmUnreadRefreshPending(conversationId.toString(), expectedGeneration)
    }

    override suspend fun seedMessage(message: MessageEntity) {
        writeQueries().seedMessageIfMissing(message)
    }

    override suspend fun seedMessages(messages: List<MessageEntity>) {
        writeQueries().seedMessagesIfMissing(messages)
    }

    override suspend fun deleteMessage(id: Uuid) {
        writeQueries().deleteMessage(id)
    }

    override suspend fun clearConversationHistory(conversationId: Uuid) {
        writeQueries().clearConversationHistory(conversationId)
    }

    override suspend fun getWindowGeneration(conversationId: Uuid): Long =
        writeQueries().getWindowGeneration(conversationId.toString()).executeAsOneOrNull() ?: 0L

    override suspend fun getOldestConfirmedTimelineMessageId(conversationId: Uuid): Uuid? =
        writeQueries().getOldestConfirmedTimelineMessageId(conversationId).executeAsOneOrNull()

    override suspend fun demoteTimelineBefore(
        conversationId: Uuid,
        windowOldestId: Uuid,
    ) {
        val q = writeQueries()
        q.transaction {
            q.demoteTimelineBefore(conversationId = conversationId, windowOldestId = windowOldestId)
            q.advanceWindowGeneration(conversationId.toString())
        }
    }

    override suspend fun demoteAllTimelineMessages(conversationId: Uuid) {
        val q = writeQueries()
        q.transaction {
            q.demoteAllTimelineMessages(conversationId = conversationId)
            q.advanceWindowGeneration(conversationId.toString())
        }
    }

    override suspend fun advanceWindowGeneration(conversationId: Uuid) {
        writeQueries().advanceWindowGeneration(conversationId.toString())
    }
}
