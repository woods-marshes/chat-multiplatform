package com.github.woodsmarshes.chat.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.github.woodsmarshes.chat.core.network.api.rest.MediaPlaybackSource
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.ui.components.avatar.LocalServerBaseUrl
import com.github.woodsmarshes.chat.core.ui.components.avatar.resolveMediaUrl

internal val LocalPrivateMediaUrl =
    staticCompositionLocalOf<suspend (String, Long?) -> MediaTicketResult> {
        { _, _ -> MediaTicketResult.Unavailable }
    }

internal class ChatMediaSource(
    val isPrivate: Boolean,
    private val resolve: suspend (Long?) -> MediaTicketResult,
    loadImmediately: Boolean,
) {
    var result by mutableStateOf<MediaTicketResult?>(null)
        private set
    var isLoading by mutableStateOf(loadImmediately)
        private set
    private var generation: Long? = null

    suspend fun refresh(): MediaPlaybackSource? {
        isLoading = true
        try {
            result = resolve(generation)
            return (result as? MediaTicketResult.Ready)?.source?.also { generation = it.generation }
        } finally {
            isLoading = false
        }
    }
}

@Composable
internal fun rememberChatMediaSource(
    path: String?,
    loadImmediately: Boolean = true,
): ChatMediaSource {
    val resolve = LocalPrivateMediaUrl.current
    val baseUrl = LocalServerBaseUrl.current
    val media =
        remember(path, resolve, baseUrl, loadImmediately) {
            val isPrivate = path?.startsWith("/v1/files/content/") == true
            ChatMediaSource(isPrivate, { generation ->
                when {
                    path == null -> {
                        MediaTicketResult.Unavailable
                    }

                    isPrivate -> {
                        resolve(path, generation)
                    }

                    else -> {
                        resolveMediaUrl(path, baseUrl)?.let { MediaTicketResult.Ready(MediaPlaybackSource(it)) }
                            ?: MediaTicketResult.Unavailable
                    }
                }
            }, loadImmediately)
        }
    if (loadImmediately) LaunchedEffect(media) { media.refresh() }
    return media
}

@Composable
internal fun rememberChatImageRequest(
    media: ChatMediaSource,
    revision: Int = 0,
): ImageRequest? {
    val source = (media.result as? MediaTicketResult.Ready)?.source ?: return null
    val context = LocalPlatformContext.current
    return remember(context, source, revision) {
        ImageRequest
            .Builder(context)
            .data(source.url)
            .apply {
                if (media.isPrivate) {
                    memoryCachePolicy(CachePolicy.DISABLED)
                    diskCachePolicy(CachePolicy.DISABLED)
                }
            }.build()
    }
}
