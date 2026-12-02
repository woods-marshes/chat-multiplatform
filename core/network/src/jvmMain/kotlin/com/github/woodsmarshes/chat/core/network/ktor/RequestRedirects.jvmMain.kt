package com.github.woodsmarshes.chat.core.network.ktor

import io.ktor.client.request.HttpRequestBuilder

internal actual fun HttpRequestBuilder.disableEngineRedirects() = Unit
