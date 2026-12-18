package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil3.compose.AsyncImagePainter
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.chat.ui.rememberCachedChatImageRequest
import com.github.woodsmarshes.chat.feature.chat.ui.rememberChatMediaSource

/**
 * Full-screen pinch-zoom image viewer shown when a chat image bubble is tapped.
 * Rendered as a sibling after the chat [androidx.compose.material3.Scaffold] so
 * it covers the whole window, including the top bar.
 */
@Composable
fun ImageViewerOverlay(
    content: ImageContent,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val media = rememberChatMediaSource(content.url, loadImmediately = false)
    var revision by remember(media) { mutableIntStateOf(0) }
    val image = rememberCachedChatImageRequest(media, revision)
    var imageState by remember(image) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = onDismiss,
    )

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black),
    ) {
        CoilZoomAsyncImage(
            model = image,
            onState = { imageState = it },
            contentDescription = content.fileName,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )

        when (imageState) {
            is AsyncImagePainter.State.Success -> {}

            is AsyncImagePainter.State.Error -> {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    val unavailable = media.result == MediaTicketResult.Unavailable
                    Text(if (unavailable) strings.chatMediaUnavailable else strings.imageLoadFailed, color = Color.White)
                    if (!unavailable) {
                        TextButton(onClick = { revision++ }) {
                            Text(strings.retry, color = Color.White)
                        }
                    }
                }
            }

            else -> {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }

        IconButton(
            onClick = onDismiss,
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = strings.backCd,
                tint = Color.White,
            )
        }
    }
}
