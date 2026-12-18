package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.auth.LoginRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.exceptions.getOrThrow
import com.github.woodsmarshes.chat.service.AuthService
import com.github.woodsmarshes.chat.service.DeviceInfo
import com.github.woodsmarshes.chat.service.RealtimeService
import com.github.woodsmarshes.chat.utils.extractUserId
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.resources.get
import io.ktor.server.resources.post
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import org.koin.ktor.ext.inject
import kotlin.collections.mapOf

fun Route.authRoutes() {
    val authService by inject<AuthService>()
    val realtimeService by inject<RealtimeService>()

    // Credential endpoints are the only ones an attacker can hammer without
    // an account, so they get a tighter budget than the generic "api" limiter.
    rateLimit(RateLimitName("auth")) {
        post<V1.Auth.Register> {
            val req = call.receive<RegisterRequest>()
            val res = authService.register(req, call.deviceInfo(req.deviceName, req.deviceId)).getOrThrow()
            call.respond(res)
        }

        post<V1.Auth.Login> {
            val req = call.receive<LoginRequest>()
            val res = authService.login(req, call.deviceInfo(req.deviceName, req.deviceId)).getOrThrow()
            call.respond(res)
        }

        post<V1.Auth.Refresh> {
            val authHeader =
                call.request
                    .header(HttpHeaders.Authorization)
                    ?.removePrefix("Bearer ") ?: run {
                    call.respond(
                        io.ktor.http.HttpStatusCode.Unauthorized,
                        mapOf("error" to "Missing token"),
                    )
                    return@post
                }
            val res = authService.refreshSession(authHeader).getOrThrow()
            call.respond(res)
        }

        // Revokes the session behind the presented refresh token; idempotent
        // and cheap, so it shares the auth limiter's budget.
        post<V1.Auth.Logout> {
            val authHeader =
                call.request
                    .header(HttpHeaders.Authorization)
                    ?.removePrefix("Bearer ")
            if (authHeader != null) {
                authService.logoutSession(authHeader).getOrThrow()?.let(realtimeService::disconnectDevice)
            }
            call.respond(mapOf("success" to true))
        }
    }

    authenticate {
        get<V1.Auth.Verify> {
            val userId = call.extractUserId()
            call.respond(HttpStatusCode.OK, mapOf("userId" to userId.toString()))
        }
    }
}

/**
 * Device metadata for the session row: the client's own device name when it
 * sends one, plus connection-derived User-Agent and remote host. The UA is
 * truncated to the column width; the IP comes from request.origin, which
 * already honors forwarded-header plugins when a reverse proxy is present.
 */
internal fun ApplicationCall.deviceInfo(
    deviceName: String?,
    deviceId: String?,
): DeviceInfo =
    DeviceInfo(
        deviceName = deviceName?.take(100),
        userAgent = request.header(HttpHeaders.UserAgent)?.take(500),
        ipAddress = request.origin.remoteHost.take(64),
        deviceId = deviceId?.trim()?.takeIf(String::isNotEmpty)?.take(64),
    )
