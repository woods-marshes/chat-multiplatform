package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.ContactStatus
import io.github.woodsmarshes.chat.db.ContactEntity
import io.github.woodsmarshes.chat.db.ContactsQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Matches `upsertContact`'s conflict update semantics: every non-key column is
 * assigned directly from the incoming row.
 */
internal fun ContactEntity.mergedForUpsert(existing: ContactEntity): ContactEntity =
    existing.copy(
        status = status,
        nickname = nickname,
        alias = alias,
        created_at = created_at.storedInstant(),
        updated_at = updated_at.storedInstant(),
    )

internal fun ContactEntity.wouldChangeOnUpsert(existing: ContactEntity): Boolean = mergedForUpsert(existing) != existing

private suspend fun ContactsQueries.loadExistingContacts(contacts: Collection<ContactEntity>): Map<Uuid, ContactEntity> {
    val result = HashMap<Uuid, ContactEntity>(contacts.size)
    for (chunk in contacts.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getContactsByIds(chunk.map { it.contact_id })
            .executeAsList()
            .forEach { result[it.contact_id] = it }
    }
    return result
}

internal suspend fun ContactsQueries.upsertContactIfChanged(contact: ContactEntity) {
    if (inDaoTransaction()) {
        upsertContact(contact)
        return
    }
    val existing = getContactById(contact.contact_id).executeAsOneOrNull()
    if (existing == null || contact.wouldChangeOnUpsert(existing)) {
        upsertContact(contact)
    }
}

internal suspend fun ContactsQueries.upsertContactsIfChanged(contacts: List<ContactEntity>) {
    if (contacts.isEmpty()) return
    if (inDaoTransaction()) {
        contacts.forEach { upsertContact(it) }
        return
    }
    val uniqueContacts = contacts.associateByLast(ContactEntity::contact_id)
    val existingById = loadExistingContacts(uniqueContacts.values)
    val changed =
        uniqueContacts.values.filter { contact ->
            val existing = existingById[contact.contact_id]
            existing == null || contact.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertContact(it) }
    }
}

internal suspend fun ContactsQueries.updateAliasIfChanged(
    contactId: Uuid,
    alias: String?,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateAlias(alias, updatedAt, contactId)
        return
    }
    val existing = getContactById(contactId).executeAsOneOrNull()
    if (existing != null && (existing.alias != alias || existing.updated_at != updatedAt.storedInstant())) {
        updateAlias(alias, updatedAt, contactId)
    }
}

internal suspend fun ContactsQueries.updateStatusIfChanged(
    contactId: Uuid,
    status: ContactStatus,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateStatus(status, updatedAt, contactId)
        return
    }
    val existing = getContactById(contactId).executeAsOneOrNull()
    if (existing != null && (existing.status != status || existing.updated_at != updatedAt.storedInstant())) {
        updateStatus(status, updatedAt, contactId)
    }
}

internal suspend fun ContactsQueries.deleteContactIfExists(contactId: Uuid) {
    if (inDaoTransaction()) {
        deleteContact(contactId)
        return
    }
    if (getContactById(contactId).executeAsOneOrNull() != null) {
        deleteContact(contactId)
    }
}

internal suspend fun ContactsQueries.deleteContactsIfAny(contactIds: List<Uuid>) {
    if (contactIds.isEmpty()) return
    if (inDaoTransaction()) {
        deleteContacts(contactIds)
        return
    }
    val existing = HashSet<Uuid>(contactIds.size)
    for (chunk in contactIds.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getExistingContactIds(chunk)
            .executeAsList()
            .forEach { existing.add(it) }
    }
    if (existing.isEmpty()) return
    deleteContacts(existing.toList())
}
