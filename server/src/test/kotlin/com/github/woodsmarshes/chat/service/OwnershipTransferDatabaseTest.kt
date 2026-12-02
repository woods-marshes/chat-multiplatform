package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.base.DatabaseConfig
import com.github.woodsmarshes.chat.core.contract.dto.conversation.UpdateConversationSettingsRequest
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncScope
import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.GroupSettings
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.error.ConversationError
import com.github.woodsmarshes.chat.core.model.error.MessageError
import com.github.woodsmarshes.chat.events.EventBus
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.ConversationDataSourceImpl
import com.github.woodsmarshes.chat.repository.ConversationParticipantDataSourceImpl
import com.github.woodsmarshes.chat.repository.GroupProfileDataSourceImpl
import com.github.woodsmarshes.chat.repository.MessageDataSourceImpl
import com.github.woodsmarshes.chat.repository.SyncDataSourceImpl
import com.github.woodsmarshes.chat.repository.UserDataSourceImpl
import com.github.woodsmarshes.chat.repository.database.schema.ALL_SCHEMA_TABLES
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.utils.closeHikariDataSource
import com.github.woodsmarshes.chat.utils.connectToPostgresDatabase
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.Assume.assumeTrue
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/**
 * Ownership transfer against a real database, including the rollback proof:
 * transferring to a non-member must leave roles and profile untouched.
 */
class OwnershipTransferDatabaseTest {
    private val eventBus = mockk<EventBus>(relaxUnitFun = true)

    private val participantRepository = ConversationParticipantDataSourceImpl()
    private val groupProfileRepository = GroupProfileDataSourceImpl()

    private val service =
        ConversationSettingsService(
            conversationRepository = ConversationDataSourceImpl(),
            conversationParticipantRepository = participantRepository,
            groupProfileRepository = groupProfileRepository,
            eventBus = eventBus,
        )

    @BeforeTest
    fun freshDatabase() {
        TestDb.reset()
    }

    private suspend fun seed(): Triple<Uuid, Uuid, Uuid> {
        val alice = TestDb.user("alice")
        val bob = TestDb.user("bob")
        val carol = TestDb.user("carol")
        TestDb.groupConversation(ownerId = alice, members = listOf(bob, carol))
        return Triple(alice, bob, carol)
    }

    @Test
    fun archivedGroupKeepsMembersAndSyncHeadButRejectsNewMessages() =
        runBlocking {
            val (owner, member, _) = seed()
            val conversationId = participantRepository.getUserConversationParticipants(owner).single().conversationId
            val conversations = ConversationDataSourceImpl()
            val messages = MessageDataSourceImpl()
            val before =
                assertNotNull(
                    messages.insertMessage(
                        conversationId,
                        owner,
                        TextContent("History"),
                        MessageCategory.NORMAL,
                        MessageRenderType.TEXT,
                        null,
                        Uuid.random(),
                    ),
                ).first
            val archivedAt = assertNotNull(conversations.archiveConversation(conversationId))
            assertEquals(archivedAt, conversations.getConversation(conversationId)?.archivedAt)
            assertNotNull(participantRepository.getConversationParticipant(member, conversationId))
            val sync = SyncDataSourceImpl()
            assertEquals(conversationId, sync.getHeadsForUser(member).single { it.scope == SyncScope.CONVERSATION }.id)
            assertEquals(
                MessageError.ConversationDeleted,
                assertFailsWith<AppException> {
                    messages.insertMessage(
                        conversationId,
                        member,
                        TextContent("Late"),
                        MessageCategory.NORMAL,
                        MessageRenderType.TEXT,
                        null,
                        Uuid.random(),
                    )
                }.error,
            )
            kotlin.test.assertFalse(messages.revokeMessage(before.id, allowArchived = false))
        }

    @Test
    fun postgresKeepsOnePrivateConversationAndOneOwnerUnderConcurrency() =
        runBlocking {
            val configuredUrl = System.getenv("TEST_POSTGRES_URL")
            assumeTrue("TEST_POSTGRES_URL is required for PostgreSQL tests", !configuredUrl.isNullOrBlank())
            val previous = TransactionManager.defaultDatabase
            val db =
                connectToPostgresDatabase(
                    DatabaseConfig(requireNotNull(configuredUrl), "postgres", System.getenv("TEST_POSTGRES_PASSWORD").orEmpty()),
                )
            try {
                TransactionManager.defaultDatabase = db
                transaction(db) { SchemaUtils.create(*ALL_SCHEMA_TABLES.toTypedArray()) }
                val users = UserDataSourceImpl()
                val a = assertNotNull(users.insertUser("parallel-a", "parallel-a@test.local", "hash", "", UserRole.MEMBER)).id
                val b = assertNotNull(users.insertUser("parallel-b", "parallel-b@test.local", "hash", "", UserRole.MEMBER)).id
                val c = assertNotNull(users.insertUser("parallel-c", "parallel-c@test.local", "hash", "", UserRole.MEMBER)).id
                val repo = ConversationDataSourceImpl()
                val results =
                    listOf(
                        async(Dispatchers.IO) { repo.getOrCreatePrivateConversation(a, b) },
                        async(Dispatchers.IO) { repo.getOrCreatePrivateConversation(b, a) },
                    ).awaitAll()
                assertEquals(1, results.count { it.second })
                assertEquals(1, results.map { it.first.id }.distinct().size)
                val lifecycle =
                    ConversationLifecycleService(
                        repo,
                        participantRepository,
                        groupProfileRepository,
                        users,
                        com.github.woodsmarshes.chat.repository
                            .ContactSourceImpl(),
                        MessageDataSourceImpl(),
                        eventBus,
                    )
                val group =
                    assertNotNull(
                        lifecycle
                            .createConversation(
                                a,
                                com.github.woodsmarshes.chat.core.contract.dto.conversation
                                    .CreateGroupRequest(name = "Parallel"),
                            ).get(),
                    )
                listOf(b, c).forEach { member ->
                    assertNotNull(participantRepository.inviteUserToConversation(group.id, a, member))
                }
                val transfers =
                    listOf(b, c)
                        .map { candidate ->
                            async(
                                Dispatchers.IO,
                            ) { service.updateGroupSettings(group.id, a, UpdateConversationSettingsRequest(ownerId = candidate)) }
                        }.awaitAll()
                assertEquals(1, transfers.count { it.get() != null })
                val owner = participantRepository.getConversationParticipants(group.id).single { it.role == ConversationRole.OWNER }
                assertEquals(owner.userId, groupProfileRepository.getGroupProfile(group.id)?.ownerId)
            } finally {
                closeHikariDataSource(db)
                TransactionManager.defaultDatabase = previous
            }
        }

    @Test
    fun transferSwapsRolesAndRepointsTheProfileRow(): Unit =
        runBlocking {
            val (alice, bob, _) = seed()
            val conversationId = participantRepository.getUserConversationParticipants(alice).single().conversationId

            val result =
                service.updateGroupSettings(
                    conversationId,
                    alice,
                    UpdateConversationSettingsRequest(ownerId = bob),
                )

            assertEquals(Unit, result.get())
            assertEquals(bob, groupProfileRepository.getGroupProfile(conversationId)!!.ownerId)
            assertEquals(ConversationRole.ADMIN, participantRepository.getConversationParticipant(alice, conversationId)!!.role)
            assertEquals(ConversationRole.OWNER, participantRepository.getConversationParticipant(bob, conversationId)!!.role)
            coVerify {
                eventBus.publishConversationEvent(
                    match { it is com.github.woodsmarshes.chat.events.ConversationEvent.GroupProfileUpdated },
                )
            }
        }

    @Test
    fun transferToNonMemberFailsAndRollsEverythingBack(): Unit =
        runBlocking {
            val (alice, bob, carol) = seed()
            val dave = TestDb.user("dave")
            val conversationId = participantRepository.getUserConversationParticipants(alice).single().conversationId

            val exception =
                assertFailsWith<AppException> {
                    service.updateGroupSettings(
                        conversationId,
                        alice,
                        UpdateConversationSettingsRequest(ownerId = dave),
                    )
                }

            assertEquals(ConversationError.NotParticipant, exception.error)
            // Real rollback: nothing moved.
            assertEquals(alice, groupProfileRepository.getGroupProfile(conversationId)!!.ownerId)
            assertEquals(ConversationRole.OWNER, participantRepository.getConversationParticipant(alice, conversationId)!!.role)
            assertEquals(ConversationRole.MEMBER, participantRepository.getConversationParticipant(bob, conversationId)!!.role)
            assertEquals(ConversationRole.MEMBER, participantRepository.getConversationParticipant(carol, conversationId)!!.role)
            assertNotNull(participantRepository.getConversationParticipant(dave, conversationId) == null)
        }

    @Test
    fun promotedOwnerCanTransferBack(): Unit =
        runBlocking {
            val (alice, bob, _) = seed()
            val conversationId = participantRepository.getUserConversationParticipants(alice).single().conversationId

            assertEquals(
                Unit,
                service.updateGroupSettings(conversationId, alice, UpdateConversationSettingsRequest(ownerId = bob)).get(),
            )
            assertEquals(
                Unit,
                service.updateGroupSettings(conversationId, bob, UpdateConversationSettingsRequest(ownerId = alice)).get(),
            )

            assertEquals(alice, groupProfileRepository.getGroupProfile(conversationId)!!.ownerId)
            assertEquals(ConversationRole.OWNER, participantRepository.getConversationParticipant(alice, conversationId)!!.role)
            assertEquals(ConversationRole.ADMIN, participantRepository.getConversationParticipant(bob, conversationId)!!.role)
        }

    @Test
    fun memberCannotTriggerATransfer(): Unit =
        runBlocking {
            val (alice, bob, _) = seed()
            val conversationId = participantRepository.getUserConversationParticipants(alice).single().conversationId

            val result =
                service.updateGroupSettings(
                    conversationId,
                    bob,
                    UpdateConversationSettingsRequest(ownerId = bob),
                )

            assertEquals(ConversationError.PermissionDenied, result.getError())
        }

    @Test
    fun personalSettingsOfANonParticipantMapToNotParticipant(): Unit =
        runBlocking {
            val (alice, _, _) = seed()
            val dave = TestDb.user("dave")

            val result =
                service.updatePersonalSettings(
                    conversationId = participantRepository.getUserConversationParticipants(alice).single().conversationId,
                    userId = dave,
                    req = ParticipantSettings(),
                )

            assertEquals(ConversationError.NotParticipant, result.getError())
            assertNotNull(
                groupProfileRepository.getGroupProfile(
                    participantRepository.getUserConversationParticipants(alice).single().conversationId,
                ),
            )
        }

    @Test
    fun unknownSettingsRequestMapsToNotParticipant(): Unit =
        runBlocking {
            val (alice, _, _) = seed()
            val ghostConversation = Uuid.random()

            val result =
                service.updateGroupSettings(
                    ghostConversation,
                    alice,
                    UpdateConversationSettingsRequest(name = "ghost group"),
                )

            assertEquals(ConversationError.NotParticipant, result.getError())
        }

    @Test
    fun profileUpdateFailureDuringOwnershipTransferRollsBackRoleChanges(): Unit =
        runBlocking {
            val (alice, bob, _) = seed()
            val conversationId = participantRepository.getUserConversationParticipants(alice).single().conversationId

            val failingProfileRepo =
                object : com.github.woodsmarshes.chat.repository.GroupProfileRepository {
                    override suspend fun initGroupProfile(
                        conversationId: Uuid,
                        name: String,
                        handle: String?,
                        ownerId: Uuid,
                        settings: GroupSettings?,
                        description: String?,
                        avatarUrl: String?,
                    ) = groupProfileRepository.initGroupProfile(conversationId, name, handle, ownerId, settings, description, avatarUrl)

                    override suspend fun updateGroupProfile(
                        conversationId: Uuid,
                        name: String?,
                        handle: String?,
                        ownerId: Uuid?,
                        description: String?,
                        avatarUrl: String?,
                        settings: GroupSettings?,
                    ): Boolean {
                        // Allow the inner transferOwnership repoint (ownerId != null),
                        // then fail the outer profile field update (name != null).
                        if (name != null) return false
                        return groupProfileRepository.updateGroupProfile(
                            conversationId,
                            name,
                            handle,
                            ownerId,
                            description,
                            avatarUrl,
                            settings,
                        )
                    }

                    override suspend fun getGroupProfile(conversationId: Uuid) = groupProfileRepository.getGroupProfile(conversationId)

                    override suspend fun getGroupProfileWithUser(conversationId: Uuid) =
                        groupProfileRepository.getGroupProfileWithUser(conversationId)

                    override suspend fun getGroupProfilesWithUsers(conversationIds: List<Uuid>) =
                        groupProfileRepository.getGroupProfilesWithUsers(conversationIds)

                    override suspend fun searchGroup(keyword: String) = groupProfileRepository.searchGroup(keyword)

                    override suspend fun checkHandleExists(handle: String) = groupProfileRepository.checkHandleExists(handle)
                }

            val atomicService =
                ConversationSettingsService(
                    conversationRepository = ConversationDataSourceImpl(),
                    conversationParticipantRepository = participantRepository,
                    groupProfileRepository = failingProfileRepo,
                    eventBus = eventBus,
                )

            val result =
                atomicService.updateGroupSettings(
                    conversationId,
                    alice,
                    UpdateConversationSettingsRequest(ownerId = bob, name = "broken-update"),
                )

            assertEquals(ConversationError.OperationFailed, result.getError())
            // Ownership transfer and role changes must have rolled back together.
            assertEquals(alice, groupProfileRepository.getGroupProfile(conversationId)!!.ownerId)
            assertEquals(ConversationRole.OWNER, participantRepository.getConversationParticipant(alice, conversationId)!!.role)
            assertEquals(ConversationRole.MEMBER, participantRepository.getConversationParticipant(bob, conversationId)!!.role)
        }
}
