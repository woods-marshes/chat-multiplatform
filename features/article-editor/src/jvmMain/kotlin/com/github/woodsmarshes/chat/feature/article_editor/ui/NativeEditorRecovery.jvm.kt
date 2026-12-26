package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

private val nativeRecoveryDirectory: Path =
    Path.of(System.getProperty("user.home"), ".chat-multiplatform", "article-recovery")

private val nativeRecoveryLock = Any()

internal actual fun isNativeArticleEditorEnabled(): Boolean =
    System.getProperty("chat.article.editor.native")?.toBooleanStrictOrNull() ?: true

@Composable
internal actual fun rememberNativeEditorRecoveryStore(): NativeEditorRecoveryStore {
    val store = remember { createNativeEditorRecoveryStore() }
    return store
}

private fun createNativeEditorRecoveryStore(): NativeEditorRecoveryStore =
    object : NativeEditorRecoveryStore {
        private fun fileFor(key: String): Path {
            val digest =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest(key.encodeToByteArray())
                    .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            return nativeRecoveryDirectory.resolve(digest)
        }

        override suspend fun read(key: String): ByteArray? =
            withContext(Dispatchers.IO) {
                synchronized(nativeRecoveryLock) {
                    val file = fileFor(key)
                    if (!Files.exists(file)) return@synchronized null
                    val size = Files.size(file)
                    require(size <= NATIVE_RECOVERY_MAX_BYTES) { "invalid-recovery" }
                    Files.readAllBytes(file)
                }
            }

        override suspend fun write(
            key: String,
            bytes: ByteArray,
        ) {
            withContext(Dispatchers.IO) {
                require(bytes.size <= NATIVE_RECOVERY_MAX_BYTES) { "recovery-too-large" }
                synchronized(nativeRecoveryLock) {
                    Files.createDirectories(nativeRecoveryDirectory)
                    val target = fileFor(key)
                    val temporary = Files.createTempFile(nativeRecoveryDirectory, "recovery-", ".tmp")
                    try {
                        Files.write(temporary, bytes)
                        Files.move(
                            temporary,
                            target,
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING,
                        )
                    } finally {
                        Files.deleteIfExists(temporary)
                    }
                }
            }
        }
    }
