package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.model.RequestStatus
import io.ktor.resources.href
import io.ktor.resources.serialization.ResourcesFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class V1ResourceRoutingTest {
    private val resources = ResourcesFormat()
    private val conversationId = Uuid.parse("00000000-0000-0000-0000-000000000001")

    @Test
    fun oidcResourcesMatchServerRoutes() {
        assertEquals("/v1/auth/oidc/providers", href(resources, V1.Auth.Oidc.Providers()))
        assertEquals(
            "/v1/auth/oidc/start/test",
            href(resources, V1.Auth.Oidc.Start(providerId = "test")),
        )
        assertEquals(
            "/v1/auth/oidc/browser/${"a".repeat(43)}",
            href(resources, V1.Auth.Oidc.Browser(attemptId = "a".repeat(43))),
        )
        assertEquals("/v1/auth/oidc/redeem", href(resources, V1.Auth.Oidc.Redeem()))
    }

    @Test
    fun privateMediaResourcesMatchServerRoutes() {
        assertEquals(
            "/v1/files/content/file_a.jpg",
            href(resources, V1.Files.Content(fileName = "file_a.jpg")),
        )
        assertEquals(
            "/v1/files/content/file_a.jpg/ticket?conversationId=$conversationId&variant=preview",
            href(
                resources,
                V1.Files.Content.Ticket(
                    parent = V1.Files.Content(fileName = "file_a.jpg"),
                    conversationId = conversationId,
                    variant = "preview",
                ),
            ),
        )
        assertEquals(
            "/v1/files/play/file_a.jpg?conversationId=$conversationId&variant=preview&ticket=ticket",
            href(
                resources,
                V1.Files.Play(
                    fileName = "file_a.jpg",
                    conversationId = conversationId,
                    variant = "preview",
                    ticket = "ticket",
                ),
            ),
        )
    }

    @Test
    fun groupRequestStatusNullOmitsStatusFilter() {
        val all = href(resources, V1.Users.Me.GroupRequests(status = null))
        val pending = href(resources, V1.Users.Me.GroupRequests(status = RequestStatus.PENDING))
        val incomingAll =
            href(
                resources,
                V1.Users.Me.GroupRequests
                    .IncomingGroupRequests(V1.Users.Me.GroupRequests(status = null)),
            )
        val sentAll =
            href(
                resources,
                V1.Users.Me.GroupRequests
                    .SentGroupRequests(V1.Users.Me.GroupRequests(status = null)),
            )

        assertFalse(all.contains("status="))
        assertTrue(pending.contains("status=PENDING"))
        assertEquals("/v1/users/me/group-requests/incoming", incomingAll)
        assertEquals("/v1/users/me/group-requests/sent", sentAll)
    }
}
