package com.github.woodsmarshes.chat.core.data.model

import com.github.woodsmarshes.chat.core.contract.dto.conversation.ConversationResponse
import com.github.woodsmarshes.chat.core.contract.dto.conversation.GroupInfo
import com.github.woodsmarshes.chat.core.contract.dto.conversation.SimpleMessage
import com.github.woodsmarshes.chat.core.contract.dto.conversation.UserInfo
import com.github.woodsmarshes.chat.core.model.AudioContent
import com.github.woodsmarshes.chat.core.model.Conversation
import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.GroupJoinRequest
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.Message
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.VideoContent
import io.github.woodsmarshes.chat.db.ConversationEntity
import io.github.woodsmarshes.chat.db.GetConversationListView
import io.github.woodsmarshes.chat.db.GroupJoinRequestEntity
import io.github.woodsmarshes.chat.db.GroupProfileEntity
import io.github.woodsmarshes.chat.db.MessageEntity
import io.github.woodsmarshes.chat.db.ParticipantEntity
import io.github.woodsmarshes.chat.db.UserEntity

fun Conversation.toEntity() =
    ConversationEntity(
        id = this.id,
        type = this.type,
        last_message_id = this.lastMessageId,
        metadata = this.metadata,
        created_at = this.createdAt,
        updated_at = this.updatedAt,
        deleted_at = this.deletedAt,
        // The server model carries no unread state: the column is preserved on
        // conflict by insertConversation and driven by anchors/live events.
        unread_count = 0,
        archived_at = this.archivedAt,
    )

fun ConversationEntity.toConversation() =
    Conversation(
        id = this.id,
        type = this.type,
        metadata = this.metadata,
        createdAt = this.created_at,
        updatedAt = this.updated_at,
        deletedAt = this.deleted_at,
        lastMessageId = this.last_message_id,
        archivedAt = this.archived_at,
    )

fun ConversationResponse.toConversation() =
    Conversation(
        id = this.conversationId,
        type = this.type,
        metadata = this.metadata,
        createdAt =
            when (val info = conversationInfo) {
                is GroupInfo -> info.createdAt
                is UserInfo -> info.createdAt
            },
        updatedAt =
            when (val info = conversationInfo) {
                is GroupInfo -> info.updatedAt
                is UserInfo -> info.updatedAt
            },
        deletedAt =
            when (val info = conversationInfo) {
                is GroupInfo -> info.deletedAt
                is UserInfo -> info.deletedAt
            },
        lastMessageId = this.lastMessage?.id,
        archivedAt = this.archivedAt,
    )

fun ConversationResponse.toParticipantEntity() =
    ParticipantEntity(
        conversation_id = this.conversationId,
        user_id = this.participant.userId,
        role = this.participant.role,
        last_read_message_id = this.participant.lastReadMessageId,
        joined_at = this.participant.joinedAt,
        muted_until = this.participant.mutedUntil,
        settings = this.participant.settings,
    )

fun ConversationResponse.toMessageEntity(): MessageEntity? {
    val message = this.lastMessage
    return if (message != null) {
        MessageEntity(
            id = message.id,
            conversation_id = this.conversationId,
            // user_id is NOT NULL; a senderless last message maps to null and
            // is skipped by the caller instead of aborting the whole sync.
            user_id = message.sender?.id ?: return null,
            category = message.category,
            render_type = message.getRenderType(),
            content = message.content,
            reply_to_message_id = null,
            created_at = message.createdAt,
            revoked_at = message.revokedAt,
            local_send_status = null,
            // Preview-only seed: the local cursor has not reached this message
            // yet, so it must not become a Paging anchor ahead of the window.
            in_timeline = false,
        )
    } else {
        null
    }
}

fun ConversationResponse.toUserEntity(): UserEntity? {
    val userInfo = this.conversationInfo as? UserInfo ?: return null
    return UserEntity(
        id = userInfo.id,
        username = userInfo.username,
        email = userInfo.email,
        display_name = userInfo.displayName,
        avatar = userInfo.avatarUrl,
        bio = userInfo.bio,
        created_at = userInfo.createdAt,
        updated_at = userInfo.updatedAt,
        deleted_at = userInfo.deletedAt,
        role = userInfo.role,
    )
}

// 将 ConversationResponse 转换为 GroupProfileEntity（仅当 conversationInfo 是 GroupInfo 时）
fun ConversationResponse.toGroupProfileEntity(): GroupProfileEntity? {
    val groupInfo = this.conversationInfo as? GroupInfo ?: return null
    return GroupProfileEntity(
        conversation_id = this.conversationId,
        name = groupInfo.name,
        handle = groupInfo.handle,
        description = groupInfo.description,
        avatar_url = groupInfo.avatarUrl,
        owner_id = groupInfo.ownerId,
        settings = groupInfo.settings,
        created_at = groupInfo.createdAt,
        updated_at = groupInfo.updatedAt,
    )
}

/**
 * Builds the private-chat peer's participant row from the conversation info.
 * The sync API only carries the caller's own participant, so without this the
 * peer row is never persisted and peer lookups (avatars, names) come up empty.
 * Store with insertParticipantIfAbsent to keep any real row intact.
 */
fun ConversationResponse.toPeerParticipantEntity(): ParticipantEntity? {
    val userInfo = this.conversationInfo as? UserInfo ?: return null
    if (userInfo.id == this.participant.userId) return null
    return ParticipantEntity(
        conversation_id = this.conversationId,
        user_id = userInfo.id,
        role = ConversationRole.PARTICIPANT,
        last_read_message_id = null,
        joined_at =
            when (val info = conversationInfo) {
                is GroupInfo -> info.createdAt
                is UserInfo -> info.createdAt
            },
        muted_until = null,
        settings = ParticipantSettings(),
    )
}

fun ConversationResponse.toGroupOwnerUserEntity(): UserEntity? {
    val groupInfo = this.conversationInfo as? GroupInfo ?: return null
    val userInfo = groupInfo.userInfo
    return UserEntity(
        id = userInfo.id,
        username = userInfo.username,
        email = userInfo.email,
        display_name = userInfo.displayName,
        avatar = userInfo.avatarUrl,
        bio = userInfo.bio,
        created_at = userInfo.createdAt,
        updated_at = userInfo.updatedAt,
        deleted_at = userInfo.deletedAt,
        role = userInfo.role,
    )
}

/**
 * Builds a cache-only user row from a message sender reference. SimpleUser
 * carries no email/bio; upsertUser's COALESCE keeps any richer row already
 * stored by a user-detail flow intact. Without this, syncing a group's
 * last message from a sender the cache has never seen violates the
 * MessageEntity.user_id foreign key and aborts the whole conversation
 * sync — leaving the list stale.
 */
fun SimpleUser.toUserEntity(): UserEntity =
    UserEntity(
        id = this.id,
        username = this.username,
        email = null,
        display_name = this.displayName,
        avatar = this.avatarUrl,
        bio = null,
        created_at = this.createdAt,
        updated_at = this.updatedAt,
        deleted_at = this.deletedAt,
        role = this.role,
    )

private fun SimpleMessage.getRenderType(): MessageRenderType =
    when (this.content) {
        is TextContent -> MessageRenderType.TEXT
        is ImageContent -> MessageRenderType.IMAGE
        is VideoContent -> MessageRenderType.VIDEO
        is AudioContent -> MessageRenderType.AUDIO
        is FileContent -> MessageRenderType.FILE
        else -> MessageRenderType.OTHER
    }

fun GroupJoinRequest.toEntity() =
    GroupJoinRequestEntity(
        id = this.id,
        conversation_id = this.conversationId,
        applicant_id = this.applicantId,
        message = this.message,
        status = this.status,
        handled_by = this.handledById,
        created_at = this.createdAt,
        updated_at = this.updatedAt,
    )

fun GroupJoinRequestEntity.toGroupJoinRequest() =
    GroupJoinRequest(
        id = this.id,
        conversationId = this.conversation_id,
        applicantId = this.applicant_id,
        message = this.message,
        status = this.status,
        handledById = this.handled_by,
        createdAt = this.created_at,
        updatedAt = this.updated_at,
    )
