package com.github.woodsmarshes.chat

import com.github.woodsmarshes.chat.core.contract.api.RealtimeProtocol
import com.github.woodsmarshes.chat.core.contract.dto.admin.UpdateBanRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.LoginRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.CreateConversationRequest
import com.github.woodsmarshes.chat.core.contract.dto.conversation.CreatePrivateRequest
import com.github.woodsmarshes.chat.core.contract.dto.events.MessageEventResponse
import com.github.woodsmarshes.chat.core.contract.dto.events.MessageRequest
import com.github.woodsmarshes.chat.core.contract.dto.events.RealtimeEvent
import com.github.woodsmarshes.chat.core.contract.dto.events.SyncStateResponse
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectProtobuf
import com.github.woodsmarshes.chat.core.model.Conversation
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.connectToH2Database
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.receiveDeserialized
import io.ktor.client.plugins.websocket.sendSerialized
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import io.ktor.serialization.kotlinx.protobuf.protobuf
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.ClientProvider
import io.ktor.server.testing.testApplication
import io.ktor.websocket.CloseReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Regression suite for the realtime socket path: the production symptom
 * this guards against is a websocket that upgrades (101) and then drops
 * within milliseconds, which is what a Koin resolution failure inside the
 * ws handler looks like from the outside.
 */
class RealtimeSocketTest {
    @Test
    fun websocketHoldsConnectionWithValidToken() =
        testApplication {
            environment {
                config = ApplicationConfig("application-test.conf")
            }
            val client = wsClient()
            val (token, _) = registerUser(client, "hold")

            client.webSocketAs(token) {
                // A broken realtime graph tears the socket down within
                // milliseconds of the upgrade. If it is still open after an
                // idle 2s, the server-side read loop actually started; if not,
                // report the close reason the server sent.
                delay(2.seconds)
                if (closeReason.isCompleted) {
                    fail("websocket closed within 2s of connecting: ${closeReason.getCompleted()}")
                }
            }
        }

    @Test
    fun websocketRejectsTokenInQueryString() =
        testApplication {
            environment {
                config = ApplicationConfig("application-test.conf")
            }
            val client = wsClient()
            val (token, _) = registerUser(client, "query-token")

            val rejected =
                try {
                    client.webSocket("/ws?access_token=$token") {}
                    false
                } catch (_: Exception) {
                    true
                }
            assertTrue(rejected, "query-string bearer tokens must no longer authenticate /ws")
        }

    @Test
    fun websocketDeliversTypingEventAcrossUsers() =
        testApplication {
            environment {
                config = ApplicationConfig("application-test.conf")
            }
            transaction(connectToH2Database()) {
                exec("SET MODE MYSQL")
            }
            val client = wsClient()

            val (tokenA, userA) = registerUser(client, "alice")
            val (tokenB, userB) = registerUser(client, "bob")

            val conversation =
                client
                    .post("/v1/conversations") {
                        bearerAuth(tokenA)
                        // Encode explicitly: the sealed request types are protobuf-first
                        // (the polymorphic discriminator rides the wire as protobuf
                        // field 65535), and routing the object through the client's
                        // content negotiation can silently fall back to JSON, which the
                        // server's polymorphic protobuf decoder then chokes on.
                        contentType(ContentType.Application.ProtoBuf)
                        setBody(
                            ProjectProtobuf.encodeToByteArray(
                                CreateConversationRequest.serializer(),
                                CreatePrivateRequest(targetUserId = userB.id) as CreateConversationRequest,
                            ),
                        )
                    }.apply {
                        assertEquals(HttpStatusCode.OK, status)
                    }.body<Conversation>()

            // The first Heads frame is sent after the session is indexed. Awaiting
            // it gives the test a deterministic registration signal without a sleep.
            val received = CompletableDeferred<MessageEventResponse.UserTyping>()
            val bobRegistered = CompletableDeferred<Unit>()

            coroutineScope {
                val bobJob =
                    launch {
                        client.webSocketAs(tokenB) {
                            while (true) {
                                // withTimeoutOrNull instead of withTimeout: a plain
                                // timeout exception would cancel this coroutine
                                // silently and leave the awaiting test body hanging.
                                // The first SyncStateResponse.Heads frame is the
                                // deterministic signal that the session was registered.
                                val event =
                                    withTimeoutOrNull(15.seconds) {
                                        receiveDeserialized<RealtimeEvent>()
                                    }
                                if (event == null) {
                                    received.completeExceptionally(
                                        AssertionError("no realtime frame within 15s"),
                                    )
                                    return@webSocketAs
                                }
                                when (event) {
                                    is SyncStateResponse.Heads -> {
                                        bobRegistered.complete(Unit)
                                    }

                                    is MessageEventResponse.UserTyping -> {
                                        received.complete(event)
                                        return@webSocketAs
                                    }

                                    else -> {
                                        Unit
                                    }
                                }
                            }
                        }
                    }

                bobRegistered.await()

                client.webSocketAs(tokenA) {
                    // Explicit sealed type: serializing the concrete Typing
                    // class would omit the polymorphic discriminator the
                    // server's MessageRequest decoder requires, and the frame
                    // would be silently dropped as malformed.
                    sendSerialized<MessageRequest>(
                        MessageRequest.Typing(
                            senderId = userA.id,
                            conversationId = conversation.id,
                            isTyping = true,
                        ),
                    )
                    // Hold A's connection open: the typing broadcast goes through
                    // a 1s server-side debounce, and disconnect cleanup cancels
                    // that pending job. Closing the socket right after sending
                    // races the cleanup against the debounce and intermittently
                    // swallows the broadcast.
                    received.await()
                }

                val typing = received.await()
                assertEquals(userA.id, typing.userId)
                assertEquals(conversation.id, typing.conversationId)
                assertTrue(typing.isTyping)

                bobJob.cancel()
            }
        }

    @Test
    fun bannedUserLosesSocketAndCannotReconnect() =
        testApplication {
            environment {
                config = ApplicationConfig("application-test.conf")
            }
            val client = wsClient()
            val (tokenA, userA) = registerUser(client, "ban-a")
            val (tokenB, userB) = registerUser(client, "ban-b")

            // Promote B through the shared test DB: the admin role is read fresh
            // from the repository on every admin call, so no cache needs busting.
            transaction(connectToH2Database()) {
                Users.update({ Users.id eq userB.id }) { it[role] = UserRole.ADMIN }
            }

            val aRegistered = CompletableDeferred<Unit>()
            val aClosed = CompletableDeferred<CloseReason?>()
            coroutineScope {
                val aJob =
                    launch {
                        client.webSocketAs(tokenA) {
                            // The first server frame is sent after the session is
                            // indexed — the deterministic registration signal.
                            withTimeoutOrNull(15.seconds) { receiveDeserialized<RealtimeEvent>() }
                            aRegistered.complete(Unit)
                            aClosed.complete(closeReason.await())
                        }
                    }
                aRegistered.await()

                val banResponse =
                    client.put("/v1/admin/users/${userA.id}/ban") {
                        bearerAuth(tokenB)
                        contentType(ContentType.Application.Json)
                        setBody(UpdateBanRequest(banned = true))
                    }
                assertEquals(HttpStatusCode.NoContent, banResponse.status)

                // The ban must drop the live socket, not just future handshakes.
                val reason = withTimeoutOrNull(10.seconds) { aClosed.await() }
                assertNotNull(reason, "banned user's websocket was not closed")

                // Reconnect must be rejected: the JWT validate hook re-checks the
                // ban state on every handshake.
                val reconnectRejected =
                    try {
                        client.webSocketAs(tokenA) {
                            withTimeoutOrNull(5.seconds) { closeReason.await() }
                            false
                        }
                    } catch (e: Exception) {
                        true
                    }
                assertEquals(true, reconnectRejected, "banned user reconnected to /ws")

                aJob.cancel()
            }
        }

    @Test
    fun revokingOneDeviceClosesItsSocketAndRejectsItsAccessToken() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = wsClient()
            val (firstToken, user) = registerUser(client, "device")
            val secondToken =
                client
                    .post("/v1/auth/login") {
                        contentType(ContentType.Application.Json)
                        setBody(LoginRequest(requireNotNull(user.email), "password-123"))
                    }.body<AuthResponse>()
                    .accessToken
            val sid =
                com.auth0.jwt.JWT
                    .decode(firstToken)
                    .getClaim("sessionId")
                    .asString()

            client.webSocketAs(firstToken) {
                receiveDeserialized<RealtimeEvent>()
                val revoked = client.delete("/v1/users/me/sessions/$sid") { bearerAuth(secondToken) }
                assertEquals(HttpStatusCode.NoContent, revoked.status)
                assertNotNull(withTimeoutOrNull(5.seconds) { closeReason.await() })
            }

            assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/auth/verify") { bearerAuth(firstToken) }.status)
            assertEquals(HttpStatusCode.OK, client.get("/v1/auth/verify") { bearerAuth(secondToken) }.status)
        }

    @Test
    fun revokeOtherDevicesPreservesTheCurrentSessionAndRejectsTheirRefreshTokens() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = wsClient()
            val (currentToken, user) = registerUser(client, "device-management")
            val other =
                client
                    .post("/v1/auth/login") {
                        contentType(ContentType.Application.Json)
                        setBody(LoginRequest(requireNotNull(user.email), "password-123", deviceName = "Test phone"))
                    }.body<AuthResponse>()
            val before = client.get("/v1/users/me/sessions") { bearerAuth(currentToken) }.body<AuthSessionListResponse>()
            val currentId = assertNotNull(before.currentSessionId)
            assertEquals(currentId, before.items.single { it.isCurrent }.id)
            assertEquals("Test phone", before.items.single { !it.isCurrent }.deviceName)

            client.webSocketAs(currentToken) {
                receiveDeserialized<RealtimeEvent>()
                val currentSocket = this
                client.webSocketAs(requireNotNull(other.accessToken)) {
                    receiveDeserialized<RealtimeEvent>()
                    val response = client.post("/v1/users/me/sessions/revoke-others") { bearerAuth(currentToken) }
                    assertEquals(HttpStatusCode.NoContent, response.status)
                    assertNotNull(withTimeoutOrNull(5.seconds) { closeReason.await() })
                    assertTrue(!currentSocket.closeReason.isCompleted)
                }
            }

            val after = client.get("/v1/users/me/sessions") { bearerAuth(currentToken) }.body<AuthSessionListResponse>()
            assertEquals(listOf(currentId), after.items.map { it.id })
            val rejected = client.post("/v1/auth/refresh") { bearerAuth(assertNotNull(other.refreshToken)) }
            assertEquals(HttpStatusCode.Unauthorized, rejected.status)
        }

    private fun ClientProvider.wsClient(): HttpClient =
        createClient {
            install(ContentNegotiation) {
                json(ProjectJson)
                protobuf(ProjectProtobuf)
            }
            install(WebSockets) {
                contentConverter = KotlinxWebsocketSerializationConverter(ProjectProtobuf)
            }
        }

    private suspend fun HttpClient.webSocketAs(
        token: String,
        block: suspend DefaultClientWebSocketSession.() -> Unit,
    ) {
        webSocket(
            urlString = "/ws",
            request = {
                headers.append(HttpHeaders.SecWebSocketProtocol, RealtimeProtocol.SUBPROTOCOL)
                headers.append(HttpHeaders.SecWebSocketProtocol, RealtimeProtocol.authProtocol(token))
            },
            block = block,
        )
    }

    private suspend fun registerUser(
        client: HttpClient,
        tag: String,
    ): Pair<String, User> {
        val suffix = Uuid.random().toString().take(8)
        val response =
            client.post("/v1/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(RegisterRequest("ws-$tag-$suffix", "ws-$tag-$suffix@test.local", "password-123"))
            }
        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.body<AuthResponse>()
        return body.accessToken to body.user
    }
}
