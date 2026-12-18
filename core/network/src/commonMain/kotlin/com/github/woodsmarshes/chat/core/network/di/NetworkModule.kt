package com.github.woodsmarshes.chat.core.network.di

import com.github.woodsmarshes.chat.core.common.di.PlatformContext
import com.github.woodsmarshes.chat.core.network.api.rest.AdminApi
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleAnnotationApi
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleApi
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleSpaceApi
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import com.github.woodsmarshes.chat.core.network.api.rest.ContactApi
import com.github.woodsmarshes.chat.core.network.api.rest.ConversationApi
import com.github.woodsmarshes.chat.core.network.api.rest.FileApi
import com.github.woodsmarshes.chat.core.network.api.rest.UserApi
import com.github.woodsmarshes.chat.core.network.api.websocket.RealtimeApi
import com.github.woodsmarshes.chat.core.network.ktor.HttpEventBus
import com.github.woodsmarshes.chat.core.network.ktor.HttpEventBusImpl
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.ServerEndpointProvider
import com.github.woodsmarshes.chat.core.network.ktor.TokenRefresher
import com.github.woodsmarshes.chat.core.network.ktor.createHttpClient
import com.github.woodsmarshes.chat.core.network.ktor.httpEngine
import com.github.woodsmarshes.chat.core.network.ktor.loadNetworkConfig
import io.ktor.client.HttpClient
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val networkConfig =
    module {
        single<NetworkConfig> { loadNetworkConfig() }
    }

val networkModule =
    module {
        singleOf(::HttpEventBusImpl) bind HttpEventBus::class
        singleOf(::ServerEndpointProvider)
        singleOf(::TokenRefresher)
        single<HttpClient> {
            createHttpClient(
                httpClientEngine = httpEngine().create(),
                serverEndpointProvider = get(),
                authTokenDataSource = get(),
                tokenRefresher = get(),
                httpEventBus = get(),
            )
        }
        single {
            val platformContext = get<PlatformContext>()
            AuthApi(
                client = get(),
                deviceIdentityProvider = { platformDeviceIdentity(platformContext) },
            )
        }
        singleOf(::AdminApi)
        singleOf(::ContactApi)
        singleOf(::ConversationApi)
        singleOf(::UserApi)
        singleOf(::FileApi)
        singleOf(::ArticleApi)
        singleOf(::ArticleAnnotationApi)
        singleOf(::ArticleSpaceApi)
        singleOf(::RealtimeApi)
    }
