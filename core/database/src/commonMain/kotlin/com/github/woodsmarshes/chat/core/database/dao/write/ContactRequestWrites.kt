package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.RequestStatus
import io.github.woodsmarshes.chat.db.ContactRequestEntity
import io.github.woodsmarshes.chat.db.ContactRequestsQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * `upsertContactRequest` is an `INSERT OR REPLACE`, so every column is
 * replaced by the incoming row on conflict.
 */
internal fun ContactRequestEntity.mergedForUpsert(existing: ContactRequestEntity): ContactRequestEntity =
    existing.copy(
        sender_id = sender_id,
        receiver_id = receiver_id,
        message = message,
        status = status,
        created_at = created_at.storedInstant(),
        updated_at = updated_at.storedInstant(),
    )

internal fun ContactRequestEntity.wouldChangeOnUpsert(existing: ContactRequestEntity): Boolean = mergedForUpsert(existing) != existing

/**
 * Matches `seedContactRequest`'s conflict update: only `message` (COALESCE) and
 * `updated_at` are changed.
 */
internal fun ContactRequestEntity.mergedForSeed(existing: ContactRequestEntity): ContactRequestEntity =
    existing.copy(
        message = message ?: existing.message,
        updated_at = updated_at.storedInstant(),
    )

internal fun ContactRequestEntity.wouldChangeOnSeed(existing: ContactRequestEntity): Boolean = mergedForSeed(existing) != existing

private suspend fun ContactRequestsQueries.loadExistingRequests(
    requests: Collection<ContactRequestEntity>,
): Map<Uuid, ContactRequestEntity> {
    val result = HashMap<Uuid, ContactRequestEntity>(requests.size)
    for (chunk in requests.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getContactRequestsByIds(chunk.map { it.id })
            .executeAsList()
            .forEach { result[it.id] = it }
    }
    return result
}

internal suspend fun ContactRequestsQueries.upsertContactRequestIfChanged(request: ContactRequestEntity) {
    if (inDaoTransaction()) {
        upsertContactRequest(request)
        return
    }
    val existing = getContactRequestById(request.id).executeAsOneOrNull()
    if (existing == null || request.wouldChangeOnUpsert(existing)) {
        upsertContactRequest(request)
    }
}

internal suspend fun ContactRequestsQueries.upsertContactRequestsIfChanged(requests: List<ContactRequestEntity>) {
    if (requests.isEmpty()) return
    if (inDaoTransaction()) {
        requests.forEach { upsertContactRequest(it) }
        return
    }
    val uniqueRequests = requests.associateByLast(ContactRequestEntity::id)
    val existingById = loadExistingRequests(uniqueRequests.values)
    val changed =
        uniqueRequests.values.filter { request ->
            val existing = existingById[request.id]
            existing == null || request.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertContactRequest(it) }
    }
}

internal suspend fun ContactRequestsQueries.seedContactRequestIfChanged(request: ContactRequestEntity) {
    if (inDaoTransaction()) {
        seedContactRequest(request)
        return
    }
    val existing = getContactRequestById(request.id).executeAsOneOrNull()
    if (existing == null || request.wouldChangeOnSeed(existing)) {
        seedContactRequest(request)
    }
}

internal suspend fun ContactRequestsQueries.updateContactRequestStatusIfChanged(
    id: Uuid,
    status: RequestStatus,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateContactRequestStatus(status, updatedAt, id)
        return
    }
    val existing = getContactRequestById(id).executeAsOneOrNull()
    if (existing != null && (existing.status != status || existing.updated_at != updatedAt.storedInstant())) {
        updateContactRequestStatus(status, updatedAt.storedInstant(), id)
    }
}

internal suspend fun ContactRequestsQueries.deleteContactRequestIfExists(id: Uuid) {
    if (inDaoTransaction()) {
        deleteContactRequest(id)
        return
    }
    if (getContactRequestById(id).executeAsOneOrNull() != null) {
        deleteContactRequest(id)
    }
}
