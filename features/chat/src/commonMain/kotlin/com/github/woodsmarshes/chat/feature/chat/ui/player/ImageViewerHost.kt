package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.runtime.Composable
import com.github.woodsmarshes.chat.core.model.ImageContent

/**
 * Shows the chat image viewer. Mobile and web render it over the chat pane, while desktop opens
 * a separate movable window so the main chat window stays usable.
 */
@Composable
internal expect fun ImageViewerHost(
    content: ImageContent,
    onDismiss: () -> Unit,
)
