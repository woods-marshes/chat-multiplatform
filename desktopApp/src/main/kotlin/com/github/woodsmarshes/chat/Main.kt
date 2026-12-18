package com.github.woodsmarshes.chat

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.github.panpf.zoomimage.util.setMainThreadChecker
import com.github.woodsmarshes.chat.app.ChatApp
import com.github.woodsmarshes.chat.app.di.initKoin
import com.github.woodsmarshes.chat.core.common.di.DesktopContext
import com.github.woodsmarshes.chat.core.common.di.PlatformContext
import com.github.woodsmarshes.chat.resources.composeApp.Res
import com.github.woodsmarshes.chat.resources.composeApp.app_icon
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.window.TitleBar
import dev.nucleusframework.window.WindowBackground
import dev.nucleusframework.window.styling.TitleBarColors
import dev.nucleusframework.window.styling.TitleBarMetrics
import dev.nucleusframework.window.styling.TitleBarStyle
import dev.nucleusframework.window.tao.v2.rememberWindowStateWithBounds
import io.github.vinceglb.filekit.FileKit
import kotlinx.coroutines.Dispatchers
import org.jetbrains.compose.resources.painterResource
import org.koin.dsl.module
import kotlin.coroutines.EmptyCoroutineContext

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    // ZoomImage checks Swing EDT, while Nucleus runs Compose on its Tao main thread.
    setMainThreadChecker {
        !Dispatchers.Main.immediate.isDispatchNeeded(EmptyCoroutineContext)
    }
    FileKit.init(appId = "com.github.woodsmarshes.chat")
    val platformContext = DesktopContext()
    nucleusApplication(args = args, initializeFileKit = false) {
        initKoin(
            platformModule =
                module {
                    single<PlatformContext> { platformContext }
                },
        )
        DecoratedWindow(
            onCloseRequest = ::exitApplication,
            title = "Chat",
            state = rememberWindowStateWithBounds(initialSize = DpSize(1200.dp, 860.dp)),
            minSize = DpSize(480.dp, 600.dp),
            icon = painterResource(resource = Res.drawable.app_icon),
        ) {
            ChatApp(windowBackground = { color -> WindowBackground(color) }) {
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
                            text = "Chat",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}
