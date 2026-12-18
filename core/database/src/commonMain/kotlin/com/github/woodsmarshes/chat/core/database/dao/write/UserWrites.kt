package com.github.woodsmarshes.chat.core.database.dao.write

import io.github.woodsmarshes.chat.db.UserEntity
import io.github.woodsmarshes.chat.db.UsersQueries
import kotlin.uuid.Uuid

/**
 * Applies the exact effective column values of `upsertUser`'s
 * `ON CONFLICT(id) DO UPDATE` clause. Columns use COALESCE semantics in
 * [Users.sq]; `deleted_at` is not updated on conflict and stays unchanged.
 */
internal fun UserEntity.mergedForUpsert(existing: UserEntity): UserEntity =
    existing.copy(
        username = username,
        email = email ?: existing.email,
        display_name = display_name ?: existing.display_name,
        avatar = avatar ?: existing.avatar,
        bio = bio ?: existing.bio,
        created_at = created_at.storedInstant(),
        updated_at = updated_at.storedInstant(),
        role = role,
    )

internal fun UserEntity.wouldChangeOnUpsert(existing: UserEntity): Boolean = mergedForUpsert(existing) != existing

private suspend fun UsersQueries.loadExistingUsers(users: Collection<UserEntity>): Map<Uuid, UserEntity> {
    val result = HashMap<Uuid, UserEntity>(users.size)
    for (chunk in users.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getUsersByIds(chunk.map { it.id })
            .executeAsList()
            .forEach { result[it.id] = it }
    }
    return result
}

internal suspend fun UsersQueries.upsertUserIfChanged(user: UserEntity) {
    if (inDaoTransaction()) {
        upsertUser(user)
        return
    }
    val existing = getUserEntityById(user.id).executeAsOneOrNull()
    if (existing == null || user.wouldChangeOnUpsert(existing)) {
        upsertUser(user)
    }
}

internal suspend fun UsersQueries.upsertUsersIfChanged(users: List<UserEntity>) {
    if (users.isEmpty()) return
    if (inDaoTransaction()) {
        users.forEach { upsertUser(it) }
        return
    }
    val uniqueUsers = users.associateByLast(UserEntity::id)
    val existingById = loadExistingUsers(uniqueUsers.values)
    val changed =
        uniqueUsers.values.filter { user ->
            val existing = existingById[user.id]
            existing == null || user.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertUser(it) }
    }
}
