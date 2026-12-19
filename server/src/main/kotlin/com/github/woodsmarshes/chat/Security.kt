package com.github.woodsmarshes.chat

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.github.woodsmarshes.chat.base.ServerConfig
import com.github.woodsmarshes.chat.base.UserAccessCache
import com.github.woodsmarshes.chat.core.contract.api.RealtimeProtocol
import com.github.woodsmarshes.chat.repository.AuthSessionRepository
import com.github.woodsmarshes.chat.utils.Keys
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.auth.AuthScheme
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.http.parseHeaderValue
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.parseAuthorizationHeader
import io.ktor.server.response.respond
import org.koin.ktor.ext.inject
import kotlin.uuid.Uuid

fun Application.configureSecurity() {
    val appConfig by inject<ServerConfig>()
    val userAccessCache by inject<UserAccessCache>()
    val sessions by inject<AuthSessionRepository>()
    val config = appConfig.tokenConfig

    authentication {
        jwt {
            realm = config.realm
            verifier(
                JWT
                    .require(Algorithm.HMAC256(config.secret))
                    .withAudience(config.audience)
                    .withIssuer(config.issuer)
                    .build(),
            )
            validate { credential ->
                if (!credential.payload.audience.contains(config.audience)) return@validate null
                val userId =
                    credential.payload
                        .getClaim(Keys.USER_ID)
                        .asString()
                        ?.let(Uuid::parseOrNull) ?: return@validate null
                val sessionId =
                    credential.payload
                        .getClaim(Keys.SESSION_ID)
                        .asString()
                        ?.let(Uuid::parseOrNull) ?: return@validate null
                if (userAccessCache.isBanned(userId) || !sessions.isActive(sessionId, userId)) return@validate null
                JWTPrincipal(credential.payload)
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, "Token is not valid or has expired")
            }
            // Browsers cannot set Authorization on a WebSocket handshake, so
            // the websocket route accepts the bearer token as an offered
            // subprotocol (`auth.<token>`). The negotiable protocol itself is
            // a separate fixed token; the auth entry is never echoed and never
            // appears in the URL or proxy access logs.
            authHeader { call ->
                val header = call.request.parseAuthorizationHeader()
                if (header != null) {
                    header.takeIf {
                        it.authScheme == AuthScheme.Bearer && it is HttpAuthHeader.Single
                    }
                } else if (call.request.local.uri
                        .startsWith(WS_PATH)
                ) {
                    call.webSocketSubprotocolToken()?.let { token ->
                        HttpAuthHeader.Single(AuthScheme.Bearer, token)
                    }
                } else {
                    null
                }
            }
        }
    }
}

private const val WS_PATH = "/ws"

private fun ApplicationCall.webSocketSubprotocolToken(): String? {
    val offered = request.headers.getAll(HttpHeaders.SecWebSocketProtocol) ?: return null
    return offered
        .asSequence()
        .flatMap { parseHeaderValue(it).asSequence() }
        .map { it.value }
        .firstOrNull { it.startsWith(RealtimeProtocol.AUTH_PREFIX) }
        ?.removePrefix(RealtimeProtocol.AUTH_PREFIX)
        ?.takeIf(String::isNotEmpty)
}
