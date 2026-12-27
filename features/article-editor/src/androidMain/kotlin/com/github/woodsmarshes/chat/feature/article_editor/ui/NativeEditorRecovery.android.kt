package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

internal actual fun isNativeArticleEditorEnabled(): Boolean = true

private val androidNativeRecoveryLock = Any()

@Composable
internal actual fun rememberNativeEditorRecoveryStore(): NativeEditorRecoveryStore {
    val directory =
        LocalContext.current.applicationContext.filesDir
            .resolve("article-recovery")
    return remember(directory) { AndroidNativeEditorRecoveryStore(directory) }
}

private class AndroidNativeEditorRecoveryStore(
    private val directory: File,
) : NativeEditorRecoveryStore {
    private val lock = androidNativeRecoveryLock

    private fun fileFor(key: String): File {
        val digest =
            MessageDigest
                .getInstance("SHA-256")
                .digest(key.encodeToByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory, digest)
    }

    override suspend fun read(key: String): ByteArray? =
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val file = fileFor(key)
                if (!file.isFile) return@synchronized null
                require(file.length() <= NATIVE_RECOVERY_MAX_BYTES) { "invalid-recovery" }
                file.readBytes()
            }
        }

    override suspend fun write(
        key: String,
        bytes: ByteArray,
    ) {
        require(bytes.size <= NATIVE_RECOVERY_MAX_BYTES) { "recovery-too-large" }
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                directory.mkdirs()
                val target = fileFor(key)
                val temporary = File.createTempFile("recovery-", ".tmp", directory)
                try {
                    temporary.writeBytes(bytes)
                    if (!temporary.renameTo(target)) {
                        target.delete()
                        if (!temporary.renameTo(target)) {
                            throw IllegalStateException("Unable to persist recovery file")
                        }
                    }
                } finally {
                    if (temporary.exists()) temporary.delete()
                }
            }
        }
    }
}
