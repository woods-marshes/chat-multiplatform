package com.github.woodsmarshes.chat.core.network.ktor

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.CoroutineBindingScope
import com.github.michaelbull.result.coroutines.runSuspendCatching
import com.github.michaelbull.result.getOrThrow
import com.github.michaelbull.result.onErr
import com.github.woodsmarshes.chat.core.common.utils.debug
import com.github.woodsmarshes.chat.core.common.utils.error
import com.github.woodsmarshes.chat.core.common.utils.verbose
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectProtobuf
import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.datastore.AuthTokenSnapshot
import com.github.woodsmarshes.chat.core.model.error.DomainError
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.AuthCircuitBreaker
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.observer.ResponseObserver
import io.ktor.client.plugins.resources.Resources
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.content.OutgoingContent
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import io.ktor.serialization.kotlinx.protobuf.protobuf
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

private val RequestAuthSnapshotKey = AttributeKey<AuthTokenSnapshot>("RequestAuthSnapshot")

private val ExpectedCredentialGenerationKey = AttributeKey<Long>("ExpectedCredentialGeneration")

internal fun HttpRequestBuilder.requireCredentialGeneration(generation: Long) {
    attributes.put(ExpectedCredentialGenerationKey, generation)
}

private val RequestEndpointKey = AttributeKey<NetworkConfig>("RequestEndpoint")

private fun URLBuilder.setEndpoint(endpoint: NetworkConfig) {
    host = endpoint.hostForUrl
    port = endpoint.port
    protocol = endpoint.protocol
}

internal fun HttpRequestBuilder.bindEndpoint(
    endpoint: NetworkConfig,
    websocket: Boolean = false,
) {
    attributes.put(AuthCircuitBreaker, Unit)
    attributes.put(RequestEndpointKey, endpoint)
    url.setEndpoint(endpoint)
    if (websocket) url.protocol = if (endpoint.useTls) URLProtocol.WSS else URLProtocol.WS
}

private fun URLBuilder.matchesEndpoint(
    endpoint: NetworkConfig,
    websocket: Boolean = false,
): Boolean {
    val expectedProtocol =
        if (websocket) {
            if (endpoint.useTls) URLProtocol.WSS else URLProtocol.WS
        } else {
            endpoint.protocol
        }
    return protocol == expectedProtocol && host.equals(endpoint.hostForUrl, ignoreCase = true) && build().port == endpoint.port
}

internal fun interface RequestAuthBoundHook {
    suspend fun onBound()
}

/**
 * Optional test hook invoked immediately after a request binds its
 * [AuthTokenSnapshot] in `RequestAuthBindingPlugin` and before the `Auth`
 * plugin or send guard selects its `Authorization` header.
 */
internal val OnRequestAuthBoundHookKey = AttributeKey<RequestAuthBoundHook>("OnRequestAuthBoundHook")

/**
 * Thrown before a request is transmitted when the active credential
 * generation changed after the request bound its session identity, so a
 * request created for one session is never sent with another session's
 * `Authorization` header.
 */
class StaleRequestGenerationException(
    val requestGeneration: Long,
    val currentGeneration: Long,
) : IllegalStateException(
        "Request bound to credential generation $requestGeneration cannot be sent under generation $currentGeneration",
    )

expect fun httpEngine(): HttpClientEngineFactory<*>

internal expect fun HttpRequestBuilder.disableEngineRedirects()

fun createHttpClient(
    httpClientEngine: HttpClientEngine,
    serverEndpointProvider: ServerEndpointProvider,
    authTokenDataSource: AuthTokenDataSource,
    tokenRefresher: TokenRefresher,
    httpEventBus: HttpEventBus,
    requestTimeoutMillis: Long = 10_000,
) = HttpClient(httpClientEngine) {
    val log = KotlinLogging.logger {}

    install(HttpTimeout) {
        this.requestTimeoutMillis = requestTimeoutMillis
        connectTimeoutMillis = 5000
        socketTimeoutMillis = 15000
    }

    install(ContentNegotiation) {
        json(ProjectJson)
        protobuf(ProjectProtobuf)
    }

    install(Logging) {
        logger =
            object : Logger {
                override fun log(message: String) {
                    log.verbose(tag = "Logger Ktor =>", message = message)
                }
            }
        level = LogLevel.INFO
        sanitizeHeader { header -> header == HttpHeaders.Authorization }
    }

    install(ResponseObserver) {
        onResponse { response ->
            log.debug(tag = "HTTP status:", message = "${response.status.value}")
        }
    }

    install(Resources)

    install(UserAgent) {
        agent = "Ktor client"
    }

    install(WebSockets) {
        contentConverter = KotlinxWebsocketSerializationConverter(ProjectProtobuf)
        pingIntervalMillis = 30_000
    }

    install(
        createClientPlugin("RequestAuthBindingPlugin") {
            onRequest { request, content ->
                // Only DTO bodies use the protobuf content negotiation. Bodyless
                // requests (GET/WS) and OutgoingContent payloads (multipart)
                // carry no default Content-Type of their own.
                if (content !is OutgoingContent && !request.headers.contains(HttpHeaders.ContentType)) {
                    request.headers.append(HttpHeaders.ContentType, ContentType.Application.ProtoBuf.toString())
                }
                if (request.attributes.contains(RequestEndpointKey)) request.disableEngineRedirects()
                if (!request.attributes.contains(AuthCircuitBreaker) &&
                    !request.attributes.contains(RequestAuthSnapshotKey)
                ) {
                    val snapshot = authTokenDataSource.currentSnapshot()
                    request.attributes.getOrNull(ExpectedCredentialGenerationKey)?.let { generation ->
                        if (snapshot.generation != generation) throw StaleRequestGenerationException(generation, snapshot.generation)
                        check(!snapshot.jwtToken.isNullOrBlank() && snapshot.serverBaseUrl != null) { "An active session is required" }
                    }
                    request.attributes.put(RequestAuthSnapshotKey, snapshot)
                    if (request.url.host.isEmpty()) {
                        val endpoint = snapshot.serverBaseUrl?.let { parseServerAddress(it).getOrThrow() }
                        request.url.setEndpoint(endpoint ?: serverEndpointProvider.current)
                    }
                    request.attributes.getOrNull(OnRequestAuthBoundHookKey)?.onBound()
                }
            }
        },
    )

    install(Auth) {
        bearer {
            cacheTokens = false
            sendWithoutRequest { request ->
                !request.attributes.contains(AuthCircuitBreaker)
            }
            // The send guard supplies the token only after matching the URL to its session.
            loadTokens { null }
            // refreshTokens: on a 401 the bearer plugin re-runs the request
            // with whatever this returns; a null result (credentials dead or
            // request belonged to an older session generation) lets the
            // request fail without refreshing or replaying as a new account.
            // The request's generation is strictly its bound snapshot's
            // generation — never re-derived from the token string.
            refreshTokens {
                val boundSnapshot =
                    response.call.request.attributes
                        .getOrNull(RequestAuthSnapshotKey)
                        ?: return@refreshTokens null
                val endpoint = boundSnapshot.serverBaseUrl?.let { parseServerAddress(it).getOrThrow() }
                val failedUrl = response.call.request.url
                if (endpoint == null || failedUrl.protocol != endpoint.protocol || failedUrl.port != endpoint.port ||
                    !failedUrl.host.equals(endpoint.hostForUrl, ignoreCase = true)
                ) {
                    return@refreshTokens null
                }
                val sentAccessToken =
                    response.call.request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                tokenRefresher
                    .refreshAfter401(
                        client = client,
                        endpoint = endpoint,
                        requestGeneration = boundSnapshot.generation,
                        requestAccessToken = sentAccessToken ?: boundSnapshot.jwtToken,
                    )?.let {
                        io.ktor.client.plugins.auth.providers
                            .BearerTokens(it.accessToken, it.refreshToken)
                    }
            }
        }
    }

    // Installed after Auth so its Send hook runs inside Auth's Send hook,
    // right before the engine transmits both initial requests and 401 replays.
    // Ensures a request bound to session A is refused if the active credential
    // generation changed before transmission (instead of going out with
    // session B's Authorization header), while still allowing
    // same-generation token rotation.
    install(
        createClientPlugin("RequestAuthSendGuardPlugin") {
            on(Send) { request ->
                request.attributes.getOrNull(RequestEndpointKey)?.let { endpoint ->
                    val websocket = request.url.protocol == URLProtocol.WS || request.url.protocol == URLProtocol.WSS
                    check(request.url.matchesEndpoint(endpoint, websocket)) { "Request endpoint changed" }
                }
                val bound = request.attributes.getOrNull(RequestAuthSnapshotKey)
                if (bound != null) {
                    val latest = authTokenDataSource.currentSnapshot()
                    if (latest.generation != bound.generation) {
                        throw StaleRequestGenerationException(
                            requestGeneration = bound.generation,
                            currentGeneration = latest.generation,
                        )
                    }
                    val endpoint = bound.serverBaseUrl?.let { parseServerAddress(it).getOrThrow() }
                    val tokenToUse = latest.jwtToken
                    request.headers.remove(HttpHeaders.Authorization)
                    if (endpoint != null && request.url.matchesEndpoint(endpoint) && !tokenToUse.isNullOrEmpty()) {
                        request.headers.append(HttpHeaders.Authorization, "Bearer $tokenToUse")
                    }
                }
                proceed(request)
            }
        },
    )

    expectSuccess = true
    HttpResponseValidator {
        handleResponseExceptionWithRequest { exception, _ ->
            val exceptionResponse =
                (exception as? ResponseException)?.response
                    ?: return@handleResponseExceptionWithRequest
            val requestUrl = exceptionResponse.call.request.url
            val event: HttpErrorEvent =
                when (val statusCode = exceptionResponse.status) {
                    HttpStatusCode.Unauthorized -> {
                        log.error(tag = "HttpResponseValidator", message = "Unauthorized: $requestUrl")
                        HttpErrorEvent.Unauthorized(
                            requestUrl = requestUrl.toString(),
                        )
                    }

                    else -> {
                        val responseBody =
                            try {
                                exceptionResponse.bodyAsText()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                ""
                            }
                        HttpErrorEvent.GeneralHttpError(
                            statusCode = statusCode,
                            responseBody = responseBody,
                            requestUrl = requestUrl.toString(),
                        )
                    }
                }
            httpEventBus.sendError(event)
        }
    }
}

suspend inline fun <reified E : DomainError> Throwable.toDomainError(fallback: (String?) -> E): Result<Nothing, E> =
    if (this is ResponseException) {
        try {
            val errorBody = response.body<E>()
            Err(errorBody)
        } catch (e: Exception) {
            if (e is CancellationException) {
                currentCoroutineContext().ensureActive()
            }
            Err(fallback("Serialization Error: ${e.message}"))
        }
    } else {
        Err(fallback(this.message))
    }

val log = KotlinLogging.logger {}

suspend inline fun <T, reified E : DomainError> CoroutineBindingScope<E>.bindApi(
    noinline fallback: (String?) -> E,
    crossinline block: suspend () -> T,
): T =
    runSuspendCatching {
        block()
    }.onErr { throwable ->
        log.info { "[bindApi] => ${throwable.message}" }
        throwable.toDomainError(fallback).bind()
    }.getOrThrow { IllegalStateException("bindApi: unreachable error state") }
