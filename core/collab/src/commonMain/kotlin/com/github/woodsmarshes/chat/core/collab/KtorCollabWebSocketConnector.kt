package com.github.woodsmarshes.chat.core.collab

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeoutOrNull

/** Ktor-backed Hocuspocus WebSocket transport. Requires a client with WebSockets installed. */
class KtorCollabWebSocketConnector(
    private val client: HttpClient,
) : CollabWebSocketConnector {
    override suspend fun open(url: String): CollabWebSocketConnection {
        val session = client.webSocketSession(url)
        return object : CollabWebSocketConnection {
            override suspend fun send(frame: ByteArray) {
                session.send(Frame.Binary(fin = true, data = frame))
            }

            override suspend fun receive(): ByteArray? {
                while (true) {
                    val frame = session.incoming.receiveCatching().getOrNull() ?: return null
                    when (frame) {
                        is Frame.Binary -> return frame.data
                        is Frame.Text -> return frame.readText().encodeToByteArray()
                        is Frame.Close -> return null
                        else -> Unit
                    }
                }
            }

            override suspend fun close() {
                try {
                    withTimeoutOrNull(CLOSE_HANDSHAKE_TIMEOUT_MS) {
                        session.close(CloseReason(CloseReason.Codes.NORMAL, "closed"))
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    // The socket may already be closed by the peer.
                } finally {
                    // Closing handshake timeouts or transport failures must still unblock receive().
                    try {
                        session.cancel()
                    } catch (_: Throwable) {
                        // The session may already be cancelled.
                    }
                }
            }

            override suspend fun closeInfo(): CollabCloseInfo? =
                try {
                    val reason = session.closeReason.await() ?: return null
                    CollabCloseInfo(reason.code.toInt(), reason.message)
                } catch (_: Throwable) {
                    null
                }
        }
    }

    private companion object {
        const val CLOSE_HANDSHAKE_TIMEOUT_MS: Long = 500L
    }
}
