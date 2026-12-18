package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviders
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcRedeemRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcStartRequest
import com.github.woodsmarshes.chat.service.OidcService
import com.github.woodsmarshes.chat.service.isOidcKey
import io.ktor.http.ContentType
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.CancellationException

internal fun Route.oidcRoutes(service: OidcService?) {
    route("/v1/auth/oidc") {
        get("/providers") { call.respond(OidcProviders(service?.available.orEmpty())) }
        if (service == null) return@route
        rateLimit(RateLimitName("auth")) {
            post("/start/{provider}") {
                call.preventCaching()
                val result = service.start(call.parameters["provider"].orEmpty(), call.receive<OidcStartRequest>().challenge)
                if (result == null) call.respond(HttpStatusCode.BadRequest) else call.respond(result)
            }
            get("/browser/{id}") {
                call.preventCaching()
                val id = call.parameters["id"].orEmpty()
                val auth =
                    try {
                        service.open(id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                if (auth ==
                    null
                ) {
                    return@get call.respondText(
                        "Unable to start sign-in. Return to the app and try again.",
                        status = HttpStatusCode.BadRequest,
                    )
                }
                call.response.cookies.append(browserCookie(id, auth.second, 300))
                call.respondRedirect(auth.first)
            }
            get("/callback/{provider}") {
                call.preventCaching()
                val state = call.request.queryParameters["state"].orEmpty()
                val id = state.substringBefore('.')
                val cookie = if (isOidcKey(id)) call.request.cookies[browserCookieName(id)] else null
                val completion =
                    service.finish(
                        call.parameters["provider"].orEmpty(),
                        state,
                        cookie,
                        call.request.queryParameters["code"].takeIf { call.request.queryParameters["error"] == null },
                        call.request.queryParameters["iss"],
                    )
                if (cookie != null) call.response.cookies.append(browserCookie(id, "", 0))
                if (completion ==
                    null
                ) {
                    return@get call.respondText(
                        "Sign-in was not completed. Return to the app and try again.",
                        status = HttpStatusCode.BadRequest,
                    )
                }
                call.response.header(
                    "Content-Security-Policy",
                    "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
                )
                call.respondText(
                    "<!doctype html><meta charset=utf-8><title>Finish sign-in</title><h1>Finish sign-in</h1>" +
                        "<p>Only paste this code into the app or tab where you personally started sign-in. Never follow a sign-in link someone sent you.</p><pre>$completion</pre>",
                    ContentType.Text.Html,
                )
            }
            post("/redeem") {
                call.preventCaching()
                val request = call.receive<OidcRedeemRequest>()
                call.respond(
                    service.redeem(
                        request.attemptId,
                        request.verifier,
                        request.completion,
                        call.deviceInfo(request.deviceName, request.deviceId),
                    ),
                )
            }
        }
    }
}

private fun ApplicationCall.preventCaching() {
    response.header(HttpHeaders.CacheControl, "no-store")
    response.header("Referrer-Policy", "no-referrer")
    response.header("X-Content-Type-Options", "nosniff")
}

private fun browserCookieName(id: String) = "__Host-chat_oidc_$id"

private fun browserCookie(
    id: String,
    value: String,
    maxAge: Int,
) = Cookie(
    name = browserCookieName(id),
    value = value,
    path = "/",
    maxAge = maxAge,
    secure = true,
    httpOnly = true,
    extensions = mapOf("SameSite" to "Lax"),
)
