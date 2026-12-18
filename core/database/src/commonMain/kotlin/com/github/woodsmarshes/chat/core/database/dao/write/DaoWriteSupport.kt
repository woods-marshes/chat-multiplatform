package com.github.woodsmarshes.chat.core.database.dao.write

import kotlin.time.Instant

/**
 * Keeps SQLite `IN (...)` lookups safely below the default bind-variable limit.
 */
internal const val WRITE_LOOKUP_CHUNK_SIZE = 500

/**
 * Matches the storage precision of the DB Instant column adapters (epoch
 * milliseconds). Comparing sub-millisecond DTO timestamps against rows read
 * back from SQLite would otherwise treat every refresh as a change and emit
 * no-op write notifications.
 */
internal fun Instant.storedInstant(): Instant = Instant.fromEpochMilliseconds(toEpochMilliseconds())

/**
 * Last occurrence wins, matching sequential upsert/update statements for
 * duplicate keys.
 */
internal fun <K, V> List<V>.associateByLast(keySelector: (V) -> K): Map<K, V> {
    val result = LinkedHashMap<K, V>(size)
    for (item in this) {
        result[keySelector(item)] = item
    }
    return result
}

/**
 * First occurrence wins, matching `INSERT OR IGNORE` statements for duplicate
 * primary keys.
 */
internal fun <K, V> List<V>.distinctByFirst(keySelector: (V) -> K): List<V> {
    val seen = HashSet<K>(size)
    val result = ArrayList<V>(size)
    for (item in this) {
        if (seen.add(keySelector(item))) {
            result.add(item)
        }
    }
    return result
}
