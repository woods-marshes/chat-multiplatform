package com.github.woodsmarshes.chat.core.collab

/** Close metadata reported by a transport connection. */
data class CollabCloseInfo(
    val code: Int?,
    val reason: String?,
)

/** Minimal binary WebSocket connection abstraction used by the Hocuspocus provider. */
interface CollabWebSocketConnection {
    suspend fun send(frame: ByteArray)

    /** Waits for the next binary message, or null once the connection is closed. */
    suspend fun receive(): ByteArray?

    suspend fun close()

    /** Returns close details after [receive] returned null when the transport exposes them. */
    suspend fun closeInfo(): CollabCloseInfo? = null
}

/** Opens binary WebSocket connections to a collaboration server. */
fun interface CollabWebSocketConnector {
    suspend fun open(url: String): CollabWebSocketConnection
}
