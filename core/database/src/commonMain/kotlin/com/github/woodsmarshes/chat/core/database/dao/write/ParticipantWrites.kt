package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import io.github.woodsmarshes.chat.db.ParticipantEntity
import io.github.woodsmarshes.chat.db.ParticipantsQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

private data class ParticipantKey(
    val conversationId: Uuid,
    val userId: Uuid,
)

private fun ParticipantEntity.key(): ParticipantKey = ParticipantKey(conversation_id, user_id)

/**
 * Matches `upsertParticipant`'s conflict update semantics. A null incoming
 * value preserves the existing column through COALESCE.
 */
internal fun ParticipantEntity.mergedForUpsert(existing: ParticipantEntity): ParticipantEntity =
    existing.copy(
        role = role,
        last_read_message_id = last_read_message_id ?: existing.last_read_message_id,
        joined_at = joined_at.storedInstant(),
        muted_until = (muted_until ?: existing.muted_until)?.storedInstant(),
        settings = settings,
    )

internal fun ParticipantEntity.wouldChangeOnUpsert(existing: ParticipantEntity): Boolean = mergedForUpsert(existing) != existing

private suspend fun ParticipantsQueries.loadExistingParticipants(
    participants: Collection<ParticipantEntity>,
): Map<ParticipantKey, ParticipantEntity> {
    val conversationIds = LinkedHashSet<Uuid>(participants.size)
    participants.forEach { conversationIds.add(it.conversation_id) }
    val result = HashMap<ParticipantKey, ParticipantEntity>(participants.size)
    for (chunk in conversationIds.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getParticipantsByConversationIds(chunk)
            .executeAsList()
            .forEach { result[it.key()] = it }
    }
    return result
}

internal suspend fun ParticipantsQueries.upsertParticipantIfChanged(participant: ParticipantEntity) {
    if (inDaoTransaction()) {
        upsertParticipant(participant)
        return
    }
    val existing =
        getParticipant(participant.conversation_id, participant.user_id).executeAsOneOrNull()
    if (existing == null || participant.wouldChangeOnUpsert(existing)) {
        upsertParticipant(participant)
    }
}

internal suspend fun ParticipantsQueries.upsertParticipantsIfChanged(participants: List<ParticipantEntity>) {
    if (participants.isEmpty()) return
    if (inDaoTransaction()) {
        participants.forEach { upsertParticipant(it) }
        return
    }
    val uniqueParticipants = participants.associateByLast { it.key() }
    val existingByKey = loadExistingParticipants(uniqueParticipants.values)
    val changed =
        uniqueParticipants.values.filter { participant ->
            val existing = existingByKey[participant.key()]
            existing == null || participant.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertParticipant(it) }
    }
}

internal suspend fun ParticipantsQueries.insertParticipantIfMissing(participant: ParticipantEntity) {
    if (inDaoTransaction()) {
        insertParticipantIfAbsent(participant)
        return
    }
    val existing =
        getParticipant(participant.conversation_id, participant.user_id).executeAsOneOrNull()
    if (existing == null) {
        insertParticipantIfAbsent(participant)
    }
}

internal suspend fun ParticipantsQueries.insertParticipantsIfMissing(participants: List<ParticipantEntity>) {
    if (participants.isEmpty()) return
    if (inDaoTransaction()) {
        participants.forEach { insertParticipantIfAbsent(it) }
        return
    }
    val uniqueParticipants = participants.distinctByFirst { it.key() }
    val existingByKey = loadExistingParticipants(uniqueParticipants)
    val missing = uniqueParticipants.filter { it.key() !in existingByKey }
    if (missing.isEmpty()) return
    transactionWithResult {
        missing.forEach { insertParticipantIfAbsent(it) }
    }
}

internal suspend fun ParticipantsQueries.updateRoleIfChanged(
    conversationId: Uuid,
    userId: Uuid,
    role: ConversationRole,
) {
    if (inDaoTransaction()) {
        updateRole(role, conversationId, userId)
        return
    }
    val existing = getParticipant(conversationId, userId).executeAsOneOrNull()
    if (existing != null && existing.role != role) {
        updateRole(role, conversationId, userId)
    }
}

internal suspend fun ParticipantsQueries.updateLastReadMessageIfChanged(
    conversationId: Uuid,
    userId: Uuid,
    lastMessageId: Uuid?,
) {
    if (inDaoTransaction()) {
        updateLastReadMessage(lastMessageId, conversationId, userId)
        return
    }
    val existing = getParticipant(conversationId, userId).executeAsOneOrNull()
    if (existing != null && lastMessageId != null) {
        val current = existing.last_read_message_id
        if (current == null || current < lastMessageId) {
            updateLastReadMessage(lastMessageId, conversationId, userId)
        }
    }
}

internal suspend fun ParticipantsQueries.updateMuteStatusIfChanged(
    conversationId: Uuid,
    userId: Uuid,
    mutedUntil: Instant?,
) {
    if (inDaoTransaction()) {
        updateMuteStatus(mutedUntil, conversationId, userId)
        return
    }
    val existing = getParticipant(conversationId, userId).executeAsOneOrNull()
    if (existing != null && existing.muted_until != mutedUntil?.storedInstant()) {
        updateMuteStatus(mutedUntil?.storedInstant(), conversationId, userId)
    }
}

internal suspend fun ParticipantsQueries.updateSettingsIfChanged(
    conversationId: Uuid,
    userId: Uuid,
    settings: ParticipantSettings,
) {
    if (inDaoTransaction()) {
        updateSettings(settings, conversationId, userId)
        return
    }
    val existing = getParticipant(conversationId, userId).executeAsOneOrNull()
    if (existing != null && existing.settings != settings) {
        updateSettings(settings, conversationId, userId)
    }
}

internal suspend fun ParticipantsQueries.removeParticipantIfExists(
    conversationId: Uuid,
    userId: Uuid,
) {
    if (inDaoTransaction()) {
        removeParticipant(conversationId, userId)
        return
    }
    if (getParticipant(conversationId, userId).executeAsOneOrNull() != null) {
        removeParticipant(conversationId, userId)
    }
}
