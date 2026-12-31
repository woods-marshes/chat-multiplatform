package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationAction
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAnnotation
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.setPlainText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NativeArticleDiscussion(
    modifier: Modifier,
    view: AnnotationView,
    annotationsLoaded: Boolean = true,
    execute: suspend (String) -> Boolean,
    reader:
        @Composable (
            Modifier,
            onBarVisible: (Boolean) -> Unit,
            onTool: (PassageTool?) -> Unit,
            onOpenComments: (TextSelection) -> Unit,
        ) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val toolState = remember { mutableStateOf<PassageTool?>(null) }
    val toolGate = remember { PassageToolGate() }
    var filter by remember { mutableStateOf<TextSelection?>(null) }
    val readingBarHeightState = remember { mutableStateOf(0) }
    val onReadingBarPositioned =
        remember {
            { coordinates: LayoutCoordinates ->
                readingBarHeightState.value = coordinates.size.height
            }
        }
    val readerModifier = remember { Modifier.fillMaxSize() }
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(true) }
    var open by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    var selection by remember { mutableStateOf<TextSelection?>(null) }
    var quote by remember { mutableStateOf<TextSelection?>(null) }
    val onReaderBarVisible =
        remember {
            { next: Boolean ->
                visible = next
            }
        }
    val onReaderTool =
        remember {
            { pick: PassageTool? ->
                if (pick == null) {
                    toolGate.dismissed = null
                    toolState.value = null
                } else if (pick.selection != toolGate.dismissed) {
                    toolState.value = pick
                    if (pick.valid) selection = pick.selection
                }
            }
        }
    val textState = rememberTextFieldState()
    val commentListState = rememberLazyListState()
    val commentInputTransformation = remember { InputTransformation.maxLengthReject(MAX_COMMENT_LENGTH) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<AnnotationCommand?>(null) }
    var shareMenu by remember { mutableStateOf(false) }
    var forward by remember { mutableStateOf(false) }
    var paneWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val narrow = paneWidthPx > 0 && with(density) { paneWidthPx.toDp() < 720.dp }
    val count = view.annotations.count { !it.hidden && it.discussion }.toString() + if (view.older != null) "+" else ""

    val latestView = rememberUpdatedState(view)
    val latestExecute = rememberUpdatedState(execute)

    fun run(
        command: String,
        success: () -> Unit = {},
    ) {
        if (busy) return
        toolState.value = null
        busy = true
        scope.launch {
            try {
                failed = !latestExecute.value(command)
                if (!failed) success()
            } finally {
                busy = false
            }
        }
    }

    fun send(command: AnnotationCommand) {
        if (busy) return
        val previous = pending
        val request = if (previous != null && command.copy(requestId = previous.requestId) == previous) previous else command
        pending = request
        run(ProjectJson.encodeToString(request)) {
            pending = null
            if (command.text != null) textState.clearText()
            if (command.selection != null) {
                quote = null
                selection = null
            }
            if (command.action == AnnotationAction.FORWARD) forward = false
        }
    }

    fun show(
        next: Int,
        id: String? = null,
        passage: TextSelection? = null,
    ) {
        if (tab != next || focus != id || quote != passage) textState.clearText()
        if (passage == null && id == null) filter = null
        if (passage == null) selection = null
        tab = next
        focus = id
        quote = passage
        toolState.value = null
        open = true
    }
    val onReaderOpenComments =
        remember {
            { range: TextSelection ->
                filter = range
                show(1, passage = range)
                toolState.value = null
            }
        }
    // The bar overlays the reader; the reader reserves bottom padding while interactive.
    Box(modifier.onSizeChanged { paneWidthPx = it.width }) {
        reader(
            readerModifier,
            onReaderBarVisible,
            onReaderTool,
            onReaderOpenComments,
        )
        if (!open && failed) {
            TextButton(
                onClick = { run("refresh") },
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (visible) 96.dp else 0.dp),
            ) { Text(strings.readerFailed) }
        }
        AnimatedVisibility(
            visible = visible && annotationsLoaded,
            enter =
                fadeIn(animationSpec = tween(durationMillis = 180)) +
                    slideInVertically(
                        animationSpec =
                            tween(
                                durationMillis = 220,
                                easing = FastOutSlowInEasing,
                            ),
                    ) { height -> height },
            exit =
                fadeOut(animationSpec = tween(durationMillis = 120)) +
                    slideOutVertically(
                        animationSpec =
                            tween(
                                durationMillis = 170,
                                easing = FastOutSlowInEasing,
                            ),
                    ) { height -> height },
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp)
                        .onGloballyPositioned(onReadingBarPositioned),
                contentAlignment = Alignment.Center,
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
                    expandedShadowElevation = 6.dp,
                ) {
                    if (view.shareUrl != null) {
                        ReaderToolbarAction(
                            icon = if (view.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                            label = strings.readerLike,
                            count = view.likes.toString(),
                            selected = view.liked,
                            enabled = !busy && view.canWrite,
                        ) {
                            send(AnnotationCommand(Uuid.random(), if (view.liked) AnnotationAction.UNLIKE else AnnotationAction.LIKE))
                        }
                    }
                    ReaderToolbarAction(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        label = strings.readerComments,
                        count = count,
                    ) { show(0) }
                    if (view.shareUrl != null) {
                        ReaderToolbarAction(
                            icon = if (view.saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            label = strings.readerBookmark,
                            count = view.saves.toString(),
                            selected = view.saved,
                            enabled = !busy && view.canWrite,
                        ) {
                            send(AnnotationCommand(Uuid.random(), if (view.saved) AnnotationAction.UNSAVE else AnnotationAction.SAVE))
                        }
                        Box {
                            ReaderToolbarAction(
                                icon = Icons.Outlined.Share,
                                label = strings.readerShare,
                            ) {
                                toolState.value = null
                                shareMenu = true
                            }
                            DropdownMenu(shareMenu, { shareMenu = false }) {
                                DropdownMenuItem({ Text(strings.copy) }, {
                                    shareMenu = false
                                    run("copy-link")
                                })
                                DropdownMenuItem({ Text(strings.readerShare) }, {
                                    shareMenu = false
                                    run("system-share")
                                })
                                if (view.canWrite) {
                                    DropdownMenuItem({ Text(strings.forward) }, {
                                        shareMenu = false
                                        run("conversations") {
                                            forward = true
                                            open = true
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
        PassageToolOverlay(
            toolState = toolState,
            open = open,
            visible = visible,
            readingBarHeightState = readingBarHeightState,
            marks = view.annotations,
            writable = view.canWrite,
            busy = busy,
            onCopy = { pick ->
                toolGate.dismissed = pick.selection
                scope.launch {
                    try {
                        clipboard.setPlainText(pick.selection.quote)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        // Clipboard unavailable: keep the action silent.
                    }
                }
                toolState.value = null
            },
            onHighlight = { pick, id ->
                val cmd =
                    if (id == null) {
                        AnnotationCommand(Uuid.random(), AnnotationAction.HIGHLIGHT, selection = pick.selection)
                    } else {
                        AnnotationCommand(Uuid.random(), AnnotationAction.DELETE, threadId = id)
                    }
                toolGate.dismissed = pick.selection
                toolState.value = null
                send(cmd)
            },
            onComment = { pick ->
                toolGate.dismissed = pick.selection
                filter = pick.group ?: pick.selection
                show(1, passage = pick.selection)
                toolState.value = null
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
    val dismiss = {
        open = false
        forward = false
    }
    val latestDismiss = rememberUpdatedState(dismiss)
    val latestRun =
        rememberUpdatedState<(String, () -> Unit) -> Unit> { command, onSuccess ->
            run(command, onSuccess)
        }
    val latestSend =
        rememberUpdatedState<(AnnotationCommand) -> Unit> { command ->
            send(command)
        }
    val latestShow =
        rememberUpdatedState<(Int, String?, TextSelection?) -> Unit> { next, id, passage ->
            show(next, id, passage)
        }
    val body: @Composable () -> Unit =
        remember {
            movableContentOf {
                val view = latestView.value
                val strings = LocalStrings.current
                val active = remember(view.annotations, focus) { view.annotations.find { it.id.toString() == focus } }
                val shown =
                    remember(view.annotations, filter, tab) {
                        view.annotations.filter { mark ->
                            val inRange = filter?.let { outer -> mark.position?.let(outer::containsMark) == true } ?: true
                            inRange &&
                                if (tab == 2) {
                                    mark.hidden || mark.reportCount > 0
                                } else {
                                    !mark.hidden && mark.fullArticle == (tab == 0)
                                }
                        }
                    }
                val count =
                    remember(view.annotations, view.older) {
                        view.annotations.count { !it.hidden && it.discussion }.toString() +
                            if (view.older != null) "+" else ""
                    }
                val highlightGroups =
                    remember(shown, tab) {
                        if (tab == 2) {
                            emptyList()
                        } else {
                            shown
                                .filter { !it.discussion && !it.fullArticle }
                                .groupBy { it.position ?: it.original.selection }
                                .values
                                .toList()
                        }
                    }
                val threads =
                    remember(shown, tab) {
                        shown.filter { tab == 2 || it.discussion || it.fullArticle }
                    }
                val fillsWindow = LocalArticlePanelFillsWindow.current
                Column(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(
                            if (fillsWindow) {
                                1f
                            } else {
                                .86f
                            },
                        ).imePadding(),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(top = 2.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text =
                                        when {
                                            filter != null -> strings.readerLine
                                            forward -> strings.forward
                                            else -> strings.readerComments
                                        },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (filter == null && !forward && count.isNotEmpty()) {
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Text(
                                            text = count,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                            if (filter != null && !forward) {
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                ) {
                                    Row(Modifier.height(IntrinsicSize.Min)) {
                                        Box(
                                            Modifier
                                                .width(3.dp)
                                                .fillMaxHeight()
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                                        )
                                        Text(
                                            text = filter?.quote.orEmpty(),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            onClick = { latestDismiss.value() },
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = strings.readerClose,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    if (filter == null && !forward) {
                        val labels =
                            listOfNotNull(
                                strings.readerFull,
                                strings.readerLine,
                                strings.readerModerate.takeIf { view.canModerate },
                            )
                        ReaderSegmentedTabs(
                            labels = labels,
                            selected = tab.coerceAtMost(labels.lastIndex),
                            onSelect = { latestShow.value(it, null, null) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (failed) {
                        TextButton(
                            onClick = { latestRun.value("refresh", {}) },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text(strings.readerFailed) }
                    }
                    LaunchedEffect(focus, tab, filter, annotationsLoaded, threads) {
                        val threadIndex = threads.indexOfFirst { it.id.toString() == focus }
                        val target =
                            if (threadIndex >= 0) {
                                highlightGroups.size + threadIndex
                            } else {
                                0
                            }
                        commentListState.scrollToItem(target)
                    }
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        state = commentListState,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (forward) {
                            items(view.conversations, key = {
                                "chat:${it.id}"
                            }) { c ->
                                Surface(
                                    onClick = {
                                        latestSend.value(
                                            AnnotationCommand(Uuid.random(), AnnotationAction.FORWARD, conversationId = c.id),
                                        )
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            c.title,
                                            Modifier.weight(1f),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Icon(
                                            Icons.AutoMirrored.Filled.Send,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                            if (view.conversations.isEmpty()) {
                                item { ReaderSheetEmptyState(strings.readerNoChat) }
                            }
                            item {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    TextButton(onClick = { forward = false }) { Text(strings.cancel) }
                                }
                            }
                        } else {
                            items(
                                highlightGroups,
                                key = { marks -> marks.joinToString("-") { it.id.toString() } },
                            ) { marks ->
                                val people =
                                    marks
                                        .distinctBy { it.author }
                                        .joinToString(strings.readerPeopleSeparator) { it.author }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                                        Text(
                                            strings.readerHighlightedBy(people),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            strings.readerHighlightQuote(
                                                marks
                                                    .first()
                                                    .original.selection.quote,
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                            items(threads, key = { it.id.toString() }) { thread ->
                                ReaderComment(
                                    thread,
                                    view,
                                    busy,
                                    selection ?: quote,
                                    { latestShow.value(tab, thread.id.toString(), null) },
                                    { command -> latestSend.value(command) },
                                    { latestRun.value("replies:${thread.id}", {}) },
                                )
                            }
                            if (shown.isEmpty()) {
                                item { ReaderSheetEmptyState(strings.readerEmpty) }
                            }
                            if (view.older != null) {
                                item {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                        TextButton(onClick = { latestRun.value("older", {}) }, enabled = !busy) {
                                            Text(strings.spaceMore)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (!forward && tab != 2) {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(top = 8.dp, bottom = 12.dp),
                        ) {
                            if (!view.canWrite) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                ) {
                                    Text(
                                        strings.readerSignIn,
                                        Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                val canSend = active?.let { it.discussion && !it.resolved && !it.hidden } ?: (tab == 0 || quote != null)
                                if (active != null || (quote != null && filter == null)) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                quote?.quote ?: "${strings.reply} ${active?.author}",
                                                Modifier.weight(1f).padding(vertical = 8.dp),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            IconButton(
                                                onClick = {
                                                    focus = null
                                                    quote = filter
                                                    textState.clearText()
                                                },
                                                modifier = Modifier.size(36.dp),
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = strings.cancel,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (canSend) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(22.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)),
                                        ) {
                                            BasicTextField(
                                                state = textState,
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                                enabled = !busy,
                                                inputTransformation = commentInputTransformation,
                                                textStyle =
                                                    MaterialTheme.typography.bodyMedium.copy(
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    ),
                                                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                                                decorator = { innerTextField ->
                                                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                                        CommentPlaceholder(
                                                            textState = textState,
                                                            text = strings.readerCompose,
                                                        )
                                                        innerTextField()
                                                    }
                                                },
                                            )
                                        }
                                        val send = {
                                            val action =
                                                when {
                                                    active != null -> AnnotationAction.REPLY
                                                    quote != null -> AnnotationAction.DISCUSS
                                                    else -> AnnotationAction.COMMENT
                                                }
                                            latestSend.value(
                                                AnnotationCommand(
                                                    Uuid.random(),
                                                    action,
                                                    threadId = active?.id,
                                                    selection =
                                                        quote.takeIf {
                                                            action == AnnotationAction.DISCUSS
                                                        },
                                                    text = textState.text.toString().trim(),
                                                ),
                                            )
                                        }
                                        CommentSendButton(
                                            textState = textState,
                                            busy = busy,
                                            contentDescription = strings.sendCd,
                                            onClick = send,
                                        )
                                    }
                                } else if (active == null) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                    ) {
                                        Text(
                                            strings.readerSelect,
                                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    if (narrow) {
        ReaderCommentsSheet(show = open, onDismissRequest = dismiss) { body() }
    } else if (open) {
        ArticlePanelDialog(onDismissRequest = dismiss) {
            Surface(
                modifier =
                    if (LocalArticlePanelFillsWindow.current) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.widthIn(max = 1060.dp).fillMaxWidth(.9f)
                    },
                shape = RoundedCornerShape(18.dp),
            ) { body() }
        }
    }
}

@Composable
private fun CommentPlaceholder(
    textState: TextFieldState,
    text: String,
) {
    if (textState.text.isEmpty()) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        )
    }
}

@Composable
private fun CommentSendButton(
    textState: TextFieldState,
    busy: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val sendEnabled = textState.text.isNotBlank() && !busy
    Surface(
        onClick = onClick,
        enabled = sendEnabled,
        modifier = Modifier.size(48.dp),
        shape = CircleShape,
        color =
            if (sendEnabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        contentColor =
            if (sendEnabled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                Icons.AutoMirrored.Filled.Send,
                contentDescription = contentDescription,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Suppresses toolbar re-emissions for the selection whose action was just executed. The reader
 * keeps emitting caret geometry for a live selection while scrolling; the dismissed toolbar must
 * not reappear until the reader reports a fresh gesture (`null`) or a different selection.
 */
private class PassageToolGate {
    var dismissed: TextSelection? = null
}

@Composable
private fun PassageToolOverlay(
    toolState: State<PassageTool?>,
    open: Boolean,
    visible: Boolean,
    readingBarHeightState: State<Int>,
    marks: List<ArticleAnnotation>,
    writable: Boolean,
    busy: Boolean,
    onCopy: (PassageTool) -> Unit,
    onHighlight: (PassageTool, Uuid?) -> Unit,
    onComment: (PassageTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pick = toolState.value
    // Keep the overlay container mounted so toggling the toolbar does not relayout the reader
    // subtree and trigger another round of anchor measurements on every show or hide.
    Box(modifier) {
        if (pick != null && !open) {
            PassageTools(
                tool = pick,
                marks = marks,
                writable = writable,
                busy = busy,
                bottomInsetPx = if (visible) readingBarHeightState.value else 0,
                copy = { onCopy(pick) },
                highlight = { id -> onHighlight(pick, id) },
                comment = { onComment(pick) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Hosts the wide-layout panel. Desktop needs a real window: inside the reader's native popup layers
 * a Compose dialog only receives forwarded key events, so the IME cannot reach the composer.
 */
@Composable
internal expect fun ArticlePanelDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
)

/**
 * The desktop dialog sized itself to the card and lets the card fill it,
 * avoiding a separate window backdrop around the panel.
 */
internal val LocalArticlePanelFillsWindow = staticCompositionLocalOf { false }

@Composable
private fun ReaderSegmentedTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            } else {
                                Color.Transparent
                            },
                        ).selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color =
                        if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ReaderSheetEmptyState(text: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 52.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.ChatBubbleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReaderToolbarAction(
    icon: ImageVector,
    label: String,
    count: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    click: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor =
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            selected -> colors.primary
            else -> LocalContentColor.current
        }
    val containerColor = if (selected) colors.primary.copy(alpha = 0.12f) else Color.Transparent
    Row(
        modifier =
            Modifier
                .height(48.dp)
                .widthIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .background(containerColor)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = click,
                ).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        if (count != null) {
            Text(
                text = count,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReaderComment(
    thread: ArticleAnnotation,
    view: AnnotationView,
    busy: Boolean,
    selection: TextSelection?,
    reply: () -> Unit,
    send: (AnnotationCommand) -> Unit,
    older: () -> Unit,
) {
    val s = LocalStrings.current
    var menu by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<Uuid?>(null) }

    fun command(
        action: AnnotationAction,
        message: Uuid? = null,
    ) = send(
        AnnotationCommand(
            Uuid.random(),
            action,
            thread.id,
            message,
            selection =
                selection.takeIf {
                    action ==
                        AnnotationAction.REATTACH
                },
        ),
    )
    // One card per thread: the old flat column with a divider per thread made replies, quotes
    // and actions blur into each other.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            thread.author.take(1).uppercase(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Text(
                    thread.author,
                    Modifier.weight(1f).padding(start = 10.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (thread.resolved) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            s.readerResolved,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                if (view.canWrite && (thread.canDelete || !thread.isMine || thread.canManage || view.canModerate)) {
                    Box {
                        IconButton(onClick = { menu = true }, enabled = !busy, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = s.spaceMoreActions,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(menu, { menu = false }) {
                            val actions =
                                buildList {
                                    if (thread.canDelete) add(s.readerRemove to AnnotationAction.DELETE)
                                    if (!thread.isMine && !thread.hidden) add(s.readerReport to AnnotationAction.REPORT)
                                    if (view.canModerate) {
                                        add(
                                            if (thread.hidden) {
                                                s.readerRestore to AnnotationAction.RESTORE
                                            } else {
                                                s.readerHide to
                                                    AnnotationAction.HIDE
                                            },
                                        )
                                    }
                                    if (thread.canManage && !thread.fullArticle && !thread.hidden) {
                                        if (thread.discussion) {
                                            add(
                                                if (thread.resolved) {
                                                    s.readerReopen to AnnotationAction.REOPEN
                                                } else {
                                                    s.readerResolve to
                                                        AnnotationAction.RESOLVE
                                                },
                                            )
                                        }
                                        if (selection != null) add(s.readerReattach to AnnotationAction.REATTACH)
                                    }
                                }
                            actions.forEach { (label, value) ->
                                DropdownMenuItem({ Text(label) }, {
                                    menu = false
                                    command(value)
                                })
                            }
                        }
                    }
                }
            }
            if (!thread.fullArticle) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                        )
                        Text(
                            thread.original.selection.quote,
                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (thread.olderMessage != null) {
                TextButton(
                    onClick = older,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) { Text(s.readerEarlier, style = MaterialTheme.typography.labelMedium) }
            }
            thread.messages.forEachIndexed { index, message ->
                val indented = index > 0 || thread.olderMessage != null
                val showAuthor = indented || message.author != thread.author
                Column(
                    Modifier.padding(
                        start = if (indented) 18.dp else 0.dp,
                        top = if (index == 0 && thread.olderMessage == null) 10.dp else 8.dp,
                    ),
                ) {
                    if (showAuthor) {
                        Text(
                            message.author,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            message.text ?: s.readerDeleted,
                            Modifier.weight(1f).padding(top = if (showAuthor) 2.dp else 0.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color =
                                if (message.text == null) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                        )
                        if (message.canDelete && message.text != null) {
                            IconButton(
                                enabled = !busy,
                                onClick = { deleteId = message.id },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = s.readerRemove,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (busy) 0.4f else 0.8f),
                                )
                            }
                        }
                    }
                }
            }
            if (thread.discussion && view.canWrite && !thread.hidden && !thread.resolved) {
                Row(Modifier.padding(top = 10.dp)) {
                    Surface(
                        onClick = reply,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Reply,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                s.reply,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(s.readerRemove) },
            text = { Text(s.readerDeletePrompt) },
            confirmButton = {
                TextButton(onClick = {
                    deleteId =
                        null
                    command(AnnotationAction.DELETE, id)
                }) { Text(s.confirm) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text(s.cancel) } },
        )
    }
}

private const val MAX_COMMENT_LENGTH: Int = 4_000
