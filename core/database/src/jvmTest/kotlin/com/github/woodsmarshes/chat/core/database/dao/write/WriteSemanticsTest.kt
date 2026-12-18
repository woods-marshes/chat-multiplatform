package com.github.woodsmarshes.chat.core.database.dao.write

import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.GroupMetadata
import com.github.woodsmarshes.chat.core.model.GroupSettings
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.MessageStatus
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.UserRole
import io.github.woodsmarshes.chat.db.ConversationEntity
import io.github.woodsmarshes.chat.db.GroupProfileEntity
import io.github.woodsmarshes.chat.db.MessageEntity
import io.github.woodsmarshes.chat.db.ParticipantEntity
import io.github.woodsmarshes.chat.db.UserEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class WriteSemanticsTest {
    private val userId = Uuid.parse("00000000-0000-0000-0000-000000000001")
    private val otherUserId = Uuid.parse("00000000-0000-0000-0000-000000000002")
    private val conversationId = Uuid.parse("00000000-0000-0000-0000-000000000003")
    private val otherConversationId = Uuid.parse("00000000-0000-0000-0000-000000000004")
    private val messageId = Uuid.parse("00000000-0000-0000-0000-000000000005")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private fun user(): UserEntity =
        UserEntity(
            id = userId,
            username = "user",
            email = "old@example.com",
            display_name = "Old",
            avatar = "old-avatar",
            bio = "old-bio",
            created_at = now,
            updated_at = now,
            deleted_at = null,
            role = UserRole.MEMBER,
        )

    private fun participant(): ParticipantEntity =
        ParticipantEntity(
            conversation_id = conversationId,
            user_id = userId,
            role = ConversationRole.MEMBER,
            last_read_message_id = messageId,
            joined_at = now,
            muted_until = now,
            settings = ParticipantSettings(),
        )

    private fun conversation(): ConversationEntity =
        ConversationEntity(
            id = conversationId,
            type = ConversationType.GROUP,
            last_message_id = messageId,
            metadata = GroupMetadata(),
            created_at = now,
            updated_at = now,
            deleted_at = null,
            unread_count = 3L,
            archived_at = now,
        )

    private fun groupProfile(): GroupProfileEntity =
        GroupProfileEntity(
            conversation_id = conversationId,
            name = "Old group",
            handle = "old-handle",
            description = "old description",
            avatar_url = "old-avatar",
            owner_id = userId,
            settings = GroupSettings(),
            created_at = now,
            updated_at = now,
        )

    private fun message(): MessageEntity =
        MessageEntity(
            id = messageId,
            conversation_id = conversationId,
            user_id = userId,
            category = MessageCategory.NORMAL,
            render_type = MessageRenderType.TEXT,
            content = TextContent("old"),
            reply_to_message_id = null,
            created_at = now,
            revoked_at = null,
            local_send_status = MessageStatus.SENDING,
            in_timeline = true,
        )

    @Test
    fun userUpsertUsesCoalesceAndKeepsSoftDeleteColumn() {
        val existing = user().copy(deleted_at = now)
        val incoming = existing.copy(email = null, display_name = "New", deleted_at = null)
        val merged = incoming.mergedForUpsert(existing)

        assertEquals("old@example.com", merged.email)
        assertEquals("New", merged.display_name)
        assertEquals(now, merged.deleted_at)
        assertTrue(incoming.wouldChangeOnUpsert(existing))

        val noOp = existing.copy(email = null, avatar = null)
        assertFalse(noOp.wouldChangeOnUpsert(existing))
    }

    @Test
    fun subMillisecondTimestampsCompareAtStoragePrecision() {
        val user = user()
        val refreshedUser = user.copy(created_at = now + 999.nanoseconds, updated_at = now + 999.nanoseconds)
        assertFalse(refreshedUser.wouldChangeOnUpsert(user))

        val participant = participant()
        val refreshedParticipant =
            participant.copy(
                joined_at = now + 500.nanoseconds,
                muted_until = now + 750.nanoseconds,
            )
        assertFalse(refreshedParticipant.wouldChangeOnUpsert(participant))

        val conversation = conversation()
        assertFalse(
            conversation.copy(updated_at = now + 999.nanoseconds).wouldChangeOnUpsert(conversation),
        )

        val profile = groupProfile()
        assertFalse(profile.copy(updated_at = now + 999.nanoseconds).wouldChangeOnUpsert(profile))

        val message = message()
        assertFalse(
            message
                .copy(
                    created_at = now + 999.nanoseconds,
                    revoked_at = now + 500.nanoseconds,
                ).wouldChangeOnUpsert(message.copy(revoked_at = now)),
        )
    }

    @Test
    fun participantUpsertUsesCoalesceForNullableFields() {
        val existing = participant()
        val incoming =
            existing.copy(
                role = ConversationRole.ADMIN,
                last_read_message_id = null,
                muted_until = null,
            )
        val merged = incoming.mergedForUpsert(existing)

        assertEquals(ConversationRole.ADMIN, merged.role)
        assertEquals(messageId, merged.last_read_message_id)
        assertEquals(now, merged.muted_until)
        assertTrue(incoming.wouldChangeOnUpsert(existing))

        val noOp = existing.copy(last_read_message_id = null, muted_until = null)
        assertFalse(noOp.wouldChangeOnUpsert(existing))
    }

    @Test
    fun conversationUpsertPreservesNonUpdatedColumnsAndAppliesDirectAssignments() {
        val existing = conversation()
        val ignoredOnly =
            existing.copy(
                type = ConversationType.PRIVATE,
                created_at = now + 1.milliseconds,
                unread_count = 99L,
                last_message_id = null,
                metadata = null,
                archived_at = null,
            )
        assertFalse(ignoredOnly.wouldChangeOnUpsert(existing))

        val updated = existing.copy(updated_at = now + 2.milliseconds)
        val merged = updated.mergedForUpsert(existing)
        assertEquals(existing.type, merged.type)
        assertEquals(existing.created_at, merged.created_at)
        assertEquals(existing.unread_count, merged.unread_count)
        assertEquals(existing.last_message_id, merged.last_message_id)
        assertEquals(existing.metadata, merged.metadata)
        assertEquals(existing.archived_at, merged.archived_at)
        assertEquals(updated.updated_at, merged.updated_at)
        assertTrue(updated.wouldChangeOnUpsert(existing))

        val softDeleted = existing.copy(deleted_at = now)
        val clearsSoftDelete = softDeleted.copy(deleted_at = null)
        assertTrue(clearsSoftDelete.wouldChangeOnUpsert(softDeleted))
        assertEquals(null, clearsSoftDelete.mergedForUpsert(softDeleted).deleted_at)
    }

    @Test
    fun groupProfileUpsertUsesCoalesceForNullableDescriptionsAndDirectHandle() {
        val existing = groupProfile()
        val incoming =
            existing.copy(
                name = "New group",
                handle = null,
                description = null,
                avatar_url = null,
                settings = GroupSettings(muteAll = true),
            )
        val merged = incoming.mergedForUpsert(existing)

        assertEquals("New group", merged.name)
        assertEquals(existing.description, merged.description)
        assertEquals(existing.avatar_url, merged.avatar_url)
        assertEquals(null, merged.handle)
        assertEquals(existing.created_at, merged.created_at)
        assertTrue(incoming.wouldChangeOnUpsert(existing))

        val noOp = existing.copy(description = null, avatar_url = null)
        assertFalse(noOp.wouldChangeOnUpsert(existing))
    }

    @Test
    fun messageUpsertIgnoresIdentityColumnsAndUsesCoalesceAndTimelineMaximum() {
        val existing = message()
        val identityAndCoalesceOnly =
            existing.copy(
                conversation_id = otherConversationId,
                user_id = otherUserId,
                revoked_at = null,
                local_send_status = null,
                in_timeline = false,
            )
        assertFalse(identityAndCoalesceOnly.wouldChangeOnUpsert(existing))
        val unchangedMerged = identityAndCoalesceOnly.mergedForUpsert(existing)
        assertEquals(conversationId, unchangedMerged.conversation_id)
        assertEquals(userId, unchangedMerged.user_id)
        assertEquals(MessageStatus.SENDING, unchangedMerged.local_send_status)
        assertTrue(unchangedMerged.in_timeline)

        val contentChanged = existing.copy(content = TextContent("new"))
        assertTrue(contentChanged.wouldChangeOnUpsert(existing))

        val revoked = existing.copy(revoked_at = now)
        assertTrue(revoked.wouldChangeOnUpsert(existing))
        assertEquals(now, revoked.mergedForUpsert(existing).revoked_at)

        val hiddenExisting = existing.copy(in_timeline = false)
        assertTrue(hiddenExisting.copy(in_timeline = true).wouldChangeOnUpsert(hiddenExisting))
        assertFalse(hiddenExisting.copy(in_timeline = false).wouldChangeOnUpsert(hiddenExisting))
    }
}
