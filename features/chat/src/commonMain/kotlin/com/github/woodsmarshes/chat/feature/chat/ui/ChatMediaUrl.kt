package com.github.woodsmarshes.chat.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader
import coil3.compose.LocalPlatformContext
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import com.github.woodsmarshes.chat.core.network.api.rest.MediaPlaybackSource
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.ui.components.avatar.LocalServerBaseUrl
import com.github.woodsmarshes.chat.core.ui.components.avatar.resolveMediaUrl

internal val LocalPrivateMediaUrl =
    staticCompositionLocalOf<suspend (String, Long?) -> MediaTicketResult> {
        { _, _ -> MediaTicketResult.Unavailable }
    }

@Stable
internal class ChatMediaSource(
    val isPrivate: Boolean,
    val cacheKey: String?,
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

    suspend fun resolveForImage(): MediaPlaybackSource? {
        val outcome = resolve(generation)
        result = outcome
        return (outcome as? MediaTicketResult.Ready)?.source?.also { generation = it.generation }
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
            val cacheKey = path?.let { "chat-media:${baseUrl.trimEnd('/')}|$it" }
            ChatMediaSource(isPrivate, cacheKey, { generation ->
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

@Immutable
internal class ChatMediaImage(
    val media: ChatMediaSource,
)

internal object ChatMediaImageFetcherFactory : Fetcher.Factory<ChatMediaImage> {
    override fun create(
        data: ChatMediaImage,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher = ChatMediaFetcher(data.media, options, imageLoader)
}

// Serves memory/disk cache hits without resolving a fresh ticket, and only resolves a ticket
// on a cache miss. This keeps cached chat images instant while tickets stay short-lived.
private class ChatMediaFetcher(
    private val media: ChatMediaSource,
    private val options: Options,
    private val imageLoader: ImageLoader,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val cacheKey = options.diskCacheKey
        val cache = imageLoader.diskCache
        val snapshot =
            if (cache != null && cacheKey != null && options.diskCachePolicy.readEnabled) {
                cache.openSnapshot(cacheKey)
            } else {
                null
            }
        if (cache != null && cacheKey != null && snapshot != null) {
            return SourceFetchResult(
                source =
                    ImageSource(
                        file = snapshot.data,
                        fileSystem = cache.fileSystem,
                        diskCacheKey = cacheKey,
                        closeable = snapshot,
                    ),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }
        val source = media.resolveForImage() ?: throw IllegalStateException("Chat media is unavailable")
        val networkRequest =
            ImageRequest
                .Builder(options.context)
                .data(source.url)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .apply { if (cacheKey != null) diskCacheKey(cacheKey) }
                .build()
        return when (val result = imageLoader.execute(networkRequest)) {
            is SuccessResult -> {
                ImageFetchResult(
                    image = result.image,
                    isSampled = result.isSampled,
                    dataSource = result.dataSource,
                )
            }

            is ErrorResult -> {
                throw result.throwable
            }
        }
    }
}

@Composable
internal fun rememberCachedChatImageRequest(
    media: ChatMediaSource,
    revision: Int = 0,
): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(context, media, revision) {
        ImageRequest
            .Builder(context)
            .data(ChatMediaImage(media))
            .apply {
                media.cacheKey?.let { key ->
                    memoryCacheKey(key)
                    diskCacheKey(key)
                }
            }.fetcherFactory(ChatMediaImageFetcherFactory)
            .build()
    }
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
                // Private ticket URLs change on every renewal; key caches by the stable media path instead.
                media.cacheKey?.let { key ->
                    memoryCacheKey(key)
                    diskCacheKey(key)
                }
            }.build()
    }
}
