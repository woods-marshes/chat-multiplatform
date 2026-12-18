package com.github.woodsmarshes.chat.core.contract.dto.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlin.time.Instant

@Serializable
data class OidcProviderInfo(
    @ProtoNumber(1) val id: String,
    @ProtoNumber(2) val label: String,
)

@Serializable
data class OidcProviders(
    @ProtoNumber(1) val providers: List<OidcProviderInfo>,
)

@Serializable
data class OidcStartRequest(
    @ProtoNumber(1) val challenge: String,
)

@Serializable
data class OidcStartResponse(
    @ProtoNumber(1) val attemptId: String,
    @ProtoNumber(2) val browserUrl: String,
    @ProtoNumber(3) val expiresAt: Instant? = null,
)

@Serializable
data class OidcRedeemRequest(
    @ProtoNumber(1) val attemptId: String,
    @ProtoNumber(2) val verifier: String,
    @ProtoNumber(3) val completion: String,
    @ProtoNumber(4) val deviceName: String? = null,
    @ProtoNumber(5) val deviceId: String? = null,
)

@Serializable
data class OidcRedeemResponse(
    @ProtoNumber(1) val status: String,
    @ProtoNumber(2) val session: AuthResponse? = null,
)
