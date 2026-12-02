package com.github.woodsmarshes.chat.core.data.repository

import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.model.AuthSessionSnapshot
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.error.AuthError
import com.github.woodsmarshes.chat.core.network.api.rest.OidcHandoff
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val jwtToken: Flow<String?>

    fun observeIsLoggedIn(): Flow<Boolean>

    /**
     * Unified snapshot of persisted credential generation, user, and token
     * state mapped from a single Preferences emission when backed by
     * [AuthRepositoryImpl].
     */
    fun observeAuthSession(): Flow<AuthSessionSnapshot>? = null

    suspend fun login(
        email: String,
        password: String,
        endpoint: NetworkConfig,
    ): Result<User, AuthError>

    suspend fun register(
        username: String,
        email: String,
        password: String,
        endpoint: NetworkConfig,
    ): Result<User, AuthError>

    suspend fun oidcProviders(endpoint: NetworkConfig): List<OidcProviderInfo> = emptyList()

    suspend fun startOidc(
        endpoint: NetworkConfig,
        providerId: String,
    ): OidcHandoff = error("OIDC unavailable")

    suspend fun redeemOidc(
        handoff: OidcHandoff,
        completion: String,
    ): Result<User, AuthError> = error("OIDC unavailable")

    suspend fun logout()

    suspend fun tryAutoLogin(): Result<User, AuthError>
}
