package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.GroupSettings
import io.github.woodsmarshes.chat.db.GroupProfileEntity
import io.github.woodsmarshes.chat.db.GroupProfilesQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Matches `upsertGroupProfile`'s conflict update semantics. `description` and
 * `avatar_url` use COALESCE; all other fields are assigned directly, while
 * `created_at` stays unchanged.
 */
internal fun GroupProfileEntity.mergedForUpsert(existing: GroupProfileEntity): GroupProfileEntity =
    existing.copy(
        name = name,
        handle = handle,
        description = description ?: existing.description,
        avatar_url = avatar_url ?: existing.avatar_url,
        owner_id = owner_id,
        settings = settings,
        updated_at = updated_at.storedInstant(),
    )

internal fun GroupProfileEntity.wouldChangeOnUpsert(existing: GroupProfileEntity): Boolean = mergedForUpsert(existing) != existing

private suspend fun GroupProfilesQueries.loadExistingGroupProfiles(
    profiles: Collection<GroupProfileEntity>,
): Map<Uuid, GroupProfileEntity> {
    val result = HashMap<Uuid, GroupProfileEntity>(profiles.size)
    for (chunk in profiles.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getGroupProfiles(chunk.map { it.conversation_id })
            .executeAsList()
            .forEach { result[it.conversation_id] = it }
    }
    return result
}

internal suspend fun GroupProfilesQueries.upsertGroupProfileIfChanged(groupProfile: GroupProfileEntity) {
    if (inDaoTransaction()) {
        upsertGroupProfile(groupProfile)
        return
    }
    val existing = getGroupProfile(groupProfile.conversation_id).executeAsOneOrNull()
    if (existing == null || groupProfile.wouldChangeOnUpsert(existing)) {
        upsertGroupProfile(groupProfile)
    }
}

internal suspend fun GroupProfilesQueries.upsertGroupProfilesIfChanged(groupProfiles: List<GroupProfileEntity>) {
    if (groupProfiles.isEmpty()) return
    if (inDaoTransaction()) {
        groupProfiles.forEach { upsertGroupProfile(it) }
        return
    }
    val uniqueProfiles = groupProfiles.associateByLast(GroupProfileEntity::conversation_id)
    val existingById = loadExistingGroupProfiles(uniqueProfiles.values)
    val changed =
        uniqueProfiles.values.filter { profile ->
            val existing = existingById[profile.conversation_id]
            existing == null || profile.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertGroupProfile(it) }
    }
}

internal suspend fun GroupProfilesQueries.updateGroupInfoIfChanged(
    conversationId: Uuid,
    name: String,
    description: String?,
    avatarUrl: String?,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateGroupInfo(name, description, avatarUrl, updatedAt, conversationId)
        return
    }
    val existing = getGroupProfile(conversationId).executeAsOneOrNull()
    if (existing != null &&
        (
            existing.name != name ||
                existing.description != description ||
                existing.avatar_url != avatarUrl ||
                existing.updated_at != updatedAt.storedInstant()
        )
    ) {
        updateGroupInfo(name, description, avatarUrl, updatedAt, conversationId)
    }
}

internal suspend fun GroupProfilesQueries.updateGroupSettingsIfChanged(
    conversationId: Uuid,
    settings: GroupSettings,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        updateGroupSettings(settings, updatedAt, conversationId)
        return
    }
    val existing = getGroupProfile(conversationId).executeAsOneOrNull()
    if (existing != null && (existing.settings != settings || existing.updated_at != updatedAt.storedInstant())) {
        updateGroupSettings(settings, updatedAt, conversationId)
    }
}

internal suspend fun GroupProfilesQueries.transferOwnershipIfChanged(
    conversationId: Uuid,
    newOwnerId: Uuid,
    updatedAt: Instant,
) {
    if (inDaoTransaction()) {
        transferOwnership(newOwnerId, updatedAt, conversationId)
        return
    }
    val existing = getGroupProfile(conversationId).executeAsOneOrNull()
    if (existing != null &&
        (existing.owner_id != newOwnerId || existing.updated_at != updatedAt.storedInstant())
    ) {
        transferOwnership(newOwnerId, updatedAt, conversationId)
    }
}
