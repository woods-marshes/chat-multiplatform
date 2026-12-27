package com.github.woodsmarshes.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.github.panpf.zoomimage.util.setMainThreadChecker
import com.github.woodsmarshes.chat.core.document.TiptapBlockquote
import com.github.woodsmarshes.chat.core.document.TiptapBulletList
import com.github.woodsmarshes.chat.core.document.TiptapCodeBlock
import com.github.woodsmarshes.chat.core.document.TiptapCodec
import com.github.woodsmarshes.chat.core.document.TiptapDocument
import com.github.woodsmarshes.chat.core.document.TiptapHardBreak
import com.github.woodsmarshes.chat.core.document.TiptapHeading
import com.github.woodsmarshes.chat.core.document.TiptapHorizontalRule
import com.github.woodsmarshes.chat.core.document.TiptapImage
import com.github.woodsmarshes.chat.core.document.TiptapListItem
import com.github.woodsmarshes.chat.core.document.TiptapMark
import com.github.woodsmarshes.chat.core.document.TiptapOrderedList
import com.github.woodsmarshes.chat.core.document.TiptapParagraph
import com.github.woodsmarshes.chat.core.document.TiptapTaskItem
import com.github.woodsmarshes.chat.core.document.TiptapTaskList
import com.github.woodsmarshes.chat.core.document.TiptapText
import com.github.woodsmarshes.chat.core.document.TiptapTextAlign
import com.github.woodsmarshes.chat.feature.articleeditor.ui.NativeArticleEditorHost
import com.github.woodsmarshes.chat.resources.composeApp.Res
import com.github.woodsmarshes.chat.resources.composeApp.app_icon
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.window.TitleBar
import dev.nucleusframework.window.styling.TitleBarColors
import dev.nucleusframework.window.styling.TitleBarMetrics
import dev.nucleusframework.window.styling.TitleBarStyle
import dev.nucleusframework.window.tao.v2.rememberWindowStateWithBounds
import io.github.vinceglb.filekit.FileKit
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.painterResource
import java.awt.Font
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.uuid.Uuid
import java.awt.Color as AwtColor

private const val DEMO_ROOM_ID = "draft:11111111-1111-4111-8111-111111111111"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    setMainThreadChecker {
        !Dispatchers.Main.immediate.isDispatchNeeded(EmptyCoroutineContext)
    }
    FileKit.init(appId = "com.github.woodsmarshes.chat.editor.demo")
    val initialDocumentJson = TiptapCodec.encodeToString(buildSampleDocument())
    nucleusApplication(args = emptyArray(), initializeFileKit = false) {
        DecoratedWindow(
            onCloseRequest = ::exitApplication,
            title = "Compose 原生文章编辑器测试端",
            state = rememberWindowStateWithBounds(initialSize = DpSize(1120.dp, 840.dp)),
            minSize = DpSize(420.dp, 620.dp),
            icon = painterResource(resource = Res.drawable.app_icon),
        ) {
            val client = remember { HttpClient(CIO) { install(WebSockets) } }
            DisposableEffect(Unit) {
                onDispose { client.close() }
            }
            MaterialTheme(
                colorScheme =
                    lightColorScheme(
                        primary = Color(0xFF3366FF),
                        surface = Color(0xFFFFFFFF),
                        background = Color(0xFFF6F7FB),
                    ),
            ) {
                val colors = MaterialTheme.colorScheme
                Column(modifier = Modifier.fillMaxSize()) {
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
                                text = "Compose 原生编辑器测试端",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        var pendingSaveId by remember { mutableStateOf<String?>(null) }
                        var saveReady by remember { mutableStateOf(false) }
                        var message by remember { mutableStateOf("正在连接本地协作测试服务…") }

                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surface)
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "可体验：工具栏 / Markdown 输入规则 / 成对引号 / 任务勾选 / 图片 / 快捷栏 / 版本与提案",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier.width(220.dp),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    enabled = saveReady && pendingSaveId == null,
                                    onClick = {
                                        pendingSaveId = Uuid.random().toString()
                                        message = "正在保存版本…"
                                    },
                                ) { Text("保存版本") }
                            }
                            NativeArticleEditorHost(
                                initialTitle = "原生编辑器测试文稿",
                                initialJsonStr = initialDocumentJson,
                                saveRequestId = pendingSaveId,
                                onSaveReady = { ready ->
                                    saveReady = ready
                                    if (ready && message.startsWith("正在连接")) {
                                        message = "已连接，开始体验吧"
                                    }
                                },
                                onSaveResult = { id, revision ->
                                    if (id == pendingSaveId) {
                                        pendingSaveId = null
                                        message =
                                            if (revision != null) {
                                                "版本已保存：${revision.take(8)}"
                                            } else {
                                                "保存失败，请检查协作测试服务"
                                            }
                                    }
                                },
                                onMainRoomChanged = { room ->
                                    message = "已切换到房间 ${room.removePrefix("draft:").take(8)}"
                                },
                                collabUrl = "ws://127.0.0.1:1234",
                                roomId = DEMO_ROOM_ID,
                                token = "demo-token",
                                imageUploadUrl = null,
                                userInfoName = "演示作者",
                                userInfoColor = "#4f8cff",
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                recoveryActor = "demo-actor",
                                recoveryInstance = "demo-server",
                                offlineEntry = false,
                                httpClient = client,
                                showCompactVisibilityControls = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildSampleDocument(): TiptapDocument =
    TiptapDocument(
        listOf(
            TiptapHeading(
                blockId = "demo-h1",
                level = 1,
                textAlign = TiptapTextAlign.CENTER,
                content = listOf(TiptapText("原生文章编辑器测试文稿")),
            ),
            TiptapParagraph(
                blockId = "demo-p1",
                content =
                    listOf(
                        TiptapText("这是一段示例正文，包含 "),
                        TiptapText("加粗", listOf(TiptapMark.Bold)),
                        TiptapText("、"),
                        TiptapText("斜体", listOf(TiptapMark.Italic)),
                        TiptapText("、"),
                        TiptapText("删除线", listOf(TiptapMark.Strike)),
                        TiptapText("、"),
                        TiptapText("下划线", listOf(TiptapMark.Underline)),
                        TiptapText("、"),
                        TiptapText("高亮", listOf(TiptapMark.Highlight("#fff08a"))),
                        TiptapText(" 与 "),
                        TiptapText("行内代码", listOf(TiptapMark.Code)),
                        TiptapText("。"),
                        TiptapHardBreak(),
                        TiptapText("访问 "),
                        TiptapText(
                            "示例链接",
                            listOf(TiptapMark.Link(href = "https://example.com", target = "_blank", rel = "noopener noreferrer nofollow")),
                        ),
                        TiptapText(" 查看链接样式。"),
                    ),
            ),
            TiptapBlockquote(
                blockId = "demo-quote",
                content =
                    listOf(
                        TiptapParagraph(
                            blockId = "demo-quote-p",
                            content = listOf(TiptapText("引用：简洁是写作的灵魂。")),
                        ),
                    ),
            ),
            TiptapBulletList(
                blockId = "demo-bullets",
                items =
                    listOf(
                        TiptapListItem(
                            listOf(
                                TiptapParagraph(
                                    blockId = "demo-b1",
                                    content = listOf(TiptapText("点击工具栏可以切换标题、列表、对齐、链接与行内样式")),
                                ),
                            ),
                        ),
                        TiptapListItem(
                            listOf(
                                TiptapParagraph(
                                    blockId = "demo-b2",
                                    content = listOf(TiptapText("在空段落行首输入 # 、- 、1. 、[ ] 、> 或 ``` 触发输入规则")),
                                ),
                            ),
                        ),
                    ),
            ),
            TiptapTaskList(
                blockId = "demo-tasks",
                items =
                    listOf(
                        TiptapTaskItem(
                            checked = true,
                            content =
                                listOf(
                                    TiptapParagraph(
                                        blockId = "demo-t1",
                                        content = listOf(TiptapText("可以直接点击任务复选框切换完成状态")),
                                    ),
                                ),
                        ),
                        TiptapTaskItem(
                            checked = false,
                            content =
                                listOf(
                                    TiptapParagraph(
                                        blockId = "demo-t2",
                                        content = listOf(TiptapText("试试输入成对引号或 Markdown 行内标记 **粗体**")),
                                    ),
                                ),
                        ),
                    ),
            ),
            TiptapOrderedList(
                blockId = "demo-ordered",
                start = 1,
                items =
                    listOf(
                        TiptapListItem(
                            listOf(
                                TiptapParagraph(
                                    blockId = "demo-o1",
                                    content = listOf(TiptapText("有序列表第一项")),
                                ),
                            ),
                        ),
                        TiptapListItem(
                            listOf(
                                TiptapParagraph(
                                    blockId = "demo-o2",
                                    content = listOf(TiptapText("有序列表第二项")),
                                ),
                            ),
                        ),
                    ),
            ),
            TiptapCodeBlock(
                blockId = "demo-code",
                language = "kotlin",
                text = "fun greet(name: String): String {\n    return \"你好, \$name\"\n}",
            ),
            TiptapImage(
                blockId = "demo-image",
                src = sampleImageDataUri(),
                alt = "本地生成的示例图片",
                width = JsonPrimitive(640),
                height = JsonPrimitive(360),
            ),
            TiptapHorizontalRule(blockId = "demo-hr"),
            TiptapParagraph(
                blockId = "demo-p2",
                content = emptyList(),
            ),
        ),
    )

private fun sampleImageDataUri(): String {
    val width = 640
    val height = 360
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics()
    try {
        graphics.paint =
            GradientPaint(
                0f,
                0f,
                AwtColor(0x33, 0x66, 0xFF),
                width.toFloat(),
                height.toFloat(),
                AwtColor(0x9B, 0x6B, 0xFF),
            )
        graphics.fillRect(0, 0, width, height)
        graphics.color = AwtColor.WHITE
        graphics.font = Font(Font.SANS_SERIF, Font.BOLD, 40)
        graphics.drawString("Native Compose Editor", 112, 190)
        graphics.font = Font(Font.SANS_SERIF, Font.PLAIN, 22)
        graphics.drawString("图片、列表、引用与代码块均由同一编辑器渲染", 96, 232)
    } finally {
        graphics.dispose()
    }
    val bytes = ByteArrayOutputStream()
    ImageIO.write(image, "png", bytes)
    return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray())
}
