package com.github.woodsmarshes.chat.feature.conversations.ui

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.woodsmarshes.chat.core.data.repository.ContactRepository
import com.github.woodsmarshes.chat.core.data.repository.ConversationRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.GroupProfile
import com.github.woodsmarshes.chat.core.model.GroupSettings
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.error.ConversationError
import com.github.woodsmarshes.chat.core.model.presentation.ConversationHeader
import com.github.woodsmarshes.chat.core.model.presentation.SenderUser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class GroupInfoViewModelSettingsTest {
    // Relaxed: the ViewModel starts several observation flows on init; the
    // behavior under test is the settings write, stubbed per test.
    private val conversationRepository = mockk<ConversationRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val contactRepository = mockk<ContactRepository>(relaxed = true)
    private val dispatcher = UnconfinedTestDispatcher()
    private val id = Uuid.random()
    private val ownerId = Uuid.random()
    private val activeHeader = ConversationHeader(id, isGroup = true, title = "Group")
    private val header = MutableStateFlow<ConversationHeader?>(activeHeader)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val now = Instant.fromEpochSeconds(1)
        val profile = GroupProfile(id, "Group", null, null, null, ownerId, GroupSettings(), now, now)
        val owner = mockk<User> { every { id } returns ownerId }
        val member =
            mockk<SenderUser> {
                every { id } returns ownerId
                every { role } returns ConversationRole.OWNER
            }
        every { conversationRepository.getConversationHeaderFlow(id) } returns header
        every { conversationRepository.getGroupProfileFlow(id) } returns flowOf(profile)
        every { conversationRepository.getGroupMembersFlow(id) } returns flowOf(listOf(member))
        every { conversationRepository.getMyParticipantFlow(id) } returns flowOf(null)
        every { conversationRepository.observeGroupJoinRequests(any(), any()) } returns flowOf(emptyList())
        every { userRepository.getMeFlow() } returns flowOf(owner)
        every { contactRepository.getFriendsFlow() } returns flowOf(emptyList())
        coEvery { conversationRepository.refreshGroupDetail(id) } returns Ok(Unit)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() =
        GroupInfoViewModel(
            conversationId = id.toString(),
            conversationRepository = conversationRepository,
            userRepository = userRepository,
            contactRepository = contactRepository,
        )

    @Test
    fun failedPinToggleRollsBackTheSwitch() =
        runTest(dispatcher) {
            coEvery { conversationRepository.updateMyParticipantSettings(any(), any()) } returns
                Err(ConversationError.Unknown("offline"))
            val vm = viewModel()

            vm.togglePin(true)

            // The optimistic flip must follow the settings value back down when
            // persistence fails, instead of staying on the requested position.
            assertEquals(false, vm.uiState.value.isPinned)
            assertNull(vm.uiState.value.myParticipantSettings.pinnedAt)
            assertNotNull(vm.uiState.value.actionError)
        }

    @Test
    fun failedMuteToggleRollsBackTheSwitch() =
        runTest(dispatcher) {
            coEvery { conversationRepository.updateMyParticipantSettings(any(), any()) } returns
                Err(ConversationError.Unknown("offline"))
            val vm = viewModel()

            vm.toggleMute(true)

            assertEquals(false, vm.uiState.value.isMuted)
            assertEquals(true, vm.uiState.value.myParticipantSettings.enableNotification)
            assertNotNull(vm.uiState.value.actionError)
        }

    @Test
    fun successfulPinToggleKeepsTheSwitchOn() =
        runTest(dispatcher) {
            coEvery { conversationRepository.updateMyParticipantSettings(any(), any()) } returns
                Ok(Unit)
            val vm = viewModel()

            vm.togglePin(true)

            assertEquals(true, vm.uiState.value.isPinned)
            assertNotNull(vm.uiState.value.myParticipantSettings.pinnedAt)
        }

    @Test
    fun groupArchiveClosesOpenActionsAndKeepsMemberAndHistoryInfo() =
        runTest(dispatcher) {
            val vm = viewModel()
            assertTrue(vm.uiState.value.canChangeGroup)
            vm.showInviteFriends()
            vm.showEditGroup()
            vm.showDissolveConfirm()
            vm.showJoinRequests()
            assertTrue(vm.uiState.value.showInviteSheet)

            header.value = activeHeader.copy(isArchived = true)
            val archived = vm.uiState.value
            assertTrue(archived.isArchived)
            assertTrue(archived.isMember)
            assertEquals("Group", archived.name)
            assertEquals(ownerId, archived.members.single().id)
            assertFalse(archived.canChangeGroup)
            assertFalse(archived.showInviteSheet)
            assertFalse(archived.showEditGroupDialog)
            assertFalse(archived.showDissolveConfirmDialog)
            assertFalse(archived.showJoinRequestsSheet)

            vm.confirmInviteFriends()
            vm.togglePin(true)
            vm.toggleMuteAll(true)
            vm.uploadGroupAvatar(byteArrayOf(1))
            vm.saveGroupProfile()
            vm.transferOwnership(Uuid.random())
            vm.handleJoinRequest(Uuid.random(), true)
            vm.leaveGroup { error("Archived group must not be left") }
            vm.dissolveGroup { error("Archived group must not be dissolved") }
            coVerify(exactly = 0) { conversationRepository.updateMyParticipantSettings(any(), any()) }
            coVerify(exactly = 0) { conversationRepository.updateGroupProfile(any(), any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { conversationRepository.uploadGroupAvatar(any(), any()) }
            coVerify(exactly = 0) { conversationRepository.inviteUsers(any(), any()) }
            coVerify(exactly = 0) { conversationRepository.handleGroupJoinRequest(any(), any(), any()) }
            coVerify(exactly = 0) { conversationRepository.leaveGroup(any()) }
            coVerify(exactly = 0) { conversationRepository.deleteConversation(any()) }
        }
}
