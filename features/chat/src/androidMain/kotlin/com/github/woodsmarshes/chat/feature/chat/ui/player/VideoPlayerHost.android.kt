package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.runtime.Composable
import com.github.woodsmarshes.chat.core.model.VideoContent

@Composable
internal actual fun VideoPlayerHost(
    content: VideoContent,
    onDismiss: () -> Unit,
) {
    VideoPlayerOverlay(content = content, onDismiss = onDismiss)
}
