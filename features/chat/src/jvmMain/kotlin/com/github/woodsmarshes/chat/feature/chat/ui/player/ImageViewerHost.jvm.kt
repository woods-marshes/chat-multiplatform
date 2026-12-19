package com.github.woodsmarshes.chat.feature.chat.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.github.woodsmarshes.chat.core.model.ImageContent
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.window.TitleBar
import dev.nucleusframework.window.WindowBackground
import dev.nucleusframework.window.styling.TitleBarColors
import dev.nucleusframework.window.styling.TitleBarMetrics
import dev.nucleusframework.window.styling.TitleBarStyle

@Composable
internal actual fun ImageViewerHost(
    content: ImageContent,
    onDismiss: () -> Unit,
) {
    val state =
        rememberWindowState(
            size = imageViewerWindowSize(content),
            position = WindowPosition(Alignment.Center),
        )
    DecoratedWindow(
        onCloseRequest = onDismiss,
        title = content.fileName,
        state = state,
        minimumSize = DpSize(360.dp, 320.dp),
    ) {
        WindowBackground(Color.Black)
        Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            val colors = MaterialTheme.colorScheme
            TitleBar(
                style =
                    TitleBarStyle(
                        colors =
                            TitleBarColors(
                                background = colors.surface,
                                inactiveBackground = colors.surface,
                                content = colors.onSurface,
                                border = colors.outlineVariant,
                                controlButtonIconColor = colors.onSurface,
                                controlButtonIconHoverColor = colors.onSurface,
                            ),
                        metrics = TitleBarMetrics(),
                    ),
            ) {
                Row(
                    modifier = Modifier.align(Alignment.Start).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = content.fileName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                ImageViewerOverlay(content = content, onDismiss = onDismiss)
            }
        }
    }
}

internal fun imageViewerWindowSize(content: ImageContent): DpSize {
    val aspect =
        if (content.width > 0 && content.height > 0) {
            content.width.toFloat() / content.height.toFloat()
        } else {
            4f / 3f
        }
    val width = if (aspect >= 1f) 960f else 760f * aspect
    val height = width / aspect
    return DpSize(
        width = width.dp.coerceAtLeast(360.dp),
        height = height.dp.coerceAtLeast(320.dp),
    )
}
