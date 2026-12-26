package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import com.github.woodsmarshes.chat.core.model.VideoContent

@Composable
internal actual fun VideoPlayerHost(
    content: VideoContent,
    onDismiss: () -> Unit,
) {
    MediaViewerWindow(
        title = content.fileName,
        initialSize = videoPlayerWindowSize(content),
        onDismiss = onDismiss,
    ) {
        VideoPlayerOverlay(content = content, onDismiss = onDismiss)
    }
}

internal fun videoPlayerWindowSize(content: VideoContent): DpSize = mediaViewerWindowSize(content.width, content.height, 16f / 9f)
