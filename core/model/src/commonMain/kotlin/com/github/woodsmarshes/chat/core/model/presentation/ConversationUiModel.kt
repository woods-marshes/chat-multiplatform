package com.github.woodsmarshes.chat.core.model.presentation

import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.MessageContent
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class ConversationUiModel(
    val id: Uuid,
    val type: ConversationType,
    val name: String? = null,
    val avatarUrl: String? = null,
    val description: String? = null,
    val handle: String? = null,
    val lastMessage: LastMessageInfo? = null,
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    /** Conversation creation time; list-ordering fallback for message-less conversations. */
    val createdAt: Instant? = null,
    /** Up to 4 non-own members with avatars, for the group avatar grid. */
    val memberAvatars: List<SenderUser> = emptyList(),
    val isArchived: Boolean = false,
)

data class LastMessageInfo(
    val id: Uuid,
    val content: MessageContent,
    val renderType: MessageRenderType,
    val senderName: String? = null,
    val senderAvatar: String? = null,
    val createdAt: Instant,
    val isOwnMessage: Boolean = false,
    val revokedAt: Instant? = null,
)
