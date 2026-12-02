package com.github.woodsmarshes.chat.storage

import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.server.http.content.LocalFileContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

interface AttachmentStorage : AutoCloseable {
    suspend fun put(
        name: String,
        source: File,
    )

    suspend fun exists(name: String): Boolean

    suspend fun content(
        name: String,
        type: ContentType,
        scope: CoroutineScope,
    ): OutgoingContent.ReadChannelContent?

    suspend fun delete(name: String)

    override fun close() = Unit
}

class LocalAttachmentStorage(
    private val directory: File,
) : AttachmentStorage {
    override suspend fun put(
        name: String,
        source: File,
    ) {
        check(file(name).canonicalFile == source.canonicalFile && source.isFile)
    }

    override suspend fun exists(name: String): Boolean = withContext(Dispatchers.IO) { file(name).isFile }

    override suspend fun content(
        name: String,
        type: ContentType,
        scope: CoroutineScope,
    ): OutgoingContent.ReadChannelContent? =
        withContext(Dispatchers.IO) { file(name).takeIf(File::isFile)?.let { LocalFileContent(it, type) } }

    override suspend fun delete(name: String) {
        withContext(Dispatchers.IO) {
            java.nio.file.Files
                .deleteIfExists(file(name).toPath())
        }
    }

    private fun file(name: String): File = File(directory, name)
}
