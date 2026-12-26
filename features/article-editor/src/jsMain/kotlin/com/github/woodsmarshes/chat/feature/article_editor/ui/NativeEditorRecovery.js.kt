package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.browser.window
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal actual fun isNativeArticleEditorEnabled(): Boolean = true

@OptIn(ExperimentalEncodingApi::class)
@Composable
internal actual fun rememberNativeEditorRecoveryStore(): NativeEditorRecoveryStore =
    remember {
        object : NativeEditorRecoveryStore {
            private fun storageKey(key: String): String = "article-recovery:$key"

            override suspend fun read(key: String): ByteArray? {
                val encoded = window.localStorage.getItem(storageKey(key)) ?: return null
                return Base64.Default.decode(encoded)
            }

            override suspend fun write(
                key: String,
                bytes: ByteArray,
            ) {
                require(bytes.size <= NATIVE_RECOVERY_MAX_BYTES) { "recovery-too-large" }
                window.localStorage.setItem(storageKey(key), Base64.Default.encode(bytes))
            }
        }
    }
