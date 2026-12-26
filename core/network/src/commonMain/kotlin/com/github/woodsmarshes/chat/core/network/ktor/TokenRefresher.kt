package com.github.woodsmarshes.chat.core.network.ktor

import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.datastore.AuthTokenSnapshot
import com.github.woodsmarshes.chat.core.model.AuthToken
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import io.ktor.client.HttpClient
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.ContinuationInterceptor
import kotlin.time.Clock

/** Expiry of a JWT, decoded from its payload without verifying the signature. */
fun jwtExpiryEpochMs(token: String): Long? =
    runCatching {
        val payload = token.substringAfter('.').substringBefore('.')
        val json = decodeBase64Url(payload).decodeToString()
        Regex("\"exp\"\\s*:\\s*(\\d+)")
            .find(json)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?.times(1000)
    }.getOrNull()

/** Minimal base64url decoder — enough for reading JWT payload claims. */
private fun decodeBase64Url(data: String): ByteArray {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    var bits = 0
    var value = 0
    val out = ArrayList<Byte>(data.length * 3 / 4)
    for (c in data.trimEnd('=')) {
        val index = alphabet.indexOf(c)
        if (index < 0) continue
        value = (value shl 6) or index
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.add(((value shr bits) and 0xFF).toByte())
        }
    }
    return out.toByteArray()
}

private const val REFRESH_MARGIN_MS = 60_000L

/**
 * Signals that the server rejected a refresh token with HTTP 401 Unauthorized,
 * indicating the refresh session is permanently dead.
 */
class RefreshUnauthorizedException(
    message: String = "Refresh token rejected with 401 Unauthorized",
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Single-flight JWT refresher shared by the bearer plugin (REST 401s) and the
 * websocket loop (pre-handshake expiry check).
 *
 * Works against an independent rotating refresh token (A-8): the access JWT
 * lives for one hour, the opaque refresh token for thirty days, and every
 * refresh rotates it server-side.
 *
 * Every refresh attempt binds the `(generation, refreshToken)` snapshot
 * observed when the attempt starts:
 *  - A successful refresh only updates [tokens] if that exact session
 *    generation and refresh token are still current, preventing a late refresh
 *    from overwriting a newer login.
 *  - A 401 refresh rejection only clears [tokens] if that exact session
 *    generation and refresh token are still current, preventing a failed
 *    refresh from an old session from clearing a newly logged-in account or a
 *    same-account re-login.
 */
class TokenRefresher(
    private val tokens: AuthTokenDataSource,
) {
    private sealed interface Outcome {
        data class Success(
            val response: AuthResponse,
        ) : Outcome

        /** The server rejected the refresh token: the session is dead. */
        data object Dead : Outcome

        /** Offline, timeout or 5xx — stored tokens are kept untouched. */
        data object Transient : Outcome
    }

    private sealed interface RefreshResolution {
        data class Refreshed(
            val accessToken: String,
            val refreshToken: String,
        ) : RefreshResolution

        data object DeadOrSuperseded : RefreshResolution

        data object Transient : RefreshResolution
    }

    private class InFlightRefresh(
        val generation: Long,
        val refreshToken: String,
        val deferred: CompletableDeferred<RefreshResolution>,
    )

    private val mutex = Mutex()
    private var inFlight: InFlightRefresh? = null

    /**
     * The stored access token if still fresh, otherwise a freshly refreshed
     * one. Returns null when the refresh was rejected with 401 (credentials
     * dead — the stored session has been cleared if still current) or when the
     * session generation was superseded while refreshing.
     */
    internal suspend fun currentOrRefreshed(
        client: HttpClient,
        snapshot: AuthTokenSnapshot,
        endpoint: NetworkConfig,
    ): String? {
        val authApi = AuthApi(client)
        return currentOrRefreshedWith(snapshot) { authApi.refreshToken(it, endpoint) }
    }

    suspend fun currentOrRefreshedWith(refreshRequest: suspend (refreshToken: String) -> AuthResponse): String? =
        currentOrRefreshedWith(tokens.currentSnapshot(), refreshRequest)

    private suspend fun currentOrRefreshedWith(
        snapshot: AuthTokenSnapshot,
        refreshRequest: suspend (refreshToken: String) -> AuthResponse,
    ): String? {
        val jwt = snapshot.jwtToken ?: return null
        val expiry = snapshot.expiryTimestamp
        val now = Clock.System.now().toEpochMilliseconds()
        if (expiry == null || expiry - now > REFRESH_MARGIN_MS) return jwt

        // No refresh token (legacy session from before A-8): keep using the
        // long-lived access token until the server rejects it with a 401.
        val refresh = snapshot.refreshToken
        if (refresh.isNullOrEmpty()) return jwt

        return when (val resolution = refreshForSnapshot(snapshot.generation, refresh, null, refreshRequest)) {
            is RefreshResolution.Refreshed -> {
                resolution.accessToken
            }

            RefreshResolution.DeadOrSuperseded -> {
                null
            }

            RefreshResolution.Transient -> {
                // Keep using the old access token only if the same session
                // generation is still active.
                val latest = tokens.currentSnapshot()
                if (latest.generation == snapshot.generation) jwt else null
            }
        }
    }

    /**
     * Refresh after a REST 401. Null means the credentials are dead or the
     * failing request belonged to a superseded credential generation; the
     * bearer plugin then lets the original request fail with its 401 instead
     * of refreshing or replaying under a different session's credentials.
     *
     * When [requestGeneration] matches the active session and
     * [requestAccessToken] differs from the currently stored access token,
     * an earlier refresh in the same session has already rotated the token and
     * the rotated token pair is returned without issuing a duplicate refresh.
     */
    internal suspend fun refreshAfter401(
        client: HttpClient,
        endpoint: NetworkConfig,
        requestGeneration: Long,
        requestAccessToken: String?,
    ): BearerTokensResult? =
        refreshAfter401With(
            requestGeneration = requestGeneration,
            requestAccessToken = requestAccessToken,
        ) { refreshToken ->
            AuthApi(client).refreshToken(refreshToken, endpoint)
        }

    suspend fun refreshAfter401With(
        requestGeneration: Long? = null,
        requestAccessToken: String? = null,
        refreshRequest: suspend (refreshToken: String) -> AuthResponse,
    ): BearerTokensResult? =
        when (
            val result =
                rotateRejectedTokenWith(
                    requestGeneration = requestGeneration,
                    requestAccessToken = requestAccessToken,
                    refreshRequest = refreshRequest,
                )
        ) {
            is RejectedTokenRefreshResult.Refreshed -> {
                BearerTokensResult(result.accessToken, result.refreshToken)
            }

            is RejectedTokenRefreshResult.Transient,
            RejectedTokenRefreshResult.DeadOrSuperseded,
            -> {
                null
            }
        }

    /**
     * Rotates a token explicitly rejected by a resource server, preserving the distinction between
     * a dead/superseded session and a transient refresh failure so callers can retry only the
     * latter without rotating a replacement token twice.
     */
    suspend fun rotateRejectedTokenWith(
        requestGeneration: Long? = null,
        requestAccessToken: String? = null,
        refreshRequest: suspend (refreshToken: String) -> AuthResponse,
    ): RejectedTokenRefreshResult {
        val snapshot = tokens.currentSnapshot()
        if (requestGeneration != null && snapshot.generation != requestGeneration) {
            return RejectedTokenRefreshResult.DeadOrSuperseded
        }
        val currentJwt = snapshot.jwtToken
        val refresh = snapshot.refreshToken
        if (currentJwt.isNullOrEmpty() || refresh.isNullOrEmpty()) {
            return RejectedTokenRefreshResult.DeadOrSuperseded
        }
        if (requestAccessToken != null && requestAccessToken != currentJwt) {
            return RejectedTokenRefreshResult.Refreshed(currentJwt, refresh)
        }
        return when (
            val resolution =
                refreshForSnapshot(
                    expectedGeneration = snapshot.generation,
                    expectedRefreshToken = refresh,
                    requestAccessToken = requestAccessToken,
                    refreshRequest = refreshRequest,
                )
        ) {
            is RefreshResolution.Refreshed -> {
                RejectedTokenRefreshResult.Refreshed(resolution.accessToken, resolution.refreshToken)
            }

            RefreshResolution.DeadOrSuperseded -> {
                RejectedTokenRefreshResult.DeadOrSuperseded
            }

            RefreshResolution.Transient -> {
                val latest = tokens.currentSnapshot()
                if (latest.generation != snapshot.generation) {
                    RejectedTokenRefreshResult.DeadOrSuperseded
                } else {
                    val fallback = latest.jwtToken?.takeIf { it.isNotEmpty() }
                    if (fallback != null) {
                        RejectedTokenRefreshResult.Transient(fallback)
                    } else {
                        RejectedTokenRefreshResult.DeadOrSuperseded
                    }
                }
            }
        }
    }

    private suspend fun refreshForSnapshot(
        expectedGeneration: Long,
        expectedRefreshToken: String,
        requestAccessToken: String?,
        refreshRequest: suspend (refreshToken: String) -> AuthResponse,
    ): RefreshResolution {
        val (flight, isOwner) =
            mutex.withLock {
                val latest = tokens.currentSnapshot()
                if (latest.generation != expectedGeneration) {
                    return RefreshResolution.DeadOrSuperseded
                }
                val latestRefresh = latest.refreshToken
                val latestJwt = latest.jwtToken
                if (latestRefresh != expectedRefreshToken ||
                    (requestAccessToken != null && !latestJwt.isNullOrEmpty() && latestJwt != requestAccessToken)
                ) {
                    return if (!latestJwt.isNullOrEmpty() && !latestRefresh.isNullOrEmpty()) {
                        RefreshResolution.Refreshed(latestJwt, latestRefresh)
                    } else {
                        RefreshResolution.DeadOrSuperseded
                    }
                }

                val existing = inFlight
                if (existing != null &&
                    existing.generation == expectedGeneration &&
                    existing.refreshToken == expectedRefreshToken &&
                    !existing.deferred.isCompleted
                ) {
                    existing to false
                } else {
                    val created =
                        InFlightRefresh(
                            generation = expectedGeneration,
                            refreshToken = expectedRefreshToken,
                            deferred = CompletableDeferred(),
                        )
                    inFlight = created
                    created to true
                }
            }

        if (isOwner) {
            // The refresh request belongs to the single-flight operation, not
            // to whichever caller happened to start it. Running it on an
            // independent job keeps a cancelled caller from aborting peers
            // and, critically, lets a server-side refresh-token rotation
            // finish so the rotated token is persisted.
            val dispatcher = currentCoroutineContext()[ContinuationInterceptor] ?: Dispatchers.Default
            CoroutineScope(SupervisorJob() + dispatcher).launch {
                try {
                    val outcome = performRefreshRequest(expectedRefreshToken, refreshRequest)
                    val resolution =
                        withContext(NonCancellable) {
                            when (outcome) {
                                is Outcome.Success -> {
                                    val newAccess = outcome.response.accessToken
                                    val newRefresh = outcome.response.refreshToken ?: expectedRefreshToken
                                    val updated =
                                        tokens.updateTokenIfCurrent(
                                            expectedGeneration = expectedGeneration,
                                            expectedRefreshToken = expectedRefreshToken,
                                            token =
                                                AuthToken(
                                                    jwtToken = newAccess,
                                                    refreshToken = newRefresh,
                                                    expiryTimestamp = jwtExpiryEpochMs(newAccess),
                                                ),
                                        )
                                    if (updated) {
                                        RefreshResolution.Refreshed(newAccess, newRefresh)
                                    } else {
                                        RefreshResolution.DeadOrSuperseded
                                    }
                                }

                                Outcome.Dead -> {
                                    tokens.clearIfCurrent(
                                        expectedGeneration = expectedGeneration,
                                        expectedRefreshToken = expectedRefreshToken,
                                    )
                                    RefreshResolution.DeadOrSuperseded
                                }

                                Outcome.Transient -> {
                                    RefreshResolution.Transient
                                }
                            }
                        }
                    flight.deferred.complete(resolution)
                } catch (t: Throwable) {
                    flight.deferred.completeExceptionally(t)
                } finally {
                    withContext(NonCancellable) {
                        mutex.withLock {
                            if (inFlight === flight) {
                                inFlight = null
                            }
                        }
                    }
                }
            }
        }

        return flight.deferred.await()
    }

    private suspend fun performRefreshRequest(
        refreshToken: String,
        refreshRequest: suspend (refreshToken: String) -> AuthResponse,
    ): Outcome =
        try {
            val response = refreshRequest(refreshToken)
            Outcome.Success(response)
        } catch (e: RefreshUnauthorizedException) {
            Outcome.Dead
        } catch (e: ClientRequestException) {
            // 401 = invalid/consumed refresh token, 403 = banned account: neither is retryable.
            if (e.response.status == HttpStatusCode.Unauthorized || e.response.status == HttpStatusCode.Forbidden) {
                Outcome.Dead
            } else {
                Outcome.Transient
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Transient
        }
}

/** Platform-neutral carrier for the bearer plugin's refreshed token pair. */
data class BearerTokensResult(
    val accessToken: String,
    val refreshToken: String,
)

/** Result of [TokenRefresher.rotateRejectedTokenWith], preserving transient retryability. */
sealed interface RejectedTokenRefreshResult {
    data class Refreshed(
        val accessToken: String,
        val refreshToken: String,
    ) : RejectedTokenRefreshResult

    /** Refresh failed transiently; [accessToken] is the still-stored token to retry with. */
    data class Transient(
        val accessToken: String,
    ) : RejectedTokenRefreshResult

    /** Session was cleared, superseded or has no refresh token: retrying cannot recover it. */
    data object DeadOrSuperseded : RejectedTokenRefreshResult
}
