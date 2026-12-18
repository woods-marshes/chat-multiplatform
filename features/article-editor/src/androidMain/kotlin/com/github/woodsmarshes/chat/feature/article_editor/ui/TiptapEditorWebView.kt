package com.github.woodsmarshes.chat.feature.articleeditor.ui

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.model.error.FileError
import com.github.woodsmarshes.chat.core.network.api.rest.FileApi
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.webViewThemeScript
import com.github.woodsmarshes.chat.features.articleeditor.resources.Res
import dev.nucleusframework.webview.jsbridge.IJsMessageHandler
import dev.nucleusframework.webview.jsbridge.JsMessage
import dev.nucleusframework.webview.jsbridge.rememberWebViewJsBridge
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewNavigator
import dev.nucleusframework.webview.web.rememberWebViewStateWithHTMLData
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.compose.koinInject
import java.net.URI

private val json = Json { ignoreUnknownKeys = true }
private val log = KotlinLogging.logger {}
private const val EDITOR_READY_TIMEOUT_MS = 10_000L
private const val PICKED_NAME_LIMIT = 512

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
    val context = LocalContext.current
    val fileApi = koinInject<FileApi>()
    val recoveryDirectory = context.noBackupFilesDir.resolve("article-recovery")
    var attempt by remember { mutableStateOf(0) }
    var htmlContent by remember(attempt) { mutableStateOf<String?>(null) }
    var preparationFailed by remember(attempt) { mutableStateOf(false) }

    LaunchedEffect(attempt) {
        preparationFailed = false
        htmlContent = null
        try {
            htmlContent = Res.readBytes("files/editor.html").decodeToString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error(e) { "Failed to load editor.html asset" }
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
        val recoveryScope = rememberCoroutineScope()
        val currentRoomChanged by rememberUpdatedState(onMainRoomChanged)
        val currentOnSaveReady by rememberUpdatedState(onSaveReady)
        val currentOnSaveResult by rememberUpdatedState(onSaveResult)

        val state = rememberWebViewStateWithHTMLData(data = content)
        val navigator = rememberWebViewNavigator()
        val jsBridge = rememberWebViewJsBridge(navigator)
        val imagePicker =
            rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                recoveryScope.launch {
                    val picked = withContext(Dispatchers.IO) { readPickedArticleImage(context, uri) }
                    val script =
                        when (picked) {
                            is PickedImageResult.Failed -> {
                                buildEditorImageErrorScript(picked.errorKey)
                            }

                            is PickedImageResult.Ready -> {
                                val image = picked.image
                                val upload =
                                    fileApi.uploadArticleImage(
                                        fileName = image.name,
                                        mimeType = image.mime,
                                        fileData = image.bytes,
                                    ) { _, _ -> }
                                val media = upload.get()
                                if (media != null) {
                                    buildEditorInsertImageScript(
                                        resolveArticleImageUrl(media.url, imageUploadUrl),
                                        image.name,
                                    )
                                } else {
                                    buildEditorImageErrorScript(articleImageErrorKey(upload.getError()))
                                }
                            }
                        }
                    navigator.evaluateJavaScript(script)
                }
            }

        var writable by remember { mutableStateOf(false) }
        var isJsReady by remember { mutableStateOf(false) }
        var readyTimedOut by remember { mutableStateOf(false) }

        // The JS handshake retries forever on the JS side; give up visibly after
        // a timeout instead of showing a spinner forever.
        LaunchedEffect(Unit) {
            delay(EDITOR_READY_TIMEOUT_MS)
            if (!isJsReady) readyTimedOut = true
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
                        currentOnSaveReady((params?.get("ready")?.jsonPrimitive?.content == "true").also { writable = it })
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
            if (isJsReady) navigator.evaluateJavaScript(webViewThemeScript(darkSurface))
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
                        nativeToolbar = true,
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

        if (readyTimedOut && !isJsReady) {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = LocalStrings.current.articleLoadFailed,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { attempt++ }) {
                        Text(LocalStrings.current.retry)
                    }
                }
            }
        } else {
            Column(modifier = modifier) {
                if (isJsReady) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        val actions = editorToolbarActions(LocalStrings.current)
                        actions.filter { writable || it.second == "history" }.forEach { (label, action) ->
                            TextButton(onClick = {
                                if (action == "image") {
                                    imagePicker.launch("image/*")
                                } else {
                                    navigator.evaluateJavaScript("window.__editorShell.command('$action');")
                                }
                            }) {
                                Text(label)
                            }
                        }
                    }
                }
                WebView(
                    state = state,
                    navigator = navigator,
                    webViewJsBridge = jsBridge,
                    modifier = Modifier.weight(1f).fillMaxSize(),
                )
            }
        }
    }
}

private fun editorToolbarActions(strings: com.github.woodsmarshes.chat.lyricist.Strings) =
    listOf(
        strings.articleToolTitle to "title",
        strings.articleToolBold to "bold",
        strings.articleToolItalic to "italic",
        strings.articleToolList to "list",
        strings.articleToolImage to "image",
        strings.articleHistory to "history",
    )

internal data class PickedArticleImage(
    val bytes: ByteArray,
    val mime: String,
    val name: String,
)

internal sealed interface PickedImageResult {
    data class Ready(
        val image: PickedArticleImage,
    ) : PickedImageResult

    data class Failed(
        val errorKey: String,
    ) : PickedImageResult
}

private fun readPickedArticleImage(
    context: Context,
    uri: Uri,
): PickedImageResult {
    val resolver = context.contentResolver
    val name =
        resolver
            .queryDisplayName(uri)
            ?.takeIf { it.isNotBlank() }
            ?.take(PICKED_NAME_LIMIT)
            ?: "image"
    val mime = resolver.resolveImageMime(uri, name)
    val bytes =
        try {
            resolver.openInputStream(uri)?.use { input -> input.readBytes() }
        } catch (_: Exception) {
            null
        }
    if (bytes == null || bytes.isEmpty()) return PickedImageResult.Failed("Could not process this image.")
    return PickedImageResult.Ready(PickedArticleImage(bytes, mime, name))
}

private fun articleImageErrorKey(error: FileError?): String =
    when (error) {
        FileError.FileTooLarge -> {
            "The image exceeds the server size limit."
        }

        FileError.UnsupportedFormat -> {
            "Unsupported image format."
        }

        FileError.ProcessingFailed, FileError.NoFileProvided, FileError.MultipleFiles -> {
            "Could not process this image."
        }

        FileError.UploadFailed, FileError.IoError, is FileError.Unknown, null -> {
            "Image upload failed. Check your connection and try again."
        }
    }

private fun ContentResolver.queryDisplayName(uri: Uri): String? =
    runCatching {
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

private fun ContentResolver.resolveImageMime(
    uri: Uri,
    name: String,
): String {
    val type = getType(uri)?.substringBefore(';')?.trim()?.lowercase()
    if (!type.isNullOrEmpty() && type !in setOf("image/*", "*/*", "application/octet-stream")) return type
    return when (name.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        else -> type ?: "application/octet-stream"
    }
}

internal fun resolveArticleImageUrl(
    url: String,
    imageUploadUrl: String?,
): String {
    if (url.startsWith("http://") || url.startsWith("https://")) return url
    if (imageUploadUrl.isNullOrBlank()) return url
    return runCatching { URI(imageUploadUrl).resolve(url).toString() }.getOrDefault(url)
}

internal fun buildEditorInsertImageScript(
    url: String,
    name: String,
): String {
    val urlLiteral = json.encodeToString(String.serializer(), url)
    val nameLiteral = json.encodeToString(String.serializer(), name)
    return "window.__editorShell && window.__editorShell.command('insert-image', " +
        "{ url: $urlLiteral, name: $nameLiteral });"
}

internal fun buildEditorImageErrorScript(errorKey: String): String {
    val key = json.encodeToString(String.serializer(), errorKey)
    return "window.__editorShell && window.__editorShell.command('image-error', { key: $key });"
}
