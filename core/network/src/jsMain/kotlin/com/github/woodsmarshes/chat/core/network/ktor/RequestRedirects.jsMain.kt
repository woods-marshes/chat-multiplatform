package com.github.woodsmarshes.chat.core.network.ktor

import io.ktor.client.fetchOptions
import io.ktor.client.request.HttpRequestBuilder

internal actual fun HttpRequestBuilder.disableEngineRedirects() {
    fetchOptions { redirect = "error".unsafeCast<org.w3c.fetch.RequestRedirect>() }
}
