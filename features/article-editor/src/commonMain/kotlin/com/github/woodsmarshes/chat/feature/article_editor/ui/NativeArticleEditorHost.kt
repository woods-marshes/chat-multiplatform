package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.github.woodsmarshes.chat.core.common.AppDispatchers
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.document.editor.EditorSelection
import com.github.woodsmarshes.chat.core.document.editor.insertImage
import com.github.woodsmarshes.chat.core.document.editor.ui.EditorScrollbar
import com.github.woodsmarshes.chat.core.document.editor.ui.EditorTextGeometry
import com.github.woodsmarshes.chat.core.document.editor.ui.LinkEditorRequest
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorBinding
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapEditorToolbar
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapLinkEditorOverlay
import com.github.woodsmarshes.chat.core.document.editor.ui.TiptapNativeEditor
import com.github.woodsmarshes.chat.core.document.editor.ui.rememberEditorClipboard
import com.github.woodsmarshes.chat.core.document.ui.TiptapDocumentStyle
import com.github.woodsmarshes.chat.core.document.ui.rememberTiptapDocumentStyle
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppModalBottomSheet
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.AppTooltip
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBar
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarConfig
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarFunction
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarItem
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarItemDialog
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarKeyTracker
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.EditorQuickBarPrimaryFunction
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.PureWriterQuickBar
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.PureWriterQuickBarItemDialog
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.defaultEditorQuickBarConfig
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.executeEditorQuickBarItem
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.handleEditorQuickBarKeyEvent
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.moveEditorQuickBarItem
import com.github.woodsmarshes.chat.feature.articleeditor.ui.shortcuts.normalizeEditorQuickBarConfig
import com.github.woodsmarshes.chat.lyricist.Strings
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.koin.compose.koinInject
import kotlin.math.roundToInt
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

private enum class EditorFocusTarget {
    TITLE,
    BODY,
}

/** Prevents Compose's cursor-follow scroll from fighting the editor's own caret visibility logic. */
private object EditorNoopBringIntoViewSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = 0f
}

private class CursorDragTracker {
    var virtualRoot: Offset = Offset.Zero
    var lastFingerRoot: Offset = Offset.Zero
    var lastMoveMark: TimeSource.Monotonic.ValueTimeMark? = null
    var speedDpPerSec: Float = 0f
    var caretHeightPx: Float = 0f
}

private data class CursorDragPreview(
    val positionInRoot: Offset,
    val caretHeightPx: Float,
)

private data class CaretVisibilityInput(
    val selection: EditorSelection,
    val quickBarTop: Float?,
    val hostOriginY: Int,
    val hostHeight: Int,
)

@OptIn(ExperimentalFoundationApi::class)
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
    quickBarConfig: EditorQuickBarConfig? = null,
    onQuickBarConfigChange: ((EditorQuickBarConfig) -> Unit)? = null,
    showCompactVisibilityControls: Boolean = false,
    errorMessage: String? = null,
    initialMainRoomId: String? = roomId,
    usePureWriterChrome: Boolean = isImeDrivenEditorPlatform(),
    onBack: (() -> Unit)? = null,
    canSave: Boolean = false,
    canPublish: Boolean = false,
    onSaveVersion: () -> Unit = {},
    onPublish: () -> Unit = {},
    onOpenSpace: (Uuid, SpaceMode) -> Unit = { _, _ -> },
) {
    val strings = LocalStrings.current
    require((quickBarConfig == null) == (onQuickBarConfigChange == null)) {
        "quickBarConfig and onQuickBarConfigChange must be provided together."
    }
    if (collabUrl == null || roomId == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(strings.articleEditorHostPreparing, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val resolvedHttpClient = httpClient ?: koinInject<HttpClient>()
    val spaceRepository = koinInject<ArticleSpaceRepository>()
    val recoveryStore = rememberNativeEditorRecoveryStore()
    val style = rememberTiptapDocumentStyle()
    val currentToken = rememberUpdatedState(token)
    val currentRefreshToken = rememberUpdatedState(refreshToken)
    val currentOnSaveReady = rememberUpdatedState(onSaveReady)
    val currentOnSaveResult = rememberUpdatedState(onSaveResult)
    val currentOnMainRoomChanged = rememberUpdatedState(onMainRoomChanged)
    val currentOnProposalRoomOpened = rememberUpdatedState(onProposalRoomOpened)

    var mainRoomId by rememberSaveable(initialMainRoomId) { mutableStateOf<String?>(initialMainRoomId) }
    var activeRoomId by rememberSaveable(roomId) { mutableStateOf(roomId) }
    LaunchedEffect(activeRoomId, mainRoomId) {
        if (activeRoomId != mainRoomId) {
            currentOnProposalRoomOpened.value()
        }
    }
    val recoveryKey =
        remember(recoveryInstance, recoveryActor, activeRoomId) {
            articleRecoveryKey(recoveryInstance, recoveryActor, activeRoomId)
        }

    val externalSessionProvider = LocalNativeEditorSessionProvider.current
    val fallbackSessionHolder =
        remember(externalSessionProvider) {
            if (externalSessionProvider == null) {
                NativeEditorSessionHolder(
                    tokenProvider = { currentToken.value },
                    freshTokenProvider = { rejectedAccessToken ->
                        currentRefreshToken.value?.invoke(rejectedAccessToken)
                    },
                    onSaveReady = { ready -> currentOnSaveReady.value(ready) },
                    onSaveResult = { id, revision -> currentOnSaveResult.value(id, revision) },
                )
            } else {
                null
            }
        }
    DisposableEffect(fallbackSessionHolder) {
        onDispose { fallbackSessionHolder?.close() }
    }
    val sessionProvider = externalSessionProvider ?: fallbackSessionHolder!!
    val session =
        remember(
            activeRoomId,
            collabUrl,
            recoveryKey,
            resolvedHttpClient,
            recoveryStore,
            offlineEntry,
            initialTitle,
            initialJsonStr,
            userInfoName,
            userInfoColor,
            sessionProvider,
        ) {
            sessionProvider.acquire(
                NativeEditorSessionRequest(
                    roomId = activeRoomId,
                    collabUrl = collabUrl,
                    recoveryKey = recoveryKey,
                    userInfoName = userInfoName,
                    userInfoColor = userInfoColor,
                    offlineEntry = offlineEntry,
                    initialTitle = initialTitle,
                    initialJsonStr = initialJsonStr,
                    httpClient = resolvedHttpClient,
                    recoveryStore = recoveryStore,
                ),
            )
        }
    val currentSession = rememberUpdatedState(session)
    val quickBarKeyTracker = remember(session) { EditorQuickBarKeyTracker() }
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(windowInfo, session) {
        snapshotFlow { windowInfo.isWindowFocused }.collect { focused ->
            if (!focused) quickBarKeyTracker.clearShortcuts()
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
                            quickBarKeyTracker.clearShortcuts()
                            session.onAppBackgrounded()
                            foregroundHandledOnStart = false
                        }
                    }

                    else -> {}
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
    LaunchedEffect(session) {
        snapshotFlow { session.title }
            .collectLatest { title ->
                if (titleState.composition == null && titleState.text.toString() != title) {
                    lastLocalTitle = title
                    titleState.edit {
                        val previous = selection
                        replace(0, length, title)
                        selection =
                            TextRange(
                                previous.start.coerceIn(0, length),
                                previous.end.coerceIn(0, length),
                            )
                    }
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
        sessionProvider.requestSaveVersion(session, requestId)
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
                    editorNotice = strings.articleEditorHostNoticeCannotEdit
                    return@rememberFilePickerLauncher
                }
                val uploadUrl = imageUploadUrl
                val bearer = currentToken.value
                if (uploadUrl == null || bearer == null) {
                    editorNotice = strings.articleEditorHostNoticeLoginToUpload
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
                                    editorNotice = strings.articleEditorHostNoticeImageReadFailed
                                }
                                return@launch
                            }
                        val src =
                            try {
                                uploadArticleImage(resolvedHttpClient, uploadUrl, bearer, bytes, file.name)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (error: ArticleImageUploadException) {
                                if (currentSession.value === targetSession) {
                                    editorNotice = imageUploadErrorMessage(error, strings)
                                }
                                return@launch
                            } catch (_: Throwable) {
                                if (currentSession.value === targetSession) {
                                    editorNotice = strings.articleEditorHostNoticeUploadFailed
                                }
                                return@launch
                            }
                        if (currentSession.value === targetSession) {
                            if (targetSession.isWritable) {
                                targetSession.binding.performCommand {
                                    insertImage(src = src, alt = file.name)
                                }
                            } else {
                                editorNotice = strings.articleEditorHostNoticeCannotEdit
                            }
                        }
                    } finally {
                        activeUploads = (activeUploads - 1).coerceAtLeast(0)
                    }
                }
            },
        )

    val editorScrollState = rememberScrollState()
    val quickBarScrollState = rememberScrollState()
    val editorClipboard = rememberEditorClipboard()
    val interactionScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeInsets = WindowInsets.ime
    val keyboardVisible by remember(imeInsets, density, usePureWriterChrome) {
        derivedStateOf {
            if (usePureWriterChrome) {
                imeInsets.getBottom(density) > 0
            } else {
                true
            }
        }
    }
    val lastImeHeightPx = remember { intArrayOf(0) }
    val suppressCaretEnsureAfterRestore = remember(session) { booleanArrayOf(false) }
    val suppressedCaretSelection = remember(session) { mutableStateOf<EditorSelection?>(null) }
    val sheetScrollAnchorPx = remember(session) { intArrayOf(-1) }
    val fallbackPanelHeightPx = with(density) { 280.dp.roundToPx() }
    // IME insets pass through tiny values (e.g. 1 px) while animating out. Recording those
    // would leave the next sheet with a 1 px panel and make its content invisible.
    val minimumImePanelHeightPx = with(density) { 80.dp.roundToPx() }
    LaunchedEffect(imeInsets, density) {
        snapshotFlow { imeInsets.getBottom(density) }.collect { height ->
            lastImeHeightPx[0] =
                updatedLastImeHeightPx(
                    previousPx = lastImeHeightPx[0],
                    currentPx = height,
                    minimumImeHeightPx = minimumImePanelHeightPx,
                )
        }
    }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var localQuickBarConfig by remember { mutableStateOf(defaultEditorQuickBarConfig()) }
    val externalQuickBarConfig = quickBarConfig
    val externalQuickBarChange = onQuickBarConfigChange
    val currentQuickBarConfig =
        if (externalQuickBarConfig != null && externalQuickBarChange != null) {
            externalQuickBarConfig
        } else {
            localQuickBarConfig
        }
    var quickBarDialogOpen by remember(session) { mutableStateOf(false) }
    var booksSheetOpen by remember(session) { mutableStateOf(false) }
    var booksSheetMounted by remember(session) { mutableStateOf(false) }
    var books by remember(session) { mutableStateOf<List<SpaceSummary>?>(null) }
    var booksLoading by remember(session) { mutableStateOf(false) }
    var booksLoadFailed by remember(session) { mutableStateOf(false) }
    var booksReloadToken by remember { mutableIntStateOf(0) }
    var createBookDialogOpen by remember { mutableStateOf(false) }
    var createBookTitle by remember { mutableStateOf("") }
    var creatingBook by remember { mutableStateOf(false) }
    var createBookError by remember { mutableStateOf<String?>(null) }
    var sheetPanelHeightPx by remember(session) { mutableIntStateOf(0) }
    var quickBarSheetMounted by remember(session) { mutableStateOf(false) }
    var editorMenuSheetMounted by remember(session) { mutableStateOf(false) }
    var displaySettingsSheetMounted by remember(session) { mutableStateOf(false) }
    var quickBarEditingItem by remember(session) { mutableStateOf<EditorQuickBarItem?>(null) }
    var linkEditorRequest by remember(session) { mutableStateOf<LinkEditorRequest?>(null) }
    var linkEditorRequestId by remember(session) { mutableLongStateOf(0L) }
    var linkEditorAnchor by remember(session) { mutableStateOf<Rect?>(null) }
    var linkEditorVisible by remember(session) { mutableStateOf(false) }
    var linkEditorDismissId by remember(session) { mutableLongStateOf(0L) }
    var linkEditorPointerDownId by remember(session) { mutableLongStateOf(0L) }
    var linkEditorPointerDownPosition by remember(session) { mutableStateOf(Offset.Zero) }
    var hostOriginInRoot by remember { mutableStateOf(IntOffset.Zero) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var scrollViewportCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var quickBarTopInRoot by remember(session) { mutableStateOf<Float?>(null) }
    var topOverlayBottomPx by remember(session) { mutableStateOf(0f) }
    var showPassiveScrollbar by remember(session) { mutableStateOf(false) }
    var overlay by remember(session) { mutableStateOf<ArticleEditorOverlay?>(null) }
    var proposalAttentionCount by remember(session) { mutableStateOf(0) }
    var activeProposalBranch by remember(session) { mutableStateOf<ProposalBranch?>(null) }
    val editorFocusRequester = remember(session) { FocusRequester() }
    val titleFocusRequester = remember(session) { FocusRequester() }
    var lastFocusedField by remember(session) { mutableStateOf(EditorFocusTarget.BODY) }
    var bodyFocused by remember(session) { mutableStateOf(false) }
    var titleFocused by remember(session) { mutableStateOf(false) }
    val textGeometry = remember(session) { EditorTextGeometry() }
    val cursorDragTracker = remember(session) { CursorDragTracker() }
    var cursorDragActive by remember(session) { mutableStateOf(false) }
    val cursorDragPreview = remember(session) { mutableStateOf<CursorDragPreview?>(null) }
    var editorMenuOpen by remember(session) { mutableStateOf(false) }
    var displaySettingsOpen by remember(session) { mutableStateOf(false) }
    var formatToolbarExpanded by remember(session) { mutableStateOf(false) }
    var primaryFunctionMenuOpen by remember(session) { mutableStateOf(false) }
    var restoreEditorFocusAfterModal by remember(session) { mutableStateOf(false) }
    var restoreImeAfterModal by remember(session) { mutableStateOf(false) }
    var awaitingEditorImeRestore by remember(session) { mutableStateOf(false) }
    var pendingMenuAction by remember(session) { mutableStateOf<(() -> Unit)?>(null) }
    var pendingOverlayAfterKeyboard by remember(session) { mutableStateOf(false) }

    fun commitPendingTitle() {
        val latestTitle = titleState.text.toString()
        if (latestTitle != session.title) {
            lastLocalTitle = latestTitle
            session.updateTitle(latestTitle)
        }
    }

    fun switchEditorRoom(
        roomUuid: String,
        mainRoom: Boolean,
    ) {
        val next = "draft:$roomUuid"
        if (mainRoom) {
            mainRoomId = next
            activeRoomId = next
            currentOnMainRoomChanged.value(next)
        } else {
            activeRoomId = next
            currentOnProposalRoomOpened.value()
        }
    }

    fun updateQuickBarConfig(config: EditorQuickBarConfig) {
        val normalized = normalizeEditorQuickBarConfig(config)
        if (externalQuickBarConfig != null && externalQuickBarChange != null) {
            externalQuickBarChange(normalized)
        } else {
            localQuickBarConfig = normalized
        }
    }

    fun runQuickBarItem(item: EditorQuickBarItem) {
        executeEditorQuickBarItem(
            item = item,
            binding = session.binding,
            clipboard = editorClipboard,
            scrollState = editorScrollState,
            writable = session.isWritable,
            scope = interactionScope,
            focusRequester = editorFocusRequester,
        )
    }

    fun commitEditorStateAndRun(action: () -> Unit) {
        commitPendingTitle()
        session.binding.commitPendingPreview()
        action()
    }

    fun restoreLastEditorFocus() {
        when (lastFocusedField) {
            EditorFocusTarget.TITLE -> titleFocusRequester.requestFocus()
            EditorFocusTarget.BODY -> editorFocusRequester.requestFocus()
        }
    }

    fun prepareSheetPanel() {
        if (!usePureWriterChrome) return
        if (!quickBarDialogOpen && !editorMenuOpen && !displaySettingsOpen && !booksSheetOpen) {
            sheetScrollAnchorPx[0] = editorScrollState.value
        }
        if (sheetPanelHeightPx >= minimumImePanelHeightPx) return
        val currentImeHeight = imeInsets.getBottom(density)
        lastImeHeightPx[0] =
            updatedLastImeHeightPx(
                previousPx = lastImeHeightPx[0],
                currentPx = currentImeHeight,
                minimumImeHeightPx = minimumImePanelHeightPx,
            )
        sheetPanelHeightPx =
            resolveEditorSheetPanelHeight(
                currentImeHeightPx = currentImeHeight,
                lastImeHeightPx = lastImeHeightPx[0],
                fallbackPanelHeightPx = fallbackPanelHeightPx,
                minimumImeHeightPx = minimumImePanelHeightPx,
            )
    }

    fun sheetActive(): Boolean =
        quickBarDialogOpen ||
            editorMenuOpen ||
            displaySettingsOpen ||
            booksSheetOpen ||
            quickBarSheetMounted ||
            editorMenuSheetMounted ||
            displaySettingsSheetMounted ||
            booksSheetMounted

    fun imeHandoffActive(): Boolean = restoreImeAfterModal || awaitingEditorImeRestore

    fun openEditorMenu() {
        prepareSheetPanel()
        restoreEditorFocusAfterModal = bodyFocused || titleFocused
        restoreImeAfterModal = keyboardVisible
        awaitingEditorImeRestore = false
        editorMenuOpen = true
    }

    fun openDisplaySettings() {
        prepareSheetPanel()
        restoreEditorFocusAfterModal = bodyFocused || titleFocused
        restoreImeAfterModal = keyboardVisible
        awaitingEditorImeRestore = false
        displaySettingsOpen = true
    }

    fun openBooksSheet() {
        prepareSheetPanel()
        restoreEditorFocusAfterModal = bodyFocused || titleFocused
        restoreImeAfterModal = keyboardVisible
        awaitingEditorImeRestore = false
        booksSheetOpen = true
    }

    fun submitCreateBook() {
        val title = createBookTitle.trim()
        if (title.isEmpty() || creatingBook) return
        creatingBook = true
        createBookError = null
        interactionScope.launch {
            try {
                val created = spaceRepository.create(title)
                books = (books.orEmpty() + created).distinctBy { it.id }
                createBookDialogOpen = false
                createBookTitle = ""
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                createBookError = strings.spaceErrorCreateSpace
            } finally {
                creatingBook = false
            }
        }
    }

    fun openQuickBarItemDialog(item: EditorQuickBarItem?) {
        prepareSheetPanel()
        quickBarEditingItem = item
        restoreEditorFocusAfterModal = bodyFocused || titleFocused
        restoreImeAfterModal = keyboardVisible
        awaitingEditorImeRestore = false
        quickBarDialogOpen = true
    }

    fun launchAfterKeyboardHidden(afterHidden: () -> Unit) {
        if (!keyboardVisible || !usePureWriterChrome) {
            afterHidden()
            return
        }
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        interactionScope.launch {
            withTimeoutOrNull(600L) {
                snapshotFlow { imeInsets.getBottom(density) }.first { it == 0 }
            }
            afterHidden()
        }
    }

    fun cursorDragTopLimitPx(): Float = hostOriginInRoot.y + with(density) { (statusBarTop + 108.dp).toPx() }

    fun cursorDragBottomLimitPx(): Float {
        val fallback = hostOriginInRoot.y + hostSize.height.toFloat()
        val anchor = (quickBarTopInRoot ?: fallback) - with(density) { 16.dp.toPx() }
        return anchor.coerceAtLeast(cursorDragTopLimitPx() + 1f)
    }

    fun startCursorDrag(fingerRoot: Offset) {
        val selection = session.binding.snapshot.selection
        if (!selection.isCollapsed) return
        val selectionOffset = selection.focus
        val caret = textGeometry.caretBoundsForRawOffset(selectionOffset)
        val bounds = textGeometry.boundsInRoot()
        val topLimit = cursorDragTopLimitPx()
        val bottomLimit = cursorDragBottomLimitPx()
        val caretHeightPx =
            ((caret?.bottom ?: 0f) - (caret?.top ?: 0f)).takeIf { it > 0f }
                ?: with(density) { 24.dp.toPx() }
        val initialVirtual =
            if (caret != null) {
                val x = caret.left.coerceIn(bounds?.left ?: caret.left, bounds?.right ?: caret.left)
                val y = caret.center.y.coerceIn(topLimit, bottomLimit)
                Offset(x, y)
            } else {
                fingerRoot
            }
        cursorDragTracker.virtualRoot = initialVirtual
        cursorDragTracker.lastFingerRoot = fingerRoot
        cursorDragTracker.lastMoveMark = TimeSource.Monotonic.markNow()
        cursorDragTracker.speedDpPerSec = 0f
        cursorDragTracker.caretHeightPx = caretHeightPx
        cursorDragActive = true
        cursorDragPreview.value = CursorDragPreview(initialVirtual, caretHeightPx)
    }

    fun moveCursorDrag(fingerRoot: Offset) {
        if (!cursorDragActive) return
        val delta = fingerRoot - cursorDragTracker.lastFingerRoot
        if (delta == Offset.Zero) return
        val now = TimeSource.Monotonic.markNow()
        val previousMark = cursorDragTracker.lastMoveMark
        cursorDragTracker.lastFingerRoot = fingerRoot
        cursorDragTracker.lastMoveMark = now
        if (previousMark != null) {
            val elapsedSeconds = (now - previousMark).inWholeNanoseconds / 1_000_000_000f
            cursorDragTracker.speedDpPerSec =
                updateCursorDragSpeed(
                    previousSpeedDpPerSec = cursorDragTracker.speedDpPerSec,
                    fingerDelta = delta,
                    elapsedSeconds = elapsedSeconds,
                    density = density.density,
                )
        } else {
            cursorDragTracker.speedDpPerSec = 0f
        }
        val gain = cursorDragGain(cursorDragTracker.speedDpPerSec)
        val bounds = textGeometry.boundsInRoot()
        val result =
            moveCursorDragVirtualRoot(
                currentRoot = cursorDragTracker.virtualRoot,
                fingerDelta = delta,
                gain = gain,
                minX = bounds?.left,
                maxX = bounds?.right,
                topLimit = cursorDragTopLimitPx(),
                bottomLimit = cursorDragBottomLimitPx(),
            )
        cursorDragTracker.virtualRoot = result.virtualRoot
        if (result.scrollDelta != 0f) {
            editorScrollState.dispatchRawDelta(result.scrollDelta)
        }
        if (cursorDragPreview.value != null) {
            cursorDragPreview.value =
                CursorDragPreview(result.virtualRoot, cursorDragTracker.caretHeightPx)
        }
    }

    fun cancelCursorDrag() {
        cursorDragActive = false
        cursorDragPreview.value = null
        cursorDragTracker.speedDpPerSec = 0f
        cursorDragTracker.lastMoveMark = null
    }

    fun finishCursorDrag() {
        if (!cursorDragActive) return
        val mapped = textGeometry.rawOffsetForRootPosition(cursorDragTracker.virtualRoot)
        cursorDragActive = false
        cursorDragPreview.value = null
        cursorDragTracker.speedDpPerSec = 0f
        cursorDragTracker.lastMoveMark = null
        session.binding.commitPendingPreview()
        if (mapped != null) {
            val length = session.binding.snapshot.document.text.length
            val clamped = mapped.coerceIn(0, length)
            session.binding.performCommand { setSelection(clamped, clamped) }
        }
        restoreLastEditorFocus()
    }

    suspend fun ensureCaretAboveQuickBar() {
        if (
            !usePureWriterChrome ||
            cursorDragActive ||
            !editorCaretEnsureAllowed(
                keyboardVisible = keyboardVisible,
                bodyFocused = bodyFocused,
                sheetActive = sheetActive(),
                imeHandoffActive = imeHandoffActive(),
            )
        ) {
            return
        }
        repeat(2) {
            withFrameNanos {}
            if (
                cursorDragActive ||
                !editorCaretEnsureAllowed(
                    keyboardVisible = keyboardVisible,
                    bodyFocused = bodyFocused,
                    sheetActive = sheetActive(),
                    imeHandoffActive = imeHandoffActive(),
                )
            ) {
                return
            }
            val selection = session.binding.snapshot.selection
            val caret = textGeometry.caretBoundsForRawOffset(selection.focus) ?: return
            val target =
                editorCaretBottomScrollTarget(
                    currentScrollPx = editorScrollState.value,
                    maxScrollPx = editorScrollState.maxValue,
                    caretBottomPx = caret.bottom,
                    quickBarTopPx =
                        quickBarTopInRoot ?: (hostOriginInRoot.y + hostSize.height.toFloat()),
                    clearancePx = with(density) { 6.dp.toPx() },
                )
            if (target == editorScrollState.value) return
            editorScrollState.animateScrollTo(
                target,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
            )
        }
    }

    fun handleEditorBack() {
        when {
            (quickBarSheetMounted || editorMenuSheetMounted || displaySettingsSheetMounted || booksSheetMounted) &&
                !quickBarDialogOpen &&
                !editorMenuOpen &&
                !displaySettingsOpen &&
                !booksSheetOpen -> {
                // A closing sheet is still animating out; swallow repeated back presses.
            }

            linkEditorVisible || linkEditorRequest != null -> {
                if (linkEditorRequest != null) linkEditorRequest = null
                linkEditorDismissId += 1L
            }

            primaryFunctionMenuOpen -> {
                primaryFunctionMenuOpen = false
            }

            quickBarDialogOpen -> {
                // Let the sheet finish its dismiss animation before clearing state and restoring focus.
                quickBarDialogOpen = false
            }

            editorMenuOpen -> {
                editorMenuOpen = false
            }

            displaySettingsOpen -> {
                displaySettingsOpen = false
            }

            booksSheetOpen -> {
                booksSheetOpen = false
            }

            formatToolbarExpanded -> {
                formatToolbarExpanded = false
            }

            onBack != null -> {
                commitPendingTitle()
                session.binding.commitPendingPreview()
                onBack()
            }
        }
    }

    fun moveQuickBarItem(
        item: EditorQuickBarItem,
        delta: Int,
    ) {
        val items = moveEditorQuickBarItem(currentQuickBarConfig.items, item.id, delta)
        if (items == currentQuickBarConfig.items) return
        updateQuickBarConfig(currentQuickBarConfig.copy(items = items))
    }

    fun deleteQuickBarItem(item: EditorQuickBarItem) {
        updateQuickBarConfig(
            currentQuickBarConfig.copy(items = currentQuickBarConfig.items.filterNot { it.id == item.id }),
        )
    }

    fun runPrimaryFunction() {
        primaryFunctionMenuOpen = false
        when (currentQuickBarConfig.primaryFunction) {
            EditorQuickBarPrimaryFunction.FORMAT_OPTIONS -> {
                if (!session.isReadOnlyRoom && currentQuickBarConfig.showFormatToolbar) {
                    formatToolbarExpanded = !formatToolbarExpanded
                } else {
                    openDisplaySettings()
                }
            }

            EditorQuickBarPrimaryFunction.INSERT_IMAGE -> {
                when {
                    !session.isWritable || session.isReadOnlyRoom -> {
                        editorNotice = strings.articleEditorHostNoticeCannotEdit
                    }

                    imageUploadUrl == null || token == null -> {
                        editorNotice = strings.articleEditorHostNoticeLoginToUpload
                    }

                    else -> {
                        imagePicker.launch()
                    }
                }
            }

            EditorQuickBarPrimaryFunction.HISTORY -> {
                if (session.isReadOnlyRoom) {
                    openEditorMenu()
                } else if (activeRoomId != mainRoomId) {
                    openEditorMenu()
                } else {
                    commitEditorStateAndRun {}
                    restoreEditorFocusAfterModal = bodyFocused || titleFocused
                    restoreImeAfterModal = keyboardVisible
                    awaitingEditorImeRestore = false
                    pendingOverlayAfterKeyboard = true
                    launchAfterKeyboardHidden {
                        pendingOverlayAfterKeyboard = false
                        overlay = ArticleEditorOverlay.History
                    }
                }
            }

            EditorQuickBarPrimaryFunction.PROPOSALS -> {
                commitEditorStateAndRun {}
                restoreEditorFocusAfterModal = bodyFocused || titleFocused
                restoreImeAfterModal = keyboardVisible
                awaitingEditorImeRestore = false
                pendingOverlayAfterKeyboard = true
                launchAfterKeyboardHidden {
                    pendingOverlayAfterKeyboard = false
                    overlay = ArticleEditorOverlay.Proposals(initialBranchId = activeProposalBranch?.id)
                }
            }

            EditorQuickBarPrimaryFunction.TOOL_PANEL -> {
                openEditorMenu()
            }
        }
    }
    LaunchedEffect(
        session,
        recoveryActor,
        activeRoomId,
        session.isConnected,
        session.isAuthenticated,
        session.isRevoked,
    ) {
        if (
            overlay != null ||
            !session.isConnected ||
            !session.isAuthenticated ||
            session.isRevoked
        ) {
            return@LaunchedEffect
        }
        var failures = 0
        while (isActive) {
            val data =
                try {
                    parseArticleHistoryList(
                        session.historyCommand {
                            put("action", "list")
                        },
                    )
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    null
                }
            if (data != null) {
                proposalAttentionCount = proposalAttentionCount(data, recoveryActor)
                activeProposalBranch =
                    data.findProposalForRoom(activeRoomId)
                        ?: if (session.isReadOnlyRoom) data.findProposalForReviewRoom(activeRoomId) else null
                return@LaunchedEffect
            }
            failures++
            if (failures >= 3) return@LaunchedEffect
            delay(1500L * failures)
            if (!session.isConnected || !session.isAuthenticated || session.isRevoked) {
                return@LaunchedEffect
            }
        }
    }
    val connectionUi = rememberNativeEditorConnectionUi(session, appForegrounded)
    val modeLabel =
        when {
            session.isReadOnlyRoom -> strings.articleEditorModeReadonlyReview
            session.authorizedScope == "readonly" -> strings.articleEditorModeReadonly
            else -> null
        }
    val sessionNotice =
        session.statusNotice?.let { notice ->
            when (notice) {
                NativeEditorStatusNotice.INITIAL_DOCUMENT_INVALID -> {
                    strings.articleEditorHostNoticeInitialDocumentInvalid
                }
            }
        }
    val statusText =
        listOfNotNull(modeLabel, connectionUi.statusText ?: sessionNotice)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { null }
    val statusColor =
        if (connectionUi.isRevoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val uploadNotice = editorNotice ?: if (uploadingImage) strings.articleEditorHostUploadingImage else null
    val checkpointText = uploadNotice ?: checkpointLabel(session, strings)
    val checkpointColor =
        if (editorNotice != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val linkEditorPointerTracking = rememberUpdatedState(linkEditorVisible || linkEditorRequest != null)

    val anyEditorSheetOpen = quickBarDialogOpen || editorMenuOpen || displaySettingsOpen || booksSheetOpen
    val anyEditorSheetMounted =
        quickBarSheetMounted || editorMenuSheetMounted || displaySettingsSheetMounted || booksSheetMounted
    val editorPanelActive = anyEditorSheetOpen || anyEditorSheetMounted || awaitingEditorImeRestore
    val sheetImeHandoffActive = restoreImeAfterModal || awaitingEditorImeRestore
    val showQuickBar =
        currentQuickBarConfig.showQuickBar &&
            editorQuickBarShouldShow(
                keyboardVisible = keyboardVisible,
                editorPanelActive = editorPanelActive,
                handoffActive = sheetImeHandoffActive,
            ) &&
            (bodyFocused || titleFocused || editorPanelActive)
    val hideChromeDuringModalTransition =
        pendingOverlayAfterKeyboard ||
            awaitingEditorImeRestore ||
            restoreEditorFocusAfterModal ||
            restoreImeAfterModal ||
            anyEditorSheetOpen ||
            anyEditorSheetMounted
    val showBottomChrome = !keyboardVisible && !hideChromeDuringModalTransition
    val showFormatToolbar =
        formatToolbarExpanded &&
            currentQuickBarConfig.showFormatToolbar &&
            !session.isReadOnlyRoom &&
            keyboardVisible
    val hasRoomBanner = session.isReadOnlyRoom || activeRoomId != mainRoomId
    val contentTopPadding =
        maxOf(
            statusBarTop + 96.dp,
            with(density) { topOverlayBottomPx.toDp() } + 16.dp,
        )
    val contentBottomPadding = navigationBarBottom + 96.dp
    val quickBarBottomPadding = if (usePureWriterChrome) 4.dp else 12.dp
    val noticeBottomPadding =
        when {
            showQuickBar -> 76.dp
            showBottomChrome -> navigationBarBottom + 96.dp
            else -> 24.dp
        }
    val editorBackState = rememberNavigationEventState(NavigationEventInfo.None)
    val reserveSheetInset =
        editorShouldReserveSheetInset(
            keyboardVisible = keyboardVisible,
            restoreImeAfterModal = restoreImeAfterModal,
            awaitingEditorImeRestore = awaitingEditorImeRestore,
        )
    val contentWindowInsets =
        remember(imeInsets, sheetPanelHeightPx, reserveSheetInset) {
            object : WindowInsets {
                override fun getLeft(
                    density: Density,
                    layoutDirection: LayoutDirection,
                ): Int = imeInsets.getLeft(density, layoutDirection)

                override fun getTop(density: Density): Int = imeInsets.getTop(density)

                override fun getRight(
                    density: Density,
                    layoutDirection: LayoutDirection,
                ): Int = imeInsets.getRight(density, layoutDirection)

                override fun getBottom(density: Density): Int =
                    maxOf(
                        imeInsets.getBottom(density),
                        if (reserveSheetInset) sheetPanelHeightPx else 0,
                    )
            }
        }
    LaunchedEffect(anyEditorSheetOpen, anyEditorSheetMounted, awaitingEditorImeRestore, keyboardVisible) {
        if (!anyEditorSheetOpen && !anyEditorSheetMounted && !awaitingEditorImeRestore && sheetPanelHeightPx != 0) {
            sheetPanelHeightPx = 0
            sheetScrollAnchorPx[0] = -1
        }
    }

    NavigationBackHandler(
        state = editorBackState,
        isBackEnabled =
            usePureWriterChrome &&
                (
                    linkEditorVisible ||
                        linkEditorRequest != null ||
                        primaryFunctionMenuOpen ||
                        quickBarDialogOpen ||
                        editorMenuOpen ||
                        displaySettingsOpen ||
                        booksSheetOpen ||
                        anyEditorSheetMounted ||
                        formatToolbarExpanded ||
                        onBack != null
                ),
        onBackCompleted = ::handleEditorBack,
    )

    LaunchedEffect(keyboardVisible, currentQuickBarConfig.showFormatToolbar) {
        formatToolbarExpanded =
            editorFormatToolbarAutoExpand(
                keyboardVisible = keyboardVisible,
                showFormatToolbar = currentQuickBarConfig.showFormatToolbar,
            )
        if (!keyboardVisible && cursorDragActive) cancelCursorDrag()
    }
    LaunchedEffect(showQuickBar) {
        if (!showQuickBar) {
            primaryFunctionMenuOpen = false
            quickBarTopInRoot = null
            if (cursorDragActive) cancelCursorDrag()
        }
    }
    LaunchedEffect(booksSheetOpen, booksReloadToken) {
        if (!booksSheetOpen) return@LaunchedEffect
        booksLoading = true
        booksLoadFailed = false
        try {
            books =
                spaceRepository
                    .list(mine = true)
                    .sortedBy { book -> if (book.role == null || book.role == SpaceRole.OWNER) 0 else 1 }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            booksLoadFailed = true
        } finally {
            booksLoading = false
        }
    }
    LaunchedEffect(hasRoomBanner) {
        if (!hasRoomBanner) {
            topOverlayBottomPx = 0f
        }
    }
    LaunchedEffect(
        session,
        usePureWriterChrome,
        keyboardVisible,
        bodyFocused,
        anyEditorSheetOpen,
        anyEditorSheetMounted,
        restoreImeAfterModal,
        awaitingEditorImeRestore,
    ) {
        if (
            !usePureWriterChrome ||
            !editorCaretEnsureAllowed(
                keyboardVisible = keyboardVisible,
                bodyFocused = bodyFocused,
                sheetActive = anyEditorSheetOpen || anyEditorSheetMounted,
                imeHandoffActive = restoreImeAfterModal || awaitingEditorImeRestore,
            )
        ) {
            return@LaunchedEffect
        }
        snapshotFlow {
            CaretVisibilityInput(
                selection = session.binding.snapshot.selection,
                quickBarTop = quickBarTopInRoot,
                hostOriginY = hostOriginInRoot.y,
                hostHeight = hostSize.height,
            )
        }.collectLatest { input ->
            if (suppressCaretEnsureAfterRestore[0]) {
                if (input.selection != suppressedCaretSelection.value) {
                    suppressCaretEnsureAfterRestore[0] = false
                    suppressedCaretSelection.value = null
                } else {
                    return@collectLatest
                }
            }
            ensureCaretAboveQuickBar()
        }
    }
    LaunchedEffect(editorScrollState, usePureWriterChrome) {
        if (!usePureWriterChrome) return@LaunchedEffect
        var initial = true
        snapshotFlow { editorScrollState.value }.collectLatest {
            if (initial) {
                initial = false
                return@collectLatest
            }
            showPassiveScrollbar = true
            delay(750L)
            showPassiveScrollbar = false
        }
    }
    LaunchedEffect(
        anyEditorSheetOpen,
        restoreEditorFocusAfterModal,
        restoreImeAfterModal,
        pendingMenuAction,
        pendingOverlayAfterKeyboard,
        overlay,
    ) {
        if (
            anyEditorSheetOpen ||
            (!restoreEditorFocusAfterModal && !restoreImeAfterModal) ||
            pendingMenuAction != null ||
            pendingOverlayAfterKeyboard ||
            overlay != null
        ) {
            return@LaunchedEffect
        }
        // Restore synchronously before clearing the flags so a key-driven restart cannot
        // cancel the handoff between focus and keyboard restoration.
        val showIme = restoreImeAfterModal
        awaitingEditorImeRestore = showIme
        if (showIme) {
            suppressCaretEnsureAfterRestore[0] = true
            suppressedCaretSelection.value = session.binding.snapshot.selection
        }
        restoreEditorFocusAfterModal = false
        restoreImeAfterModal = false
        // Re-focus while an inline sheet is still dismissing so the keyboard rises in sync.
        val needsFocusRestore = !bodyFocused && !titleFocused
        if (needsFocusRestore) {
            restoreLastEditorFocus()
            val scrollAnchor = sheetScrollAnchorPx[0]
            if (scrollAnchor >= 0) {
                // Focus restoration can trigger Compose's bring-into-view scroll; keep the
                // article visually anchored where it was when the sheet opened.
                interactionScope.launch {
                    withFrameNanos {}
                    withFrameNanos {}
                    editorScrollState.scrollTo(scrollAnchor.coerceIn(0, editorScrollState.maxValue))
                }
            }
        }
        if (showIme) {
            keyboardController?.show()
        }
    }
    LaunchedEffect(awaitingEditorImeRestore, anyEditorSheetOpen, pendingOverlayAfterKeyboard, overlay) {
        if (!awaitingEditorImeRestore) return@LaunchedEffect
        if (anyEditorSheetOpen || pendingOverlayAfterKeyboard || overlay != null) {
            awaitingEditorImeRestore = false
            return@LaunchedEffect
        }
        val targetHeight = sheetPanelHeightPx.coerceAtLeast(1)
        var waitedMillis = 0L
        var lastImeHeight = -1
        while (waitedMillis < 1200L) {
            delay(50L)
            waitedMillis += 50L
            if (!awaitingEditorImeRestore) return@LaunchedEffect
            val imeHeight = imeInsets.getBottom(density)
            // Keep the reserved panel space until the keyboard has actually finished rising;
            // releasing it as soon as ime > 0 would drop the text before the keyboard pushes it back.
            if (imeHeight >= targetHeight || (waitedMillis >= 500L && imeHeight > 0 && imeHeight == lastImeHeight)) {
                awaitingEditorImeRestore = false
                return@LaunchedEffect
            }
            lastImeHeight = imeHeight
            // A show issued right before an IME hide can be swallowed on some keyboards.
            keyboardController?.show()
        }
        awaitingEditorImeRestore = false
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(contentWindowInsets)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .onGloballyPositioned { coordinates ->
                    val origin = coordinates.positionInRoot()
                    val originOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
                    if (hostOriginInRoot != originOffset) hostOriginInRoot = originOffset
                    if (hostSize != coordinates.size) hostSize = coordinates.size
                }.pointerInput(session) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Press && linkEditorPointerTracking.value) {
                                val pressed = event.changes.firstOrNull { it.pressed } ?: continue
                                linkEditorPointerDownId += 1L
                                linkEditorPointerDownPosition = pressed.position
                            }
                        }
                    }
                }.onPreviewKeyEvent { event ->
                    if (
                        anyEditorSheetOpen ||
                        anyEditorSheetMounted
                    ) {
                        true
                    } else if (
                        linkEditorVisible &&
                        event.type == KeyEventType.KeyDown &&
                        event.key == Key.Escape
                    ) {
                        linkEditorDismissId += 1L
                        true
                    } else {
                        false
                    }
                },
    ) {
        if (usePureWriterChrome) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides EditorNoopBringIntoViewSpec) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val contentLayout =
                        editorContentColumnLayout(
                            mode = currentQuickBarConfig.contentWidth,
                            availableWidth = maxWidth,
                        )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { scrollViewportCoordinates = it }
                                .pointerInput(session) {
                                    detectTapGestures { tapOffset ->
                                        val rootPosition =
                                            scrollViewportCoordinates
                                                ?.takeIf { it.isAttached }
                                                ?.localToRoot(tapOffset)
                                        val bodyBottom = textGeometry.boundsInRoot()?.bottom ?: return@detectTapGestures
                                        if (rootPosition == null || !bodyTapTargetsEditor(rootPosition.y, bodyBottom)) {
                                            return@detectTapGestures
                                        }
                                        val rawOffset =
                                            textGeometry.rawOffsetForRootPosition(rootPosition)
                                        if (rawOffset != null) {
                                            session.binding.commitPendingPreview()
                                            session.binding.performCommand {
                                                setSelection(rawOffset, rawOffset)
                                            }
                                        }
                                        lastFocusedField = EditorFocusTarget.BODY
                                        editorFocusRequester.requestFocus()
                                    }
                                }.verticalScroll(editorScrollState),
                    ) {
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .then(
                                        if (contentLayout.maxWidth != null) {
                                            Modifier.widthIn(max = contentLayout.maxWidth)
                                        } else {
                                            Modifier
                                        },
                                    ).fillMaxWidth()
                                    .padding(horizontal = contentLayout.horizontalPadding)
                                    .padding(top = contentTopPadding, bottom = contentBottomPadding),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 18.dp, bottom = 4.dp),
                            ) {
                                EditorTitlePlaceholder(
                                    titleState = titleState,
                                    text = strings.articleEditorHostTitlePlaceholder,
                                    style = style,
                                )
                                BasicTextField(
                                    state = titleState,
                                    readOnly = !session.isWritable,
                                    textStyle =
                                        style.heading(1).copy(
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                        ),
                                    keyboardOptions =
                                        KeyboardOptions(
                                            autoCorrectEnabled = false,
                                            imeAction = ImeAction.Next,
                                        ),
                                    onKeyboardAction =
                                        KeyboardActionHandler {
                                            lastFocusedField = EditorFocusTarget.BODY
                                            editorFocusRequester.requestFocus()
                                        },
                                    cursorBrush = SolidColor(style.colors.accent),
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .focusRequester(titleFocusRequester)
                                            .onFocusChanged { state ->
                                                titleFocused = state.isFocused
                                                if (state.isFocused) {
                                                    lastFocusedField = EditorFocusTarget.TITLE
                                                }
                                            },
                                )
                            }
                            TiptapNativeEditor(
                                binding = session.binding,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                style = style,
                                readOnly = !session.isWritable,
                                placeholder = strings.articleEditorHostContentPlaceholder,
                                remoteCursorsProvider = { session.remoteCursors },
                                clipboard = editorClipboard,
                                focusRequester = editorFocusRequester,
                                geometry = textGeometry,
                                reserveTrailingGutter = false,
                                onShortcutKeyEvent = { event ->
                                    handleEditorQuickBarKeyEvent(
                                        event = event,
                                        items = currentQuickBarConfig.items,
                                        compositionActive = session.binding.state.composition != null,
                                        onExecute = ::runQuickBarItem,
                                        tracker = quickBarKeyTracker,
                                    )
                                },
                                onFocusChanged = { focused ->
                                    bodyFocused = focused
                                    if (focused) {
                                        lastFocusedField = EditorFocusTarget.BODY
                                    } else {
                                        quickBarKeyTracker.clearShortcuts()
                                    }
                                },
                                onLinkClick =
                                    if (session.isWritable && !session.isReadOnlyRoom && currentQuickBarConfig.showFormatToolbar) {
                                        { link ->
                                            formatToolbarExpanded = true
                                            linkEditorRequestId += 1L
                                            linkEditorRequest =
                                                LinkEditorRequest(
                                                    id = linkEditorRequestId,
                                                    href = link.href,
                                                    autoFocusInput = false,
                                                    toggle = false,
                                                )
                                        }
                                    } else {
                                        null
                                    },
                            )
                        }
                    }
                    val recoveredNotice = connectionUi.recoveredNotice
                    if (recoveredNotice != null || errorMessage != null || uploadNotice != null || statusText != null) {
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = noticeBottomPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (statusText != null) {
                                EditorChromeGlassSurface(shape = RoundedCornerShape(50)) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                            if (uploadNotice != null) {
                                HostNoticePill(
                                    text = uploadNotice,
                                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                )
                            }
                            if (errorMessage != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    tonalElevation = 2.dp,
                                ) {
                                    Text(
                                        text = errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier =
                                            Modifier
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                                .semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                            }
                            if (recoveredNotice != null) {
                                HostNoticePill(
                                    text = recoveredNotice,
                                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                )
                            }
                        }
                    }
                    if (showPassiveScrollbar) {
                        val viewportHeightPx = with(density) { maxHeight.roundToPx() }
                        EditorScrollbar(
                            scrollState = editorScrollState,
                            viewportHeightPx = viewportHeightPx,
                            thumbColor = style.colors.muted.copy(alpha = 0.35f),
                            interactive = false,
                            thumbInset = 1.dp,
                            minThumbHeight = 32.dp,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(4.dp),
                        )
                    }
                }
                Box(
                    modifier =
                        Modifier.matchParentSize().drawBehind {
                            val preview = cursorDragPreview.value ?: return@drawBehind
                            val viewport = scrollViewportCoordinates ?: return@drawBehind
                            if (!viewport.isAttached) return@drawBehind
                            val origin = viewport.localToRoot(Offset.Zero)
                            val x = preview.positionInRoot.x - origin.x
                            val centerY = preview.positionInRoot.y - origin.y
                            val halfHeight = preview.caretHeightPx / 2f
                            drawLine(
                                color = style.colors.content,
                                start = Offset(x, centerY - halfHeight),
                                end = Offset(x, centerY + halfHeight),
                                strokeWidth = 3.dp.toPx(),
                            )
                        },
                )
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onBack != null) {
                        EditorFloatingBackButton(
                            onClick = {
                                commitPendingTitle()
                                session.binding.commitPendingPreview()
                                onBack()
                            },
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AnimatedContent(
                            targetState = showFormatToolbar,
                            transitionSpec = {
                                (
                                    fadeIn(animationSpec = tween(190)) +
                                        scaleIn(
                                            animationSpec = tween(230),
                                            initialScale = 0.94f,
                                        ) +
                                        slideInVertically(animationSpec = tween(230)) { height ->
                                            -height / 10
                                        }
                                ) togetherWith
                                    (
                                        fadeOut(animationSpec = tween(120)) +
                                            scaleOut(
                                                animationSpec = tween(160),
                                                targetScale = 0.96f,
                                            ) +
                                            slideOutVertically(animationSpec = tween(160)) { height ->
                                                height / 12
                                            }
                                    )
                            },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                            contentAlignment = Alignment.CenterEnd,
                            label = "EditorTopFormatToolbar",
                        ) { formatting ->
                            if (formatting) {
                                EditorFloatingFormatToolbar(
                                    binding = session.binding,
                                    enabled = session.isWritable && !session.isReadOnlyRoom,
                                    editorFocusRequester = editorFocusRequester,
                                    onRequestImage =
                                        if (imageUploadUrl != null) {
                                            { imagePicker.launch() }
                                        } else {
                                            null
                                        },
                                    onLinkEditorToggle = { href ->
                                        linkEditorRequestId += 1L
                                        linkEditorRequest =
                                            LinkEditorRequest(
                                                id = linkEditorRequestId,
                                                href = href,
                                                autoFocusInput = true,
                                                toggle = true,
                                            )
                                    },
                                    onLinkEditorAnchorChanged = { anchor ->
                                        if (linkEditorAnchor != anchor) linkEditorAnchor = anchor
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    EditorFloatingTopCapsule(
                                        badgeLabel = strings.articleEditorChromeBadge,
                                        onBadgeClick = { openDisplaySettings() },
                                        onMoreClick = { openEditorMenu() },
                                        badgeCount = proposalAttentionCount,
                                    )
                                }
                            }
                        }
                        EditorCursorPositionCounter(
                            binding = session.binding,
                        )
                    }
                }
                val overlayContentVisible = hasRoomBanner
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 94.dp, start = 12.dp, end = 12.dp)
                            .then(
                                if (overlayContentVisible) {
                                    Modifier.onGloballyPositioned { coordinates ->
                                        val bottom =
                                            coordinates.positionInRoot().y +
                                                coordinates.size.height -
                                                hostOriginInRoot.y
                                        if (topOverlayBottomPx != bottom) topOverlayBottomPx = bottom
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (session.isReadOnlyRoom) {
                        val branch = activeProposalBranch
                        EditorRoomBanner(
                            icon = Icons.Outlined.Lock,
                            text =
                                branch?.let { strings.articleEditorHostReadonlyReviewBranch(it.displayName(strings)) }
                                    ?: strings.articleEditorModeReadonlyReview,
                            badge = branch?.let { { ProposalStatusBadge(it.status()) } },
                            actions = {
                                BannerActionButton(
                                    label = strings.articleEditorHostReviewProposal,
                                    onClick = {
                                        overlay = ArticleEditorOverlay.Proposals(initialBranchId = branch?.id)
                                    },
                                )
                            },
                        )
                    } else if (activeRoomId != mainRoomId) {
                        val branch = activeProposalBranch
                        EditorRoomBanner(
                            icon = Icons.AutoMirrored.Outlined.AltRoute,
                            text =
                                branch?.let { strings.articleEditorHostEditingProposal(it.displayName(strings)) }
                                    ?: strings.articleEditorHostEditingProposalBranch,
                            badge = branch?.let { { ProposalStatusBadge(it.status()) } },
                            actions = {
                                if (branch != null) {
                                    BannerActionButton(
                                        label = strings.articleEditorHostViewProposal,
                                        onClick = {
                                            overlay = ArticleEditorOverlay.Proposals(initialBranchId = branch.id)
                                        },
                                    )
                                }
                                val mainRoom = mainRoomId
                                if (mainRoom != null) {
                                    BannerActionButton(
                                        label = strings.articleEditorHostBackToMain,
                                        onClick = {
                                            activeRoomId = mainRoom
                                            currentOnMainRoomChanged.value(mainRoom)
                                        },
                                    )
                                }
                            },
                        )
                    }
                }
                AnimatedVisibility(
                    visible = showBottomChrome,
                    enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        EditorDocumentChip(
                            binding = session.binding,
                            title =
                                titleState.text
                                    .toString()
                                    .ifBlank { session.title }
                                    .ifBlank { strings.articleEditorChromeUntitled },
                            checkpointText = checkpointText,
                            onClick = { openBooksSheet() },
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        EditorFloatingAddButton(
                            canEdit = !session.isReadOnlyRoom,
                            canSave = canSave,
                            canPublish = canPublish,
                            onSaveVersion = { commitEditorStateAndRun(onSaveVersion) },
                            onPublish = { commitEditorStateAndRun(onPublish) },
                            onOpenDisplaySettings = { openDisplaySettings() },
                            onOpenMenu = { openEditorMenu() },
                        )
                    }
                }
                AnimatedVisibility(
                    visible = showQuickBar,
                    enter = fadeIn(tween(140)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                ) {
                    PureWriterQuickBar(
                        items = currentQuickBarConfig.items,
                        primaryFunction = currentQuickBarConfig.primaryFunction,
                        onPrimaryExecute = ::runPrimaryFunction,
                        onPrimaryLongClick = { primaryFunctionMenuOpen = true },
                        onCursorDragStart = { rootPosition -> startCursorDrag(rootPosition) },
                        onCursorDragMove = { rootPosition -> moveCursorDrag(rootPosition) },
                        onCursorDragEnd = { finishCursorDrag() },
                        onExecute = ::runQuickBarItem,
                        onAdd = { openQuickBarItemDialog(null) },
                        onEdit = { item -> openQuickBarItemDialog(item) },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = quickBarBottomPadding)
                                .onGloballyPositioned { coordinates ->
                                    val top = coordinates.positionInRoot().y
                                    if (quickBarTopInRoot != top) quickBarTopInRoot = top
                                },
                        writable = session.isWritable,
                        onRestoreEditorFocus = { editorFocusRequester.requestFocus() },
                        scrollState = quickBarScrollState,
                        canStartCursorDrag = { session.binding.snapshot.selection.isCollapsed },
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!session.isReadOnlyRoom && currentQuickBarConfig.showFormatToolbar) {
                    TiptapEditorToolbar(
                        binding = session.binding,
                        enabled = session.isWritable && !session.isReadOnlyRoom,
                        editorFocusRequester = editorFocusRequester,
                        onRequestImage =
                            if (imageUploadUrl != null) {
                                { imagePicker.launch() }
                            } else {
                                null
                            },
                        onLinkEditorToggle = { href ->
                            linkEditorRequestId += 1L
                            linkEditorRequest =
                                LinkEditorRequest(
                                    id = linkEditorRequestId,
                                    href = href,
                                    autoFocusInput = true,
                                    toggle = true,
                                )
                        },
                        onLinkEditorAnchorChanged = { anchor ->
                            if (linkEditorAnchor != anchor) linkEditorAnchor = anchor
                        },
                    )
                }
                if (session.isReadOnlyRoom) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text =
                                    activeProposalBranch?.let {
                                        strings.articleEditorHostReadonlyReviewBranch(it.displayName(strings))
                                    } ?: strings.articleEditorModeReadonlyReview,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            activeProposalBranch?.let { ProposalStatusBadge(it.status()) }
                            TextButton(
                                onClick = {
                                    overlay = ArticleEditorOverlay.Proposals(initialBranchId = activeProposalBranch?.id)
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp),
                            ) {
                                Text(strings.articleEditorHostReviewProposal, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else if (activeRoomId != mainRoomId) {
                    val branch = activeProposalBranch
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.AltRoute,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text =
                                    branch?.let {
                                        strings.articleEditorHostEditingProposal(it.displayName(strings))
                                    } ?: strings.articleEditorHostEditingProposalBranch,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            branch?.let { ProposalStatusBadge(it.status()) }
                            if (branch != null) {
                                TextButton(
                                    onClick = {
                                        overlay = ArticleEditorOverlay.Proposals(initialBranchId = branch.id)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp),
                                ) {
                                    Text(strings.articleEditorHostViewProposal, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (mainRoomId != null) {
                                val mainRoom = mainRoomId
                                TextButton(
                                    onClick = {
                                        if (mainRoom != null) {
                                            activeRoomId = mainRoom
                                            currentOnMainRoomChanged.value(mainRoom)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(28.dp),
                                ) {
                                    Text(strings.articleEditorHostBackToMain, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                BoxWithConstraints(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                ) {
                    val contentLayout =
                        editorContentColumnLayout(
                            mode = currentQuickBarConfig.contentWidth,
                            availableWidth = maxWidth,
                        )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(editorScrollState),
                    ) {
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .then(
                                        if (contentLayout.maxWidth != null) {
                                            Modifier.widthIn(max = contentLayout.maxWidth)
                                        } else {
                                            Modifier
                                        },
                                    ).fillMaxWidth()
                                    .padding(horizontal = contentLayout.horizontalPadding),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 18.dp, bottom = 4.dp),
                            ) {
                                EditorTitlePlaceholder(
                                    titleState = titleState,
                                    text = strings.articleEditorHostTitlePlaceholder,
                                    style = style,
                                )
                                BasicTextField(
                                    state = titleState,
                                    readOnly = !session.isWritable,
                                    textStyle =
                                        style.heading(1).copy(
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                        ),
                                    cursorBrush = SolidColor(style.colors.accent),
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            TiptapNativeEditor(
                                binding = session.binding,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                style = style,
                                readOnly = !session.isWritable,
                                placeholder = strings.articleEditorHostContentPlaceholder,
                                remoteCursorsProvider = { session.remoteCursors },
                                clipboard = editorClipboard,
                                focusRequester = editorFocusRequester,
                                onShortcutKeyEvent = { event ->
                                    handleEditorQuickBarKeyEvent(
                                        event = event,
                                        items = currentQuickBarConfig.items,
                                        compositionActive = session.binding.state.composition != null,
                                        onExecute = ::runQuickBarItem,
                                        tracker = quickBarKeyTracker,
                                    )
                                },
                                onFocusChanged = { focused ->
                                    if (!focused) quickBarKeyTracker.clearShortcuts()
                                },
                                onLinkClick =
                                    if (session.isWritable && !session.isReadOnlyRoom && currentQuickBarConfig.showFormatToolbar) {
                                        { link ->
                                            linkEditorRequestId += 1L
                                            linkEditorRequest =
                                                LinkEditorRequest(
                                                    id = linkEditorRequestId,
                                                    href = link.href,
                                                    autoFocusInput = false,
                                                    toggle = false,
                                                )
                                        }
                                    } else {
                                        null
                                    },
                            )
                        }
                    }
                    val recoveredNotice = connectionUi.recoveredNotice
                    if (recoveredNotice != null || errorMessage != null) {
                        Column(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (errorMessage != null) {
                                Surface(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    tonalElevation = 2.dp,
                                ) {
                                    Text(
                                        text = errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier =
                                            Modifier
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                                .semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                            }
                            if (recoveredNotice != null) {
                                Surface(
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
                    }
                    val viewportHeightPx = with(LocalDensity.current) { maxHeight.roundToPx() }
                    HostEditorScrollbar(
                        scrollState = editorScrollState,
                        viewportHeightPx = viewportHeightPx,
                        thumbColor = style.colors.muted.copy(alpha = 0.5f),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(10.dp),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    if (currentQuickBarConfig.showQuickBar) {
                        EditorQuickBar(
                            items = currentQuickBarConfig.items,
                            writable = session.isWritable,
                            onRestoreEditorFocus = { editorFocusRequester.requestFocus() },
                            onExecute = ::runQuickBarItem,
                            onAdd = {
                                quickBarEditingItem = null
                                quickBarDialogOpen = true
                            },
                            onEdit = { item ->
                                quickBarEditingItem = item
                                quickBarDialogOpen = true
                            },
                            onMove = { item, delta ->
                                moveQuickBarItem(item, delta)
                            },
                            onDelete = { item ->
                                updateQuickBarConfig(
                                    currentQuickBarConfig.copy(
                                        items = currentQuickBarConfig.items.filterNot { it.id == item.id },
                                    ),
                                )
                            },
                        )
                    }
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 34.dp)
                                .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            EditorWordCountText(
                                binding = session.binding,
                                modifier = Modifier.padding(horizontal = 0.dp),
                            )
                            EditorCursorPositionCounterText(binding = session.binding)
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
                            if (statusText != null) {
                                Row(
                                    modifier = Modifier.weight(1f, fill = false),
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
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            if (session.collaborators > 0) {
                                Text(
                                    text = strings.articleEditorHostCollaborators(session.collaborators.toString()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (showCompactVisibilityControls) {
                                EditorVisibilityButtons(
                                    config = currentQuickBarConfig,
                                    showFormatToggle = !session.isReadOnlyRoom,
                                    onConfigChange = ::updateQuickBarConfig,
                                    statusBar = true,
                                    onAfterToggle = { editorFocusRequester.requestFocus() },
                                )
                            }
                            if (!session.isReadOnlyRoom && activeRoomId == mainRoomId) {
                                ArticleStatusBarIconButton(
                                    icon = Icons.Outlined.History,
                                    label = strings.articleHistoryWorkspaceTitle,
                                    onClick = {
                                        commitPendingTitle()
                                        session.binding.commitPendingPreview()
                                        overlay = ArticleEditorOverlay.History
                                    },
                                )
                            }
                            ArticleStatusBarIconButton(
                                icon = Icons.AutoMirrored.Outlined.AltRoute,
                                label = strings.articleProposalWorkspaceTitle,
                                badgeCount = proposalAttentionCount,
                                onClick = {
                                    commitPendingTitle()
                                    session.binding.commitPendingPreview()
                                    overlay = ArticleEditorOverlay.Proposals(initialBranchId = activeProposalBranch?.id)
                                },
                            )
                        }
                    }
                }
            }
        }
        TiptapLinkEditorOverlay(
            binding = session.binding,
            enabled = session.isWritable && !session.isReadOnlyRoom && currentQuickBarConfig.showFormatToolbar,
            request = linkEditorRequest,
            onRequestHandled = { linkEditorRequest = null },
            pointerDownId = linkEditorPointerDownId,
            pointerDownPosition = linkEditorPointerDownPosition,
            dismissRequestId = linkEditorDismissId,
            anchorInRoot = linkEditorAnchor,
            hostOriginInRoot = hostOriginInRoot,
            hostSize = hostSize,
            onVisibleChanged = { linkEditorVisible = it },
            editorFocusRequester = editorFocusRequester,
        )
        if (usePureWriterChrome && primaryFunctionMenuOpen && showQuickBar) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val menuMaxHeight =
                    (maxHeight - quickBarBottomPadding - 82.dp).coerceAtLeast(120.dp)
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .pointerInput(session) {
                                detectTapGestures { primaryFunctionMenuOpen = false }
                            },
                )
                EditorPrimaryFunctionMenu(
                    current = currentQuickBarConfig.primaryFunction,
                    onSelect = { function ->
                        primaryFunctionMenuOpen = false
                        if (function != currentQuickBarConfig.primaryFunction) {
                            updateQuickBarConfig(currentQuickBarConfig.copy(primaryFunction = function))
                        }
                        restoreLastEditorFocus()
                    },
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, bottom = quickBarBottomPadding + 58.dp)
                            .heightIn(max = menuMaxHeight),
                )
            }
        }
    }

    if (usePureWriterChrome) {
        val editingItem = quickBarEditingItem
        val editingIndex =
            editingItem?.let { item ->
                currentQuickBarConfig.items
                    .withIndex()
                    .filterNot { (_, existing) -> existing.function == EditorQuickBarFunction.MOVE_CURSOR }
                    .indexOfFirst { (_, existing) -> existing.id == item.id }
            } ?: -1
        val editingVisibleCount =
            currentQuickBarConfig.items.count { it.function != EditorQuickBarFunction.MOVE_CURSOR }
        PureWriterQuickBarItemDialog(
            initial = editingItem,
            canMoveLeft = editingIndex > 0,
            canMoveRight = editingIndex >= 0 && editingIndex < editingVisibleCount - 1,
            show = quickBarDialogOpen,
            onDismiss = { quickBarDialogOpen = false },
            onMountedChanged = { quickBarSheetMounted = it },
            panelHeightPx = sheetPanelHeightPx,
            onDismissFinished = {
                quickBarEditingItem = null
            },
            onSave = { item ->
                val nextItems =
                    if (quickBarEditingItem == null) {
                        currentQuickBarConfig.items + item
                    } else {
                        currentQuickBarConfig.items.map { existing ->
                            if (existing.id == item.id) item else existing
                        }
                    }
                updateQuickBarConfig(currentQuickBarConfig.copy(items = nextItems))
                quickBarDialogOpen = false
            },
            onMove = { delta ->
                val item = quickBarEditingItem
                if (item != null) {
                    moveQuickBarItem(item, delta)
                }
            },
            onDelete = {
                val item = quickBarEditingItem
                if (item != null) {
                    deleteQuickBarItem(item)
                }
                quickBarDialogOpen = false
            },
        )
        EditorActionMenuSheet(
            show = editorMenuOpen,
            onDismiss = { editorMenuOpen = false },
            onMountedChanged = { editorMenuSheetMounted = it },
            panelHeightPx = sheetPanelHeightPx,
            onDismissFinished = {
                val action = pendingMenuAction
                pendingMenuAction = null
                if (action != null) {
                    action()
                }
            },
            canEdit = !session.isReadOnlyRoom,
            canSave = canSave,
            canPublish = canPublish,
            canHistory = !session.isReadOnlyRoom && activeRoomId == mainRoomId,
            proposalAttentionCount = proposalAttentionCount,
            checkpointText = checkpointText,
            statusText = statusText,
            collaborators = session.collaborators,
            wordCount =
                if (editorMenuOpen) {
                    session.binding.snapshot.document.text.length
                } else {
                    0
                },
            onSaveVersion = {
                pendingMenuAction = { commitEditorStateAndRun(onSaveVersion) }
            },
            onPublish = {
                restoreEditorFocusAfterModal = false
                restoreImeAfterModal = false
                pendingMenuAction = { commitEditorStateAndRun(onPublish) }
            },
            onHistory = {
                pendingMenuAction = {
                    commitEditorStateAndRun {
                        if (activeRoomId == mainRoomId) {
                            overlay = ArticleEditorOverlay.History
                        }
                    }
                }
            },
            onProposals = {
                pendingMenuAction = {
                    commitEditorStateAndRun {
                        overlay =
                            ArticleEditorOverlay.Proposals(
                                initialBranchId = activeProposalBranch?.id,
                            )
                    }
                }
            },
            onDisplaySettings = {
                pendingMenuAction = { displaySettingsOpen = true }
            },
            onBack =
                onBack?.let { back ->
                    {
                        restoreEditorFocusAfterModal = false
                        restoreImeAfterModal = false
                        pendingMenuAction = { commitEditorStateAndRun(back) }
                    }
                },
        )
        EditorDisplaySettingsSheet(
            show = displaySettingsOpen,
            onDismiss = { displaySettingsOpen = false },
            onMountedChanged = { displaySettingsSheetMounted = it },
            panelHeightPx = sheetPanelHeightPx,
            config = currentQuickBarConfig,
            showFormatToggle = !session.isReadOnlyRoom,
            onConfigChange = ::updateQuickBarConfig,
        )
        EditorInlineBottomSheet(
            show = booksSheetOpen,
            onDismissRequest = { booksSheetOpen = false },
            title = strings.spaceTabMyBooks,
            onMountedChanged = { booksSheetMounted = it },
            panelHeightPx = sheetPanelHeightPx,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.spaceBookCount((books?.size ?: 0).toString()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        createBookTitle = ""
                        createBookError = null
                        createBookDialogOpen = true
                    },
                ) { Text(strings.spaceCreateSpace) }
            }
            when {
                booksLoading && books.isNullOrEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) { AppProgressIndicator(size = 24.dp) }
                }

                booksLoadFailed && books.isNullOrEmpty() -> {
                    Text(
                        text = strings.spaceErrorLoadSpaces,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = { booksReloadToken += 1 }) { Text(strings.retry) }
                }

                else -> {
                    if (booksLoadFailed) {
                        Text(
                            text = strings.spaceErrorLoadSpaces,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    val loadedBooks = books.orEmpty()
                    if (loadedBooks.isEmpty()) {
                        Text(
                            text = strings.spaceMyBooksEmptyTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = strings.spaceMyBooksEmptyBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        loadedBooks.forEach { book ->
                            EditorBookRow(
                                book = book,
                                onClick = {
                                    booksSheetOpen = false
                                    onOpenSpace(
                                        book.id,
                                        if (book.role == SpaceRole.READER) {
                                            SpaceMode.RESTRICTED
                                        } else {
                                            SpaceMode.MANAGE
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        AppAlertDialog(
            show = createBookDialogOpen,
            onDismissRequest = {
                if (!creatingBook) {
                    createBookDialogOpen = false
                    createBookError = null
                }
            },
            title = strings.spaceCreateSpace,
            confirmLabel = strings.spaceCreateSpace,
            onConfirm = ::submitCreateBook,
            confirmEnabled = createBookTitle.trim().isNotEmpty() && !creatingBook,
            dismissLabel = strings.cancel,
            onDismiss = {
                if (!creatingBook) {
                    createBookDialogOpen = false
                    createBookError = null
                }
            },
            dismissEnabled = !creatingBook,
        ) {
            AppTextField(
                value = createBookTitle,
                onValueChange = {
                    createBookTitle = it
                    createBookError = null
                },
                label = strings.spaceSpaceTitle,
                singleLine = true,
                enabled = !creatingBook,
                isError = createBookError != null,
                errorText = createBookError,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else if (quickBarDialogOpen) {
        EditorQuickBarItemDialog(
            initial = quickBarEditingItem,
            onDismiss = {
                quickBarDialogOpen = false
                quickBarEditingItem = null
                editorFocusRequester.requestFocus()
            },
            onSave = { item ->
                val nextItems =
                    if (quickBarEditingItem == null) {
                        currentQuickBarConfig.items + item
                    } else {
                        currentQuickBarConfig.items.map { existing ->
                            if (existing.id == item.id) item else existing
                        }
                    }
                updateQuickBarConfig(currentQuickBarConfig.copy(items = nextItems))
                quickBarDialogOpen = false
                quickBarEditingItem = null
                editorFocusRequester.requestFocus()
            },
        )
    }

    when (val currentOverlay = overlay) {
        ArticleEditorOverlay.History -> {
            ArticleHistoryDialog(
                session = session,
                onCreateProposal = { revisionId, revisionTitle ->
                    overlay =
                        ArticleEditorOverlay.Proposals(
                            initialBaseRevisionId = revisionId,
                            initialBaseTitle = revisionTitle,
                        )
                },
                onClose = { overlay = null },
                onSwitchRoom = { roomUuid, mainRoom ->
                    overlay = null
                    switchEditorRoom(roomUuid, mainRoom)
                },
            )
        }

        is ArticleEditorOverlay.Proposals -> {
            ArticleProposalDialog(
                session = session,
                currentUserId = recoveryActor,
                initialBaseRevisionId = currentOverlay.initialBaseRevisionId,
                initialBaseTitle = currentOverlay.initialBaseTitle,
                initialBranchId = currentOverlay.initialBranchId ?: activeProposalBranch?.id,
                initialRoomId = activeRoomId,
                onClose = { overlay = null },
                onSwitchRoom = { roomUuid, mainRoom ->
                    overlay = null
                    switchEditorRoom(roomUuid, mainRoom)
                },
            )
        }

        null -> {}
    }
}

private sealed interface ArticleEditorOverlay {
    data object History : ArticleEditorOverlay

    data class Proposals(
        val initialBaseRevisionId: String? = null,
        val initialBaseTitle: String? = null,
        val initialBranchId: String? = null,
    ) : ArticleEditorOverlay
}

@Composable
private fun rememberNativeEditorConnectionUi(
    session: ArticleNativeEditorSession,
    appForegrounded: State<Boolean>,
): NativeEditorConnectionUi {
    val strings = LocalStrings.current
    val state =
        produceState(initialValue = NativeEditorConnectionUi(), session, strings) {
            val presenter = NativeEditorConnectionPresenter(strings)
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

private fun checkpointLabel(
    session: ArticleNativeEditorSession,
    strings: Strings,
): String =
    when (session.checkpointStatus) {
        "saving" -> strings.articleEditorCheckpointSaving
        "saved" -> strings.articleEditorCheckpointSaved
        "failed" -> strings.articleEditorCheckpointFailed
        else -> ""
    }

internal enum class ArticleImageUploadError {
    HTTP_STATUS,
    MISSING_URL,
}

@Stable
internal class ArticleImageUploadException(
    val kind: ArticleImageUploadError,
    val statusCode: Int? = null,
) : IllegalStateException(
        when (kind) {
            ArticleImageUploadError.HTTP_STATUS -> "Image upload failed with status $statusCode"
            ArticleImageUploadError.MISSING_URL -> "Image upload response did not contain a URL"
        },
    )

private fun imageUploadErrorMessage(
    error: ArticleImageUploadException,
    strings: Strings,
): String =
    when (error.kind) {
        ArticleImageUploadError.HTTP_STATUS -> {
            strings.articleEditorHostNoticeImageUploadStatusFailed(error.statusCode?.toString().orEmpty())
        }

        ArticleImageUploadError.MISSING_URL -> {
            strings.articleEditorHostNoticeImageUploadFailed
        }
    }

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
        throw ArticleImageUploadException(ArticleImageUploadError.HTTP_STATUS, response.status.value)
    }
    val url =
        runCatching {
            Json
                .parseToJsonElement(body)
                .jsonObject["url"]
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull()
    if (url.isNullOrBlank()) throw ArticleImageUploadException(ArticleImageUploadError.MISSING_URL)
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

@Composable
private fun EditorTitlePlaceholder(
    titleState: TextFieldState,
    text: String,
    style: TiptapDocumentStyle,
) {
    if (titleState.text.isEmpty()) {
        Text(
            text = text,
            style = style.heading(1).copy(fontWeight = FontWeight.Bold),
            color = style.colors.muted.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EditorCursorPositionCounter(
    binding: TiptapEditorBinding,
    modifier: Modifier = Modifier,
) {
    val snapshot = binding.snapshot
    val totalCharacters = snapshot.document.text.length
    val cursorPosition = snapshot.selection.focus.coerceIn(0, totalCharacters)
    EditorFloatingCursorCounter(
        cursorPosition = cursorPosition,
        totalCharacters = totalCharacters,
        modifier = modifier,
    )
}

@Composable
private fun EditorDocumentChip(
    binding: TiptapEditorBinding,
    title: String,
    checkpointText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val document = binding.snapshot.document
    val characterCount = document.text.length
    val subtitle =
        listOfNotNull(
            checkpointText.takeIf { it.isNotBlank() },
            strings.articleEditorHostWordCount(characterCount.toString()),
        ).joinToString(" · ")
    EditorFloatingDocumentChip(
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun EditorRoomBanner(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    EditorChromeGlassSurface(modifier = modifier.widthIn(max = 640.dp), shape = RoundedCornerShape(22.dp)) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            badge?.invoke()
            actions()
        }
    }
}

@Composable
private fun BannerActionButton(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}

@Composable
private fun HostNoticePill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 3.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier =
                Modifier
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun EditorFloatingFormatToolbar(
    binding: TiptapEditorBinding,
    enabled: Boolean,
    editorFocusRequester: FocusRequester,
    onRequestImage: (() -> Unit)?,
    onLinkEditorToggle: (String) -> Unit,
    onLinkEditorAnchorChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    EditorChromeGlassSurface(modifier = modifier, shape = shape) {
        TiptapEditorToolbar(
            binding = binding,
            modifier = Modifier.clip(shape),
            enabled = enabled,
            editorFocusRequester = editorFocusRequester,
            onRequestImage = onRequestImage,
            onLinkEditorToggle = onLinkEditorToggle,
            onLinkEditorAnchorChanged = onLinkEditorAnchorChanged,
            backgroundColor = Color.Transparent,
            horizontalPadding = 4.dp,
            itemSpacing = 1.dp,
            showBottomDivider = false,
        )
    }
}

@Composable
internal fun EditorCursorPositionCounterText(
    binding: TiptapEditorBinding,
    modifier: Modifier = Modifier,
) {
    val snapshot = binding.snapshot
    val totalCharacters = snapshot.document.text.length
    val cursorPosition = snapshot.selection.focus.coerceIn(0, totalCharacters)
    val strings = LocalStrings.current
    Text(
        text = "$cursorPosition/$totalCharacters",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier =
            modifier
                .testTag("editor-cursor-counter")
                .semantics {
                    contentDescription =
                        strings.articleEditorChromeCursorCounterCd(
                            cursorPosition.toString(),
                            totalCharacters.toString(),
                        )
                },
    )
}

@Composable
private fun ArticleStatusBarIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    badgeCount: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalStrings.current
    AppTooltip(
        text =
            if (badgeCount > 0) {
                strings.articleEditorHostBadgeTooltip(label, badgeCount.toString())
            } else {
                label
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            IconButton(
                onClick = onClick,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription =
                        if (badgeCount > 0) {
                            strings.articleEditorHostBadgeCd(label, badgeCount.toString())
                        } else {
                            label
                        },
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            if (badgeCount > 0) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(colors.error),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeCount.coerceAtMost(99).toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                        color = colors.onError,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorWordCountText(
    binding: TiptapEditorBinding,
    modifier: Modifier = Modifier,
) {
    val document = binding.snapshot.document
    val wordCount = remember(document) { countEditorWords(document.text) }
    Text(
        text = LocalStrings.current.articleEditorHostWordCount(wordCount.toString()),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun HostEditorScrollbar(
    scrollState: ScrollState,
    viewportHeightPx: Int,
    thumbColor: Color,
    modifier: Modifier = Modifier,
) {
    if (viewportHeightPx > 0 && scrollState.maxValue in 1 until Int.MAX_VALUE) {
        EditorScrollbar(
            scrollState = scrollState,
            viewportHeightPx = viewportHeightPx,
            thumbColor = thumbColor,
            modifier = modifier,
        )
    }
}

/** Chooses a stable sheet height while ignoring transient near-zero IME inset values. */
internal fun resolveEditorSheetPanelHeight(
    currentImeHeightPx: Int,
    lastImeHeightPx: Int,
    fallbackPanelHeightPx: Int,
    minimumImeHeightPx: Int,
): Int =
    currentImeHeightPx.takeIf { it >= minimumImeHeightPx }
        ?: lastImeHeightPx.takeIf { it >= minimumImeHeightPx }
        ?: fallbackPanelHeightPx

/** Keeps the full IME height while shrink animations report progressively smaller values. */
internal fun updatedLastImeHeightPx(
    previousPx: Int,
    currentPx: Int,
    minimumImeHeightPx: Int,
): Int = if (currentPx >= minimumImeHeightPx && currentPx > previousPx) currentPx else previousPx

internal fun editorQuickBarShouldShow(
    keyboardVisible: Boolean,
    editorPanelActive: Boolean,
    handoffActive: Boolean,
): Boolean = keyboardVisible || (editorPanelActive && handoffActive)

internal fun editorShouldReserveSheetInset(
    keyboardVisible: Boolean,
    restoreImeAfterModal: Boolean,
    awaitingEditorImeRestore: Boolean,
): Boolean = keyboardVisible || restoreImeAfterModal || awaitingEditorImeRestore

internal fun editorCaretEnsureAllowed(
    keyboardVisible: Boolean,
    bodyFocused: Boolean,
    sheetActive: Boolean,
    imeHandoffActive: Boolean,
): Boolean = keyboardVisible && bodyFocused && !sheetActive && !imeHandoffActive

/** The display-settings switch alone enables the format bar whenever the keyboard is open. */
internal fun editorFormatToolbarAutoExpand(
    keyboardVisible: Boolean,
    showFormatToolbar: Boolean,
): Boolean = keyboardVisible && showFormatToolbar

/** Only blank space below the body text field needs the fallback tap handler. */
internal fun bodyTapTargetsEditor(
    rootY: Float,
    bodyBottom: Float,
): Boolean = rootY > bodyBottom

/**
 * Computes the scroll offset that reveals a caret line only when the quick bar covers it.
 *
 * There is deliberately no top-edge clamp: tapping near the top chrome must never shift the
 * document. The caret moves only enough to clear the quick bar and keep [clearancePx] of air.
 */
internal fun editorCaretBottomScrollTarget(
    currentScrollPx: Int,
    maxScrollPx: Int,
    caretBottomPx: Float,
    quickBarTopPx: Float,
    clearancePx: Float,
): Int {
    if (caretBottomPx <= quickBarTopPx) return currentScrollPx
    val desiredBottomPx = quickBarTopPx - clearancePx
    val deltaPx = (caretBottomPx - desiredBottomPx).coerceAtLeast(0f).roundToInt()
    if (deltaPx <= 0) return currentScrollPx
    return (currentScrollPx + deltaPx).coerceIn(0, maxScrollPx)
}

@Composable
private fun EditorBookRow(
    book: SpaceSummary,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        Text(
            text = book.title.ifBlank { strings.spaceChapterUntitled },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (book.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = book.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = strings.spaceVolumeCount(book.volumeCount.toString(), book.chapterCount.toString()),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
