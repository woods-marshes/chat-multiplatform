package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.coroutineBinding
import com.github.woodsmarshes.chat.core.contract.dto.conversation.UpdateConversationSettingsRequest
import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.error.ConversationError
import com.github.woodsmarshes.chat.events.ConversationEvent
import com.github.woodsmarshes.chat.events.EventBus
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.ConversationParticipantRepository
import com.github.woodsmarshes.chat.repository.ConversationRepository
import com.github.woodsmarshes.chat.repository.GroupProfileRepository
import com.github.woodsmarshes.chat.utils.inTransaction
import kotlin.time.Clock
import kotlin.uuid.Uuid

class ConversationSettingsService(
    private val conversationParticipantRepository: ConversationParticipantRepository,
    private val conversationRepository: ConversationRepository,
    private val groupProfileRepository: GroupProfileRepository,
    private val eventBus: EventBus,
) {
    /**
     * Upload precheck for group avatars: the same owner-only rule that
     * updateGroupSettings enforces, run BEFORE any bytes are written so a
     * permission failure cannot leave an orphaned file behind.
     */
    suspend fun checkGroupAvatarPermission(
        conversationId: Uuid,
        userId: Uuid,
    ): Result<Unit, ConversationError> {
        val (participant, conversation) =
            conversationParticipantRepository.getConversationParticipantWithConversation(
                userId,
                conversationId,
            ) ?: return Err(ConversationError.NotParticipant)
        if (conversation.deletedAt != null || conversation.archivedAt != null) return Err(ConversationError.Deleted)
        if (participant.role != ConversationRole.OWNER) return Err(ConversationError.PermissionDenied)
        return Ok(Unit)
    }

    suspend fun updateGroupSettings(
        conversationId: Uuid,
        userId: Uuid,
        req: UpdateConversationSettingsRequest,
    ): Result<Unit, ConversationError> =
        coroutineBinding {
            inTransaction {
                val conversation = conversationRepository.lockConversation(conversationId) ?: Err(ConversationError.NotParticipant).bind()
                if (conversation.deletedAt != null || conversation.archivedAt != null) Err(ConversationError.Deleted).bind()
                val (participant, _) =
                    conversationParticipantRepository.getConversationParticipantWithConversation(userId, conversationId)
                        ?: Err(ConversationError.NotParticipant).bind()
                if (participant.role != ConversationRole.OWNER) Err(ConversationError.PermissionDenied).bind()
                val transferRequested = req.ownerId != null && req.ownerId != userId
                if (transferRequested &&
                    conversationParticipantRepository.getConversationParticipant(req.ownerId!!, conversationId) == null
                ) {
                    throw AppException(ConversationError.NotParticipant)
                }
                if (transferRequested) {
                    transferOwnership(conversationId, currentOwnerId = userId, newOwnerId = req.ownerId!!)
                }

                val success =
                    groupProfileRepository.updateGroupProfile(
                        conversationId = conversationId,
                        name = req.name,
                        handle = req.handle,
                        // The new owner is already persisted by the transfer above.
                        ownerId = if (transferRequested) null else req.ownerId,
                        description = req.description,
                        avatarUrl = req.avatarUrl,
                        settings = req.settings,
                    )
                if (!success) {
                    Err(ConversationError.OperationFailed).bind()
                }
            }

            eventBus.publishConversationEvent(
                ConversationEvent.GroupProfileUpdated(
                    conversationId = conversationId,
                    updaterId = userId,
                    profile = req,
                    timestamp = Clock.System.now(),
                ),
            )
        }

    /**
     * Swaps group ownership inside the enclosing transaction: the outgoing
     * owner is demoted to ADMIN, the target — who must already be a
     * participant — is promoted to OWNER, and the profile row is repointed.
     * Any failure throws so the earlier role writes roll back with the
     * transaction; committing only half of this used to lock the new owner
     * out of every owner-only operation while the old owner kept their rights.
     */
    private suspend fun transferOwnership(
        conversationId: Uuid,
        currentOwnerId: Uuid,
        newOwnerId: Uuid,
    ) {
        val demoted =
            conversationParticipantRepository.updateConversationParticipantRole(
                userId = currentOwnerId,
                conversationId = conversationId,
                role = ConversationRole.ADMIN,
            )
        val promoted =
            demoted &&
                conversationParticipantRepository.updateConversationParticipantRole(
                    userId = newOwnerId,
                    conversationId = conversationId,
                    role = ConversationRole.OWNER,
                )
        val profileUpdated =
            promoted &&
                groupProfileRepository.updateGroupProfile(
                    conversationId = conversationId,
                    ownerId = newOwnerId,
                )
        if (!profileUpdated) {
            throw AppException(ConversationError.OperationFailed)
        }
    }

    suspend fun updatePersonalSettings(
        conversationId: Uuid,
        userId: Uuid,
        req: ParticipantSettings,
    ): Result<Unit, ConversationError> =
        coroutineBinding {
            // Per the repository contract, false means no matching participant
            // row — the caller is not a member, not a generic failure.
            val success =
                conversationParticipantRepository.updateParticipantSettings(
                    userId = userId,
                    conversationId = conversationId,
                    settings = req,
                )
            if (success) {
                eventBus.publishConversationEvent(
                    ConversationEvent.PersonalSettingsUpdated(
                        conversationId = conversationId,
                        userId = userId,
                        settings = req,
                        timestamp = Clock.System.now(),
                    ),
                )
            } else {
                Err(ConversationError.NotParticipant).bind()
            }
        }
}
