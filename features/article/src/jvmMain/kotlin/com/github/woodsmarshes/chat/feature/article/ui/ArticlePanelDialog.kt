package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import dev.nucleusframework.application.DecoratedDialog

/**
 * A real window instead of a Compose `Dialog`: inside the reader's native popup layers a dialog
 * becomes a non-activating popup that only receives forwarded key events, so the IME never reaches
 * the composer and Chinese input is impossible. The Nucleus dialog backend is required because
 * Compose Desktop's AWT `DialogWindow` cannot be created on the Tao composition thread.
 */
@Composable
internal actual fun ArticlePanelDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val container = LocalWindowInfo.current.containerSize
    val size =
        with(density) {
            DpSize(
                width = (container.width.toDp() * 0.92f * 0.9f).coerceAtMost(1060.dp),
                height = container.height.toDp() * 0.92f * 0.86f,
            )
        }
    DecoratedDialog(
        onCloseRequest = onDismissRequest,
        state = rememberDialogState(position = WindowPosition(Alignment.Center), size = size),
        visible = true,
        title = "",
        resizable = false,
    ) {
        CompositionLocalProvider(LocalArticlePanelFillsWindow provides true) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    content()
                }
            }
        }
    }
}
