package com.github.woodsmarshes.chat.core.network.ktor

import io.ktor.client.engine.config
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

// CIO engine still not support TLS 1.3
actual fun httpEngine(): io.ktor.client.engine.HttpClientEngineFactory<*> =
    OkHttp.config {
        duplexStreamingEnabled = true
        config {
            followRedirects(false)
            protocols(listOf(Protocol.HTTP_3, Protocol.QUIC, Protocol.HTTP_2, Protocol.HTTP_1_1))
            // Ktor's WebSockets pingIntervalMillis is not applied by the OkHttp engine. Configure
            // the transport-level ping here so half-open sockets are detected after sleep/idle.
            pingInterval(20, TimeUnit.SECONDS)
        }
    }
