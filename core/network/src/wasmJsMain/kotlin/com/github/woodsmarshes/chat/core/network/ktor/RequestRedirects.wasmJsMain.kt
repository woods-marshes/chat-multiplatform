package com.github.woodsmarshes.chat.core.network.ktor

import io.ktor.client.fetchOptions
import io.ktor.client.request.HttpRequestBuilder
import kotlin.js.toJsString

internal actual fun HttpRequestBuilder.disableEngineRedirects() {
    fetchOptions { redirect = "error".toJsString() }
}
