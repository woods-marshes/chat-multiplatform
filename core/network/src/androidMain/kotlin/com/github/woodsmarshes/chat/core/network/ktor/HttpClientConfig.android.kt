package com.github.woodsmarshes.chat.core.network.ktor

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.config
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

actual fun httpEngine(): HttpClientEngineFactory<*> =
    OkHttp.config {
        duplexStreamingEnabled = true
        config {
            followRedirects(false)
            // Plain-text test servers use HTTP/1.1; TLS production endpoints
            // negotiate HTTP/2 via ALPN through Nginx. Nginx also serves
            // HTTP/3, but OkHttp 5 has no native QUIC/HTTP_3 transport, so these
            // entries remain placeholders until a QUIC-capable transport is wired in.
            protocols(listOf(Protocol.HTTP_3, Protocol.QUIC, Protocol.HTTP_2, Protocol.HTTP_1_1))
            // Ktor's WebSockets pingIntervalMillis is not applied by the OkHttp engine.
            pingInterval(20, TimeUnit.SECONDS)
        }
    }
