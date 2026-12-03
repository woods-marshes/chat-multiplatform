package com.github.woodsmarshes.chat.feature.articleeditor.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.io.encoding.Base64

private val recoveryLock = Any()

internal suspend fun handleEditorRecovery(
    directory: Path,
    key: String,
    request: EditorRecoveryRequest,
): String =
    withContext(Dispatchers.IO) {
        runCatching {
            synchronized(recoveryLock) {
                fun digest(bytes: ByteArray) =
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(bytes)
                        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                val file = directory.resolve(digest(key.encodeToByteArray()))
                val current =
                    if (Files.exists(file)) {
                        require(Files.size(file) <= 8L * 1024 * 1024)
                        Files.readAllBytes(file)
                    } else {
                        null
                    }
                val version = current?.let(::digest).orEmpty()
                val data = request.data
                when {
                    data == null -> {
                        recoveryReply(request.id, true, current?.let { Base64.encode(it) }, version)
                    }

                    request.version != version -> {
                        recoveryReply(request.id, true, null, null)
                    }

                    else -> {
                        val next = Base64.decode(data)
                        require(next.size <= 8 * 1024 * 1024)
                        Files.createDirectories(directory)
                        val temporary = Files.createTempFile(directory, "draft-", ".tmp")
                        try {
                            Files.write(temporary, next)
                            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                        } finally {
                            Files.deleteIfExists(temporary)
                        }
                        recoveryReply(request.id, true, null, digest(next))
                    }
                }
            }
        }.getOrElse { recoveryReply(request.id, false, null, null) }
    }
