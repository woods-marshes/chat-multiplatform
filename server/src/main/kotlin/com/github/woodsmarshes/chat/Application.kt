package com.github.woodsmarshes.chat

import com.github.woodsmarshes.chat.base.ServerConfig
import com.github.woodsmarshes.chat.service.DiscoveredOidcProvider
import com.github.woodsmarshes.chat.service.OidcService
import com.github.woodsmarshes.chat.service.loadOidcProviders
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.plugins.cors.routing.CORS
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
    val isDev = environment.config.propertyOrNull("ktor.development")?.getString() == "true"
    val allowedPublicOrigin =
        if (isDev) {
            null
        } else {
            environment.config
                .propertyOrNull("article.publicOrigin")
                ?.getString()
                ?.let(::publicOriginHost)
        }
    install(CORS) {
        if (isDev) {
            anyHost()
        } else {
            allowHost("localhost")
            // The SPA shares this origin, but browsers still send Origin on same-origin non-GET requests.
            allowedPublicOrigin?.let { (host, scheme) -> allowHost(host, schemes = listOf(scheme)) }
        }
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Delete)
    }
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
