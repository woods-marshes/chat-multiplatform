package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.document.editor.insertImage
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorToolbar
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapNativeEditor
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentContent
import com.github.woodsmarshes.chat.core.document.ui.rememberTiptapDocumentStyle
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.compose.koinInject
import kotlin.time.TimeSource

@Composable
fun NativeArticleEditorHost(
    initialTitle: String,
    initialJsonStr: String,
    saveRequestId: String?,
    onSaveReady: (Boolean) -> Unit,
    onSaveResult: (String, String?) -> Unit,
    onMainRoomChanged: (String) -> Unit,
    collabUrl: String?,
    roomId: String?,
    token: String?,
    refreshToken: (suspend (rejectedAccessToken: String?) -> String?)? = null,
    imageUploadUrl: String?,
    userInfoName: String?,
    userInfoColor: String?,
    modifier: Modifier = Modifier,
    onProposalRoomOpened: () -> Unit = {},
    recoveryActor: String? = null,
    recoveryInstance: String? = null,
    offlineEntry: Boolean = false,
    httpClient: HttpClient? = null,
) {
    if (collabUrl == null || roomId == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在准备协作编辑…", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val resolvedHttpClient = httpClient ?: koinInject<HttpClient>()
    val recoveryStore = rememberNativeEditorRecoveryStore()
    val style = rememberTiptapDocumentStyle()
    val currentToken = rememberUpdatedState(token)
    val currentRefreshToken = rememberUpdatedState(refreshToken)
    val currentOnSaveReady = rememberUpdatedState(onSaveReady)
    val currentOnSaveResult = rememberUpdatedState(onSaveResult)
    val currentOnMainRoomChanged = rememberUpdatedState(onMainRoomChanged)
    val currentOnProposalRoomOpened = rememberUpdatedState(onProposalRoomOpened)

    val initialMainRoomId = roomId
    var mainRoomId by remember(initialMainRoomId) { mutableStateOf(initialMainRoomId) }
    var activeRoomId by remember(initialMainRoomId) { mutableStateOf(initialMainRoomId) }
    val recoveryKey =
        remember(recoveryInstance, recoveryActor, activeRoomId) {
            articleRecoveryKey(recoveryInstance, recoveryActor, activeRoomId)
        }

    val sessionScope = remember(activeRoomId) { CoroutineScope(SupervisorJob() + AppDispatchers.main) }
    val session =
        remember(activeRoomId, collabUrl, recoveryKey, resolvedHttpClient, recoveryStore) {
            ArticleNativeEditorSession(
                scope = sessionScope,
                httpClient = resolvedHttpClient,
                recoveryStore = recoveryStore,
                recoveryKey = recoveryKey,
                collabUrl = collabUrl,
                roomId = activeRoomId,
                tokenProvider = { currentToken.value },
                freshTokenProvider = { rejectedAccessToken ->
                    currentRefreshToken.value?.invoke(rejectedAccessToken)
                },
                userInfoName = userInfoName,
                userInfoColor = userInfoColor,
                offlineEntry = offlineEntry,
                initialTitle = initialTitle,
                initialJsonStr = initialJsonStr,
                onSaveReady = { ready -> currentOnSaveReady.value(ready) },
                onSaveResult = { id, revision -> currentOnSaveResult.value(id, revision) },
            )
        }
    val currentSession = rememberUpdatedState(session)

    DisposableEffect(session, sessionScope) {
        onDispose {
            session.close()
            sessionScope.cancel()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val appForegrounded =
        remember(session, lifecycleOwner) {
            mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        }
    DisposableEffect(lifecycleOwner, session) {
        val lifecycle = lifecycleOwner.lifecycle
        var started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val initiallyResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        // The explicit initial call below handles the current foreground state; skip the observer's
        // synchronous replay of ON_RESUME on the first attach.
        var foregroundHandledOnStart = started
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> {
                        if (!started) {
                            started = true
                            appForegrounded.value = true
                            session.onAppForegrounded()
                            foregroundHandledOnStart = true
                        }
                    }

                    Lifecycle.Event.ON_RESUME -> {
                        if (foregroundHandledOnStart) {
                            foregroundHandledOnStart = false
                        } else {
                            session.onAppForegrounded()
                        }
                    }

                    Lifecycle.Event.ON_STOP -> {
                        if (started) {
                            started = false
                            appForegrounded.value = false
                            session.onAppBackgrounded()
                            foregroundHandledOnStart = false
                        }
                    }

                    else -> {
                        Unit
                    }
                }
            }
        lifecycle.addObserver(observer)
        appForegrounded.value = started
        if (started) session.onAppForegrounded() else session.onAppBackgrounded()
        if (initiallyResumed) foregroundHandledOnStart = false
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(session, token) {
        if (token != null) {
            session.refreshToken()
        }
    }

    val titleState = remember(session) { TextFieldState(initialText = session.title) }
    var lastLocalTitle by remember(session) { mutableStateOf(titleState.text.toString()) }
    LaunchedEffect(session, titleState) {
        snapshotFlow { titleState.text.toString() to titleState.composition }
            .collectLatest { (text, composition) ->
                if (composition != null) return@collectLatest
                if (text != lastLocalTitle) {
                    lastLocalTitle = text
                    if (text != session.title) {
                        session.updateTitle(text)
                    }
                } else if (session.title != text) {
                    lastLocalTitle = session.title
                    titleState.edit {
                        val previous = selection
                        replace(0, length, session.title)
                        selection =
                            TextRange(
                                previous.start.coerceIn(0, length),
                                previous.end.coerceIn(0, length),
                            )
                    }
                }
            }
    }
    LaunchedEffect(session, session.title) {
        if (titleState.composition == null && titleState.text.toString() != session.title) {
            lastLocalTitle = session.title
            titleState.edit {
                val previous = selection
                replace(0, length, session.title)
                selection =
                    TextRange(
                        previous.start.coerceIn(0, length),
                        previous.end.coerceIn(0, length),
                    )
            }
        }
    }

    val lastSaveRequest = remember { mutableStateOf<Pair<ArticleNativeEditorSession, String>?>(null) }
    LaunchedEffect(session, saveRequestId) {
        val requestId = saveRequestId
        if (requestId == null) {
            lastSaveRequest.value = null
            return@LaunchedEffect
        }
        val handled = lastSaveRequest.value
        if (handled != null && handled.second == requestId) {
            if (handled.first !== session) {
                // The save was requested for a room/session that is no longer mounted.
                currentOnSaveResult.value(requestId, null)
            }
            return@LaunchedEffect
        }
        lastSaveRequest.value = session to requestId
        // Persist any IME-composing title and open preview before the checkpoint is sent.
        val latestTitle = titleState.text.toString()
        if (latestTitle != session.title) {
            lastLocalTitle = latestTitle
            session.updateTitle(latestTitle)
        }
        session.binding.commitPendingPreview()
        session.saveVersion(requestId)
    }

    val uploadScope = remember(session) { CoroutineScope(SupervisorJob() + AppDispatchers.main) }
    DisposableEffect(uploadScope) {
        onDispose { uploadScope.cancel() }
    }
    var activeUploads by remember(session) { mutableStateOf(0) }
    var editorNotice by remember(session) { mutableStateOf<String?>(null) }
    val uploadingImage = activeUploads > 0
    val imagePicker =
        rememberFilePickerLauncher(
            type = FileKitType.Image,
            mode = FileKitMode.Single,
            onResult = { file ->
                if (file == null) return@rememberFilePickerLauncher
                val targetSession = currentSession.value
                if (!targetSession.isWritable) {
                    editorNotice = "当前无法编辑文章。"
                    return@rememberFilePickerLauncher
                }
                val uploadUrl = imageUploadUrl
                val bearer = currentToken.value
                if (uploadUrl == null || bearer == null) {
                    editorNotice = "登录后才能上传图片。"
                    return@rememberFilePickerLauncher
                }
                activeUploads++
                uploadScope.launch {
                    editorNotice = null
                    try {
                        val bytes =
                            try {
                                file.readBytes()
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Throwable) {
                                if (currentSession.value === targetSession) {
                                    editorNotice = "图片读取失败"
                                }
                                return@launch
                            }
                        val src =
                            try {
                                uploadArticleImage(resolvedHttpClient, uploadUrl, bearer, bytes, file.name)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (error: IllegalStateException) {
                                if (currentSession.value === targetSession) {
                                    editorNotice = error.message?.takeIf { it.isNotBlank() } ?: "图片上传失败，请重试。"
                                }
                                return@launch
                            } catch (_: Throwable) {
                                if (currentSession.value === targetSession) {
                                    editorNotice = "上传失败，请重试"
                                }
                                return@launch
                            }
                        if (currentSession.value === targetSession) {
                            if (targetSession.isWritable) {
                                targetSession.binding.performCommand {
                                    insertImage(src = src, alt = file.name)
                                }
                            } else {
                                editorNotice = "当前无法编辑文章"
                            }
                        }
                    } finally {
                        activeUploads = (activeUploads - 1).coerceAtLeast(0)
                    }
                }
            },
        )

    var showHistory by remember(session) { mutableStateOf(false) }
    var showPreview by remember(session) { mutableStateOf(false) }
    val editorFocusRequester =
        remember(session) {
            androidx.compose.ui.focus
                .FocusRequester()
        }
    val wordCountForDocument = session.binding.snapshot.document
    val wordCount = remember(wordCountForDocument) { countEditorWords(wordCountForDocument.text) }

    val connectionUi = rememberNativeEditorConnectionUi(session, appForegrounded)
    val modeLabel =
        when {
            session.isReadOnlyRoom -> "只读审阅"
            session.authorizedScope == "readonly" -> "只读模式"
            else -> null
        }
    val statusText = connectionUi.statusText ?: session.statusNotice ?: modeLabel
    val statusColor =
        if (connectionUi.isRevoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val uploadNotice = editorNotice ?: if (uploadingImage) "正在上传图片…" else null
    val checkpointText = uploadNotice ?: checkpointLabel(session)
    val checkpointColor =
        if (editorNotice != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!session.isReadOnlyRoom) {
                TiptapEditorToolbar(
                    binding = session.binding,
                    enabled = session.isWritable,
                    editorFocusRequester = editorFocusRequester,
                    onRequestImage =
                        if (imageUploadUrl != null) {
                            { imagePicker.launch() }
                        } else {
                            null
                        },
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 18.dp, bottom = 4.dp),
            ) {
                if (titleState.text.isEmpty()) {
                    Text(
                        text = "文章标题…",
                        style = style.heading(1).copy(fontWeight = FontWeight.Bold),
                        color = style.colors.muted.copy(alpha = 0.7f),
                    )
                }
                BasicTextField(
                    state = titleState,
                    readOnly = !session.isWritable,
                    textStyle = style.heading(1).copy(fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(style.colors.accent),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
            ) {
                TiptapNativeEditor(
                    binding = session.binding,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp),
                    style = style,
                    readOnly = !session.isWritable,
                    placeholder = "开始写作…",
                    remoteCursors = session.remoteCursors,
                    focusRequester = editorFocusRequester,
                )
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.width(76.dp), contentAlignment = Alignment.CenterStart) {
                    Text(
                        text = "字数 $wordCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(modifier = Modifier.width(148.dp), contentAlignment = Alignment.CenterStart) {
                    if (statusText != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                        .clearAndSetSemantics {},
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
                Box(modifier = Modifier.width(112.dp), contentAlignment = Alignment.CenterStart) {
                    if (checkpointText.isNotEmpty()) {
                        Text(
                            text = checkpointText,
                            style = MaterialTheme.typography.labelSmall,
                            color = checkpointColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                if (uploadNotice != null) {
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                } else {
                                    Modifier
                                },
                        )
                    }
                }
                if (activeRoomId != mainRoomId) {
                    TextButton(
                        onClick = {
                            activeRoomId = mainRoomId
                            currentOnMainRoomChanged.value(mainRoomId)
                        },
                    ) {
                        Text("返回主线")
                    }
                }
                TextButton(onClick = { showPreview = true }) { Text("预览") }
                TextButton(onClick = { showHistory = true }) {
                    Text("版本与提案")
                }
                Box(modifier = Modifier.width(74.dp), contentAlignment = Alignment.CenterStart) {
                    if (session.collaborators > 0) {
                        Text(
                            text = "协作中 ${session.collaborators}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        val recoveredNotice = connectionUi.recoveredNotice
        if (recoveredNotice != null) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                tonalElevation = 3.dp,
            ) {
                Text(
                    text = recoveredNotice,
                    style = MaterialTheme.typography.labelMedium,
                    modifier =
                        Modifier
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }

    if (showPreview) {
        val previewSnapshot = session.binding.snapshot
        val previewDocument = previewSnapshot.document.document
        androidx.compose.ui.window.Dialog(onDismissRequest = { showPreview = false }) {
            Surface(modifier = Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.88f), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = session.title.ifBlank { "文章预览" },
                            style = style.heading(1),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showPreview = false }) { Text("关闭预览") }
                    }
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 8.dp),
                    ) {
                        TiptapDocumentContent(
                            document = previewDocument,
                            style = style,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showHistory) {
        ArticleHistoryDialog(
            session = session,
            onClose = { showHistory = false },
            onSwitchRoom = { roomUuid, mainRoom ->
                showHistory = false
                val next = "draft:$roomUuid"
                if (mainRoom) {
                    mainRoomId = next
                    activeRoomId = next
                    currentOnMainRoomChanged.value(next)
                } else {
                    activeRoomId = next
                    currentOnProposalRoomOpened.value()
                }
            },
        )
    }
}

@Composable
private fun rememberNativeEditorConnectionUi(
    session: ArticleNativeEditorSession,
    appForegrounded: State<Boolean>,
): NativeEditorConnectionUi {
    val state =
        produceState(initialValue = NativeEditorConnectionUi(), session) {
            val presenter = NativeEditorConnectionPresenter()
            val startedAt = TimeSource.Monotonic.markNow()

            fun nowMs(): Long = startedAt.elapsedNow().inWholeMilliseconds
            val updates = Channel<Unit>(Channel.CONFLATED)
            coroutineScope {
                launch {
                    snapshotFlow {
                        NativeEditorConnectionInput(
                            isConnected = session.isConnected,
                            isAuthenticated = session.isAuthenticated,
                            isSynced = session.isSynced,
                            isRevoked = session.isRevoked,
                            hasRecovery = session.hasRecovery,
                            offlineEditSyncCount = session.offlineEditSyncCount,
                            isForeground = appForegrounded.value,
                        )
                    }.distinctUntilChanged().collect { input ->
                        value = presenter.onInput(input, nowMs())
                        updates.trySend(Unit)
                    }
                }
                while (isActive) {
                    val deadline = presenter.nextDeadlineMs()
                    if (deadline == null) {
                        updates.receive()
                        continue
                    }
                    val remaining = deadline - nowMs()
                    if (remaining <= 0) {
                        value = presenter.onTick(nowMs())
                        continue
                    }
                    withTimeoutOrNull(remaining) { updates.receive() }
                }
            }
        }
    return state.value
}

private fun checkpointLabel(session: ArticleNativeEditorSession): String =
    when (session.checkpointStatus) {
        "saving" -> "同步草稿中…"
        "saved" -> "草稿已保存"
        "failed" -> "草稿保存失败"
        else -> ""
    }

private fun countEditorWords(text: String): Int {
    var count = 0
    var inWord = false
    for (char in text) {
        when {
            char.isWhitespace() -> {
                inWord = false
            }

            isCjkCharacter(char) -> {
                count++
                inWord = false
            }

            char.isLetterOrDigit() -> {
                if (!inWord) {
                    count++
                    inWord = true
                }
            }

            else -> {
                inWord = false
            }
        }
    }
    return count
}

private fun isCjkCharacter(char: Char): Boolean =
    char in '\u4E00'..'\u9FFF' || char in '\u3400'..'\u4DBF' || char in '\u3040'..'\u30FF' || char in '\uAC00'..'\uD7AF'

internal suspend fun uploadArticleImage(
    client: HttpClient,
    uploadUrl: String,
    token: String,
    bytes: ByteArray,
    fileName: String,
): String {
    val safeName = fileName.ifBlank { "image" }
    val contentType =
        when {
            safeName.endsWith(".png", ignoreCase = true) -> ContentType.Image.PNG
            safeName.endsWith(".jpg", ignoreCase = true) || safeName.endsWith(".jpeg", ignoreCase = true) -> ContentType.Image.JPEG
            safeName.endsWith(".gif", ignoreCase = true) -> ContentType.Image.GIF
            safeName.endsWith(".webp", ignoreCase = true) -> ContentType("image", "webp")
            else -> ContentType.Application.OctetStream
        }
    val response =
        client.post(uploadUrl) {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            key = "file",
                            value = bytes,
                            headers =
                                Headers.build {
                                    append(HttpHeaders.ContentType, contentType.toString())
                                    append(HttpHeaders.ContentDisposition, "filename=\"${safeName.replace("\"", "")}\"")
                                },
                        )
                    },
                ),
            )
        }
    val body = response.bodyAsText()
    if (response.status.value !in 200..299) {
        throw IllegalStateException("图片上传失败（${response.status.value}）")
    }
    val url =
        runCatching {
            Json
                .parseToJsonElement(body)
                .jsonObject["url"]
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull()
    if (url.isNullOrBlank()) throw IllegalStateException("图片上传失败，请重试。")
    return resolveUploadedImageUrl(url, uploadUrl)
}

internal fun resolveUploadedImageUrl(
    url: String,
    uploadUrl: String,
): String {
    if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
        return url
    }
    val schemeEnd = uploadUrl.indexOf("://")
    if (schemeEnd < 0) return url
    val pathStart = uploadUrl.indexOf('/', schemeEnd + 3)
    val origin = if (pathStart >= 0) uploadUrl.substring(0, pathStart) else uploadUrl
    return if (url.startsWith("/")) origin + url else "$origin/$url"
}
