package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.conversation.ConversationResponse
import com.github.woodsmarshes.chat.core.contract.dto.conversation.CreateConversationRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.HandleGroupRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.InviteUserRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.InviteUsersRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.JoinGroupRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.UpdateConversationSettingsRequest
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncBatch
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncHead
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncScope
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncSnapshot
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncStateResponse
import com.github.woodsmarshes.chat.core.contract.dto.message.ReadReportRequest
import com.github.woodsmarshes.chat.core.model.Conversation
import com.github.woodsmarshes.chat.core.model.ConversationParticipant
import com.github.woodsmarshes.chat.core.model.GroupJoinRequest
import com.github.woodsmarshes.chat.core.model.GroupProfile
import com.github.woodsmarshes.chat.core.model.Message
import com.github.woodsmarshes.chat.core.model.ParticipantSettings
import com.github.woodsmarshes.chat.core.model.RequestStatus
import com.github.woodsmarshes.chat.core.model.User
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.delete
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.plugins.resources.put
import io.ktor.client.request.setBody
import kotlin.uuid.Uuid

class ConversationApi(
    private val client: HttpClient,
) {
    suspend fun searchGroups(keyword: String): List<GroupProfile> = client.get(V1.Conversations.Search(keyword = keyword)).body()

    suspend fun checkExists(handle: String): Boolean {
        val resp = client.get(V1.Conversations.Check(handle = handle)).body<Map<String, Boolean>>()
        return resp["exists"] ?: false
    }

    suspend fun createConversation(req: CreateConversationRequest): Conversation =
        client
            .post(V1.Conversations()) {
                setBody(req)
            }.body()

    suspend fun getDetail(id: Uuid): ConversationResponse = client.get(V1.Conversations.Id(id = id)).body()

    suspend fun deleteConversation(id: Uuid) {
        client.delete(V1.Conversations.Id(id = id))
    }

    suspend fun getParticipants(id: Uuid): List<Pair<ConversationParticipant, User>> {
        val parent = V1.Conversations.Id(id = id)
        return client.get(V1.Conversations.Id.Participants(parent)).body()
    }

    suspend fun inviteUsers(
        conversationId: Uuid,
        userIds: List<Uuid>,
    ) {
        val parent = V1.Conversations.Id(id = conversationId)
        client.post(V1.Conversations.Id.InviteUsers(parent)) {
            setBody(InviteUsersRequest(userIds))
        }
    }

    suspend fun inviteUser(
        conversationId: Uuid,
        userId: Uuid,
    ) = inviteUsers(conversationId, listOf(userId))

    suspend fun joinGroup(
        conversationId: Uuid,
        message: String? = null,
    ) {
        val parent = V1.Conversations.Id(id = conversationId)
        client.post(V1.Conversations.Id.Join(parent)) {
            setBody(JoinGroupRequest(message))
        }
    }

    suspend fun leaveGroup(conversationId: Uuid) {
        val parent = V1.Conversations.Id(id = conversationId)
        client.post(V1.Conversations.Id.Leave(parent))
    }

    suspend fun updateGroupSettings(
        conversationId: Uuid,
        req: UpdateConversationSettingsRequest,
    ) {
        val idResource = V1.Conversations.Id(id = conversationId)
        val settingsResource = V1.Conversations.Id.Settings(idResource)
        client.put(
            V1.Conversations.Id.Settings
                .Group(settingsResource),
        ) {
            setBody(req)
        }
    }

    suspend fun updatePersonalSettings(
        conversationId: Uuid,
        req: ParticipantSettings,
    ) {
        val idResource = V1.Conversations.Id(id = conversationId)
        val settingsResource = V1.Conversations.Id.Settings(idResource)
        client.put(
            V1.Conversations.Id.Settings
                .Personal(settingsResource),
        ) {
            setBody(req)
        }
    }

    suspend fun getMessages(
        conversationId: Uuid,
        limit: Int = 20,
        beforeId: Uuid? = null,
    ): List<Message> {
        val parent = V1.Conversations.Id(id = conversationId)
        return client.get(V1.Conversations.Id.Messages(parent, limit, beforeId)).body()
    }

    suspend fun searchMessages(
        conversationId: Uuid,
        keyword: String,
        limit: Int = 20,
    ): List<Message> {
        val idRes = V1.Conversations.Id(id = conversationId)
        val msgRes = V1.Conversations.Id.Messages(parent = idRes, limit = limit)
        val searchRes =
            V1.Conversations.Id.Messages
                .Search(parent = msgRes, keyword = keyword)

        return client.get(searchRes).body()
    }

    suspend fun getSyncHeads(): SyncStateResponse.Heads = client.get(V1.Sync.Heads()).body()

    suspend fun getSyncChanges(
        scope: SyncScope,
        id: Uuid,
        afterRevision: Long,
        limit: Int = 100,
    ): SyncBatch =
        client
            .get(
                V1.Sync.Changes(
                    scope = scope,
                    id = id,
                    afterRevision = afterRevision,
                    limit = limit,
                ),
            ).body()

    suspend fun getSyncSnapshot(
        scope: SyncScope,
        id: Uuid,
        limit: Int = 100,
    ): SyncSnapshot =
        client
            .get(
                V1.Sync.Snapshot(
                    scope = scope,
                    id = id,
                    limit = limit,
                ),
            ).body()

    suspend fun markAsRead(
        conversationId: Uuid,
        messageId: Uuid,
    ) {
        val idRes = V1.Conversations.Id(id = conversationId)
        val readRes = V1.Conversations.Id.Read(parent = idRes)
        client.post(readRes) {
            setBody(ReadReportRequest(messageId = messageId))
        }
    }

    suspend fun getGroupJoinRequests(
        conversationId: Uuid,
        status: RequestStatus = RequestStatus.PENDING,
    ): List<GroupJoinRequest> {
        val idRes = V1.Conversations.Id(id = conversationId)
        val requestsRes = V1.Conversations.Id.Requests(parent = idRes, status = status)

        return client.get(requestsRes).body()
    }

    suspend fun handleGroupRequests(
        conversationId: Uuid,
        requests: List<HandleGroupRequest>,
    ) {
        val idRes = V1.Conversations.Id(id = conversationId)
        val requestsRes = V1.Conversations.Id.Requests(parent = idRes)
        client.post(requestsRes) {
            setBody(requests)
        }
    }
}
