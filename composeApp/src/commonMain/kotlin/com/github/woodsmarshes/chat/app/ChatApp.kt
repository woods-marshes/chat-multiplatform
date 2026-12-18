package com.github.woodsmarshes.chat.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.CacheStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.Options
import com.github.woodsmarshes.chat.app.session.SessionManager
import com.github.woodsmarshes.chat.core.datastore.UserSettingDataSource
import com.github.woodsmarshes.chat.core.model.DarkThemeConfig
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.network.ktor.ServerEndpointProvider
import com.github.woodsmarshes.chat.core.ui.components.avatar.LocalServerBaseUrl
import com.github.woodsmarshes.chat.core.ui.components.feedback.AppSnackbarState
import com.github.woodsmarshes.chat.core.ui.components.feedback.LocalSnackbarState
import com.github.woodsmarshes.chat.core.ui.components.feedback.rememberAppSnackbarState
import com.github.woodsmarshes.chat.core.ui.resources.ProvideLyricistStrings
import com.github.woodsmarshes.chat.core.ui.theme.AppTheme
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import io.ktor.client.HttpClient
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3AdaptiveApi::class, ExperimentalCoilApi::class)
@Composable
fun ChatApp(
    windowBackground: @Composable (Color) -> Unit = {},
    windowChrome: (@Composable () -> Unit)? = null,
) {
    val httpClient = koinInject<HttpClient>()
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components {
                // Reuse the app's Ktor client (engine, timeouts, endpoint handling) for images.
                add(
                    KtorNetworkFetcherFactory(
                        httpClient = { httpClient },
                        cacheStrategy = { SuccessOnlyImageCacheStrategy },
                    ),
                )
            }
            .build()
    }
    val sessionManager = koinInject<SessionManager>()
    val userSettingDataSource = koinInject<UserSettingDataSource>()
    val serverEndpointProvider = koinInject<ServerEndpointProvider>()

    val userPreference by userSettingDataSource.preference.collectAsStateWithLifecycle(null)
    val themeConfig =
        remember(userPreference) {
            ThemeConfig(
                themeBrand = userPreference?.themeBrand ?: ThemeBrand.MIUIX,
                darkThemeConfig = userPreference?.darkThemeConfig ?: DarkThemeConfig.FOLLOW_SYSTEM,
            )
        }

    // State-backed so a logged-out server switch recomposes media readers
    // (LocalServerBaseUrl is a compositionLocalOf, not static).
    val serverConfig by serverEndpointProvider.config.collectAsStateWithLifecycle()

    val snackbarState = rememberAppSnackbarState()
    ProvideLyricistStrings {
        CompositionLocalProvider(
            LocalSnackbarState provides snackbarState,
            LocalServerBaseUrl provides serverConfig.baseUrl,
        ) {
            AppTheme(themeConfig = themeConfig) {
                val windowColor =
                    if (isMiuixTheme()) MiuixTheme.colorScheme.surface else MaterialTheme.colorScheme.background
                windowBackground(windowColor)
                if (windowChrome == null) {
                    MainApp(sessionManager = sessionManager, snackbarState = snackbarState)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        windowChrome()
                        Box(Modifier.weight(1f)) {
                            MainApp(sessionManager = sessionManager, snackbarState = snackbarState)
                        }
                    }
                }
            }
        }
    }
}

// Failed image responses must not be cached; the chat media fetcher reads disk entries directly.
@OptIn(ExperimentalCoilApi::class)
private object SuccessOnlyImageCacheStrategy : CacheStrategy {
    override suspend fun read(
        cacheResponse: NetworkResponse,
        networkRequest: NetworkRequest,
        options: Options,
    ): CacheStrategy.ReadResult = CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options)

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult =
        if (networkResponse.code in 200..299 || networkResponse.code == 304) {
            CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
        } else {
            CacheStrategy.WriteResult.DISABLED
        }
}
