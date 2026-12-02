package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.base.ServerConfig
import com.github.woodsmarshes.chat.base.hashing.HashingServiceImpl
import com.github.woodsmarshes.chat.base.jwt.TokenConfig
import com.github.woodsmarshes.chat.base.jwt.TokenServiceImpl
import com.github.woodsmarshes.chat.core.contract.dto.auth.LoginRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcRedeemRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcRedeemResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcStartRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcStartResponse
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.repository.AuthSessionSourceImpl
import com.github.woodsmarshes.chat.repository.UserDataSourceImpl
import com.github.woodsmarshes.chat.repository.UserSettingDataSourceImpl
import com.github.woodsmarshes.chat.repository.database.schema.OidcAttempts
import com.github.woodsmarshes.chat.routes.oidcRoutes
import com.github.woodsmarshes.chat.support.TestDb
import com.nimbusds.jose.JOSEObjectType
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Instant
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation

class OidcServiceTest {
    private val providerConfig = OidcProviderConfig("test", "Test", "https://idp.example.test", "chat", "test-secret", allowSignup = true)
    private val verifier = "a".repeat(43)

    @Test
    fun signedIdentityRequiresMatchingIssuerAudienceNonceAndExpiry() {
        val key = RSAKeyGenerator(2048).keyID("one").generate()
        val now = Instant.parse("2026-06-03T12:00:00Z")

        fun token(
            issuer: String,
            audience: String,
            nonce: String,
            expiration: Instant,
        ): SignedJWT {
            val claims =
                JWTClaimsSet
                    .Builder()
                    .issuer(issuer)
                    .subject("subject-a")
                    .audience(audience)
                    .issueTime(Date.from(now.minusSeconds(5)))
                    .expirationTime(Date.from(expiration))
                    .claim("nonce", nonce)
                    .claim("email_verified", true)
                    .claim("email", "Test@Example.test")
                    .build()
            return SignedJWT(
                JWSHeader
                    .Builder(JWSAlgorithm.RS256)
                    .keyID("one")
                    .type(JOSEObjectType.JWT)
                    .build(),
                claims,
            ).also { it.sign(RSASSASigner(key)) }
        }
        val keys = JWKSet(key.toPublicJWK())
        val valid = token(providerConfig.issuer, providerConfig.clientId, "expected", now.plusSeconds(60))
        assertEquals(
            OidcIdentity(providerConfig.issuer, "subject-a", "test@example.test"),
            validateOidcIdentity(valid, keys, providerConfig, "expected", now),
        )
        assertFailsWith<IllegalArgumentException> { validateOidcIdentity(valid, keys, providerConfig, "wrong", now) }
        assertFailsWith<IllegalArgumentException> {
            val wrong = token(providerConfig.issuer, "other", "expected", now.plusSeconds(60))
            validateOidcIdentity(wrong, keys, providerConfig, "expected", now)
        }
        assertFailsWith<IllegalArgumentException> {
            val expired = token(providerConfig.issuer, providerConfig.clientId, "expected", now.minusSeconds(1))
            validateOidcIdentity(expired, keys, providerConfig, "expected", now)
        }
    }

    @Test
    fun completionRequiresTheOriginalBrowserAndClientAndIsConsumedOnce(): Unit =
        runBlocking {
            TestDb.reset()
            val provider = FakeProvider(providerConfig)
            val (service, auth) = service(provider)
            val attempt = assertNotNull(service.start("test", sha256Url(verifier)))
            val (_, browser) = assertNotNull(service.open(attempt.attemptId))
            assertNull(service.open(attempt.attemptId))
            assertNull(service.finish("test", provider.state, "b".repeat(43), "code", null))
            val completion = assertNotNull(service.finish("test", provider.state, browser, "code", providerConfig.issuer))
            assertNull(service.finish("test", provider.state, browser, "code", providerConfig.issuer))
            assertEquals("failed", service.redeem(attempt.attemptId, verifier, "z".repeat(43), DeviceInfo()).status)
            assertEquals("failed", service.redeem(attempt.attemptId, "b".repeat(43), completion, DeviceInfo()).status)
            val one = async { service.redeem(attempt.attemptId, verifier, completion, DeviceInfo()) }
            val two = async { service.redeem(attempt.attemptId, verifier, completion, DeviceInfo()) }
            val sessions = listOf(one.await(), two.await()).mapNotNull { it.session }
            assertEquals(1, sessions.size)
            assertEquals(UserRole.MEMBER, sessions.single().user.role)
            assertTrue(auth.login(LoginRequest("test@example.test", "not-a-password")).isErr)
        }

    @Test
    fun aMatchingLocalEmailNeverLinksAndSignupDefaultsToDisabled(): Unit =
        runBlocking {
            TestDb.reset()
            val users = UserDataSourceImpl()
            checkNotNull(users.insertUser("owner", "test@example.test", "password-hash", "", UserRole.ADMIN))
            val provider = FakeProvider(providerConfig)
            val (service) = service(provider)
            assertNull(signIn(service, provider))
            val closed = FakeProvider(OidcProviderConfig("test", "Test", providerConfig.issuer, "chat", "test-secret"), "new@example.test")
            val (disabled) = service(closed)
            assertNull(signIn(disabled, closed))
            assertNull(users.findAuthInfoByEmail("new@example.test"))
        }

    @Test
    fun browserCallbackAndClientRedeemRequireTheSameUnexpiredAttempt() =
        testApplication {
            TestDb.reset()
            val provider = FakeProvider(providerConfig)
            val (service) = service(provider)
            application {
                install(ContentNegotiation) { json(ProjectJson) }
                install(RateLimit) { register(RateLimitName("auth")) { rateLimiter(20, 1.minutes) } }
                routing { oidcRoutes(service) }
            }
            val http =
                createClient {
                    followRedirects = false
                    install(ClientContentNegotiation) { json(ProjectJson) }
                }

            suspend fun start(): OidcStartResponse =
                http
                    .post("/v1/auth/oidc/start/test") {
                        contentType(ContentType.Application.Json)
                        setBody(OidcStartRequest(sha256Url(verifier)))
                    }.body()

            suspend fun authorize(attempt: OidcStartResponse): String {
                val browser = http.get("/v1/auth/oidc/browser/${attempt.attemptId}")
                assertEquals(HttpStatusCode.Found, browser.status)
                val cookie = assertNotNull(browser.headers[HttpHeaders.SetCookie])
                assertTrue(cookie.contains("Secure") && cookie.contains("HttpOnly") && cookie.contains("SameSite=Lax"))
                val callbackPath = "/v1/auth/oidc/callback/test?code=valid&state=${provider.state}"
                assertEquals(HttpStatusCode.BadRequest, http.get(callbackPath).status)
                val callback = http.get(callbackPath) { header(HttpHeaders.Cookie, cookie.substringBefore(';')) }
                assertEquals(HttpStatusCode.OK, callback.status)
                assertEquals("no-store", callback.headers[HttpHeaders.CacheControl])
                return callback.bodyAsText().substringAfter("<pre>").substringBefore("</pre>")
            }

            suspend fun redeem(
                attempt: OidcStartResponse,
                completion: String,
            ): OidcRedeemResponse =
                http
                    .post("/v1/auth/oidc/redeem") {
                        contentType(ContentType.Application.Json)
                        setBody(OidcRedeemRequest(attempt.attemptId, verifier, completion))
                    }.body()

            val active = start()
            assertTrue(assertNotNull(active.expiresAt) > Clock.System.now())
            val activeCode = authorize(active)
            assertNotNull(redeem(active, activeCode).session)
            assertNull(redeem(active, activeCode).session)

            val expired = start()
            val expiredCode = authorize(expired)
            transaction(TestDb.database) {
                OidcAttempts.update({ OidcAttempts.id eq expired.attemptId }) { it[expiresAt] = Clock.System.now() - 1.seconds }
            }
            assertEquals("failed", redeem(expired, expiredCode).status)
        }

    private suspend fun signIn(
        service: OidcService,
        provider: FakeProvider,
    ): com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse? {
        val started = assertNotNull(service.start("test", sha256Url(verifier)))
        val (_, browser) = assertNotNull(service.open(started.attemptId))
        val code = assertNotNull(service.finish("test", provider.state, browser, "valid", null))
        return service.redeem(started.attemptId, verifier, code, DeviceInfo()).session
    }

    private fun service(provider: OidcProvider): Pair<OidcService, AuthService> {
        val users = UserDataSourceImpl()
        val settings = UserSettingDataSourceImpl()
        val auth =
            AuthService(
                users,
                settings,
                AuthSessionSourceImpl(),
                HashingServiceImpl(),
                TokenServiceImpl(),
                ServerConfig(TokenConfig("chat-test", "chat", "test", 3600000L, "local-signing-secret"), null, true),
            )
        return OidcService("https://chat.example.test", listOf(provider), "local-signing-secret", users, settings, auth) to auth
    }

    private class FakeProvider(
        override val config: OidcProviderConfig,
        val email: String = "test@example.test",
    ) : OidcProvider {
        var state: String = ""

        override suspend fun authorizationUrl(
            callback: String,
            state: String,
            nonce: String,
            pkce: String,
        ): String {
            this.state = state
            return "https://idp.example.test/authorize"
        }

        override suspend fun authenticate(
            callback: String,
            code: String,
            nonce: String,
            pkce: String,
        ) = OidcIdentity(config.issuer, "subject-a", email)
    }
}
