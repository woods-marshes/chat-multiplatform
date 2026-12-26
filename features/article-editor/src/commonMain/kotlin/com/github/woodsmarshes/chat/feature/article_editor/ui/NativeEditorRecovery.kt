package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable

/** Raw Yjs update storage used by the native editor's offline recovery. */
interface NativeEditorRecoveryStore {
    suspend fun read(key: String): ByteArray?

    suspend fun write(
        key: String,
        bytes: ByteArray,
    )
}

/** Returns true when the native Compose editor should replace the WebView editor on this platform. */
internal expect fun isNativeArticleEditorEnabled(): Boolean

/** Creates the platform recovery store for the native editor. */
@Composable
internal expect fun rememberNativeEditorRecoveryStore(): NativeEditorRecoveryStore

internal const val NATIVE_RECOVERY_MAX_BYTES: Int = 8 * 1024 * 1024
