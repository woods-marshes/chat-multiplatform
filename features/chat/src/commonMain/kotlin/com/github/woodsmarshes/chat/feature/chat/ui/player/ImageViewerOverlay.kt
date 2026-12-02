package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.network.api.rest.MediaTicketResult
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.chat.ui.rememberChatImageRequest
import com.github.woodsmarshes.chat.feature.chat.ui.rememberChatMediaSource
import kotlinx.coroutines.launch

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
    val media = rememberChatMediaSource(content.url)
    var revision by remember(media) { mutableIntStateOf(0) }
    val image = rememberChatImageRequest(media, revision)
    var imageFailed by remember(image) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
        if (image != null && !media.isLoading) {
            CoilZoomAsyncImage(
                model = image,
                onError = { imageFailed = true },
                contentDescription = content.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }

        if (media.isLoading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        } else if (imageFailed || image == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                val unavailable = media.result == MediaTicketResult.Unavailable
                Text(if (unavailable) strings.chatMediaUnavailable else strings.imageLoadFailed, color = Color.White)
                if (!unavailable) {
                    TextButton(onClick = {
                        scope.launch {
                            if (media.isLoading) return@launch
                            media.refresh()
                            revision++
                        }
                    }) {
                        Text(strings.retry, color = Color.White)
                    }
                }
            }
        }

        IconButton(
            onClick = onDismiss,
            modifier =
                Modifier
                    .align(Alignment.TopStart)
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
