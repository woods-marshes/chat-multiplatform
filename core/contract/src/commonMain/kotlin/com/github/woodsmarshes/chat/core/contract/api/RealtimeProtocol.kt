package com.github.woodsmarshes.chat.core.contract.api

/**
 * WebSocket handshake conventions shared by server and clients.
 *
 * Clients offer [SUBPROTOCOL] as the negotiated application protocol plus
 * [authProtocol] carrying the bearer token. The server selects only
 * [SUBPROTOCOL] in the upgrade response, so credentials never appear in the
 * URL or response headers.
 */
object RealtimeProtocol {
    const val SUBPROTOCOL: String = "chat.v1"

    const val AUTH_PREFIX: String = "auth."

    fun authProtocol(token: String): String = "$AUTH_PREFIX$token"
}
