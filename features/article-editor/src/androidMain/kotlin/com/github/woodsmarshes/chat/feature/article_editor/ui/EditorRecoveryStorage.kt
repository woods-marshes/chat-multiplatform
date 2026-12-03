package com.github.woodsmarshes.chat.feature.articleeditor.ui

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import kotlin.io.encoding.Base64

private val recoveryLock = Any()

internal suspend fun handleEditorRecovery(
    directory: File,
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
                val file = AtomicFile(File(directory, digest(key.encodeToByteArray())))
                val current =
                    try {
                        file.openRead().use { stream ->
                            require(stream.channel.size() <= 8L * 1024 * 1024)
                            stream.readBytes()
                        }
                    } catch (_: FileNotFoundException) {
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
                        val output = file.startWrite()
                        try {
                            output.write(next)
                            file.finishWrite(output)
                        } catch (error: Exception) {
                            file.failWrite(output)
                            throw error
                        }
                        recoveryReply(request.id, true, null, digest(next))
                    }
                }
            }
        }.getOrElse { recoveryReply(request.id, false, null, null) }
    }
