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
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.window.TitleBar
import dev.nucleusframework.window.WindowBackground
import dev.nucleusframework.window.styling.TitleBarColors
import dev.nucleusframework.window.styling.TitleBarMetrics
import dev.nucleusframework.window.styling.TitleBarStyle

@Composable
internal fun MediaViewerWindow(
    title: String,
    initialSize: DpSize,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state =
        rememberWindowState(
            size = initialSize,
            position = WindowPosition(Alignment.Center),
        )
    DecoratedWindow(
        onCloseRequest = onDismiss,
        title = title,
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
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                content()
            }
        }
    }
}

internal fun mediaViewerWindowSize(
    width: Int,
    height: Int,
    fallbackAspect: Float,
): DpSize {
    val aspect =
        if (width > 0 && height > 0) {
            width.toFloat() / height.toFloat()
        } else {
            fallbackAspect
        }
    val windowWidth = if (aspect >= 1f) 960f else 760f * aspect
    val windowHeight = windowWidth / aspect
    return DpSize(
        width = windowWidth.dp.coerceAtLeast(360.dp),
        height = windowHeight.dp.coerceAtLeast(320.dp),
    )
}
