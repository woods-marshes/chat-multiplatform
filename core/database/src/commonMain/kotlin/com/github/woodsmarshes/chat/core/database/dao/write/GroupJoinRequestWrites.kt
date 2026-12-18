package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.RequestStatus
import io.github.woodsmarshes.chat.db.GroupJoinRequestEntity
import io.github.woodsmarshes.chat.db.GroupJoinRequestsQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * `upsertGroupJoinRequest` is an `INSERT OR REPLACE`, so every column is
 * replaced by the incoming row on conflict.
 */
internal fun GroupJoinRequestEntity.mergedForUpsert(existing: GroupJoinRequestEntity): GroupJoinRequestEntity =
    existing.copy(
        conversation_id = conversation_id,
        applicant_id = applicant_id,
        message = message,
        status = status,
        handled_by = handled_by,
        created_at = created_at.storedInstant(),
        updated_at = updated_at.storedInstant(),
    )

internal fun GroupJoinRequestEntity.wouldChangeOnUpsert(existing: GroupJoinRequestEntity): Boolean = mergedForUpsert(existing) != existing

/**
 * Matches `seedGroupJoinRequest`'s conflict update: only `message` (COALESCE)
 * and `updated_at` are changed.
 */
internal fun GroupJoinRequestEntity.mergedForSeed(existing: GroupJoinRequestEntity): GroupJoinRequestEntity =
    existing.copy(
        message = message ?: existing.message,
        updated_at = updated_at.storedInstant(),
    )

internal fun GroupJoinRequestEntity.wouldChangeOnSeed(existing: GroupJoinRequestEntity): Boolean = mergedForSeed(existing) != existing

private suspend fun GroupJoinRequestsQueries.loadExistingRequests(
    requests: Collection<GroupJoinRequestEntity>,
): Map<Uuid, GroupJoinRequestEntity> {
    val result = HashMap<Uuid, GroupJoinRequestEntity>(requests.size)
    for (chunk in requests.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getGroupJoinRequestsByIds(chunk.map { it.id })
            .executeAsList()
            .forEach { result[it.id] = it }
    }
    return result
}

internal suspend fun GroupJoinRequestsQueries.upsertGroupJoinRequestIfChanged(request: GroupJoinRequestEntity) {
    if (inDaoTransaction()) {
        upsertGroupJoinRequest(request)
        return
    }
    val existing = getGroupJoinRequestById(request.id).executeAsOneOrNull()
    if (existing == null || request.wouldChangeOnUpsert(existing)) {
        upsertGroupJoinRequest(request)
    }
}

internal suspend fun GroupJoinRequestsQueries.upsertGroupJoinRequestsIfChanged(requests: List<GroupJoinRequestEntity>) {
    if (requests.isEmpty()) return
    if (inDaoTransaction()) {
        requests.forEach { upsertGroupJoinRequest(it) }
        return
    }
    val uniqueRequests = requests.associateByLast(GroupJoinRequestEntity::id)
    val existingById = loadExistingRequests(uniqueRequests.values)
    val changed =
        uniqueRequests.values.filter { request ->
            val existing = existingById[request.id]
            existing == null || request.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertGroupJoinRequest(it) }
    }
}

internal suspend fun GroupJoinRequestsQueries.seedGroupJoinRequestIfChanged(request: GroupJoinRequestEntity) {
    if (inDaoTransaction()) {
        seedGroupJoinRequest(request)
        return
    }
    val existing = getGroupJoinRequestById(request.id).executeAsOneOrNull()
    if (existing == null || request.wouldChangeOnSeed(existing)) {
        seedGroupJoinRequest(request)
    }
}

internal suspend fun GroupJoinRequestsQueries.updateGroupJoinRequestStatusIfChanged(
    id: Uuid,
    status: RequestStatus,
    handledBy: Uuid?,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateGroupJoinRequestStatus(status, handledBy, updatedAt, id)
        return
    }
    val existing = getGroupJoinRequestById(id).executeAsOneOrNull()
    if (existing != null &&
        (
            existing.status != status ||
                existing.handled_by != handledBy ||
                existing.updated_at != updatedAt.storedInstant()
        )
    ) {
        updateGroupJoinRequestStatus(status, handledBy, updatedAt.storedInstant(), id)
    }
}

internal suspend fun GroupJoinRequestsQueries.deleteGroupJoinRequestsIfAny(conversationId: Uuid) {
    if (inDaoTransaction()) {
        deleteGroupJoinRequestsForConversation(conversationId)
        return
    }
    if (hasGroupJoinRequestsForConversation(conversationId).executeAsOneOrNull() != null) {
        deleteGroupJoinRequestsForConversation(conversationId)
    }
}
