package com.github.woodsmarshes.chat.feature.chat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.VideoContent
import com.github.woodsmarshes.chat.core.model.presentation.ConversationUiModel
import com.github.woodsmarshes.chat.core.model.presentation.MessageState
import com.github.woodsmarshes.chat.core.model.presentation.MessageUiModel
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.ChatConversationTopBar
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.components.feedback.AppSnackbarHost
import com.github.woodsmarshes.chat.core.ui.components.feedback.SnackbarType
import com.github.woodsmarshes.chat.core.ui.components.feedback.rememberAppSnackbarState
import com.github.woodsmarshes.chat.core.ui.components.isInListDetailScene
import com.github.woodsmarshes.chat.core.ui.components.item.ConversationItem
import com.github.woodsmarshes.chat.core.ui.components.motion.AppMotion
import com.github.woodsmarshes.chat.core.ui.components.state.EmptyContent
import com.github.woodsmarshes.chat.core.ui.components.state.ErrorContent
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
import com.github.woodsmarshes.chat.feature.chat.file.rememberDownloadedFileSaver
import com.github.woodsmarshes.chat.feature.chat.model.PendingMediaUpload
import com.github.woodsmarshes.chat.feature.chat.ui.bubble.MessageFormatter
import com.github.woodsmarshes.chat.feature.chat.ui.bubble.PendingMediaBubble
import com.github.woodsmarshes.chat.feature.chat.ui.bubble.messageItems
import com.github.woodsmarshes.chat.feature.chat.ui.input.ChatInputBar
import com.github.woodsmarshes.chat.feature.chat.ui.player.ImageViewerHost
import com.github.woodsmarshes.chat.feature.chat.ui.player.VideoPlayerHost
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onProfileClick: (String) -> Unit,
    onGroupInfoClick: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialTitle: String? = null,
    initialAvatarUrl: String? = null,
    conversationId: String? = null,
) {
    val resolveMedia = remember(viewModel) { viewModel::loadPrivateMedia }
    CompositionLocalProvider(LocalPrivateMediaUrl provides resolveMedia) {
        ChatScreenContent(viewModel, onProfileClick, onGroupInfoClick, onBack, modifier, initialTitle, initialAvatarUrl, conversationId)
    }
}

@Composable
private fun ChatScreenContent(
    viewModel: ChatViewModel,
    onProfileClick: (String) -> Unit,
    onGroupInfoClick: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
    initialTitle: String?,
    initialAvatarUrl: String?,
    conversationId: String?,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Only the archived flag belongs to the screen body; the header itself is
    // collected inside topBar so title/typing updates stay out of the message list.
    val isArchived by
        remember(viewModel) {
            viewModel.chatHeader.map { it?.isArchived == true }
        }.collectAsStateWithLifecycle(initialValue = false)
    val pendingMediaUploads by viewModel.pendingMediaUploads.collectAsStateWithLifecycle()
    val lazyMessages = viewModel.messages.collectAsLazyPagingItems()
    val listState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current
    // onProfileClick is supplied by the navigation layer and is a new lambda
    // instance on every host recomposition; keying remember on it would rebuild
    // the formatter (and restart every bubble's pointerInput) each time.
    val currentOnProfileClick by rememberUpdatedState(onProfileClick)
    val formatter =
        remember(uriHandler) {
            MessageFormatter(
                onUrlClicked = { runCatching { uriHandler.openUri(it) } },
                onMentionClicked = { userId -> currentOnProfileClick(userId) },
            )
        }
    val coroutineScope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val snackbarState = rememberAppSnackbarState()
    val forwardTargets by viewModel.forwardTargets.collectAsStateWithLifecycle(initialValue = emptyList<ConversationUiModel>())
    val navigationEventState = rememberNavigationEventState(NavigationEventInfo.None)
    val strings = LocalStrings.current
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState = lifecycleOwner.lifecycle.currentStateAsState().value

    // Send/forward failures surface once as a snackbar. Clear the one-shot state
    // before showing so an identical failure right after the first is not swallowed.
    LaunchedEffect(uiState.error) {
        uiState.error?.let { message ->
            viewModel.consumeError()
            coroutineScope.launch { snackbarState.show(message, SnackbarType.ERROR) }
        }
    }

    LaunchedEffect(listState, lazyMessages, lifecycleState, pendingMediaUploads.size, viewModel) {
        snapshotFlow {
            if (lifecycleState != Lifecycle.State.RESUMED) {
                emptyList()
            } else {
                listState.layoutInfo.visibleItemsInfo.mapNotNull { itemInfo ->
                    val messageIndex =
                        pagingIndexForVisibleMessage(itemInfo.index, pendingMediaUploads.size)
                    if (messageIndex !in 0 until lazyMessages.itemCount) return@mapNotNull null
                    lazyMessages
                        .peek(messageIndex)
                        ?.takeIf {
                            it.revokedAt == null &&
                                it.sendStatus == MessageState.Completed
                        }
                }
            }
        }.map { visible -> visible.distinctBy { it.id } }
            .distinctUntilChanged()
            .filter { it.isNotEmpty() }
            .collect(viewModel::onMessagesVisible)
    }

    val unreadCount = rememberSaveable { mutableStateOf(0) }

    // Rapid arrivals and the FAB race the same animation: cancel the previous
    // scrollToItem instead of letting two runs fight over the scroll position.
    var scrollToTopJob by remember { mutableStateOf<Job?>(null) }

    fun scrollToLatest(animated: Boolean) {
        scrollToTopJob?.cancel()
        scrollToTopJob =
            coroutineScope.launch {
                if (animated && shouldAnimateChatJumpToLatest(listState.firstVisibleItemIndex)) {
                    listState.animateScrollToItem(0)
                } else {
                    // Long animated scrolls traverse every intermediate media row and stall on their
                    // async image work. A direct snap reaches the newest messages without that hitch.
                    listState.scrollToItem(0)
                }
            }
    }

    fun animateScrollToLatest() = scrollToLatest(animated = true)

    fun jumpToLatest() = scrollToLatest(animated = false)

    // Own uploads insert a local placeholder at index 0; bring it into view.
    LaunchedEffect(pendingMediaUploads.map { it.id }) {
        if (pendingMediaUploads.isNotEmpty()) {
            animateScrollToLatest()
            unreadCount.value = 0
        }
    }

    // Entry restoration belongs to LazyListState; only arrivals observed while resumed may follow.
    // Watch the stored newest message instead of the paged snapshot: invalidation refreshes and
    // history page loads replace the snapshot window and must never count as unread arrivals.
    LaunchedEffect(viewModel, listState, lifecycleState) {
        if (lifecycleState != Lifecycle.State.RESUMED) return@LaunchedEffect
        var initialized = false
        var previousLatest: MessageUiModel? = null
        viewModel.latestMessage.collect { latest ->
            if (!initialized) {
                initialized = true
                previousLatest = latest
                return@collect
            }
            val previous = previousLatest
            previousLatest = latest
            if (latest == null) return@collect
            if (previous != null) {
                if (latest.id == previous.id) return@collect
                val movedForward =
                    latest.createdAt > previous.createdAt ||
                        (latest.createdAt == previous.createdAt && latest.id > previous.id)
                if (!movedForward) return@collect
            }
            val isOwn =
                viewModel.uiState.value.ownUserId
                    ?.let { ownUserId -> latest.sender?.id == ownUserId } == true
            val incoming =
                !isOwn &&
                    latest.revokedAt == null &&
                    latest.sendStatus == MessageState.Completed
            if (shouldFollowChatArrival(
                    firstVisibleItemIndex = listState.firstVisibleItemIndex,
                    firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                )
            ) {
                animateScrollToLatest()
                unreadCount.value = 0
            } else if (incoming) {
                unreadCount.value += 1
            }
        }
    }

    val showScrollToBottomFab by remember {
        computedStateOf {
            listState.firstVisibleItemIndex >= 5
        }
    }

    val isAtBottom by remember {
        computedStateOf {
            listState.firstVisibleItemIndex == 0
        }
    }

    LaunchedEffect(isAtBottom) {
        if (isAtBottom) {
            unreadCount.value = 0
        }
    }

    var headerMenuExpanded by remember { mutableStateOf(false) }

    // Stable message-list callbacks: recreated only when their captures
    // actually change, so LazyColumn items can skip recomposition.
    val selectedIds =
        remember(uiState.selectedMessages) {
            uiState.selectedMessages.map { it.id }.toSet()
        }
    val onRetryCallback: (MessageUiModel) -> Unit =
        remember(viewModel) {
            { message: MessageUiModel -> viewModel.retryMessage(message) }
        }
    val onReplyCallback: (MessageUiModel) -> Unit =
        remember(viewModel) {
            { message: MessageUiModel -> viewModel.toggleReplyTo(message) }
        }
    val onAvatarClickCallback: (MessageUiModel) -> Unit =
        remember {
            { message: MessageUiModel ->
                message.sender?.id?.let { senderId ->
                    currentOnProfileClick(senderId.toString())
                }
            }
        }
    val menuContentCallback: @Composable (MessageUiModel, () -> Unit) -> Unit =
        remember(viewModel, clipboard, snackbarState, coroutineScope, strings, isArchived) {
            { message: MessageUiModel, dismiss: () -> Unit ->
                MessageContextMenu(
                    isText = message.content is TextContent,
                    isArchived = isArchived,
                    dismiss = dismiss,
                    onReply = { viewModel.setReplyTo(message) },
                    onCopy = {
                        (message.content as? TextContent)?.takeIf { message.revokedAt == null }?.let { content ->
                            coroutineScope.launch {
                                try {
                                    clipboard.setPlainText(content.text)
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Throwable) {
                                    // Clipboard access can be denied; still report the copy action.
                                }
                                snackbarState.show(strings.copied, SnackbarType.SUCCESS)
                            }
                        }
                    },
                    onForward = { viewModel.startForward(listOf(message)) },
                    onMultiSelect = { viewModel.enterSelection(message) },
                )
            }
        }

    // Media pickers hand size validation and byte reading to the ViewModel so
    // the sending lock is taken before any slow local I/O starts. Rejections and
    // read failures surface through uiState.error; upload failures stay on the bubble.
    fun onPickedFile(file: PlatformFile?) {
        if (file == null) return
        val fileSize =
            try {
                file.size()
            } catch (_: Exception) {
                coroutineScope.launch {
                    snackbarState.show(strings.mediaUploadFailed, SnackbarType.ERROR)
                }
                return
            }
        viewModel.sendMediaFile(file.name, fileSize) { file.readBytes() }
    }

    // Fullscreen media overlays: image zoom viewer and video player.
    var viewingImage by remember { mutableStateOf<ImageContent?>(null) }
    var playingVideo by remember { mutableStateOf<VideoContent?>(null) }
    val fileSaver = rememberDownloadedFileSaver()
    var isDownloadingFile by remember { mutableStateOf(false) }

    fun onFileDownload(file: FileContent) {
        if (isDownloadingFile) return
        isDownloadingFile = true
        coroutineScope.launch {
            try {
                val bytes = viewModel.downloadFileContent(file)
                val saved =
                    bytes != null && fileSaver(file.fileName, bytes, file.mimeType)
                snackbarState.show(
                    if (saved) strings.fileDownloaded else strings.fileDownloadFailed,
                    if (saved) SnackbarType.SUCCESS else SnackbarType.ERROR,
                )
            } finally {
                isDownloadingFile = false
            }
        }
    }

    val showUploadFailed: () -> Unit = {
        coroutineScope.launch {
            snackbarState.show(strings.mediaUploadFailed, SnackbarType.ERROR)
        }
    }

    val imagePickerLauncher =
        rememberFilePickerLauncher(
            type = FileKitType.Image,
            mode = FileKitMode.Single,
            onError = { showUploadFailed() },
            onResult = ::onPickedFile,
        )
    val filePickerLauncher =
        rememberFilePickerLauncher(
            type = FileKitType.File(),
            mode = FileKitMode.Single,
            onError = { showUploadFailed() },
            onResult = ::onPickedFile,
        )
    val videoPickerLauncher =
        rememberFilePickerLauncher(
            type = FileKitType.Video,
            mode = FileKitMode.Single,
            onError = { showUploadFailed() },
            onResult = ::onPickedFile,
        )
    val audioPickerLauncher =
        rememberFilePickerLauncher(
            type = FileKitType.File("mp3", "wav", "ogg", "m4a", "aac", "flac", "opus"),
            mode = FileKitMode.Single,
            onError = { showUploadFailed() },
            onResult = ::onPickedFile,
        )

    // Back gesture/button exits multi-select before leaving the chat.
    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = uiState.selectionMode,
        onBackCompleted = viewModel::clearSelection,
    )

    // Navigation3 list-detail panes wrap entry content in a Column, so multiple
    // root children would stack and collapse the overlays to zero height.
    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { AppSnackbarHost(snackbarState) },
            topBar = {
                if (uiState.selectionMode) {
                    ChatTopAppBar(
                        title =
                            LocalStrings.current.selectedCountFmt(
                                uiState.selectedMessages.size.toString(),
                            ),
                        showBackButton = true,
                        onBackClick = viewModel::clearSelection,
                    )
                } else {
                    // Subscribed HERE, not in the screen body: the 1s typing ticker
                    // then recomposes only this top-bar scope, never the message list.
                    val chatHeader by viewModel.chatHeader.collectAsStateWithLifecycle()
                    val typingUsers by viewModel.typingUsers.collectAsStateWithLifecycle()
                    val memberCount by viewModel.memberCount.collectAsStateWithLifecycle()
                    val strings = LocalStrings.current
                    val header = chatHeader
                    val typing = if (isArchived) emptyList() else typingUsers
                    // Subtitle: typing indicator wins over the member count.
                    val subtitle =
                        when {
                            typing.isNotEmpty() && header?.isGroup == true -> {
                                typing
                                    .map { it.displayName?.ifEmpty { null } ?: it.username }
                                    .joinToString("、") + " " + strings.typingLabel
                            }

                            typing.isNotEmpty() -> {
                                strings.typingLabel
                            }

                            header?.isGroup == true && memberCount != null -> {
                                strings.memberCountFmt(memberCount.toString())
                            }

                            else -> {
                                null
                            }
                        }
                    val openDetails: (() -> Unit)? =
                        when {
                            header == null -> {
                                null
                            }

                            header.isGroup -> {
                                val conversationId = header.conversationId.toString()
                                val action: () -> Unit = { onGroupInfoClick(conversationId) }
                                action
                            }

                            header.peerUserId != null -> {
                                val peerId = header.peerUserId.toString()
                                val action: () -> Unit = { onProfileClick(peerId) }
                                action
                            }

                            else -> {
                                null
                            }
                        }
                    val inMultiPane = isInListDetailScene()
                    ChatConversationTopBar(
                        title = header?.title ?: initialTitle.orEmpty(),
                        subtitle = subtitle,
                        avatarName = header?.title ?: initialTitle.orEmpty(),
                        avatarUrl = if (header != null) header.avatarUrl else initialAvatarUrl,
                        conversationId = header?.conversationId?.toString() ?: conversationId,
                        showAvatar = header != null || initialTitle != null,
                        onBack = onBack,
                        showBackButton = !inMultiPane,
                        onHeaderClick = openDetails,
                        actions = {
                            if (openDetails != null && header != null) {
                                Box {
                                    IconButton(onClick = { headerMenuExpanded = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = strings.menuCd,
                                        )
                                    }
                                    AppDropdownMenu(
                                        expanded = headerMenuExpanded,
                                        onDismissRequest = { headerMenuExpanded = false },
                                    ) {
                                        AppDropdownMenuItem(
                                            text = if (header.isGroup) strings.groupInfoTitle else strings.profileTitle,
                                            leadingIcon = if (header.isGroup) Icons.Default.Info else Icons.Default.Person,
                                            onClick = {
                                                headerMenuExpanded = false
                                                openDetails.invoke()
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (isArchived) {
                    Text(strings.archivedConversationReadOnly, modifier = Modifier.padding(16.dp))
                } else if (uiState.selectionMode) {
                    val selectedMessages = uiState.selectedMessages
                    val actionableSelected = selectedMessages.filter { it.revokedAt == null }
                    SelectionActionBar(
                        selectedCount = selectedMessages.size,
                        canReply = selectedMessages.size == actionableSelected.size && actionableSelected.size == 1,
                        canCopy = actionableSelected.any { it.content is TextContent },
                        canForward = actionableSelected.isNotEmpty(),
                        onReply = {
                            actionableSelected.firstOrNull()?.let(
                                viewModel::setReplyToAndClearSelection,
                            )
                        },
                        onCopy = {
                            val text =
                                actionableSelected
                                    .mapNotNull { (it.content as? TextContent)?.text }
                                    .joinToString("\n")
                            viewModel.clearSelection()
                            coroutineScope.launch {
                                try {
                                    clipboard.setPlainText(text)
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Throwable) {
                                    // Clipboard access can be denied; still report the copy action.
                                }
                                snackbarState.show(strings.copied, SnackbarType.SUCCESS)
                            }
                        },
                        onForward = { viewModel.startForward(actionableSelected) },
                    )
                } else {
                    val draftInput by viewModel.input.collectAsStateWithLifecycle()
                    Box(
                        modifier =
                            Modifier
                                .background(MaterialTheme.colorScheme.surface),
                    ) {
                        ChatInputBar(
                            value = draftInput,
                            onValueChange = viewModel::onInputChanged,
                            onSend = viewModel::sendMessage,
                            replyTo = uiState.replyToMessage,
                            onClearReply = viewModel::clearReplyTo,
                            onImageClick = { imagePickerLauncher.launch() },
                            onVideoClick = { videoPickerLauncher.launch() },
                            onFileClick = { filePickerLauncher.launch() },
                            onVoiceClick = { audioPickerLauncher.launch() },
                            isSending = uiState.isSending,
                        )
                    }
                }
            },
        ) { padding ->
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(padding),
            ) {
                val initialContent = chatInitialContent(lazyMessages.itemCount, lazyMessages.loadState)
                var showInitialLoading by remember { mutableStateOf(false) }
                LaunchedEffect(initialContent) {
                    showInitialLoading = false
                    if (initialContent == ChatInitialContent.Loading) {
                        delay(AppMotion.LOADING_REVEAL_DELAY_MILLIS)
                        showInitialLoading = true
                    }
                }
                val displayedContent =
                    if (pendingMediaUploads.isNotEmpty()) {
                        ChatInitialContent.Messages
                    } else {
                        initialContent
                    }
                when (displayedContent) {
                    ChatInitialContent.Loading -> {
                        if (showInitialLoading) {
                            LoadingContent(
                                modifier = Modifier.fillMaxSize().padding(padding),
                            )
                        }
                    }

                    ChatInitialContent.Error -> {
                        ErrorContent(
                            message = strings.loadFailed,
                            modifier = Modifier.fillMaxSize().padding(padding),
                            onRetry = { lazyMessages.retry() },
                        )
                    }

                    ChatInitialContent.Empty -> {
                        EmptyContent(
                            message = strings.noMessages,
                            modifier = Modifier.fillMaxSize().padding(padding),
                        )
                    }

                    ChatInitialContent.Messages -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding =
                                PaddingValues(
                                    start = padding.calculateStartPadding(LocalLayoutDirection.current),
                                    end = padding.calculateEndPadding(LocalLayoutDirection.current),
                                    top = padding.calculateTopPadding(),
                                    bottom = padding.calculateBottomPadding() + 8.dp,
                                ),
                            state = listState,
                            reverseLayout = true,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
                        ) {
                            items(
                                items = pendingMediaUploads.asReversed(),
                                key = { "pending_media_${it.id}" },
                                contentType = { "own_pending_media" },
                            ) { upload ->
                                PendingMediaUploadMessage(
                                    upload = upload,
                                    progressFlow = viewModel.mediaUploadProgress,
                                    onRetry = viewModel::retryMediaUpload,
                                )
                            }

                            messageItems(
                                connectionState = connectionState,
                                itemCount = lazyMessages.itemCount,
                                itemProvider = { lazyMessages[it] },
                                formatter = formatter,
                                ownUserId = uiState.ownUserId,
                                onRetry = onRetryCallback.takeUnless { isArchived },
                                onReply = onReplyCallback.takeUnless { isArchived },
                                onAvatarClick = onAvatarClickCallback,
                                onImageClick = { image -> viewingImage = image },
                                onVideoPlayClick = { video -> playingVideo = video },
                                onFileClick = { file -> onFileDownload(file) },
                                selectionActive = uiState.selectionMode,
                                isArchived = isArchived,
                                selectedIds = selectedIds,
                                onToggleSelection = if (isArchived) null else viewModel::toggleSelection,
                                menuContent = menuContentCallback,
                            )

                            when (lazyMessages.loadState.append) {
                                is LoadState.Loading -> {
                                    item(key = "append_loading") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AppProgressIndicator(size = 20.dp)
                                        }
                                    }
                                }

                                is LoadState.Error -> {
                                    item(key = "append_error") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            androidx.compose.material3.TextButton(onClick = { lazyMessages.retry() }) {
                                                Text(
                                                    text = "${strings.loadFailed} · ${strings.retry}",
                                                    color = MaterialTheme.colorScheme.error,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                    }
                                }

                                else -> {}
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showScrollToBottomFab,
                    enter = fadeIn() + scaleIn(),
                    exit = fadeOut() + scaleOut(),
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(
                                end = 16.dp,
                                bottom = padding.calculateBottomPadding() + 16.dp,
                            ),
                ) {
                    Surface(
                        onClick = {
                            jumpToLatest()
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier =
                            Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = strings.scrollToBottomCd,
                                modifier = Modifier.size(20.dp),
                            )
                            if (unreadCount.value > 0) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (unreadCount.value > 99) "99+" else unreadCount.value.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        ForwardDialog(
            show = !isArchived && uiState.forwardingMessages.isNotEmpty(),
            targets = forwardTargets,
            isSending = uiState.isForwarding,
            onDismiss = viewModel::dismissForward,
            onTargetSelected = viewModel::forwardMessages,
        )

        // Media overlays render after the Scaffold so they cover the chat pane.
        viewingImage?.let { image ->
            ImageViewerHost(
                content = image,
                onDismiss = { viewingImage = null },
            )
        }
        playingVideo?.let { video ->
            VideoPlayerHost(
                content = video,
                onDismiss = { playingVideo = null },
            )
        }
    }
}

/** Bottom action bar shown in multi-select mode. */
@Composable
private fun SelectionActionBar(
    selectedCount: Int,
    canReply: Boolean,
    canCopy: Boolean,
    canForward: Boolean,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
) {
    val strings = LocalStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionAction(
                icon = Icons.AutoMirrored.Filled.Reply,
                label = strings.reply,
                enabled = canReply,
                onClick = onReply,
                modifier = Modifier.weight(1f),
            )
            SelectionAction(
                icon = Icons.Default.ContentCopy,
                label = strings.copy,
                enabled = canCopy,
                onClick = onCopy,
                modifier = Modifier.weight(1f),
            )
            SelectionAction(
                icon = Icons.AutoMirrored.Filled.Forward,
                label = strings.forward,
                enabled = canForward,
                onClick = onForward,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SelectionAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clickable(enabled = enabled, onClick = onClick)
                .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color =
                if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
        )
    }
}

/** Long-press/right-click message menu items (reply / copy / forward / multi-select). */
@Composable
private fun MessageContextMenu(
    isText: Boolean,
    isArchived: Boolean,
    dismiss: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onMultiSelect: () -> Unit,
) {
    val strings = LocalStrings.current
    if (!isArchived) {
        AppDropdownMenuItem(
            text = strings.reply,
            leadingIcon = Icons.AutoMirrored.Filled.Reply,
            onClick = {
                dismiss()
                onReply()
            },
        )
    }
    AppDropdownMenuItem(
        text = strings.copy,
        leadingIcon = Icons.Default.ContentCopy,
        enabled = isText,
        onClick = {
            dismiss()
            onCopy()
        },
    )
    if (!isArchived) {
        AppDropdownMenuItem(
            text = strings.forward,
            leadingIcon = Icons.AutoMirrored.Filled.Forward,
            onClick = {
                dismiss()
                onForward()
            },
        )
        AppDropdownMenuItem(
            text = strings.multiSelect,
            leadingIcon = Icons.Default.CheckCircle,
            onClick = {
                dismiss()
                onMultiSelect()
            },
        )
    }
}

/** Conversation picker shown when forwarding messages. */
@Composable
private fun ForwardDialog(
    show: Boolean,
    targets: List<ConversationUiModel>,
    isSending: Boolean,
    onDismiss: () -> Unit,
    onTargetSelected: (Uuid) -> Unit,
) {
    val strings = LocalStrings.current
    AppAlertDialog(
        show = show,
        onDismissRequest = onDismiss,
        title = strings.forwardTitle,
        dismissLabel = strings.cancel,
        onDismiss = onDismiss,
        dismissEnabled = !isSending,
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
            items(targets, key = { it.id }) { conversation ->
                ConversationItem(
                    conversation = conversation,
                    onClick = { onTargetSelected(conversation.id) },
                )
            }
        }
    }
}

@Composable
private fun PendingMediaUploadMessage(
    upload: PendingMediaUpload,
    progressFlow: StateFlow<Map<Uuid, Float?>>,
    onRetry: (Uuid) -> Unit,
) {
    val progressMap by progressFlow.collectAsStateWithLifecycle()
    PendingMediaBubble(
        upload = upload,
        progress = progressMap[upload.id],
        onRetry = onRetry,
    )
}

/** Reading history, even inside the first bubble, must never be interrupted by an arrival. */
internal fun shouldFollowChatArrival(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): Boolean = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0

private const val CHAT_LATEST_ANIMATION_MAX_ITEMS = 4

/** Short returns animate smoothly; longer jumps snap instead of composing every intermediate row. */
internal fun shouldAnimateChatJumpToLatest(firstVisibleItemIndex: Int): Boolean =
    firstVisibleItemIndex in 0..CHAT_LATEST_ANIMATION_MAX_ITEMS

/** Maps a visible LazyColumn item index to the paging index after pending upload placeholders. */
internal fun pagingIndexForVisibleMessage(
    itemIndex: Int,
    pendingUploadCount: Int,
): Int = itemIndex - pendingUploadCount
