package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

interface DeviceSessionsRepository {
    val activeGeneration: Flow<Long?>

    suspend fun list(generation: Long): AuthSessionListResponse

    suspend fun revoke(
        generation: Long,
        sessionId: Uuid,
    )

    suspend fun revokeOthers(generation: Long)
}

internal class DeviceSessionsRepositoryImpl(
    tokens: AuthTokenDataSource,
    private val api: AuthApi,
) : DeviceSessionsRepository {
    override val activeGeneration: Flow<Long?> =
        tokens.sessionSnapshot.map { it.generation.takeIf { _ -> it.isLoggedIn } }.distinctUntilChanged()

    override suspend fun list(generation: Long) = api.listSessions(generation)

    override suspend fun revoke(
        generation: Long,
        sessionId: Uuid,
    ) = api.revokeSession(generation, sessionId)

    override suspend fun revokeOthers(generation: Long) = api.revokeOtherSessions(generation)
}
