package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.webViewThemeScript
import com.github.woodsmarshes.chat.features.article.resources.Res
import dev.nucleusframework.webview.jsbridge.IJsMessageHandler
import dev.nucleusframework.webview.jsbridge.JsMessage
import dev.nucleusframework.webview.jsbridge.rememberWebViewJsBridge
import dev.nucleusframework.webview.web.LocalWebViewFactory
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewFactoryParam
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewStateWithHTMLData
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val json = Json { ignoreUnknownKeys = true }
private val log = KotlinLogging.logger {}
private const val VIEWER_READY_TIMEOUT_MS = 10_000L

@Composable
actual fun TiptapViewerWebView(
    jsonContentStr: String,
    header: String,
    modifier: Modifier,
    annotationJson: String?,
    glassBounds: List<Float>?,
    onAnnotation: (String, (Boolean) -> Unit) -> Unit,
) {
    var attempt by remember { mutableStateOf(0) }
    var htmlContent by remember(attempt) { mutableStateOf<String?>(null) }
    var preparationFailed by remember(attempt) { mutableStateOf(false) }

    LaunchedEffect(attempt) {
        preparationFailed = false
        htmlContent = null
        try {
            htmlContent = Res.readBytes("files/viewer.html").decodeToString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error(e) { "Failed to load viewer.html asset" }
            preparationFailed = true
        }
    }

    val content = htmlContent
    if (content == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (preparationFailed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = LocalStrings.current.articleLoadFailed,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { attempt++ }) {
                        Text(LocalStrings.current.retry)
                    }
                }
            } else {
                CircularProgressIndicator()
            }
        }
        return
    }

    key(attempt) {
        TiptapViewerWebViewContent(
            content = content,
            jsonContentStr = jsonContentStr,
            header = header,
            onRetry = { attempt++ },
            modifier = modifier,
            annotationJson = annotationJson,
            glassBounds = glassBounds,
            onAnnotation = onAnnotation,
        )
    }
}

@Composable
private fun TiptapViewerWebViewContent(
    content: String,
    jsonContentStr: String,
    header: String,
    onRetry: () -> Unit,
    modifier: Modifier,
    annotationJson: String?,
    glassBounds: List<Float>?,
    onAnnotation: (String, (Boolean) -> Unit) -> Unit,
) {
    val currentAnnotation by rememberUpdatedState(onAnnotation)

    val state = rememberWebViewStateWithHTMLData(data = content)
    val navigator = rememberWebViewNavigator()
    val jsBridge = rememberWebViewJsBridge(navigator)

    var isJsReady by remember { mutableStateOf(false) }
    val requestId =
        remember(jsonContentStr) {
            kotlin.uuid.Uuid
                .random()
                .toString()
        }
    val currentRequestId by rememberUpdatedState(requestId)
    var completedRequestId by remember { mutableStateOf<String?>(null) }
    var failedRequestId by remember { mutableStateOf<String?>(null) }
    var readyTimedOut by remember { mutableStateOf(false) }

    // The JS handshake retries forever on the JS side; give up visibly after
    // a timeout instead of showing a spinner forever.
    LaunchedEffect(Unit) {
        delay(VIEWER_READY_TIMEOUT_MS)
        if (!isJsReady) readyTimedOut = true
    }

    DisposableEffect(jsBridge, state) {
        var active = true
        val contentResultHandler =
            object : IJsMessageHandler {
                override fun methodName(): String = "onViewerContentResult"

                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    val result =
                        runCatching {
                            val payload = json.parseToJsonElement(message.params).jsonObject
                            payload["requestId"]?.jsonPrimitive?.content to
                                payload["status"]?.jsonPrimitive?.content
                        }.getOrNull()
                    val id = result?.first
                    val status = result?.second
                    if (active && id == currentRequestId) {
                        when (status) {
                            "committed" -> completedRequestId = id
                            "failed" -> failedRequestId = id
                        }
                    }
                    callback("ok")
                }
            }
        jsBridge.register(contentResultHandler)
        val readyHandler =
            object : IJsMessageHandler {
                override fun methodName(): String = "onViewerReady"

                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    isJsReady = true
                    callback("ok")
                }
            }

        val annotationHandler =
            object : IJsMessageHandler {
                override fun methodName(): String = "onArticleAnnotation"

                override fun handle(
                    message: JsMessage,
                    navigator: WebViewNavigator?,
                    callback: (String) -> Unit,
                ) {
                    handleViewerAnnotation(message.params, currentAnnotation) { id, result ->
                        navigator?.evaluateJavaScript("window.__viewerShell.annotationResult('$id', $result);")
                    }
                    callback("ok")
                }
            }
        jsBridge.register(annotationHandler)
        jsBridge.register(readyHandler)

        onDispose {
            active = false
            jsBridge.unregister(contentResultHandler)
            jsBridge.unregister(annotationHandler)
            jsBridge.unregister(readyHandler)
            isJsReady = false
        }
    }

    val density = LocalDensity.current
    val navigationBarBottom =
        with(density) {
            WindowInsets.navigationBars
                .getBottom(this)
                .toDp()
                .value
        }
    LaunchedEffect(isJsReady, navigationBarBottom) {
        if (isJsReady) {
            navigator.evaluateJavaScript(
                "document.documentElement.style.setProperty('--viewer-safe-bottom','${navigationBarBottom}px');",
            )
        }
    }
    val darkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    LaunchedEffect(isJsReady, darkSurface) {
        if (isJsReady) navigator.evaluateJavaScript(webViewThemeScript(darkSurface))
    }
    LaunchedEffect(isJsReady, header) {
        if (isJsReady) navigator.evaluateJavaScript(viewerHeaderScript(header))
    }
    LaunchedEffect(isJsReady, glassBounds) {
        if (isJsReady) {
            val values = glassBounds?.joinToString(prefix = "[", postfix = "]") ?: "null"
            navigator.evaluateJavaScript("window.__viewerShell.setPassageGlass($values)")
        }
    }
    LaunchedEffect(isJsReady, annotationJson, jsonContentStr) {
        if (isJsReady) navigator.evaluateJavaScript(viewerAnnotationScript(annotationJson))
    }

    LaunchedEffect(jsonContentStr, isJsReady) {
        if (isJsReady) {
            navigator.evaluateJavaScript(
                buildViewerRenderScript(jsonContentStr, requestId),
            )
        }
    }

    LaunchedEffect(isJsReady, requestId, completedRequestId) {
        if (isJsReady && completedRequestId != requestId) {
            delay(VIEWER_READY_TIMEOUT_MS)
            failedRequestId = requestId
        }
    }
    if ((readyTimedOut && !isJsReady) || failedRequestId == requestId) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = LocalStrings.current.articleLoadFailed,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onRetry) {
                    Text(LocalStrings.current.retry)
                }
            }
        }
        return
    }

    val webViewFactory: (WebViewFactoryParam) -> NativeWebView =
        remember { { param -> SelectionActionModeWebView(param.context) } }
    CompositionLocalProvider(LocalWebViewFactory provides webViewFactory) {
        WebView(
            state = state,
            navigator = navigator,
            webViewJsBridge = jsBridge,
            modifier = modifier,
            onDispose = {
                it.stopLoading()
                it.destroy()
            },
        )
    }
}

@Composable
internal actual fun ReaderLayers(content: @Composable () -> Unit) {
    content()
}
