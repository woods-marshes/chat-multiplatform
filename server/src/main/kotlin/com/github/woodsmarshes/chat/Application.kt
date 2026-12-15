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
import java.net.http.HttpClient
import java.time.Duration

fun main(args: Array<String>) =
    io.ktor.server.netty.EngineMain
        .main(args)

fun Application.module() {
    val oidcConfig = loadOidcProviders(environment.config)
    configureFrameworks()
    configureSerialization()
    install(CORS) {
        val isDev =
            this@module
                .environment.config
                .propertyOrNull("ktor.development")
                ?.getString() == "true"
        if (isDev) {
            anyHost()
        } else {
            allowHost("localhost")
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
