package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.repository.database.schema.ChatUploads
import com.github.woodsmarshes.chat.repository.database.schema.ConversationParticipants
import com.github.woodsmarshes.chat.repository.database.schema.Conversations
import com.github.woodsmarshes.chat.repository.database.schema.Messages
import com.github.woodsmarshes.chat.utils.PRIVATE_FILE_URL_PREFIX
import com.github.woodsmarshes.chat.utils.dbQuery
import com.github.woodsmarshes.chat.utils.privateAttachmentKey
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inSubQuery
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.notExists
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

interface PrivateFileRepository {
    suspend fun registerUpload(
        fileName: String,
        owner: Uuid,
        content: MediaContent,
    )

    suspend fun registerIncompleteUpload(
        fileName: String,
        owner: Uuid,
        content: MediaContent,
    )

    suspend fun markReady(fileName: String)

    suspend fun getUpload(fileName: String): ChatUpload?

    suspend fun findReadableMedia(
        fileName: String,
        requester: Uuid,
        conversationId: Uuid? = null,
    ): MediaContent?

    suspend fun findCleanupCandidates(olderThan: Instant): List<String>

    suspend fun deleteUpload(fileName: String)
}

data class ChatUpload(
    val owner: Uuid,
    val content: MediaContent,
    val createdAt: Instant,
    val attached: Boolean,
    val ready: Boolean = true,
)

class PrivateFileSourceImpl : PrivateFileRepository {
    override suspend fun registerUpload(
        fileName: String,
        owner: Uuid,
        content: MediaContent,
    ) {
        register(fileName, owner, content, ready = true)
    }

    override suspend fun registerIncompleteUpload(
        fileName: String,
        owner: Uuid,
        content: MediaContent,
    ) {
        register(fileName, owner, content, ready = false)
    }

    override suspend fun markReady(fileName: String) {
        dbQuery {
            check(ChatUploads.update({ ChatUploads.fileName eq fileName }) { it[ready] = true } == 1)
        }
    }

    private suspend fun register(
        fileName: String,
        owner: Uuid,
        content: MediaContent,
        ready: Boolean,
    ) {
        require(privateAttachmentKey(content.url) == fileName) { "The upload key must match its media URL" }
        dbQuery {
            ChatUploads.insert {
                it[ChatUploads.fileName] = fileName
                it[ChatUploads.owner] = owner
                it[ChatUploads.content] = content
                it[ChatUploads.ready] = ready
                it[createdAt] = Clock.System.now()
            }
        }
    }

    override suspend fun getUpload(fileName: String): ChatUpload? =
        dbQuery {
            ChatUploads.selectAll().where { ChatUploads.fileName eq fileName }.singleOrNull()?.let {
                ChatUpload(
                    it[ChatUploads.owner].value,
                    it[ChatUploads.content],
                    it[ChatUploads.createdAt],
                    it[ChatUploads.attached],
                    it[ChatUploads.ready],
                )
            }
        }

    override suspend fun findReadableMedia(
        fileName: String,
        requester: Uuid,
        conversationId: Uuid?,
    ): MediaContent? =
        dbQuery {
            val memberIds =
                (ConversationParticipants innerJoin Conversations)
                    .select(ConversationParticipants.conversationId)
                    .where { (ConversationParticipants.userId eq requester) and Conversations.deletedAt.isNull() }
            val url = "$PRIVATE_FILE_URL_PREFIX$fileName"
            val query =
                Messages.select(Messages.content).where {
                    (Messages.attachmentKey eq fileName) and Messages.revokedAt.isNull() and (Messages.conversationId inSubQuery memberIds)
                }
            if (conversationId != null) query.andWhere { Messages.conversationId eq conversationId }
            query.firstNotNullOfOrNull { row -> (row[Messages.content] as? MediaContent)?.takeIf { it.url == url } }
        }

    override suspend fun findCleanupCandidates(olderThan: Instant): List<String> =
        dbQuery {
            val referenced =
                Messages
                    .select(Messages.attachmentKey)
                    .where { Messages.revokedAt.isNull() and (Messages.attachmentKey eq ChatUploads.fileName) }
            ChatUploads
                .select(ChatUploads.fileName)
                .where {
                    ((ChatUploads.createdAt lessEq olderThan) or (ChatUploads.attached eq true)) and notExists(referenced)
                }.map { it[ChatUploads.fileName] }
        }

    override suspend fun deleteUpload(fileName: String) {
        dbQuery { ChatUploads.deleteWhere { ChatUploads.fileName eq fileName } }
    }
}
