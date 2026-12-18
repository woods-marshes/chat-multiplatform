package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import com.github.woodsmarshes.chat.core.common.webview.DESKTOP_WEBVIEW_INIT_SCRIPT
import com.github.woodsmarshes.chat.core.common.webview.DesktopWebViewResources
import com.github.woodsmarshes.chat.core.common.webview.prepareDesktopWebViewResources
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.webViewThemeScript
import com.github.woodsmarshes.chat.features.articleeditor.resources.Res
import dev.nucleusframework.webview.jsbridge.IJsMessageHandler
import dev.nucleusframework.webview.jsbridge.JsMessage
import dev.nucleusframework.webview.jsbridge.rememberWebViewJsBridge
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewState
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.util.UUID

private val json = Json { ignoreUnknownKeys = true }
private val log = KotlinLogging.logger {}
private const val EDITOR_READY_TIMEOUT_MS = 10_000L

@Composable
actual fun TiptapEditorWebView(
    initialTitle: String,
    initialJsonStr: String,
    saveRequestId: String?,
    onSaveReady: (Boolean) -> Unit,
    onSaveResult: (String, String?) -> Unit,
    onMainRoomChanged: (String) -> Unit,
    collabUrl: String?,
    roomId: String?,
    token: String?,
    imageUploadUrl: String?,
    userInfoName: String?,
    userInfoColor: String?,
    modifier: Modifier,
    recoveryActor: String?,
    recoveryInstance: String?,
    offlineEntry: Boolean,
) {
    val recoveryDirectory = Path.of(System.getProperty("user.home"), ".chat-multiplatform", "article-recovery")
    var attempt by remember { mutableStateOf(0) }
    var resources by remember(attempt) { mutableStateOf<DesktopWebViewResources?>(null) }
    var preparationFailed by remember(attempt) { mutableStateOf(false) }

    LaunchedEffect(attempt) {
        preparationFailed = false
        resources = null
        try {
            resources =
                prepareDesktopWebViewResources(
                    shellName = "editor",
                    content = Res.readBytes("files/editor.html"),
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error(e) { "Failed to prepare editor shell" }
            preparationFailed = true
        }
    }

    val preparedResources = resources
    if (preparedResources == null) {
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
        val recoveryScope = rememberCoroutineScope()
        val currentRoomChanged by rememberUpdatedState(onMainRoomChanged)
        val currentOnSaveReady by rememberUpdatedState(onSaveReady)
        val currentOnSaveResult by rememberUpdatedState(onSaveResult)

        val sessionId = remember { UUID.randomUUID().toString() }
        val state = rememberWebViewState(url = preparedResources.shellUrl)
        state.webSettings.desktopWebSettings.dataDirectory = preparedResources.dataDirectory
        state.webSettings.desktopWebSettings.initScript = DESKTOP_WEBVIEW_INIT_SCRIPT
        state.webSettings.backgroundColor = MaterialTheme.colorScheme.surface
        val navigator = rememberWebViewNavigator()
        val jsBridge = rememberWebViewJsBridge(navigator)

        var isJsReady by remember { mutableStateOf(false) }
        var readyTimedOut by remember { mutableStateOf(false) }

        // Start the handshake deadline only after the native instance is available.
        LaunchedEffect(state.webView, isJsReady) {
            readyTimedOut = false
            if (state.webView != null && !isJsReady) {
                delay(EDITOR_READY_TIMEOUT_MS)
                readyTimedOut = true
                log.warn { "[editor:$sessionId] bridge handshake timed out" }
            }
        }

        DisposableEffect(jsBridge, state) {
            val roomHandler =
                object : IJsMessageHandler {
                    override fun methodName() = "onMainRoomChanged"

                    override fun handle(
                        message: JsMessage,
                        navigator: WebViewNavigator?,
                        callback: (String) -> Unit,
                    ) {
                        val room =
                            runCatching {
                                json
                                    .parseToJsonElement(
                                        message.params,
                                    ).jsonObject["room"]
                                    ?.jsonPrimitive
                                    ?.content
                            }.getOrNull()
                        if (room != null) currentRoomChanged(room)
                        callback("ok")
                    }
                }
            val saveReadyHandler =
                object : IJsMessageHandler {
                    override fun methodName(): String = "onSaveReady"

                    override fun handle(
                        message: JsMessage,
                        navigator: WebViewNavigator?,
                        callback: (String) -> Unit,
                    ) {
                        val params = runCatching { json.parseToJsonElement(message.params).jsonObject }.getOrNull()
                        currentOnSaveReady(params?.get("ready")?.jsonPrimitive?.content == "true")
                        callback("ok")
                    }
                }

            val saveResultHandler =
                object : IJsMessageHandler {
                    override fun methodName(): String = "onSaveResult"

                    override fun handle(
                        message: JsMessage,
                        navigator: WebViewNavigator?,
                        callback: (String) -> Unit,
                    ) {
                        runCatching {
                            val params = json.parseToJsonElement(message.params).jsonObject
                            params.getValue("requestId").jsonPrimitive.content to params["revision"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull()?.let { (id, revision) -> currentOnSaveResult(id, revision) }
                        callback("ok")
                    }
                }

            val readyHandler =
                object : IJsMessageHandler {
                    override fun methodName(): String = "onEditorReady"

                    override fun handle(
                        message: JsMessage,
                        navigator: WebViewNavigator?,
                        callback: (String) -> Unit,
                    ) {
                        log.info { "[editor:$sessionId] bridge ready" }
                        isJsReady = true
                        callback("ok")
                    }
                }

            val recoveryHandler =
                object : IJsMessageHandler {
                    override fun methodName() = "onEditorRecovery"

                    override fun handle(
                        message: JsMessage,
                        navigator: WebViewNavigator?,
                        callback: (String) -> Unit,
                    ) {
                        val parsed = parseEditorRecovery(message.params, recoveryInstance, recoveryActor, roomId)
                        if (parsed == null) {
                            callback("invalid")
                            return
                        }
                        val (key, request) = parsed
                        recoveryScope.launch {
                            val script = handleEditorRecovery(recoveryDirectory, key, request)
                            navigator?.evaluateJavaScript(script)
                        }
                        callback("ok")
                    }
                }
            jsBridge.register(recoveryHandler)
            val phaseHandler =
                object : IJsMessageHandler {
                    override fun methodName() = "onEditorPhase"

                    override fun handle(
                        message: JsMessage,
                        navigator: WebViewNavigator?,
                        callback: (String) -> Unit,
                    ) {
                        editorPhase(message.params)?.let { (phase, elapsed) ->
                            log.debug { "article-editor phase=$phase elapsed_ms=$elapsed" }
                        }
                        callback("ok")
                    }
                }
            jsBridge.register(phaseHandler)
            jsBridge.register(roomHandler)
            jsBridge.register(saveReadyHandler)
            jsBridge.register(saveResultHandler)
            jsBridge.register(readyHandler)

            onDispose {
                jsBridge.unregister(recoveryHandler)
                jsBridge.unregister(phaseHandler)
                jsBridge.unregister(roomHandler)
                jsBridge.unregister(saveReadyHandler)
                jsBridge.unregister(saveResultHandler)
                jsBridge.unregister(readyHandler)
                currentOnSaveReady(false)
                isJsReady = false
            }
        }

        // Only inject once when JS is ready — NEVER re-inject while user is typing
        val darkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        LaunchedEffect(isJsReady, darkSurface) {
            if (isJsReady) {
                navigator.evaluateJavaScript(
                    webViewThemeScript(darkSurface),
                )
            }
        }
        LaunchedEffect(isJsReady) {
            if (isJsReady) {
                val jsCall =
                    buildEditorInitializeScript(
                        initialTitle = initialTitle,
                        initialJsonStr = initialJsonStr,
                        collabUrl = collabUrl,
                        roomId = roomId,
                        token = token,
                        imageUploadUrl = imageUploadUrl,
                        userInfoName = userInfoName,
                        userInfoColor = userInfoColor,
                        recoveryActor = recoveryActor,
                        recoveryInstance = recoveryInstance,
                        offlineEntry = offlineEntry,
                        useHostStorage = true,
                    )
                navigator.evaluateJavaScript(jsCall)
            }
        }

        LaunchedEffect(token, isJsReady) {
            if (isJsReady && token != null) {
                val value = json.encodeToString(String.serializer(), token)
                navigator.evaluateJavaScript("window.__editorShell.updateToken($value);")
            }
        }

        LaunchedEffect(saveRequestId, isJsReady) {
            if (saveRequestId != null && isJsReady) {
                val id = json.encodeToString(String.serializer(), saveRequestId)
                // The bridge flag means "commit a version"; whether that version is then published
                // is decided by the ViewModel.
                navigator.evaluateJavaScript("window.__editorShell.save($id, true);")
            }
        }

        Box(modifier = modifier.fillMaxSize()) {
            WebView(
                state = state,
                navigator = navigator,
                webViewJsBridge = jsBridge,
                modifier = Modifier.fillMaxSize(),
            )
            // Keep the instance alive so a late handshake can recover after a timeout.
            if (!isJsReady) {
                Box(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (readyTimedOut) {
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
            }
        }
    }
}
