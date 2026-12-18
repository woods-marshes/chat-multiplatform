package com.github.woodsmarshes.chat

import com.github.woodsmarshes.chat.base.ServerConfig
import com.github.woodsmarshes.chat.service.DiscoveredOidcProvider
import com.github.woodsmarshes.chat.service.OidcService
import com.github.woodsmarshes.chat.service.loadOidcProviders
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import org.koin.ktor.ext.getKoin
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration

fun main(args: Array<String>) =
    io.ktor.server.netty.EngineMain
        .main(args)

fun Application.module() {
    val oidcConfig = loadOidcProviders(environment.config)
    configureFrameworks()
    configureSerialization()
    configureSockets()
    configureSecurity()
    configureObservability()
    configureHTTP()
    val oidc =
        oidcConfig?.let { (origin, providers) ->
            val koin = getKoin()
            val http =
                HttpClient
                    .newBuilder()
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .connectTimeout(Duration.ofSeconds(5))
                    .build()
            OidcService(
                origin,
                providers.map {
                    DiscoveredOidcProvider(it, http)
                },
                koin.get<ServerConfig>().tokenConfig.secret,
                koin.get(),
                koin.get(),
                koin.get(),
                http,
            )
        }
    if (oidc != null) monitor.subscribe(ApplicationStopped) { oidc.close() }
    configureRouting(oidc)
}

internal fun publicOriginHost(raw: String): Pair<String, String>? {
    val origin = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
    val scheme = origin.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (origin.host.isNullOrBlank() || origin.userInfo != null) return null
    if (origin.path.orEmpty() !in setOf("", "/") || origin.query != null || origin.fragment != null) return null
    return origin.host to scheme
}
