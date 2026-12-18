package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.MessageStatus
import io.github.woodsmarshes.chat.db.MessageEntity
import io.github.woodsmarshes.chat.db.MessagesQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Matches `upsertMessage`'s conflict update semantics. `conversation_id` and
 * `user_id` are not updated on conflict; `revoked_at` and `local_send_status`
 * use COALESCE; `in_timeline` is the maximum of old and new booleans.
 */
internal fun MessageEntity.mergedForUpsert(existing: MessageEntity): MessageEntity =
    existing.copy(
        category = category,
        render_type = render_type,
        content = content,
        reply_to_message_id = reply_to_message_id,
        created_at = created_at.storedInstant(),
        revoked_at = (revoked_at ?: existing.revoked_at)?.storedInstant(),
        local_send_status = local_send_status ?: existing.local_send_status,
        in_timeline = existing.in_timeline || in_timeline,
    )

internal fun MessageEntity.wouldChangeOnUpsert(existing: MessageEntity): Boolean = mergedForUpsert(existing) != existing

private suspend fun MessagesQueries.loadExistingMessages(messages: Collection<MessageEntity>): Map<Uuid, MessageEntity> {
    val result = HashMap<Uuid, MessageEntity>(messages.size)
    for (chunk in messages.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getMessageEntitiesByIds(chunk.map { it.id })
            .executeAsList()
            .forEach { result[it.id] = it }
    }
    return result
}

internal suspend fun MessagesQueries.upsertMessageIfChanged(message: MessageEntity) {
    if (inDaoTransaction()) {
        upsertMessage(message)
        return
    }
    val existing = getMessageEntityById(message.id).executeAsOneOrNull()
    if (existing == null || message.wouldChangeOnUpsert(existing)) {
        upsertMessage(message)
    }
}

internal suspend fun MessagesQueries.upsertMessagesIfChanged(messages: List<MessageEntity>) {
    if (messages.isEmpty()) return
    if (inDaoTransaction()) {
        messages.forEach { upsertMessage(it) }
        return
    }
    val uniqueMessages = messages.associateByLast(MessageEntity::id)
    val existingById = loadExistingMessages(uniqueMessages.values)
    val changed =
        uniqueMessages.values.filter { message ->
            val existing = existingById[message.id]
            existing == null || message.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertMessage(it) }
    }
}

internal suspend fun MessagesQueries.seedMessageIfMissing(message: MessageEntity) {
    if (inDaoTransaction()) {
        seedMessage(message)
        return
    }
    if (getMessageEntityById(message.id).executeAsOneOrNull() == null) {
        seedMessage(message)
    }
}

internal suspend fun MessagesQueries.seedMessagesIfMissing(messages: List<MessageEntity>) {
    if (messages.isEmpty()) return
    if (inDaoTransaction()) {
        messages.forEach { seedMessage(it) }
        return
    }
    val uniqueMessages = messages.distinctByFirst(MessageEntity::id)
    val existingIds = HashSet<Uuid>(uniqueMessages.size)
    for (chunk in uniqueMessages.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getExistingMessageIds(chunk.map { it.id })
            .executeAsList()
            .forEach { existingIds.add(it) }
    }
    val missing = uniqueMessages.filter { it.id !in existingIds }
    if (missing.isEmpty()) return
    transactionWithResult {
        missing.forEach { seedMessage(it) }
    }
}

internal suspend fun MessagesQueries.updateMessageStatusIfChanged(
    oldId: Uuid,
    newId: Uuid,
    createdAt: Instant,
    status: MessageStatus,
) {
    if (inDaoTransaction()) {
        updateMessageStatus(status, createdAt, newId, oldId)
        return
    }
    val existing = getMessageEntityById(oldId).executeAsOneOrNull()
    if (existing != null &&
        (
            newId != oldId ||
                existing.local_send_status != status ||
                existing.created_at != createdAt.storedInstant()
        )
    ) {
        updateMessageStatus(status, createdAt.storedInstant(), newId, oldId)
    }
}

internal suspend fun MessagesQueries.revokeMessageIfChanged(
    id: Uuid,
    revokedAt: Instant,
): Boolean {
    if (inDaoTransaction()) {
        return revokeMessage(revokedAt = revokedAt, id = id) > 0L
    }
    val existing = getMessageEntityById(id).executeAsOneOrNull()
    if (existing == null || existing.revoked_at != null) {
        return false
    }
    return revokeMessage(revokedAt = revokedAt, id = id) > 0L
}
