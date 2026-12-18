package com.github.woodsmarshes.chat.core.database.dao

import androidx.paging.PagingSource
import app.cash.sqldelight.Query
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.github.woodsmarshes.chat.core.database.di.createDatabase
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
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.ConversationEntity
import io.github.woodsmarshes.chat.db.GroupProfileEntity
import io.github.woodsmarshes.chat.db.MessageEntity
import io.github.woodsmarshes.chat.db.ParticipantEntity
import io.github.woodsmarshes.chat.db.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class NoOpWriteSuppressionTest {
    private val userId = Uuid.parse("00000000-0000-0000-0000-000000000001")
    private val peerId = Uuid.parse("00000000-0000-0000-0000-000000000002")
    private val conversationId = Uuid.parse("00000000-0000-0000-0000-000000000003")
    private val otherConversationId = Uuid.parse("00000000-0000-0000-0000-000000000004")
    private val messageId = Uuid.parse("00000000-0000-0000-0000-000000000005")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private class TableNotifications(
        db: ChatDatabase,
        userId: Uuid,
        conversationId: Uuid,
        messageId: Uuid,
    ) {
        var users = 0
        var participants = 0
        var conversations = 0
        var groupProfiles = 0
        var messages = 0

        private val userQuery = db.usersQueries.getUserById(userId)
        private val participantQuery = db.participantsQueries.getParticipant(conversationId, userId)
        private val conversationQuery = db.conversationsQueries.getConversationById(conversationId)
        private val groupProfileQuery = db.groupProfilesQueries.getGroupProfile(conversationId)
        private val messageQuery = db.messagesQueries.getRepliesToMessage(messageId)

        private val userListener = Query.Listener { users++ }
        private val participantListener = Query.Listener { participants++ }
        private val conversationListener = Query.Listener { conversations++ }
        private val groupProfileListener = Query.Listener { groupProfiles++ }
        private val messageListener = Query.Listener { messages++ }

        init {
            userQuery.addListener(userListener)
            participantQuery.addListener(participantListener)
            conversationQuery.addListener(conversationListener)
            groupProfileQuery.addListener(groupProfileListener)
            messageQuery.addListener(messageListener)
        }

        fun reset() {
            users = 0
            participants = 0
            conversations = 0
            groupProfiles = 0
            messages = 0
        }

        fun close() {
            userQuery.removeListener(userListener)
            participantQuery.removeListener(participantListener)
            conversationQuery.removeListener(conversationListener)
            groupProfileQuery.removeListener(groupProfileListener)
            messageQuery.removeListener(messageListener)
        }
    }

    private class Fixture(
        val db: ChatDatabase,
        userId: Uuid,
        conversationId: Uuid,
        messageId: Uuid,
    ) {
        val notifications = TableNotifications(db, userId, conversationId, messageId)
        val userDao = UserDaoImpl({ db }, Dispatchers.Unconfined)
        val participantDao = ParticipantDaoImpl({ db }, Dispatchers.Unconfined)
        val conversationDao = ConversationDaoImpl({ db }, Dispatchers.Unconfined)
        val groupProfileDao = GroupProfileDaoImpl({ db }, Dispatchers.Unconfined)
        val messageDao = MessageDaoImpl({ db }, Dispatchers.Unconfined)

        fun close() {
            notifications.close()
        }
    }

    private suspend fun withFixture(block: suspend (Fixture) -> Unit) {
        val driver =
            JdbcSqliteDriver(
                JdbcSqliteDriver.IN_MEMORY,
                Properties().apply { put("foreign_keys", "true") },
            )
        val db =
            createDatabase { schema ->
                schema.create(driver).await()
                driver
            }
        val fixture = Fixture(db, userId, conversationId, messageId)
        try {
            block(fixture)
        } finally {
            fixture.close()
            driver.close()
        }
    }

    private fun user(
        id: Uuid = userId,
        username: String = "user",
    ): UserEntity =
        UserEntity(
            id = id,
            username = username,
            email = "$username@example.com",
            display_name = "User",
            avatar = "avatar",
            bio = "bio",
            created_at = now,
            updated_at = now,
            deleted_at = null,
            role = UserRole.MEMBER,
        )

    private fun conversation(id: Uuid = conversationId): ConversationEntity =
        ConversationEntity(
            id = id,
            type = ConversationType.GROUP,
            last_message_id = null,
            metadata = null,
            created_at = now,
            updated_at = now,
            deleted_at = null,
            unread_count = 0L,
            archived_at = null,
        )

    private fun participant(
        userId: Uuid = this.userId,
        conversationId: Uuid = this.conversationId,
        role: ConversationRole = ConversationRole.MEMBER,
    ): ParticipantEntity =
        ParticipantEntity(
            conversation_id = conversationId,
            user_id = userId,
            role = role,
            last_read_message_id = null,
            joined_at = now,
            muted_until = null,
            settings = ParticipantSettings(),
        )

    private fun groupProfile(
        ownerId: Uuid = userId,
        name: String = "Group",
        description: String? = "description",
    ): GroupProfileEntity =
        GroupProfileEntity(
            conversation_id = conversationId,
            name = name,
            handle = null,
            description = description,
            avatar_url = "avatar",
            owner_id = ownerId,
            settings = GroupSettings(),
            created_at = now,
            updated_at = now,
        )

    private fun message(
        id: Uuid = messageId,
        content: String = "message",
        status: MessageStatus? = MessageStatus.SENT,
        inTimeline: Boolean = true,
    ): MessageEntity =
        MessageEntity(
            id = id,
            conversation_id = conversationId,
            user_id = userId,
            category = MessageCategory.NORMAL,
            render_type = MessageRenderType.TEXT,
            content = TextContent(content),
            reply_to_message_id = null,
            created_at = now,
            revoked_at = null,
            local_send_status = status,
            in_timeline = inTimeline,
        )

    private suspend fun Fixture.seedUsersAndConversation() {
        db.usersQueries.upsertUser(user())
        db.usersQueries.upsertUser(user(peerId, "peer"))
        db.conversationsQueries.upsertConversation(conversation())
    }

    @Test
    fun userWritesSkipNoOpIncludingSoftDeletedRowsAndBatchWrites() =
        runBlocking {
            withFixture { fixture ->
                val user = user()
                fixture.notifications.reset()

                fixture.userDao.insertUser(user)
                assertEquals(1, fixture.notifications.users)

                fixture.notifications.reset()
                fixture.userDao.insertUser(user)
                assertEquals(0, fixture.notifications.users)

                fixture.userDao.insertUser(
                    user.copy(
                        created_at = now + 500.nanoseconds,
                        updated_at = now + 900.nanoseconds,
                    ),
                )
                assertEquals(0, fixture.notifications.users)

                fixture.userDao.insertUser(user.copy(email = null, avatar = null))
                assertEquals(0, fixture.notifications.users)

                fixture.userDao.insertUser(user.copy(display_name = "New"))
                assertEquals(1, fixture.notifications.users)
                assertEquals(
                    "New",
                    fixture.db.usersQueries
                        .getUserEntityById(user.id)
                        .executeAsOne()
                        .display_name,
                )

                val updated = user.copy(display_name = "New")
                fixture.db.usersQueries.softDeleteUser(now, user.id)
                fixture.notifications.reset()
                fixture.userDao.insertUser(updated)
                assertEquals(0, fixture.notifications.users)

                fixture.userDao.insertUser(updated.copy(bio = "new-bio"))
                assertEquals(1, fixture.notifications.users)
                val softDeleted =
                    fixture.db.usersQueries
                        .getUserEntityById(user.id)
                        .executeAsOne()
                assertEquals(now, softDeleted.deleted_at)

                val peer = user(peerId, "peer")
                val changed = updated.copy(bio = "new-bio")
                fixture.notifications.reset()
                fixture.userDao.insertUsers(listOf(changed, peer))
                assertEquals(1, fixture.notifications.users)
                assertNotNull(
                    fixture.db.usersQueries
                        .getUserEntityById(peerId)
                        .executeAsOneOrNull(),
                )

                fixture.notifications.reset()
                fixture.userDao.insertUsers(listOf(changed, peer))
                assertEquals(0, fixture.notifications.users)
            }
        }

    @Test
    fun participantWritesSkipNoOpAndKeepReadCursorMonotonic() =
        runBlocking {
            withFixture { fixture ->
                fixture.seedUsersAndConversation()
                fixture.notifications.reset()

                val participant = participant()
                fixture.participantDao.insertParticipant(participant)
                assertEquals(1, fixture.notifications.participants)

                fixture.notifications.reset()
                fixture.participantDao.insertParticipant(participant)
                assertEquals(0, fixture.notifications.participants)

                fixture.participantDao.insertParticipantIfAbsent(
                    participant.copy(role = ConversationRole.ADMIN),
                )
                assertEquals(0, fixture.notifications.participants)
                assertEquals(
                    ConversationRole.MEMBER,
                    fixture.db.participantsQueries
                        .getParticipant(conversationId, userId)
                        .executeAsOne()
                        .role,
                )

                val peer = participant(userId = peerId)
                fixture.participantDao.insertParticipantsIfAbsent(
                    listOf(participant.copy(role = ConversationRole.ADMIN), peer),
                )
                assertEquals(1, fixture.notifications.participants)
                assertNotNull(
                    fixture.db.participantsQueries
                        .getParticipant(conversationId, peerId)
                        .executeAsOneOrNull(),
                )
                fixture.notifications.reset()
                fixture.participantDao.insertParticipantsIfAbsent(listOf(participant, peer))
                assertEquals(0, fixture.notifications.participants)

                val admin = participant.copy(role = ConversationRole.ADMIN)
                fixture.participantDao.insertParticipants(listOf(admin, peer))
                assertEquals(1, fixture.notifications.participants)
                fixture.notifications.reset()
                fixture.participantDao.insertParticipants(listOf(admin, peer))
                assertEquals(0, fixture.notifications.participants)

                fixture.participantDao.updateRole(conversationId, userId, ConversationRole.ADMIN)
                assertEquals(0, fixture.notifications.participants)
                fixture.participantDao.updateRole(conversationId, userId, ConversationRole.MEMBER)
                assertEquals(1, fixture.notifications.participants)

                fixture.notifications.reset()
                fixture.participantDao.updateLastReadMessage(conversationId, userId, messageId)
                assertEquals(1, fixture.notifications.participants)
                fixture.participantDao.updateLastReadMessage(conversationId, userId, messageId)
                assertEquals(1, fixture.notifications.participants)

                val newer = Uuid.parse("00000000-0000-0000-0000-000000000006")
                val older = Uuid.parse("00000000-0000-0000-0000-000000000004")
                fixture.participantDao.updateLastReadMessage(conversationId, userId, older)
                assertEquals(1, fixture.notifications.participants)
                fixture.participantDao.updateLastReadMessage(conversationId, userId, newer)
                assertEquals(2, fixture.notifications.participants)
                fixture.participantDao.updateLastReadMessage(conversationId, userId, null)
                assertEquals(2, fixture.notifications.participants)
                assertEquals(
                    newer,
                    fixture.db.participantsQueries
                        .getParticipant(conversationId, userId)
                        .executeAsOne()
                        .last_read_message_id,
                )

                fixture.notifications.reset()
                fixture.participantDao.updateMuteStatus(conversationId, userId, now)
                assertEquals(1, fixture.notifications.participants)
                fixture.participantDao.updateMuteStatus(conversationId, userId, now)
                assertEquals(1, fixture.notifications.participants)
                fixture.participantDao.updateMuteStatus(
                    conversationId,
                    userId,
                    now + 1.milliseconds,
                )
                assertEquals(2, fixture.notifications.participants)
                fixture.participantDao.updateMuteStatus(conversationId, userId, null)
                assertEquals(3, fixture.notifications.participants)

                val settings = ParticipantSettings(nickname = "nick")
                fixture.notifications.reset()
                fixture.participantDao.updateSettings(conversationId, userId, settings)
                assertEquals(1, fixture.notifications.participants)
                fixture.participantDao.updateSettings(conversationId, userId, settings)
                assertEquals(1, fixture.notifications.participants)

                fixture.notifications.reset()
                fixture.participantDao.removeParticipant(conversationId, userId)
                assertEquals(1, fixture.notifications.participants)
                fixture.participantDao.removeParticipant(conversationId, userId)
                assertEquals(1, fixture.notifications.participants)
                assertNull(
                    fixture.db.participantsQueries
                        .getParticipant(conversationId, userId)
                        .executeAsOneOrNull(),
                )
            }
        }

    @Test
    fun conversationAndGroupProfileWritesSkipNoOp() =
        runBlocking {
            withFixture { fixture ->
                fixture.db.usersQueries.upsertUser(user())
                fixture.db.usersQueries.upsertUser(user(peerId, "peer"))
                fixture.notifications.reset()

                val conversation = conversation()
                fixture.conversationDao.insertConversation(conversation)
                assertEquals(1, fixture.notifications.conversations)

                fixture.notifications.reset()
                fixture.conversationDao.insertConversation(conversation)
                assertEquals(0, fixture.notifications.conversations)

                fixture.conversationDao.insertConversation(
                    conversation.copy(
                        type = ConversationType.PRIVATE,
                        created_at = now + 1.milliseconds,
                        unread_count = 99L,
                    ),
                )
                assertEquals(0, fixture.notifications.conversations)

                fixture.conversationDao.archiveConversation(conversationId, now)
                assertEquals(1, fixture.notifications.conversations)
                fixture.conversationDao.archiveConversation(
                    conversationId,
                    now + 1.milliseconds,
                )
                assertEquals(1, fixture.notifications.conversations)

                fixture.notifications.reset()
                fixture.conversationDao.softDeleteConversation(conversationId, now)
                assertEquals(1, fixture.notifications.conversations)
                fixture.conversationDao.softDeleteConversation(conversationId, now)
                assertEquals(1, fixture.notifications.conversations)

                fixture.notifications.reset()
                fixture.conversationDao.updateLastMessage(conversationId, messageId, now)
                assertEquals(1, fixture.notifications.conversations)
                fixture.conversationDao.updateLastMessage(conversationId, messageId, now)
                assertEquals(1, fixture.notifications.conversations)
                fixture.conversationDao.updateLastMessage(
                    conversationId,
                    messageId,
                    now + 2.milliseconds,
                )
                assertEquals(2, fixture.notifications.conversations)

                fixture.notifications.reset()
                val metadata = GroupMetadata(announcement = listOf("notice"))
                fixture.conversationDao.updateMetadata(conversationId, metadata, now)
                assertEquals(1, fixture.notifications.conversations)
                fixture.conversationDao.updateMetadata(conversationId, metadata, now)
                assertEquals(1, fixture.notifications.conversations)

                fixture.notifications.reset()
                fixture.conversationDao.setUnreadCount(conversationId, 4L)
                assertEquals(1, fixture.notifications.conversations)
                fixture.conversationDao.setUnreadCount(conversationId, 4L)
                assertEquals(1, fixture.notifications.conversations)

                val profile = groupProfile()
                fixture.notifications.reset()
                fixture.groupProfileDao.insertGroupProfile(profile)
                assertEquals(1, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.insertGroupProfile(profile)
                assertEquals(1, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.insertGroupProfile(
                    profile.copy(description = null, avatar_url = null),
                )
                assertEquals(1, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.insertGroupProfile(profile.copy(description = "new"))
                assertEquals(2, fixture.notifications.groupProfiles)

                fixture.notifications.reset()
                fixture.groupProfileDao.updateGroupInfo(
                    conversationId,
                    "Group",
                    "new",
                    "avatar",
                    now,
                )
                assertEquals(0, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.updateGroupInfo(
                    conversationId,
                    "Renamed",
                    "new",
                    "avatar",
                    now,
                )
                assertEquals(1, fixture.notifications.groupProfiles)

                fixture.notifications.reset()
                fixture.groupProfileDao.updateGroupSettings(conversationId, GroupSettings(), now)
                assertEquals(0, fixture.notifications.groupProfiles)
                val changedSettings = GroupSettings(muteAll = true)
                fixture.groupProfileDao.updateGroupSettings(conversationId, changedSettings, now)
                assertEquals(1, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.updateGroupSettings(conversationId, changedSettings, now)
                assertEquals(1, fixture.notifications.groupProfiles)

                fixture.notifications.reset()
                fixture.groupProfileDao.transferOwnership(conversationId, userId, now)
                assertEquals(0, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.transferOwnership(conversationId, peerId, now)
                assertEquals(1, fixture.notifications.groupProfiles)
                fixture.groupProfileDao.transferOwnership(conversationId, peerId, now)
                assertEquals(1, fixture.notifications.groupProfiles)
            }
        }

    @Test
    fun messageWritesSkipNoOpAndKeepSeedAndStatusSemantics() =
        runBlocking {
            withFixture { fixture ->
                fixture.seedUsersAndConversation()
                fixture.notifications.reset()

                val message = message()
                fixture.messageDao.insertMessage(message)
                assertEquals(1, fixture.notifications.messages)

                fixture.notifications.reset()
                fixture.messageDao.insertMessage(message)
                assertEquals(0, fixture.notifications.messages)

                fixture.messageDao.insertMessage(
                    message.copy(
                        conversation_id = otherConversationId,
                        user_id = peerId,
                        revoked_at = null,
                        local_send_status = null,
                        in_timeline = false,
                    ),
                )
                assertEquals(0, fixture.notifications.messages)

                fixture.messageDao.insertMessage(message.copy(content = TextContent("updated")))
                assertEquals(1, fixture.notifications.messages)

                fixture.notifications.reset()
                fixture.messageDao.seedMessage(message.copy(content = TextContent("ignored")))
                assertEquals(0, fixture.notifications.messages)

                val seededId = Uuid.parse("00000000-0000-0000-0000-000000000007")
                fixture.messageDao.seedMessage(message(id = seededId, content = "seed"))
                assertEquals(1, fixture.notifications.messages)
                assertEquals(
                    "seed",
                    (
                        fixture.db.messagesQueries
                            .getMessageEntityById(seededId)
                            .executeAsOne()
                            .content as TextContent
                    ).text,
                )

                fixture.notifications.reset()
                val duplicateId = Uuid.parse("00000000-0000-0000-0000-000000000008")
                fixture.messageDao.seedMessages(
                    listOf(
                        message(id = duplicateId, content = "first"),
                        message(id = duplicateId, content = "second"),
                        message(id = seededId, content = "existing"),
                    ),
                )
                assertEquals(1, fixture.notifications.messages)
                assertEquals(
                    "first",
                    (
                        fixture.db.messagesQueries
                            .getMessageEntityById(duplicateId)
                            .executeAsOne()
                            .content as TextContent
                    ).text,
                )
                fixture.notifications.reset()
                fixture.messageDao.seedMessages(
                    listOf(
                        message(id = duplicateId, content = "first"),
                        message(id = seededId, content = "existing"),
                    ),
                )
                assertEquals(0, fixture.notifications.messages)

                val batchId = Uuid.parse("00000000-0000-0000-0000-000000000009")
                fixture.notifications.reset()
                fixture.messageDao.insertMessages(
                    listOf(
                        message(content = "updated"),
                        message(id = batchId, content = "batch"),
                    ),
                )
                assertEquals(1, fixture.notifications.messages)
                fixture.notifications.reset()
                fixture.messageDao.insertMessages(
                    listOf(
                        message(content = "updated"),
                        message(id = batchId, content = "batch"),
                    ),
                )
                assertEquals(0, fixture.notifications.messages)

                val statusId = Uuid.parse("00000000-0000-0000-0000-000000000010")
                fixture.messageDao.insertMessage(message(id = statusId, status = MessageStatus.SENDING))
                fixture.notifications.reset()
                fixture.messageDao.updateMessageStatus(
                    oldId = statusId,
                    newId = statusId,
                    createdAt = now,
                    status = MessageStatus.SENDING,
                )
                assertEquals(0, fixture.notifications.messages)
                fixture.messageDao.updateMessageStatus(
                    oldId = statusId,
                    newId = statusId,
                    createdAt = now,
                    status = MessageStatus.SENT,
                )
                assertEquals(1, fixture.notifications.messages)
                fixture.messageDao.updateMessageStatus(
                    oldId = statusId,
                    newId = statusId,
                    createdAt = now,
                    status = MessageStatus.SENT,
                )
                assertEquals(1, fixture.notifications.messages)
                fixture.notifications.reset()
                fixture.messageDao.updateMessageStatus(
                    oldId = messageId,
                    newId = messageId,
                    createdAt = now,
                    status = MessageStatus.SENT,
                )
                assertEquals(0, fixture.notifications.messages)

                val revokeId = Uuid.parse("00000000-0000-0000-0000-000000000011")
                fixture.messageDao.insertMessage(message(id = revokeId))
                fixture.notifications.reset()
                assertTrue(fixture.messageDao.revokeMessage(revokeId, now))
                assertEquals(1, fixture.notifications.messages)
                assertFalse(fixture.messageDao.revokeMessage(revokeId, now))
                assertEquals(1, fixture.notifications.messages)
                assertFalse(
                    fixture.messageDao.revokeMessage(
                        Uuid.parse("00000000-0000-0000-0000-000000000099"),
                        now,
                    ),
                )
                assertEquals(1, fixture.notifications.messages)

                val mergeId = Uuid.parse("00000000-0000-0000-0000-000000000012")
                val mergeEntity = message(id = mergeId, content = "merged")
                fixture.messageDao.insertMessage(mergeEntity)
                fixture.notifications.reset()
                fixture.messageDao.mergeServerMessage(mergeEntity, localId = null)
                assertEquals(0, fixture.notifications.messages)
            }
        }

    @Test
    fun noOpProfileAndGroupWritesDoNotInvalidateMessagePagingSource() =
        runBlocking {
            withFixture { fixture ->
                fixture.seedUsersAndConversation()
                val user = user()
                val participant = participant()
                fixture.db.participantsQueries.insertParticipant(participant)
                fixture.db.messagesQueries.upsertMessage(message())

                val source = fixture.messageDao.pagingSource(conversationId, pageSize = 5)
                val loaded =
                    source.load(
                        PagingSource.LoadParams.Refresh(
                            key = null,
                            loadSize = 5,
                            placeholdersEnabled = false,
                        ),
                    )
                assertTrue(loaded is PagingSource.LoadResult.Page)
                assertFalse(source.invalid)

                fixture.userDao.insertUser(user)
                fixture.participantDao.insertParticipant(participant)
                fixture.participantDao.insertParticipantIfAbsent(participant.copy(role = ConversationRole.ADMIN))
                assertFalse(source.invalid)

                fixture.userDao.insertUser(user.copy(display_name = "Changed"))
                assertTrue(source.invalid)
            }
        }
}
