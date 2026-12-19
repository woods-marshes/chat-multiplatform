package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.LoginRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviders
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcRedeemRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcRedeemResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcStartRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcStartResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.core.network.di.DeviceIdentity
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.bindEndpoint
import com.github.woodsmarshes.chat.core.network.ktor.requireCredentialGeneration
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.delete
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodedPath
import io.ktor.resources.href
import io.ktor.resources.serialization.ResourcesFormat
import io.ktor.util.sha256
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class AuthApi(
    private val client: HttpClient,
    private val deviceName: String? = null,
    private val deviceId: String? = null,
    private val deviceIdentityProvider: (() -> DeviceIdentity)? = null,
) {
    private val resourcesFormat = ResourcesFormat()

    private val deferredIdentity: Lazy<DeviceIdentity>? =
        deviceIdentityProvider?.let { provider -> lazy { provider() } }

    private suspend fun resolveDeviceIdentity(): DeviceIdentity {
        val deferred = deferredIdentity ?: return DeviceIdentity(deviceName, deviceId)
        return withContext(Dispatchers.Default) { deferred.value }
    }

    suspend fun listSessions(generation: Long): AuthSessionListResponse =
        client.get(V1.Users.Me.Sessions()) { requireCredentialGeneration(generation) }.body()

    suspend fun revokeSession(
        generation: Long,
        sessionId: Uuid,
    ) {
        client.delete(
            V1.Users.Me.Sessions
                .SessionId(V1.Users.Me.Sessions(), sessionId),
        ) {
            requireCredentialGeneration(generation)
        }
    }

    suspend fun revokeOtherSessions(generation: Long) {
        client.post(
            V1.Users.Me.Sessions
                .RevokeOthers(V1.Users.Me.Sessions()),
        ) {
            requireCredentialGeneration(generation)
        }
    }

    suspend fun oidcProviders(endpoint: NetworkConfig): List<OidcProviderInfo> =
        client.get(V1.Auth.Oidc.Providers()) { bindEndpoint(endpoint) }.body<OidcProviders>().providers

    suspend fun startOidc(
        endpoint: NetworkConfig,
        providerId: String,
    ): OidcHandoff {
        require(endpoint.useTls && providerId.matches(Regex("[a-z0-9][a-z0-9-]{0,47}")))
        val verifier = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(secureOidcRandom())
        val challenge = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(sha256(verifier.encodeToByteArray()))
        val response =
            client
                .post(V1.Auth.Oidc.Start(providerId = providerId)) {
                    bindEndpoint(endpoint)
                    setBody(OidcStartRequest(challenge))
                }.body<OidcStartResponse>()
        require(response.attemptId.matches(Regex("[A-Za-z0-9_-]{43}")))
        val browser = Url(response.browserUrl)
        val expectedBrowserPath = href(resourcesFormat, V1.Auth.Oidc.Browser(attemptId = response.attemptId))
        require(
            browser.protocol == URLProtocol.HTTPS && browser.host.equals(endpoint.hostForUrl, ignoreCase = true) &&
                browser.port == endpoint.port && browser.encodedPath == expectedBrowserPath &&
                browser.user == null && browser.password == null && browser.parameters.isEmpty() && browser.fragment.isEmpty(),
        )
        return OidcHandoff(endpoint, response.attemptId, response.browserUrl, verifier, response.expiresAt)
    }

    suspend fun redeemOidc(
        handoff: OidcHandoff,
        completion: String,
    ): AuthResponse {
        require(isOidcCompletionCode(completion))
        if (handoff.isExpired()) throw OidcRedeemException(expired = true)
        val identity = resolveDeviceIdentity()
        val result =
            client
                .post(V1.Auth.Oidc.Redeem()) {
                    bindEndpoint(handoff.endpoint)
                    setBody(
                        OidcRedeemRequest(
                            handoff.attemptId,
                            handoff.verifier,
                            completion,
                            identity.deviceName,
                            identity.deviceId,
                        ),
                    )
                }.body<OidcRedeemResponse>()
        return result.session?.takeIf { result.status == "complete" }
            ?: throw OidcRedeemException(expired = handoff.isExpired())
    }

    suspend fun register(
        username: String,
        email: String,
        password: String,
        endpoint: NetworkConfig,
    ): AuthResponse {
        val identity = resolveDeviceIdentity()
        return client
            .post(V1.Auth.Register()) {
                bindEndpoint(endpoint)
                setBody(
                    RegisterRequest(
                        username = username,
                        email = email,
                        password = password,
                        deviceName = identity.deviceName,
                        deviceId = identity.deviceId,
                    ),
                )
            }.body()
    }

    suspend fun login(
        email: String,
        password: String,
        endpoint: NetworkConfig,
    ): AuthResponse {
        val identity = resolveDeviceIdentity()
        return client
            .post(V1.Auth.Login()) {
                bindEndpoint(endpoint)
                setBody(
                    LoginRequest(
                        email = email,
                        password = password,
                        deviceName = identity.deviceName,
                        deviceId = identity.deviceId,
                    ),
                )
            }.body()
    }

    suspend fun refreshToken(
        refreshToken: String,
        endpoint: NetworkConfig,
    ): AuthResponse =
        client
            .post(V1.Auth.Refresh()) {
                bindEndpoint(endpoint)
                header(HttpHeaders.Authorization, "Bearer $refreshToken")
            }.body()

    /**
     * Revokes the server session behind [refreshToken]. Sent with the
     * circuit-breaker attribute so the bearer plugin does not overwrite the
     * Authorization header with the (different) access token.
     */
    suspend fun logout(
        refreshToken: String,
        endpoint: NetworkConfig,
    ) {
        client.post(V1.Auth.Logout()) {
            bindEndpoint(endpoint)
            header(HttpHeaders.Authorization, "Bearer $refreshToken")
        }
    }
}

class OidcHandoff internal constructor(
    val endpoint: NetworkConfig,
    internal val attemptId: String,
    val browserUrl: String,
    internal val verifier: String,
    val expiresAt: Instant? = null,
) {
    fun isExpired(now: Instant = Clock.System.now()): Boolean = expiresAt != null && now >= expiresAt
}

class OidcRedeemException(
    val expired: Boolean,
) : IllegalStateException("OIDC handoff was not accepted")

fun isOidcCompletionCode(value: String): Boolean =
    value.length == 43 && value.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }

internal expect fun secureOidcRandom(): ByteArray
