package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.coroutineBinding
import com.github.woodsmarshes.chat.core.contract.dto.conversation.GroupJoinRequestAction
import com.github.woodsmarshes.chat.core.contract.dto.conversation.HandleGroupRequest
import com.github.woodsmarshes.chat.core.model.ConversationParticipant
import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.GroupJoinRequest
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.RequestStatus
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.error.ConversationError
import com.github.woodsmarshes.chat.events.ConversationEvent
import com.github.woodsmarshes.chat.events.EventBus
import com.github.woodsmarshes.chat.repository.ContactRepository
import com.github.woodsmarshes.chat.repository.ConversationParticipantRepository
import com.github.woodsmarshes.chat.repository.ConversationRepository
import com.github.woodsmarshes.chat.repository.GroupJoinRequestRepository
import com.github.woodsmarshes.chat.repository.GroupProfileRepository
import com.github.woodsmarshes.chat.utils.inTransaction
import kotlin.time.Clock
import kotlin.uuid.Uuid

class GroupMembershipService(
    private val conversationRepository: ConversationRepository,
    private val conversationParticipantRepository: ConversationParticipantRepository,
    private val groupJoinRequestRepository: GroupJoinRequestRepository,
    private val groupProfileRepository: GroupProfileRepository,
    private val contactRepository: ContactRepository,
    private val eventBus: EventBus,
) {
    suspend fun inviteUsersToGroup(
        conversationId: Uuid,
        inviterId: Uuid,
        userIds: List<Uuid>,
    ): Result<Unit, ConversationError> =
        coroutineBinding {
            val invited =
                inTransaction {
                    val locked = conversationRepository.lockConversation(conversationId) ?: Err(ConversationError.NotParticipant).bind()
                    if (locked.archivedAt != null || locked.deletedAt != null) Err(ConversationError.Deleted).bind()
                    val (participant, group, conversation) =
                        conversationParticipantRepository.getGroupParticipantContext(
                            inviterId,
                            conversationId,
                        ) ?: Err(ConversationError.NotParticipant).bind()
                    if (conversation.archivedAt != null || conversation.deletedAt != null) Err(ConversationError.Deleted).bind()
                    val inviterRole = participant.role
                    if (!group.settings.allowMemberInvite && inviterRole !in setOf(ConversationRole.OWNER, ConversationRole.ADMIN)) {
                        Err(ConversationError.PermissionDenied).bind()
                    }
                    val friendIds = userIds.intersect(contactRepository.getFriendIds(inviterId).toSet())
                    conversationParticipantRepository.inviteUsersToConversation(conversationId, inviterId, friendIds)
                }
            if (invited.isNotEmpty()) {
                eventBus.publishConversationEvent(
                    ConversationEvent.UserJoinedConversation(
                        conversationId = conversationId,
                        userId = invited.map { it.userId },
                        inviterId = inviterId,
                        timestamp = Clock.System.now(),
                    ),
                )
            } else {
                Err(ConversationError.OperationFailed).bind()
            }
        }

    suspend fun inviteUser(
        conversationId: Uuid,
        userId: Uuid,
        targetUserId: Uuid,
    ): Result<Unit, ConversationError> = inviteUsersToGroup(conversationId, userId, listOf(targetUserId))

    suspend fun joinGroup(
        conversationId: Uuid,
        userId: Uuid,
        message: String?,
    ): Result<Unit, ConversationError> =
        coroutineBinding {
            val event =
                inTransaction {
                    val locked = conversationRepository.lockConversation(conversationId) ?: Err(ConversationError.NotFound).bind()
                    if (locked.archivedAt != null || locked.deletedAt != null) Err(ConversationError.Deleted).bind()
                    val (_, groupProfile) =
                        conversationRepository.getConversationWithGroupProfile(conversationId)
                            ?: Err(ConversationError.NotFound).bind()
                    if (conversationParticipantRepository.getConversationParticipant(userId, conversationId) != null) {
                        Err(ConversationError.UserAlreadyMember).bind()
                    }
                    val now = Clock.System.now()
                    if (groupProfile.settings.joinApprovalRequired) {
                        val request =
                            groupJoinRequestRepository.insertGroupJoinRequest(conversationId, userId, message)
                                ?: Err(ConversationError.RequestAlreadyPending).bind()
                        ConversationEvent.GroupJoinRequest(request.id, conversationId, request.applicantId, message, now)
                    } else {
                        conversationParticipantRepository.insertConversationParticipant(
                            ConversationParticipant(
                                conversationId,
                                userId,
                                ConversationRole.MEMBER,
                                null,
                                now,
                                settings = ParticipantSettings(),
                            ),
                        ) ?: Err(ConversationError.OperationFailed).bind()
                        ConversationEvent.UserJoinedConversation(conversationId, listOf(userId), null, now)
                    }
                }
            eventBus.publishConversationEvent(event)
        }

    suspend fun leaveGroup(
        conversationId: Uuid,
        userId: Uuid,
    ): Result<Unit, ConversationError> =
        coroutineBinding {
            val success =
                inTransaction {
                    val locked = conversationRepository.lockConversation(conversationId) ?: Err(ConversationError.NotFound).bind()
                    if (locked.archivedAt != null || locked.deletedAt != null) Err(ConversationError.Deleted).bind()
                    val (conversation, _) =
                        conversationRepository.getConversationWithGroupProfile(conversationId)
                            ?: Err(ConversationError.NotFound).bind()
                    if (conversation.archivedAt != null) Err(ConversationError.Deleted).bind()
                    if (conversation.type != ConversationType.GROUP) {
                        Err(ConversationError.InvalidRequest).bind()
                    }
                    val participant =
                        conversationParticipantRepository.getConversationParticipant(
                            conversationId = conversationId,
                            userId = userId,
                        ) ?: Err(ConversationError.NotParticipant).bind()
                    if (participant.role == ConversationRole.OWNER) {
                        // The owner cannot leave: doing so would orphan the group.
                        Err(ConversationError.PermissionDenied).bind()
                    }
                    conversationParticipantRepository.deleteConversationParticipant(
                        userId = userId,
                        conversationId = conversationId,
                    )
                }
            if (success) {
                eventBus.publishConversationEvent(
                    ConversationEvent.UserLeftConversation(
                        conversationId = conversationId,
                        userId = userId,
                        timestamp = Clock.System.now(),
                    ),
                )
            } else {
                Err(ConversationError.OperationFailed).bind()
            }
        }

    suspend fun getParticipants(
        conversationId: Uuid,
        userId: Uuid,
    ): Result<List<Pair<ConversationParticipant, User>>, ConversationError> =
        coroutineBinding {
            conversationParticipantRepository.getConversationParticipantWithConversation(userId, conversationId)
                ?: Err(ConversationError.NotParticipant).bind()
            conversationParticipantRepository
                .getConversationParticipantsWithUser(conversationId)
                .sortedBy { it.first.role }
        }

    suspend fun getGroupRequestsByConversation(
        conversationId: Uuid,
        adminId: Uuid,
        status: RequestStatus? = RequestStatus.PENDING,
    ): Result<List<GroupJoinRequest>, ConversationError> =
        coroutineBinding {
            val participant =
                conversationParticipantRepository.getConversationParticipant(conversationId = conversationId, userId = adminId)
                    ?: Err(ConversationError.NotParticipant).bind()
            if (participant.role !in listOf(ConversationRole.OWNER, ConversationRole.ADMIN)) {
                Err(ConversationError.PermissionDenied).bind()
            }
            groupJoinRequestRepository.getJoinRequestsByConversation(conversationId = conversationId, status = status)
        }

    suspend fun getGroupRequests(
        userId: Uuid,
        status: RequestStatus? = null,
    ): Result<List<GroupJoinRequest>, ConversationError> =
        coroutineBinding {
            getIncomingGroupRequests(userId, status).bind() + getSentGroupRequests(userId, status).bind()
        }

    suspend fun getIncomingGroupRequests(
        userId: Uuid,
        status: RequestStatus? = null,
    ): Result<List<GroupJoinRequest>, ConversationError> =
        coroutineBinding {
            val conversations =
                conversationParticipantRepository.getConversationParticipantByUserId(
                    userId,
                    roles = listOf(ConversationRole.OWNER, ConversationRole.ADMIN),
                )
            groupJoinRequestRepository.getJoinRequestsByConversations(conversations.map { it.conversationId }, status)
        }

    suspend fun getSentGroupRequests(
        userId: Uuid,
        status: RequestStatus? = null,
    ): Result<List<GroupJoinRequest>, ConversationError> =
        coroutineBinding {
            groupJoinRequestRepository.getJoinRequestByApplicantId(userId, status)
        }

    suspend fun handleGroupRequest(
        adminId: Uuid,
        requests: List<HandleGroupRequest>,
    ): Result<Unit, ConversationError> =
        coroutineBinding {
            if (requests.isEmpty()) {
                Err(ConversationError.InvalidRequest).bind()
            }
            val requestIds = requests.map { it.groupJoinRequestId }.distinct()
            if (requestIds.size != requests.size) {
                Err(ConversationError.InvalidRequest).bind()
            }
            val joinRequests = groupJoinRequestRepository.getJoinRequestByIds(requestIds)
            if (joinRequests.size != requestIds.size) {
                Err(ConversationError.NotFound).bind()
            }
            joinRequests.forEach { joinRequest ->
                if (joinRequest.status != RequestStatus.PENDING) {
                    Err(ConversationError.RequestAlreadyProcessed).bind()
                }
            }
            val conversationIds = joinRequests.map { it.conversationId }.distinct()
            val participants =
                conversationParticipantRepository
                    .getConversationParticipants(adminId, conversationIds)
                    .associateBy { it.conversationId }
            // Every requested conversation must be covered by the admin's own
            // participant rows; a missing row means the caller has no role there.
            conversationIds.forEach { conversationId ->
                val role =
                    participants[conversationId]?.role
                        ?: Err(ConversationError.NotParticipant).bind()
                if (role !in setOf(ConversationRole.ADMIN, ConversationRole.OWNER)) {
                    Err(ConversationError.PermissionDenied).bind()
                }
            }
            val updates =
                requests.map { request ->
                    Triple(
                        request.groupJoinRequestId,
                        request.reason,
                        when (request.action) {
                            GroupJoinRequestAction.APPROVE -> RequestStatus.ACCEPTED
                            GroupJoinRequestAction.REJECT -> RequestStatus.REJECTED
                        },
                    )
                }
            // Status updates and approval invites commit atomically; failures
            // must throw via bind() so inTransaction rolls back the status updates
            // instead of returning null and committing half-applied batches.
            val approvedJoinRequests =
                inTransaction {
                    conversationIds.sortedBy { it.toString() }.forEach { id ->
                        val locked = conversationRepository.lockConversation(id) ?: Err(ConversationError.NotFound).bind()
                        if (locked.archivedAt != null || locked.deletedAt != null) Err(ConversationError.Deleted).bind()
                        val role = conversationParticipantRepository.getConversationParticipant(adminId, id)?.role
                        if (role !in setOf(ConversationRole.ADMIN, ConversationRole.OWNER)) Err(ConversationError.PermissionDenied).bind()
                    }
                    val success = groupJoinRequestRepository.updateGroupJoinRequests(adminId, updates)
                    if (!success) {
                        Err(ConversationError.OperationFailed).bind()
                    }
                    requests.mapNotNull { request ->
                        if (request.action != GroupJoinRequestAction.APPROVE) return@mapNotNull null
                        val joinRequest =
                            joinRequests.find { it.id == request.groupJoinRequestId }
                                ?: Err(ConversationError.OperationFailed).bind()
                        val invited =
                            conversationParticipantRepository.inviteUserToConversation(
                                conversationId = joinRequest.conversationId,
                                inviterId = adminId,
                                userId = joinRequest.applicantId,
                            )
                        if (invited == null &&
                            conversationParticipantRepository.getConversationParticipant(
                                joinRequest.applicantId,
                                joinRequest.conversationId,
                            ) == null
                        ) {
                            Err(ConversationError.OperationFailed).bind()
                        }
                        joinRequest
                    }
                }
            approvedJoinRequests.forEach { joinRequest ->
                eventBus.publishConversationEvent(
                    ConversationEvent.GroupJoinRequestHandled(
                        requestId = joinRequest.id,
                        conversationId = joinRequest.conversationId,
                        applicantId = joinRequest.applicantId,
                        handlerId = adminId,
                        approved = true,
                        reason = joinRequest.message,
                        timestamp = Clock.System.now(),
                    ),
                )
                eventBus.publishConversationEvent(
                    ConversationEvent.UserJoinedConversation(
                        conversationId = joinRequest.conversationId,
                        userId = listOf(joinRequest.applicantId),
                        inviterId = null,
                        timestamp = Clock.System.now(),
                    ),
                )
            }
        }
}
