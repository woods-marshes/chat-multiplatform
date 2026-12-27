package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Stable
import com.github.woodsmarshes.chat.lyricist.Strings

/** Raw collaboration/session signals consumed by [NativeEditorConnectionPresenter]. */
internal data class NativeEditorConnectionInput(
    val isConnected: Boolean,
    val isAuthenticated: Boolean,
    val isSynced: Boolean,
    val isRevoked: Boolean,
    val hasRecovery: Boolean,
    val offlineEditSyncCount: Int,
    val isForeground: Boolean,
) {
    val isHealthy: Boolean
        get() = isConnected && isAuthenticated && isSynced && !isRevoked
}

/** Layout-stable user-facing presentation for the editor's connection/sync state. */
internal data class NativeEditorConnectionUi(
    val statusText: String? = null,
    val isRevoked: Boolean = false,
    val recoveredNotice: String? = null,
)

/**
 * Turns transport signals into a quiet, hysteretic status presentation.
 *
 * - Healthy startup stays completely silent for [initialGraceMs].
 * - A drop after a healthy session stays invisible for [reconnectGraceMs], so brief blips never flash.
 * - Once visible, the degradation label stays locked until the session is healthy again instead of
 *   alternating with handshake text on every reconnect attempt.
 * - Background/minimized time hides the slot and suppresses notices; a visible degradation resumes
 *   immediately on return, while a not-yet-visible degradation restarts its grace window.
 * - Only a degradation that became visible (or newly synced offline edits) produces a short
 *   recovered notice; background recovery never replays a notice on return.
 */
@Stable
internal class NativeEditorConnectionPresenter(
    private val strings: Strings,
    private val initialGraceMs: Long = 1_000L,
    private val reconnectGraceMs: Long = 2_500L,
    private val recoveredNoticeMs: Long = 3_500L,
) {
    private var everHealthy = false
    private var hasShownDegraded = false
    private var degradedSinceMs: Long? = null
    private var degradedText: String? = null
    private var recoveredUntilMs: Long? = null
    private var recoveredText: String? = null
    private var lastOfflineSyncCount = 0
    private var lastInput: NativeEditorConnectionInput? = null
    private var wasForeground = true
    private var current = NativeEditorConnectionUi()

    fun onInput(
        input: NativeEditorConnectionInput,
        nowMs: Long,
    ): NativeEditorConnectionUi {
        val previouslyForeground = wasForeground
        lastInput = input
        if (!input.isForeground) {
            // Background/minimized work must not queue state or notices for the next return.
            lastOfflineSyncCount = input.offlineEditSyncCount
            recoveredUntilMs = null
            recoveredText = null
            degradedSinceMs = null
            if (input.isHealthy) {
                everHealthy = true
                hasShownDegraded = false
                degradedText = null
            }
            wasForeground = false
            current = NativeEditorConnectionUi()
            return current
        }
        if (!previouslyForeground) {
            recoveredUntilMs = null
            recoveredText = null
            degradedSinceMs = null
            wasForeground = true
        }
        val offlineSyncAdvanced = input.offlineEditSyncCount > lastOfflineSyncCount
        lastOfflineSyncCount = input.offlineEditSyncCount

        if (input.isRevoked) {
            degradedSinceMs = null
            hasShownDegraded = false
            degradedText = null
            recoveredUntilMs = null
            recoveredText = null
            return evaluate(nowMs)
        }
        if (input.isHealthy) {
            val wasDegradedVisible = hasShownDegraded
            val wasEverHealthy = everHealthy
            everHealthy = true
            hasShownDegraded = false
            degradedSinceMs = null
            degradedText = null
            if (wasDegradedVisible || offlineSyncAdvanced) {
                recoveredText =
                    when {
                        offlineSyncAdvanced -> strings.articleEditorConnectionChangesSynced
                        wasEverHealthy -> strings.articleEditorConnectionSyncRestored
                        else -> strings.articleEditorConnectionDocumentSynced
                    }
                recoveredUntilMs = nowMs + recoveredNoticeMs
            }
            return evaluate(nowMs)
        }

        recoveredUntilMs = null
        recoveredText = null
        if (!hasShownDegraded && degradedSinceMs == null) degradedSinceMs = nowMs
        return evaluate(nowMs)
    }

    fun onTick(nowMs: Long): NativeEditorConnectionUi {
        val input = lastInput ?: return current
        if (!input.isForeground) return current
        val until = recoveredUntilMs
        if (until != null && nowMs >= until) {
            recoveredUntilMs = null
            recoveredText = null
        }
        return evaluate(nowMs)
    }

    /** Next time [onTick] must run, or null when no timed transition is pending. */
    fun nextDeadlineMs(): Long? {
        val input = lastInput ?: return recoveredUntilMs
        if (!input.isForeground || input.isRevoked) return null
        if (recoveredUntilMs != null) return recoveredUntilMs
        if (!input.isHealthy && !hasShownDegraded) {
            val since = degradedSinceMs ?: return null
            return since + graceMs()
        }
        return null
    }

    private fun graceMs(): Long = if (everHealthy) reconnectGraceMs else initialGraceMs

    private fun degradedLabel(input: NativeEditorConnectionInput): String =
        when {
            !input.isConnected && input.hasRecovery -> strings.articleEditorConnectionOfflineSaved
            !input.isConnected && everHealthy -> strings.articleEditorConnectionReconnecting
            else -> strings.articleEditorConnectionSyncing
        }

    private fun evaluate(nowMs: Long): NativeEditorConnectionUi {
        val input = lastInput ?: return current
        val until = recoveredUntilMs
        if (until != null && nowMs >= until) {
            recoveredUntilMs = null
            recoveredText = null
        }
        if (input.isForeground && !input.isRevoked && !input.isHealthy) {
            val since = degradedSinceMs
            if (!hasShownDegraded && since != null && nowMs - since >= graceMs()) {
                hasShownDegraded = true
                degradedText = degradedLabel(input)
            }
        }
        val statusText =
            when {
                input.isRevoked -> strings.articleEditorConnectionRevoked
                !input.isForeground -> null
                input.isHealthy -> null
                hasShownDegraded -> degradedText ?: degradedLabel(input).also { degradedText = it }
                else -> null
            }
        current =
            NativeEditorConnectionUi(
                statusText = statusText,
                isRevoked = input.isRevoked,
                recoveredNotice = if (input.isForeground) recoveredText else null,
            )
        return current
    }
}
