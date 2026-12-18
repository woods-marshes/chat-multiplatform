package com.github.woodsmarshes.chat.core.database.dao.write

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

private class DaoTransactionMarker : AbstractCoroutineContextElement(DaoTransactionMarker) {
    companion object Key : CoroutineContext.Key<DaoTransactionMarker>
}

private val DaoTransactionElement = DaoTransactionMarker()

/**
 * Marks a coroutine block as running inside an explicit SQLite transaction.
 *
 * SQLite DEFERRED transactions can fail immediately with SQLITE_BUSY when a
 * connection that already holds a SHARED read lock tries to upgrade to a write
 * lock while another connection is writing. No-op write helpers therefore
 * pre-read only outside explicit transactions (in autocommit mode) and keep
 * write transactions write-only. Inside a marked transaction they execute the
 * original mutator directly, preserving the caller's transaction behavior.
 */
suspend fun <T> withDaoTransaction(block: suspend () -> T): T = withContext(DaoTransactionElement) { block() }

internal suspend fun inDaoTransaction(): Boolean = currentCoroutineContext()[DaoTransactionMarker] != null
