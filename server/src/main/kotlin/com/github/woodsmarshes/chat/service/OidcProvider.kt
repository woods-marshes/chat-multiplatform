package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.ECKey
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jwt.SignedJWT
import io.ktor.server.config.ApplicationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@Serializable
internal class OidcProviderConfig(
    val id: String,
    val label: String,
    val issuer: String,
    val clientId: String,
    val clientSecret: String,
    val discoveryUrl: String = "${issuer.trimEnd('/')}/.well-known/openid-configuration",
    val allowSignup: Boolean = false,
    val hostedDomain: String? = null,
)

internal data class OidcIdentity(
    val issuer: String,
    val subject: String,
    val verifiedEmail: String?,
)

internal fun loadOidcProviders(config: ApplicationConfig): Pair<String, List<OidcProviderConfig>>? {
    val file =
        config
            .propertyOrNull("oidc.providersFile")
            ?.getString()
            ?.trim()
            .orEmpty()
    if (file.isEmpty()) return null
    val origin =
        config
            .propertyOrNull("oidc.publicOrigin")
            ?.getString()
            ?.trim()
            ?.trimEnd('/')
            .orEmpty()
    val address = httpsUri(origin)
    require(address.rawPath.isEmpty() && address.rawQuery == null) { "OIDC public origin must not contain a path or query" }
    val providers =
        try {
            val json =
                java.nio.file.Files
                    .newInputStream(
                        java.nio.file.Path
                            .of(file),
                    ).use { it.readNBytes(MAX_DOCUMENT + 1) }
            require(json.size <= MAX_DOCUMENT)
            ProjectJson.decodeFromString<List<OidcProviderConfig>>(json.decodeToString())
        } catch (_: Exception) {
            error("Unable to read the OIDC provider configuration; check the secret file")
        }
    require(providers.size in 1..16 && providers.map { it.id }.distinct().size == providers.size)
    providers.forEach { provider ->
        require(provider.id.matches(Regex("[a-z0-9][a-z0-9-]{0,47}")) && provider.label.length in 1..80)
        require(provider.clientId.isNotBlank() && provider.clientSecret.isNotBlank() && provider.issuer.length in 1..512)
        require(httpsUri(provider.issuer).rawQuery == null)
        httpsUri(provider.discoveryUrl)
    }
    return origin to providers
}

@Serializable
private class Discovery(
    val issuer: String,
    val authorization_endpoint: String,
    val token_endpoint: String,
    val jwks_uri: String,
    val token_endpoint_auth_methods_supported: List<String> = listOf("client_secret_basic"),
    val code_challenge_methods_supported: List<String>? = null,
)

@Serializable
private class TokenResponse(
    val id_token: String,
)

internal interface OidcProvider {
    val config: OidcProviderConfig

    suspend fun authorizationUrl(
        callback: String,
        state: String,
        nonce: String,
        pkce: String,
    ): String

    suspend fun authenticate(
        callback: String,
        code: String,
        nonce: String,
        pkce: String,
    ): OidcIdentity
}

internal class DiscoveredOidcProvider(
    override val config: OidcProviderConfig,
    private val http: HttpClient,
) : OidcProvider {
    private val mutex = Mutex()
    private var discovery: Pair<Instant, Discovery>? = null
    private var jwks: Triple<Instant, String, JWKSet>? = null

    override suspend fun authorizationUrl(
        callback: String,
        state: String,
        nonce: String,
        pkce: String,
    ): String {
        val endpoint = metadata().authorization_endpoint
        val query =
            form(
                "client_id" to config.clientId,
                "redirect_uri" to callback,
                "response_type" to "code",
                "scope" to "openid email",
                "state" to state,
                "nonce" to nonce,
                "code_challenge" to sha256Url(pkce),
                "code_challenge_method" to "S256",
            )
        return endpoint + (if (URI(endpoint).rawQuery == null) "?" else "&") + query
    }

    override suspend fun authenticate(
        callback: String,
        code: String,
        nonce: String,
        pkce: String,
    ): OidcIdentity {
        val meta = metadata()
        val fields =
            mutableListOf("grant_type" to "authorization_code", "code" to code, "redirect_uri" to callback, "code_verifier" to pkce)
        val request = HttpRequest.newBuilder(httpsUri(meta.token_endpoint)).header("Content-Type", "application/x-www-form-urlencoded")
        if ("client_secret_basic" in meta.token_endpoint_auth_methods_supported) {
            val encoded = Base64.getEncoder().encodeToString("${encode(config.clientId)}:${encode(config.clientSecret)}".toByteArray(UTF_8))
            request.header("Authorization", "Basic $encoded")
        } else {
            require("client_secret_post" in meta.token_endpoint_auth_methods_supported)
            fields += listOf("client_id" to config.clientId, "client_secret" to config.clientSecret)
        }
        val json = text(request.POST(HttpRequest.BodyPublishers.ofString(form(*fields.toTypedArray()))))
        val jwt = SignedJWT.parse(ProjectJson.decodeFromString<TokenResponse>(json).id_token)
        val key = keys(meta.jwks_uri, jwt.header.keyID)
        return validateOidcIdentity(jwt, key, config, nonce, Instant.now())
    }

    private suspend fun metadata(): Discovery =
        mutex.withLock {
            val now = Instant.now()
            discovery?.takeIf { now.isBefore(it.first.plusSeconds(3600)) }?.let { return@withLock it.second }
            val metadata = ProjectJson.decodeFromString<Discovery>(text(HttpRequest.newBuilder(httpsUri(config.discoveryUrl)).GET()))
            require(metadata.issuer == config.issuer)
            require(metadata.code_challenge_methods_supported?.contains("S256") != false)
            listOf(metadata.authorization_endpoint, metadata.token_endpoint, metadata.jwks_uri).forEach(::httpsUri)
            discovery = now to metadata
            metadata
        }

    private suspend fun keys(
        uri: String,
        kid: String?,
    ): JWKSet =
        mutex.withLock {
            val now = Instant.now()
            val current = jwks?.takeIf { it.second == uri }
            if (current != null && now.isBefore(current.first.plusSeconds(900)) &&
                (kid == null || current.third.getKeyByKeyId(kid) != null || now.isBefore(current.first.plusSeconds(30)))
            ) {
                return@withLock current.third
            }
            val result = JWKSet.parse(text(HttpRequest.newBuilder(httpsUri(uri)).GET()))
            jwks = Triple(now, uri, result)
            result
        }

    private suspend fun text(builder: HttpRequest.Builder): String =
        withContext(Dispatchers.IO) {
            val request = builder.timeout(Duration.ofSeconds(8)).header("Accept", "application/json").build()
            val responseFuture =
                http.sendAsync(request) { info ->
                    require(info.statusCode() in 200..299)
                    val length = info.headers().firstValueAsLong("Content-Length").orElse(0)
                    require(length <= MAX_DOCUMENT)
                    BoundedOidcBody()
                }
            try {
                responseFuture.get(10, TimeUnit.SECONDS).body().decodeToString(throwOnInvalidSequence = true)
            } finally {
                if (!responseFuture.isDone) responseFuture.cancel(true)
            }
        }
}

private class BoundedOidcBody : HttpResponse.BodySubscriber<ByteArray> {
    private val result = CompletableFuture<ByteArray>()
    private val bytes = ByteArrayOutputStream()
    private lateinit var subscription: Flow.Subscription

    override fun getBody() = result

    override fun onSubscribe(subscription: Flow.Subscription) {
        this.subscription = subscription
        subscription.request(1)
    }

    override fun onNext(buffers: List<ByteBuffer>) {
        for (buffer in buffers) {
            if (buffer.remaining() > MAX_DOCUMENT - bytes.size()) {
                subscription.cancel()
                result.completeExceptionally(IllegalArgumentException("OIDC response is too large"))
                return
            }
            val chunk = ByteArray(buffer.remaining())
            buffer.get(chunk)
            bytes.write(chunk)
        }
        subscription.request(1)
    }

    override fun onError(throwable: Throwable) {
        result.completeExceptionally(throwable)
    }

    override fun onComplete() {
        result.complete(bytes.toByteArray())
    }
}

internal fun validateOidcIdentity(
    jwt: SignedJWT,
    keys: JWKSet,
    config: OidcProviderConfig,
    nonce: String,
    now: Instant,
): OidcIdentity {
    val selected =
        keys.keys.filter { key ->
            (jwt.header.keyID == null || jwt.header.keyID == key.keyID) &&
                (key.keyUse == null || key.keyUse == com.nimbusds.jose.jwk.KeyUse.SIGNATURE) &&
                (key.algorithm == null || key.algorithm == jwt.header.algorithm)
        }
    require(jwt.header.algorithm in setOf(JWSAlgorithm.RS256, JWSAlgorithm.ES256))
    require(
        selected.any { key ->
            when {
                key is RSAKey && jwt.header.algorithm == JWSAlgorithm.RS256 && key.size() >= 2048 -> jwt.verify(RSASSAVerifier(key))
                key is ECKey && jwt.header.algorithm == JWSAlgorithm.ES256 -> jwt.verify(ECDSAVerifier(key))
                else -> false
            }
        },
    )
    val claim = jwt.jwtClaimsSet
    require(claim.issuer == config.issuer && config.clientId in claim.audience)
    val authorizedParty = claim.getStringClaim("azp")
    require(
        if (claim.audience.size >
            1
        ) {
            authorizedParty == config.clientId
        } else {
            authorizedParty == null || authorizedParty == config.clientId
        },
    )
    require(claim.expirationTime?.toInstant()?.isAfter(now) == true)
    require(claim.issueTime?.toInstant()?.isAfter(now.plusSeconds(60)) == false)
    require(claim.notBeforeTime?.toInstant()?.isAfter(now.plusSeconds(60)) != true)
    require(claim.getStringClaim("nonce") == nonce)
    require(config.hostedDomain == null || claim.getStringClaim("hd") == config.hostedDomain)
    val subject = claim.subject.orEmpty()
    require(subject.length in 1..255 && subject.all { it.code in 33..126 })
    val email =
        claim.getStringClaim("email")?.trim()?.lowercase()?.takeIf {
            claim.getBooleanClaim("email_verified") == true && it.length in 3..255 && it.none(Char::isWhitespace) &&
                it.count { c -> c == '@' } == 1 && !it.startsWith('@') && !it.endsWith('@')
        }
    return OidcIdentity(claim.issuer, subject, email)
}

internal fun sha256Url(value: String): String =
    Base64
        .getUrlEncoder()
        .withoutPadding()
        .encodeToString(
            java.security.MessageDigest
                .getInstance("SHA-256")
                .digest(value.toByteArray(UTF_8)),
        )

internal fun deriveOidcSecret(
    secret: String,
    purpose: String,
    attempt: String,
): String {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(secret.toByteArray(UTF_8), "HmacSHA256"))
    return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal("chat-oidc:$purpose:$attempt".toByteArray(UTF_8)))
}

private fun httpsUri(value: String): URI =
    URI(value).also {
        require(it.scheme == "https" && it.host != null && it.rawUserInfo == null && it.rawFragment == null)
    }

private const val MAX_DOCUMENT = 65536

private fun encode(value: String): String = URLEncoder.encode(value, UTF_8)

private fun form(vararg fields: Pair<String, String>): String =
    fields.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
