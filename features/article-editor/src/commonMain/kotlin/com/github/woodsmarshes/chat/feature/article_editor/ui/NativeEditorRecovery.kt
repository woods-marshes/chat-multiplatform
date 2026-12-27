package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Raw Yjs update storage used by the native editor's offline recovery. */
interface NativeEditorRecoveryStore {
    suspend fun read(key: String): ByteArray?

    suspend fun write(
        key: String,
        bytes: ByteArray,
    )
}

/**
 * Orders recovery snapshots across editor sessions sharing one recovery key. The latest
 * activated session owns the key: stale sessions can no longer register writes, while a
 * session's accepted writes (including its final flush) run in registration order before
 * the next owner reads storage.
 */
internal object NativeRecoveryFlushCoordinator {
    private class Pending(
        val token: Any,
        val completion: CompletableDeferred<Unit>,
    )

    private data class KeyState(
        val generation: Long = 0L,
        val pending: Pending? = null,
    )

    private val states = MutableStateFlow<Map<String, KeyState>>(emptyMap())

    fun activate(key: String): Long {
        while (true) {
            val snapshot = states.value
            val current = snapshot[key] ?: KeyState()
            val next = current.copy(generation = current.generation + 1L)
            if (states.compareAndSet(snapshot, snapshot + (key to next))) {
                return next.generation
            }
        }
    }

    fun beginWrite(
        key: String,
        generation: Long,
    ): NativeRecoveryFlushHandle? {
        val token = Any()
        val completion = CompletableDeferred<Unit>()
        while (true) {
            val snapshot = states.value
            val current = snapshot[key] ?: KeyState()
            if (current.generation != generation) return null
            val previous = current.pending?.completion
            val next = current.copy(pending = Pending(token, completion))
            if (states.compareAndSet(snapshot, snapshot + (key to next))) {
                return NativeRecoveryFlushHandle(key, token, completion, previous)
            }
        }
    }

    fun complete(handle: NativeRecoveryFlushHandle) {
        states.update { snapshot ->
            val current = snapshot[handle.key] ?: return@update snapshot
            if (current.pending?.token === handle.token) {
                snapshot + (handle.key to current.copy(pending = null))
            } else {
                snapshot
            }
        }
        handle.completion.complete(Unit)
    }

    suspend fun await(key: String) {
        while (true) {
            val active = states.value[key]?.pending?.completion ?: return
            active.join()
        }
    }
}

@Stable
internal class NativeRecoveryFlushHandle(
    val key: String,
    internal val token: Any,
    internal val completion: CompletableDeferred<Unit>,
    private val previous: CompletableDeferred<Unit>?,
) {
    suspend fun awaitPrevious() {
        previous?.join()
    }
}

/** Returns true when the native Compose editor should replace the WebView editor on this platform. */
internal expect fun isNativeArticleEditorEnabled(): Boolean

/** Creates the platform recovery store for the native editor. */
@Composable
internal expect fun rememberNativeEditorRecoveryStore(): NativeEditorRecoveryStore

internal const val NATIVE_RECOVERY_MAX_BYTES: Int = 8 * 1024 * 1024
