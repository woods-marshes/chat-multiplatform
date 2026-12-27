package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@Immutable
internal data class NativeEditorSessionRequest(
    val roomId: String,
    val collabUrl: String,
    val recoveryKey: String?,
    val userInfoName: String?,
    val userInfoColor: String?,
    val offlineEntry: Boolean,
    val initialTitle: String,
    val initialJsonStr: String,
    val httpClient: HttpClient,
    val recoveryStore: NativeEditorRecoveryStore,
)

internal interface NativeEditorSessionProvider {
    fun acquire(request: NativeEditorSessionRequest): ArticleNativeEditorSession

    fun requestSaveVersion(
        session: ArticleNativeEditorSession,
        requestId: String,
    )
}

internal val LocalNativeEditorSessionProvider =
    compositionLocalOf<NativeEditorSessionProvider?> { null }

/**
 * Owns the live collaboration session across composition and configuration changes.
 * The owner decides when to close it: ViewModel.onCleared for normal editing, or
 * DisposableEffect when used by the standalone demo without a ViewModel.
 */
@Stable
internal class NativeEditorSessionHolder(
    private val tokenProvider: () -> String?,
    private val freshTokenProvider: (suspend (String?) -> String?)? = null,
    private val onSaveReady: (Boolean) -> Unit = {},
    private val onSaveResult: (String, String?) -> Unit = { _, _ -> },
) : NativeEditorSessionProvider,
    AutoCloseable {
    private data class SessionKey(
        val roomId: String,
        val collabUrl: String,
        val recoveryKey: String?,
        val initialTitle: String,
        val initialJsonStr: String,
    )

    private class ActiveSession(
        val key: SessionKey,
        val scope: CoroutineScope,
        val session: ArticleNativeEditorSession,
    )

    private var active: ActiveSession? = null
    private var closed = false
    private var saveSession: ArticleNativeEditorSession? = null
    private var saveRequestId: String? = null

    override fun acquire(request: NativeEditorSessionRequest): ArticleNativeEditorSession {
        check(!closed) { "Native editor session holder is closed" }
        val key =
            SessionKey(
                roomId = request.roomId,
                collabUrl = request.collabUrl,
                recoveryKey = request.recoveryKey,
                initialTitle = request.initialTitle,
                initialJsonStr = request.initialJsonStr,
            )
        val current = active
        if (current != null && current.key == key) return current.session
        val previous = current?.session
        closeActiveSession()
        val scope = CoroutineScope(SupervisorJob() + AppDispatchers.main)
        val session =
            ArticleNativeEditorSession(
                scope = scope,
                httpClient = request.httpClient,
                recoveryStore = request.recoveryStore,
                recoveryKey = request.recoveryKey,
                collabUrl = request.collabUrl,
                roomId = request.roomId,
                tokenProvider = tokenProvider,
                freshTokenProvider = freshTokenProvider,
                userInfoName = request.userInfoName,
                userInfoColor = request.userInfoColor,
                offlineEntry = request.offlineEntry,
                initialTitle = request.initialTitle,
                initialJsonStr = request.initialJsonStr,
                onSaveReady = onSaveReady,
                onSaveResult = ::deliverSaveResult,
                awaitPreviousRecoveryWrite = { previous?.awaitRecoveryFlush() },
            )
        active = ActiveSession(key, scope, session)
        return session
    }

    override fun requestSaveVersion(
        session: ArticleNativeEditorSession,
        requestId: String,
    ) {
        if (closed) {
            onSaveResult(requestId, null)
            return
        }
        if (saveRequestId == requestId) {
            if (saveSession !== session) onSaveResult(requestId, null)
            return
        }
        val scope = active?.takeIf { it.session === session }?.scope
        if (scope == null) {
            onSaveResult(requestId, null)
            return
        }
        saveSession = session
        saveRequestId = requestId
        scope.launch { session.saveVersion(requestId) }
    }

    /** Closes the active collaboration session but keeps the holder reusable for a new one. */
    fun closeActive() {
        if (!closed) closeActiveSession()
    }

    override fun close() {
        if (closed) return
        closed = true
        closeActiveSession()
    }

    private fun deliverSaveResult(
        requestId: String,
        revisionId: String?,
    ) {
        if (saveRequestId == requestId) {
            saveSession = null
            saveRequestId = null
        }
        onSaveResult(requestId, revisionId)
    }

    private fun closeActiveSession() {
        val current = active ?: return
        val pendingSave = saveRequestId?.takeIf { saveSession === current.session }
        active = null
        saveSession = null
        saveRequestId = null
        current.session.close()
        current.scope.cancel()
        if (pendingSave != null) onSaveResult(pendingSave, null)
    }
}
