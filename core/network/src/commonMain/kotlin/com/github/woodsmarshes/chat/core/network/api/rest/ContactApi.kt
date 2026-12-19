package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.contact.AddContactRequest
import com.github.woodsmarshes.chat.core.contract.dto.contact.ContactRequestAction
import com.github.woodsmarshes.chat.core.contract.dto.contact.HandleContactRequest
import com.github.woodsmarshes.chat.core.contract.dto.contact.UpdateContactRequest
import com.github.woodsmarshes.chat.core.model.Contact
import com.github.woodsmarshes.chat.core.model.ContactRequest
import com.github.woodsmarshes.chat.core.model.RequestType
import com.github.woodsmarshes.chat.core.model.User
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.delete
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.plugins.resources.put
import io.ktor.client.request.setBody
import kotlin.uuid.Uuid

class ContactApi(
    private val client: HttpClient,
) {
    suspend fun getContacts(): List<Pair<Contact, User>> = client.get(V1.Contacts()).body()

    suspend fun addContact(
        targetId: Uuid,
        message: String? = null,
    ) {
        client.post(V1.Contacts()) {
            setBody(AddContactRequest(targetId, message))
        }
    }

    suspend fun getContactRequests(type: RequestType? = null): List<ContactRequest> = client.get(V1.Contacts.Requests(type = type)).body()

    suspend fun handleRequest(
        requestId: Uuid,
        action: ContactRequestAction,
        remark: String? = null,
    ) {
        val parent = V1.Contacts.Requests()
        client.post(V1.Contacts.Requests.Id(parent, requestId)) {
            setBody(HandleContactRequest(action, remark))
        }
    }

    suspend fun deleteContact(id: Uuid) {
        client.delete(V1.Contacts.Id(id = id))
    }

    suspend fun blockUser(id: Uuid) {
        val parent = V1.Contacts.Id(id = id)
        client.post(V1.Contacts.Id.Block(parent))
    }

    suspend fun unblockUser(id: Uuid) {
        val parent = V1.Contacts.Id(id = id)
        client.post(V1.Contacts.Id.Unblock(parent))
    }

    suspend fun updateContactInfo(
        id: Uuid,
        nickname: String?,
        alias: String?,
    ) {
        val parent = V1.Contacts.Id(id = id)
        client.put(V1.Contacts.Id.Update(parent)) {
            setBody(UpdateContactRequest(nickname, alias))
        }
    }
}
