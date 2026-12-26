package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import com.github.woodsmarshes.chat.core.model.ImageContent

@Composable
internal actual fun ImageViewerHost(
    content: ImageContent,
    onDismiss: () -> Unit,
) {
    MediaViewerWindow(
        title = content.fileName,
        initialSize = imageViewerWindowSize(content),
        onDismiss = onDismiss,
    ) {
        ImageViewerOverlay(content = content, onDismiss = onDismiss)
    }
}

internal fun imageViewerWindowSize(content: ImageContent): DpSize = mediaViewerWindowSize(content.width, content.height, 4f / 3f)
