package com.github.woodsmarshes.chat.routes

import com.github.michaelbull.result.mapBoth
import com.github.woodsmarshes.chat.core.contract.api.RealtimeProtocol
import com.github.woodsmarshes.chat.core.contract.dto.events.MessageEventResponse
import com.github.woodsmarshes.chat.core.contract.dto.events.MessageRequest
import com.github.woodsmarshes.chat.core.contract.dto.events.RealtimeEvent
import com.github.woodsmarshes.chat.core.contract.dto.events.SocketErrorResponse
import com.github.woodsmarshes.chat.core.model.Message
import com.github.woodsmarshes.chat.core.model.error.MessageError
import com.github.woodsmarshes.chat.repository.AuthSessionRepository
import com.github.woodsmarshes.chat.service.MessageService
import com.github.woodsmarshes.chat.service.RealtimeService
import com.github.woodsmarshes.chat.utils.extractSessionId
import com.github.woodsmarshes.chat.utils.extractUserIdFromWebSocket
import com.github.woodsmarshes.chat.utils.mapToStatus
import io.ktor.serialization.WebsocketConverterNotFoundException
import io.ktor.serialization.WebsocketDeserializeException
import io.ktor.serialization.deserialize
import io.ktor.serialization.suitableCharset
import io.ktor.server.routing.Route
import io.ktor.server.websocket.converter
import io.ktor.server.websocket.receiveDeserialized
import io.ktor.server.websocket.webSocket
import io.ktor.util.logging.Logger
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.isActive
import kotlinx.serialization.SerializationException
import org.koin.ktor.ext.inject
import kotlin.coroutines.cancellation.CancellationException

fun Route.realtimeRoutes() {
    val realtimeService by inject<RealtimeService>()
    val messageService by inject<MessageService>()
    val log by inject<Logger>()
    val sessions by inject<AuthSessionRepository>()
    webSocket("/ws", protocol = RealtimeProtocol.SUBPROTOCOL) {
        val userId = call.extractUserIdFromWebSocket()
        val sessionId = call.extractSessionId()
        if (userId == null || sessionId == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Session identity missing"))
            return@webSocket
        }

        try {
            realtimeService.initializeWebSocketConnection(
                userId = userId,
                session = this,
                sessionId = sessionId,
            )

            while (isActive) {
                try {
                    val result = receiveDeserialized<MessageRequest>()
                    if (!sessions.isActive(sessionId, userId)) break
                    when (result) {
                        is MessageRequest.Send -> {
                            messageService
                                .sendMessage(
                                    userId = userId,
                                    conversationId = result.conversationId,
                                    content = result.content,
                                    replyToMessageId = result.replyToMessageId,
                                    requestId = result.requestId,
                                ).mapBoth(
                                    success = {
                                        // Every successful attempt receives its canonical result,
                                        // including idempotent retries whose original push was lost,
                                        // enqueued onto the connection's dedicated outbound writer.
                                        realtimeService.sendToSession(
                                            this@webSocket,
                                            MessageEventResponse.Received(
                                                message = it,
                                                conversationId = result.conversationId,
                                                senderId = userId,
                                                requestId = result.requestId,
                                            ),
                                        )
                                    },
                                    failure = { error ->
                                        realtimeService.sendToSession(
                                            this@webSocket,
                                            SocketErrorResponse(
                                                requestId = result.requestId,
                                                code = error.mapToStatus().value,
                                                message = "Failed to send message",
                                                error = error,
                                            ),
                                        )
                                    },
                                )
                        }

                        is MessageRequest.Withdraw -> {
                            messageService
                                .withdrawMessage(
                                    userId = userId,
                                    messageId = result.messageId,
                                ).mapBoth({ }) { error ->
                                    realtimeService.sendToSession(
                                        this@webSocket,
                                        SocketErrorResponse(
                                            requestId = null,
                                            code = error.mapToStatus().value,
                                            message = "Withdraw failed",
                                            error = error,
                                        ),
                                    )
                                }
                        }

                        is MessageRequest.Read -> {
                            messageService
                                .markAsRead(
                                    userId = userId,
                                    conversationId = result.conversationId,
                                    messageId = result.messageId,
                                ).mapBoth({ }) { error ->
                                    // Mirror Send/Withdraw: report the failure back
                                    // so the client knows the receipt never landed.
                                    realtimeService.sendToSession(
                                        this@webSocket,
                                        SocketErrorResponse(
                                            requestId = null,
                                            code = error.mapToStatus().value,
                                            message = "Read report failed",
                                            error = error,
                                        ),
                                    )
                                }
                        }

                        is MessageRequest.Typing -> {
                            messageService.onUserTyping(
                                senderId = userId,
                                conversationId = result.conversationId,
                                isTyping = result.isTyping,
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ClosedReceiveChannelException) {
                    break
                } catch (e: WebsocketDeserializeException) {
                    // A single malformed frame must not tear down every device
                    // session for this user; drop the frame and keep reading.
                    log.warn("Malformed websocket frame from user $userId", e)
                } catch (e: SerializationException) {
                    // The converter wraps frame-type mismatches but lets raw
                    // undecodable payloads (bad protobuf tags) escape as-is.
                    log.warn("Malformed websocket frame from user $userId", e)
                } catch (e: Exception) {
                    log.error("Exception while receiving message from user $userId", e)
                    break
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            realtimeService.handleWebSocketException(e, userId, this)
        } finally {
            realtimeService.cleanupWebSocketConnection(this)
        }
    }
}
