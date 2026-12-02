package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageContent
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.utils.PRIVATE_ATTACHMENT_KEY_MAX_LENGTH
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb

object Messages : UuidTable(name = "messages", uuidVersion = UuidVersion.V7) {
    val conversationId = reference("conversation_id", Conversations)
    val senderId = reference("user_id", Users)
    val category = enumerationByName("category", 32, MessageCategory::class)
    val renderType = enumerationByName("render_type", 20, MessageRenderType::class)

    val content = jsonb<MessageContent>("content", ProjectJson)

    val attachmentKey = varchar("attachment_key", PRIVATE_ATTACHMENT_KEY_MAX_LENGTH).nullable()
    val searchText = text("search_text").nullable()
    val replyToMessageId = reference("reply_to_message_id", Messages).nullable()
    val createdAt = timestamp("created_at")
    val revokedAt = timestamp("revoked_at").nullable()

    // The sender's outbox id (UUIDv7 from the client). Stored separately from
    // the primary key so the server, not the client, owns message identity;
    // unique per sender+conversation for idempotent retries.
    val clientRequestId = uuid("client_request_id").nullable()

    init {
        index("idx_messages_attachment_key", false, attachmentKey)
        uniqueIndex(conversationId, id)
        uniqueIndex("idx_messages_client_request_id", senderId, conversationId, clientRequestId)
    }
}
