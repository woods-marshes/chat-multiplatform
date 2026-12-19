package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.runtime.Composable
import com.github.woodsmarshes.chat.core.model.ImageContent

@Composable
internal actual fun ImageViewerHost(
    content: ImageContent,
    onDismiss: () -> Unit,
) {
    ImageViewerOverlay(content = content, onDismiss = onDismiss)
}
