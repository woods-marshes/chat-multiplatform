package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcRedeemResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcStartResponse
import com.github.woodsmarshes.chat.core.model.ProfileVisibility
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.repository.UserRepository
import com.github.woodsmarshes.chat.repository.UserSettingRepository
import com.github.woodsmarshes.chat.repository.database.schema.ExternalIdentities
import com.github.woodsmarshes.chat.repository.database.schema.OidcAttempts
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.dbQuery
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.net.http.HttpClient
import java.security.SecureRandom
import java.util.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

internal class OidcService(
    private val publicOrigin: String,
    providers: List<OidcProvider>,
    private val signingSecret: String,
    private val users: UserRepository,
    private val settings: UserSettingRepository,
    private val auth: AuthService,
    private val client: HttpClient? = null,
) : AutoCloseable {
    private val random = SecureRandom()
    private val providers = providers.associateBy { it.config.id }
    val available = providers.map { OidcProviderInfo(it.config.id, it.config.label) }

    suspend fun start(
        providerId: String,
        challenge: String,
    ): OidcStartResponse? {
        if (providerId !in providers || !isOidcKey(challenge)) return null
        val id = randomKey()
        val expiresAt = Clock.System.now() + 5.minutes
        dbQuery {
            OidcAttempts.deleteWhere { OidcAttempts.expiresAt lessEq Clock.System.now() }
            OidcAttempts.insert {
                it[OidcAttempts.id] = id
                it[verifierHash] = challenge
                it[OidcAttempts.providerId] = providerId
                it[OidcAttempts.expiresAt] = expiresAt
            }
        }
        return OidcStartResponse(id, "$publicOrigin/v1/auth/oidc/browser/$id", expiresAt)
    }

    suspend fun open(id: String): Pair<String, String>? {
        if (!isOidcKey(id)) return null
        val browser = randomKey()
        val providerId =
            dbQuery {
                val row =
                    OidcAttempts
                        .selectAll()
                        .where { active(id) }
                        .forUpdate()
                        .singleOrNull() ?: return@dbQuery null
                if (row[OidcAttempts.browserHash] != null || row[OidcAttempts.status] != "pending") return@dbQuery null
                OidcAttempts.update({ OidcAttempts.id eq id }) { it[browserHash] = sha256Url(browser) }
                row[OidcAttempts.providerId]
            } ?: return null
        val provider = providers[providerId] ?: return null
        val state = callbackState(providerId, id, browser)
        return provider.authorizationUrl(callback(providerId), state, secret("nonce", id), secret("pkce", id)) to browser
    }

    suspend fun finish(
        providerId: String,
        state: String,
        browser: String?,
        code: String?,
        responseIssuer: String?,
    ): String? {
        val provider = providers[providerId] ?: return null
        val id = state.substringBefore('.')
        if (!isOidcKey(id) || browser == null || !isOidcKey(browser)) return null
        if (!constantTime(state, callbackState(providerId, id, browser))) return null
        val claimed =
            dbQuery {
                OidcAttempts.update({
                    active(id) and (OidcAttempts.providerId eq providerId) and (OidcAttempts.browserHash eq sha256Url(browser)) and
                        (OidcAttempts.callbackClaimed eq false) and (OidcAttempts.status eq "pending")
                }) { it[callbackClaimed] = true } == 1
            }
        if (!claimed) return null
        val wrongIssuer = responseIssuer != null && responseIssuer != provider.config.issuer
        val identity =
            if (code.isNullOrBlank() || code.length > 4096 || wrongIssuer) {
                null
            } else {
                try {
                    provider.authenticate(callback(providerId), code, secret("nonce", id), secret("pkce", id))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        return dbQuery {
            val updated =
                OidcAttempts.update({ active(id) }) {
                    it[status] = if (identity == null) "failed" else "verified"
                    it[issuer] = identity?.issuer
                    it[subject] = identity?.subject
                    it[email] = identity?.verifiedEmail
                }
            if (updated == 1 && identity != null) secret("completion", id) else null
        }
    }

    suspend fun redeem(
        id: String,
        verifier: String,
        completion: String,
        deviceInfo: DeviceInfo,
    ): OidcRedeemResponse {
        if (!isOidcKey(id) || !isOidcKey(verifier) || !isOidcKey(completion)) return OidcRedeemResponse("failed")
        if (!constantTime(completion, secret("completion", id))) return OidcRedeemResponse("failed")
        return try {
            dbQuery {
                val attempt =
                    OidcAttempts
                        .selectAll()
                        .where { active(id) }
                        .forUpdate()
                        .singleOrNull()
                        ?: return@dbQuery OidcRedeemResponse("failed")
                if (!constantTime(attempt[OidcAttempts.verifierHash], sha256Url(verifier))) return@dbQuery OidcRedeemResponse("failed")
                if (attempt[OidcAttempts.status] != "verified") return@dbQuery OidcRedeemResponse("failed")
                val provider = providers[attempt[OidcAttempts.providerId]] ?: return@dbQuery OidcRedeemResponse("failed")
                val issuer = attempt[OidcAttempts.issuer] ?: return@dbQuery OidcRedeemResponse("failed")
                val subject = attempt[OidcAttempts.subject] ?: return@dbQuery OidcRedeemResponse("failed")
                if (issuer != provider.config.issuer) return@dbQuery OidcRedeemResponse("failed")
                val link =
                    ExternalIdentities
                        .selectAll()
                        .where {
                            (ExternalIdentities.issuer eq issuer) and (ExternalIdentities.subject eq subject)
                        }.singleOrNull()
                val user =
                    if (link != null) {
                        val userId = link[ExternalIdentities.user].value
                        val locked =
                            Users
                                .selectAll()
                                .where { Users.id eq userId }
                                .forUpdate()
                                .singleOrNull()
                        if (locked == null) return@dbQuery OidcRedeemResponse("failed")
                        users.getUserById(userId)
                    } else if (provider.config.allowSignup) {
                        val email = attempt[OidcAttempts.email]
                        val username = "sso-${Uuid.random()}"
                        if (email == null || users.checkExists(email, username)) {
                            null
                        } else {
                            val created = checkNotNull(users.insertUser(username, email, null, "", UserRole.MEMBER))
                            checkNotNull(settings.initSettings(created.id))
                            check(settings.updateSettings(created.id, allowSearch = false, profileVisibility = ProfileVisibility.PRIVATE))
                            ExternalIdentities.insert {
                                it[ExternalIdentities.issuer] = issuer
                                it[ExternalIdentities.subject] = subject
                                it[ExternalIdentities.user] = created.id
                            }
                            created
                        }
                    } else {
                        null
                    }
                OidcAttempts.deleteWhere { OidcAttempts.id eq id }
                if (user == null || user.role != UserRole.MEMBER || user.bannedAt != null || user.deletedAt != null) {
                    return@dbQuery OidcRedeemResponse("failed")
                }
                OidcRedeemResponse("complete", auth.issueExternalSession(user, deviceInfo))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            OidcRedeemResponse("failed")
        }
    }

    private fun callbackState(
        providerId: String,
        id: String,
        browser: String,
    ): String = "$id.${secret("state:$providerId", "$id:$browser")}"

    private fun callback(providerId: String) = "$publicOrigin/v1/auth/oidc/callback/$providerId"

    private fun secret(
        purpose: String,
        id: String,
    ) = deriveOidcSecret(signingSecret, purpose, id)

    private fun randomKey() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))

    private fun active(id: String) = (OidcAttempts.id eq id) and (OidcAttempts.expiresAt greater Clock.System.now())

    override fun close() = client?.close() ?: Unit
}

internal fun isOidcKey(value: String) = value.length == 43 && value.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "-_" }

private fun constantTime(
    a: String,
    b: String,
) = java.security.MessageDigest.isEqual(a.encodeToByteArray(), b.encodeToByteArray())
