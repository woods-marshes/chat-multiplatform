package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.ConversationMetadata
import io.github.woodsmarshes.chat.db.ConversationEntity
import io.github.woodsmarshes.chat.db.ConversationsQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Matches `upsertConversation`'s conflict update semantics. `type`,
 * `created_at` and `unread_count` are not updated on conflict; `deleted_at` and
 * `updated_at` are assigned directly, while nullable payload columns use
 * COALESCE.
 */
internal fun ConversationEntity.mergedForUpsert(existing: ConversationEntity): ConversationEntity =
    existing.copy(
        last_message_id = last_message_id ?: existing.last_message_id,
        metadata = metadata ?: existing.metadata,
        updated_at = updated_at.storedInstant(),
        deleted_at = deleted_at?.storedInstant(),
        archived_at = (archived_at ?: existing.archived_at)?.storedInstant(),
    )

internal fun ConversationEntity.wouldChangeOnUpsert(existing: ConversationEntity): Boolean = mergedForUpsert(existing) != existing

private suspend fun ConversationsQueries.loadExistingConversations(
    conversations: Collection<ConversationEntity>,
): Map<Uuid, ConversationEntity> {
    val result = HashMap<Uuid, ConversationEntity>(conversations.size)
    for (chunk in conversations.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getConversationsByIds(chunk.map { it.id })
            .executeAsList()
            .forEach { result[it.id] = it }
    }
    return result
}

internal suspend fun ConversationsQueries.upsertConversationIfChanged(conversation: ConversationEntity) {
    if (inDaoTransaction()) {
        upsertConversation(conversation)
        return
    }
    val existing = getConversationById(conversation.id).executeAsOneOrNull()
    if (existing == null || conversation.wouldChangeOnUpsert(existing)) {
        upsertConversation(conversation)
    }
}

internal suspend fun ConversationsQueries.upsertConversationsIfChanged(conversations: List<ConversationEntity>) {
    if (conversations.isEmpty()) return
    if (inDaoTransaction()) {
        conversations.forEach { upsertConversation(it) }
        return
    }
    val uniqueConversations = conversations.associateByLast(ConversationEntity::id)
    val existingById = loadExistingConversations(uniqueConversations.values)
    val changed =
        uniqueConversations.values.filter { conversation ->
            val existing = existingById[conversation.id]
            existing == null || conversation.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertConversation(it) }
    }
}

internal suspend fun ConversationsQueries.updateLastMessageIfChanged(
    id: Uuid,
    lastMessageId: Uuid?,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateLastMessage(lastMessageId = lastMessageId, updatedAt = updatedAt, id = id)
        return
    }
    val existing = getConversationById(id).executeAsOneOrNull()
    if (existing != null &&
        (existing.last_message_id != lastMessageId || existing.updated_at != updatedAt.storedInstant())
    ) {
        updateLastMessage(lastMessageId = lastMessageId, updatedAt = updatedAt, id = id)
    }
}

internal suspend fun ConversationsQueries.updateMetadataIfChanged(
    id: Uuid,
    metadata: ConversationMetadata?,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateMetadata(metadata = metadata, updatedAt = updatedAt, id = id)
        return
    }
    val existing = getConversationById(id).executeAsOneOrNull()
    if (existing != null && (existing.metadata != metadata || existing.updated_at != updatedAt.storedInstant())) {
        updateMetadata(metadata = metadata, updatedAt = updatedAt, id = id)
    }
}

internal suspend fun ConversationsQueries.setUnreadCountIfChanged(
    id: Uuid,
    count: Long,
) {
    if (inDaoTransaction()) {
        setUnreadCount(count, id)
        return
    }
    val existing = getConversationById(id).executeAsOneOrNull()
    if (existing != null && existing.unread_count != count) {
        setUnreadCount(count, id)
    }
}

internal suspend fun ConversationsQueries.softDeleteConversationIfChanged(
    id: Uuid,
    deletedAt: Instant,
) {
    if (inDaoTransaction()) {
        softDeleteConversation(deletedAt = deletedAt, id = id)
        return
    }
    val existing = getConversationById(id).executeAsOneOrNull()
    if (existing != null && existing.deleted_at != deletedAt.storedInstant()) {
        softDeleteConversation(deletedAt = deletedAt, id = id)
    }
}

internal suspend fun ConversationsQueries.archiveConversationIfChanged(
    id: Uuid,
    timestamp: Instant,
) {
    if (inDaoTransaction()) {
        archiveConversation(timestamp, id)
        return
    }
    val existing = getConversationById(id).executeAsOneOrNull()
    if (existing != null && existing.archived_at == null) {
        archiveConversation(timestamp, id)
    }
}
