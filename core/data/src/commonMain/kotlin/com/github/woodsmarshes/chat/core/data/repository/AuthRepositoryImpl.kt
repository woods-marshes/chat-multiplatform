package com.github.woodsmarshes.chat.core.data.repository

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.coroutineBinding
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.datastore.UserSettingDataSource
import com.github.woodsmarshes.chat.core.model.AuthSessionSnapshot
import com.github.woodsmarshes.chat.core.model.AuthToken
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.error.AuthError
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import com.github.woodsmarshes.chat.core.network.api.rest.OidcHandoff
import com.github.woodsmarshes.chat.core.network.api.rest.OidcRedeemException
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.RejectedTokenRefreshResult
import com.github.woodsmarshes.chat.core.network.ktor.TokenRefresher
import com.github.woodsmarshes.chat.core.network.ktor.bindApi
import com.github.woodsmarshes.chat.core.network.ktor.jwtExpiryEpochMs
import com.github.woodsmarshes.chat.core.network.ktor.parseServerAddress
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class AuthRepositoryImpl(
    private val authTokenDataSource: AuthTokenDataSource,
    private val userSettingDataSource: UserSettingDataSource,
    private val authApi: AuthApi,
    private val tokenRefresher: TokenRefresher,
) : AuthRepository {
    private val log = KotlinLogging.logger {}

    override val jwtToken: Flow<String?> = authTokenDataSource.jwtToken

    override fun observeAuthSession(): Flow<AuthSessionSnapshot> = authTokenDataSource.sessionSnapshot

    override suspend fun refreshedAccessToken(rejectedAccessToken: String?): String? {
        val snapshot = authTokenDataSource.currentSnapshot()
        val currentToken = snapshot.jwtToken
        if (rejectedAccessToken != null &&
            !currentToken.isNullOrEmpty() &&
            currentToken != rejectedAccessToken
        ) {
            // Another refresh or login already replaced the rejected token. Returning the stored
            // token avoids rotating a second time (and avoids refreshing a new account against
            // the previous endpoint).
            return currentToken
        }
        val endpoint = snapshot.serverBaseUrl?.let { parseServerAddress(it).getOrNull() } ?: return null
        val refreshRequest: suspend (String) -> AuthResponse = { refreshToken ->
            authApi.refreshToken(refreshToken, endpoint)
        }
        if (rejectedAccessToken == null) return tokenRefresher.currentOrRefreshedWith(refreshRequest)

        val outcome =
            try {
                tokenRefresher.rotateRejectedTokenWith(
                    requestGeneration = snapshot.generation,
                    requestAccessToken = rejectedAccessToken,
                    refreshRequest = refreshRequest,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                RejectedTokenRefreshResult.Transient(
                    snapshot.jwtToken?.takeIf { it.isNotEmpty() } ?: return null,
                )
            }
        return when (outcome) {
            is RejectedTokenRefreshResult.Refreshed -> {
                outcome.accessToken
            }

            is RejectedTokenRefreshResult.Transient -> {
                outcome.accessToken
            }

            RejectedTokenRefreshResult.DeadOrSuperseded -> {
                // A live legacy token with no refresh token cannot recover from rejection. Clear it
                // so the UI can return to login instead of retrying the same rejected token forever.
                // (A rejected refresh already cleared and advanced the session inside TokenRefresher.)
                val latest = authTokenDataSource.currentSnapshot()
                if (latest.generation == snapshot.generation &&
                    latest.jwtToken == rejectedAccessToken &&
                    snapshot.refreshToken.isNullOrEmpty()
                ) {
                    authTokenDataSource.clearLoginSession()
                }
                null
            }
        }
    }

    /**
     * Pure mapping of the unified persisted [AuthSessionSnapshot]: logged in
     * means both a token and a usable cached user exist in the same snapshot.
     * Database opening and per-session user initialization are owned by
     * `SessionManager`, keeping authentication and resource lifecycle separate.
     */
    override fun observeIsLoggedIn(): Flow<Boolean> =
        authTokenDataSource.sessionSnapshot
            .map { it.isLoggedIn }
            .distinctUntilChanged()

    override suspend fun login(
        email: String,
        password: String,
        endpoint: NetworkConfig,
    ): Result<User, AuthError> = authenticate(endpoint) { authApi.login(email, password, endpoint) }

    override suspend fun register(
        username: String,
        email: String,
        password: String,
        endpoint: NetworkConfig,
    ): Result<User, AuthError> = authenticate(endpoint) { authApi.register(username, email, password, endpoint) }

    override suspend fun oidcProviders(endpoint: NetworkConfig) = authApi.oidcProviders(endpoint)

    override suspend fun startOidc(
        endpoint: NetworkConfig,
        providerId: String,
    ) = authApi.startOidc(endpoint, providerId)

    override suspend fun redeemOidc(
        handoff: OidcHandoff,
        completion: String,
    ): Result<User, AuthError> =
        try {
            val requestEpoch = authTokenDataSource.beginAuthRequest()
            val response = authApi.redeemOidc(handoff, completion)
            currentCoroutineContext().ensureActive()
            commitAuthResponse(requestEpoch, response, handoff.endpoint)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OidcRedeemException) {
            Err(if (e.expired) AuthError.OidcExpired else AuthError.OidcRejected)
        } catch (_: Exception) {
            Err(AuthError.Unknown())
        }

    private suspend fun authenticate(
        endpoint: NetworkConfig,
        request: suspend () -> AuthResponse,
    ): Result<User, AuthError> =
        try {
            coroutineBinding {
                val requestEpoch = authTokenDataSource.beginAuthRequest()
                val response = bindApi(AuthError::Unknown) { request() }
                currentCoroutineContext().ensureActive()
                commitAuthResponse(requestEpoch, response, endpoint).bind()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn { "[Auth] failed to persist the local session: ${e::class.simpleName}" }
            Err(AuthError.Unknown())
        }

    /**
     * Commits [resp] to persisted credential and user settings only if
     * [requestEpoch] has not been invalidated by an intervening [logout] or
     * newer login/register request while the network call was in flight.
     * Does NOT open or write the per-user SQLite database here: `SessionManager`
     * opens the database and seeds the authenticated user only after any
     * previous session's workers have stopped.
     */
    private suspend fun commitAuthResponse(
        requestEpoch: Long,
        resp: AuthResponse,
        endpoint: NetworkConfig,
    ): Result<User, AuthError> {
        val committed =
            authTokenDataSource.withCredentialLock {
                currentCoroutineContext().ensureActive()
                if (!authTokenDataSource.isAuthRequestValidLocked(requestEpoch)) {
                    return@withCredentialLock false
                }
                currentCoroutineContext().ensureActive()
                withContext(NonCancellable) {
                    val committedGen =
                        authTokenDataSource.commitSessionLocked(
                            requestEpoch = requestEpoch,
                            user = resp.user,
                            serverBaseUrl = endpoint.baseUrl,
                            token =
                                AuthToken(
                                    jwtToken = resp.accessToken,
                                    // The rotating refresh token; drives /v1/auth/refresh and the
                                    // server-side logout revocation.
                                    refreshToken = resp.refreshToken,
                                    // Decoded from the JWT payload; drives the client's
                                    // proactive refresh margin.
                                    expiryTimestamp = jwtExpiryEpochMs(resp.accessToken),
                                ),
                        )
                    committedGen != null
                }
            }
        if (!committed) {
            val staleRefresh = resp.refreshToken
            if (!staleRefresh.isNullOrEmpty()) {
                runCatching { authApi.logout(staleRefresh, endpoint) }
                    .onFailure { log.warn(it) { "[Auth] failed to revoke superseded auth session" } }
            }
            return Err(AuthError.Unknown("Authentication request was superseded or cancelled by logout"))
        }
        return Ok(resp.user)
    }

    /**
     * Captures the current refresh token, invalidates any in-flight login or
     * refresh requests, and clears local credentials atomically before
     * performing best-effort server-side revocation of the captured refresh
     * token. Because local state is cleared and generation is advanced before
     * the network call, a new login completing while server revocation is in
     * flight is never overwritten or cleared.
     */
    override suspend fun logout() {
        val captured =
            withContext(NonCancellable) {
                authTokenDataSource.withCredentialLock {
                    authTokenDataSource.invalidateAndClearLocked()
                }
            }
        val endpoint = captured.serverBaseUrl?.let { parseServerAddress(it).getOrNull() }
        val refresh = captured.refreshToken
        if (endpoint != null && !refresh.isNullOrEmpty()) {
            runCatching { authApi.logout(refresh, endpoint) }
                .onFailure { log.warn(it) { "[Auth] server-side session revocation failed" } }
        }
    }

    override suspend fun tryAutoLogin(): Result<User, AuthError> {
        val snapshot = authTokenDataSource.currentSnapshot()
        val endpoint = snapshot.serverBaseUrl?.let { parseServerAddress(it).getOrNull() }
        if (endpoint == null || snapshot.jwtToken.isNullOrEmpty()) {
            return Err(AuthError.InvalidCredentials)
        }
        val cachedUser = userSettingDataSource.user.first()
        if (cachedUser != null) {
            return Ok(cachedUser)
        }
        // No cached user: refresh the token and persist the response only if
        // the captured credential generation is still current. Database
        // opening and user initialization are handled by SessionManager.
        return try {
            val refresh = snapshot.refreshToken ?: return Err(AuthError.InvalidCredentials)
            val resp = authApi.refreshToken(refresh, endpoint)
            val updated =
                authTokenDataSource.commitRefreshedSessionIfCurrent(
                    expectedGeneration = snapshot.generation,
                    expectedRefreshToken = snapshot.refreshToken,
                    user = resp.user,
                    token =
                        AuthToken(
                            jwtToken = resp.accessToken,
                            refreshToken = resp.refreshToken ?: snapshot.refreshToken,
                            expiryTimestamp = jwtExpiryEpochMs(resp.accessToken),
                        ),
                )
            if (!updated) {
                return Err(AuthError.InvalidCredentials)
            }
            Ok(resp.user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Err(AuthError.Unknown(e.message))
        }
    }
}
