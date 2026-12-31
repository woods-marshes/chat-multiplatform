package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppFloatingActionButton
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppPullToRefreshBox
import com.github.woodsmarshes.chat.core.ui.components.AppTabRow
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.components.LocalAccountAffordance
import com.github.woodsmarshes.chat.core.ui.components.feedback.AppSnackbarHost
import com.github.woodsmarshes.chat.core.ui.components.feedback.SnackbarType
import com.github.woodsmarshes.chat.core.ui.components.feedback.rememberAppSnackbarState
import com.github.woodsmarshes.chat.core.ui.components.isInListDetailScene
import com.github.woodsmarshes.chat.core.ui.components.item.articleItems
import com.github.woodsmarshes.chat.core.ui.components.state.EmptyContent
import com.github.woodsmarshes.chat.core.ui.components.state.ErrorContent
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import kotlin.uuid.Uuid

private val log = KotlinLogging.logger {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleListScreen(
    onArticleClick: (id: Uuid, authorId: Uuid, authorPreview: Boolean) -> Unit,
    onCreateClick: () -> Unit,
    onReviewClick: (String) -> Unit,
    onSpacesClick: () -> Unit,
    onTrashClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedArticleId: Uuid? = null,
    refreshVersion: Int = 0,
    viewModel: ArticleListViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allArticles = viewModel.allArticles.collectAsLazyPagingItems()
    val myArticles = viewModel.myArticles.collectAsLazyPagingItems()
    var showReviewCode by rememberSaveable { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val inMultiPane = isInListDetailScene()
    val strings = LocalStrings.current
    val snackbarState = rememberAppSnackbarState()
    val scope = rememberCoroutineScope()
    val navigationEventState = rememberNavigationEventState(NavigationEventInfo.None)

    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = uiState.selectionMode,
        onBackCompleted = viewModel::clearSelection,
    )

    LaunchedEffect(uiState.notice) {
        val notice = uiState.notice ?: return@LaunchedEffect
        val type = if (notice.isError) SnackbarType.ERROR else SnackbarType.SUCCESS
        viewModel.consumeNotice()
        scope.launch { snackbarState.show(message = notice.message, type = type) }
    }

    // Reload both tabs after trash operations so restored articles reappear immediately.
    LaunchedEffect(refreshVersion) {
        if (refreshVersion > 0) {
            viewModel.refreshArticles()
        }
    }

    // Sync tab -> pager
    LaunchedEffect(uiState.selectedTabIndex) {
        pagerState.animateScrollToPage(uiState.selectedTabIndex)
    }
    // Sync settled pager -> tab. Skip the initial snapshot so restoring a
    // non-default tab is not overwritten by page 0, and observe every scroll
    // completion so an interrupted tab animation still reconciles the selection.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
            .drop(1)
            .collect { (scrolling, page) ->
                if (!scrolling) viewModel.selectTab(page)
            }
    }

    if (showReviewCode) {
        ReviewCodeDialog(
            onDismiss = { showReviewCode = false },
            onConfirm = { input ->
                showReviewCode = false
                onReviewClick(input)
            },
        )
    }

    if (uiState.pendingDeleteIds.isNotEmpty()) {
        AppAlertDialog(
            show = true,
            onDismissRequest = viewModel::dismissDeleteRequest,
            title = strings.articleDelete,
            summary = strings.articleDeleteConfirmMsg,
            confirmLabel = strings.articleDeleteAction,
            onConfirm = viewModel::confirmDelete,
            confirmEnabled = !uiState.isDeleting,
            confirmDanger = true,
            dismissLabel = strings.cancel,
            onDismiss = viewModel::dismissDeleteRequest,
            dismissEnabled = !uiState.isDeleting,
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { AppSnackbarHost(snackbarState) },
        topBar = {
            if (uiState.selectionMode) {
                ChatTopAppBar(
                    title = strings.articleSelectedCountFmt(uiState.selectedArticleIds.size.toString()),
                    showBackButton = true,
                    onBackClick = viewModel::clearSelection,
                )
            } else {
                ChatTopAppBar(
                    title = strings.articleTitle,
                    actions = {
                        IconButton(onClick = onSpacesClick) { Icon(Icons.Outlined.CollectionsBookmark, strings.spaceSpaces) }
                        Box {
                            IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, strings.spaceMoreActions) }
                            AppDropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                if (uiState.selectedTabIndex == 1) {
                                    AppDropdownMenuItem(
                                        text = strings.multiSelect,
                                        leadingIcon = Icons.Default.CheckCircle,
                                        onClick = {
                                            more = false
                                            viewModel.enterSelection()
                                        },
                                    )
                                }
                                AppDropdownMenuItem(
                                    text = strings.spaceOpenArticleReview,
                                    leadingIcon = Icons.Outlined.Link,
                                    onClick = {
                                        more = false
                                        showReviewCode = true
                                    },
                                )
                                AppDropdownMenuItem(
                                    text = strings.articleTrashTitle,
                                    leadingIcon = Icons.Outlined.Delete,
                                    onClick = {
                                        more = false
                                        onTrashClick()
                                    },
                                )
                            }
                        }
                        LocalAccountAffordance.current?.invoke()
                    },
                )
            }
        },
        bottomBar = {
            if (uiState.selectionMode) {
                ArticleSelectionActionBar(
                    selectedCount = uiState.selectedArticleIds.size,
                    deleting = uiState.isDeleting,
                    onDelete = { viewModel.requestDelete(uiState.selectedArticleIds) },
                )
            }
        },
        floatingActionButton = {
            if (!uiState.selectionMode) {
                AppFloatingActionButton(
                    onClick = onCreateClick,
                    icon = Icons.Default.Add,
                    contentDescription = strings.articleCreateCd,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            // Tabs: All | Mine
            if (!uiState.selectionMode) {
                AppTabRow(
                    tabs = listOf(strings.articleAllTab, strings.articleMyTab),
                    selectedTabIndex = uiState.selectedTabIndex,
                    onTabSelected = viewModel::selectTab,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    withContour = false,
                )
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !uiState.selectionMode,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
            ) { page ->
                val articles = if (page == 1) myArticles else allArticles
                ArticleListContent(
                    articles = articles,
                    selectedArticleId = if (inMultiPane) selectedArticleId else null,
                    selectionMode = page == 1 && uiState.selectionMode,
                    selectedArticleIds = if (page == 1) uiState.selectedArticleIds else emptySet(),
                    onArticleClick = { id, authorId -> onArticleClick(id, authorId, page == 1) },
                    onToggleSelection =
                        if (page == 1) {
                            { id: Uuid -> viewModel.toggleSelection(id) }
                        } else {
                            null
                        },
                    onDelete =
                        if (page == 1) {
                            { id: Uuid -> viewModel.requestDelete(setOf(id)) }
                        } else {
                            null
                        },
                    onMultiSelect =
                        if (page == 1) {
                            { id: Uuid -> viewModel.enterSelection(id) }
                        } else {
                            null
                        },
                )
            }
        }
    }
}

// ---- Extracted list content (shared by all / my tabs) ----

@Composable
private fun ArticleListContent(
    articles: LazyPagingItems<ArticleListUiModel>,
    selectedArticleId: Uuid? = null,
    selectionMode: Boolean = false,
    selectedArticleIds: Set<Uuid> = emptySet(),
    onArticleClick: (id: Uuid, authorId: Uuid) -> Unit,
    onToggleSelection: ((Uuid) -> Unit)? = null,
    onDelete: ((Uuid) -> Unit)? = null,
    onMultiSelect: ((Uuid) -> Unit)? = null,
) {
    val strings = LocalStrings.current

    val refreshState = articles.loadState.refresh
    if (refreshState is LoadState.Error) {
        LaunchedEffect(refreshState) {
            log.error(refreshState.error) { "Article list refresh failed" }
        }
    }

    when {
        articles.loadState.refresh is LoadState.Loading && articles.itemCount == 0 -> {
            LoadingContent(modifier = Modifier.fillMaxSize())
        }

        articles.loadState.refresh is LoadState.Error && articles.itemCount == 0 -> {
            ErrorContent(
                message = strings.loadFailed,
                modifier = Modifier.fillMaxSize(),
                onRetry = { articles.retry() },
            )
        }

        articles.itemCount == 0 && articles.loadState.refresh is LoadState.NotLoading -> {
            EmptyContent(
                message = strings.articleNoArticles,
                modifier = Modifier.fillMaxSize(),
            )
        }

        else -> {
            val isRefreshing = articles.loadState.refresh is LoadState.Loading

            AppPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { articles.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    articleItems(
                        itemCount = articles.itemCount,
                        itemProvider = { articles[it] },
                        onArticleClick = onArticleClick,
                        selectedArticleId = selectedArticleId,
                        selectionMode = selectionMode,
                        selectedArticleIds = selectedArticleIds,
                        onToggleSelection = onToggleSelection,
                        onDelete = onDelete,
                        onMultiSelect = onMultiSelect,
                    )

                    when (articles.loadState.append) {
                        is LoadState.Loading -> {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AppProgressIndicator(size = 24.dp)
                                }
                            }
                        }

                        is LoadState.Error -> {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ChatAppButton(
                                        onClick = { articles.retry() },
                                        label = "${strings.articleLoadMoreFailed} · ${strings.retry}",
                                        style = ButtonStyle.TEXT_DANGER,
                                        size = ButtonSize.SM,
                                    )
                                }
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleSelectionActionBar(
    selectedCount: Int,
    deleting: Boolean,
    onDelete: () -> Unit,
) {
    val strings = LocalStrings.current
    val enabled = selectedCount > 0 && !deleting
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 3.dp,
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
            val contentColor =
                if (enabled) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(enabled = enabled, role = Role.Button, onClick = onDelete)
                        .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (deleting) {
                    AppProgressIndicator(size = 22.dp, strokeWidth = 2.dp, color = contentColor)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        tint = contentColor,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (deleting) strings.articleDeleting else strings.articleDeleteAction,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                )
            }
        }
    }
}

private fun normalizeReviewCode(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val input =
        when {
            trimmed.substringAfter("#/articles/proposal/", "").isNotEmpty() -> {
                "draft:" + trimmed.substringAfter("#/articles/proposal/")
            }

            trimmed.substringAfter("#/articles/review/", "").isNotEmpty() -> {
                trimmed.substringAfter("#/articles/review/")
            }

            else -> {
                trimmed
            }
        }
    val id =
        Uuid.parseOrNull(input.substringAfter(':')).let { uuid ->
            uuid?.takeIf { ':' !in input || input.startsWith("draft:") || input.startsWith("review:") }
        }
    return id?.let { if (input.startsWith("draft:")) "draft:$it" else "review:$it" }
}

@Composable
private fun ReviewCodeDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val strings = LocalStrings.current
    var code by rememberSaveable { mutableStateOf("") }
    val normalized = normalizeReviewCode(code)
    val invalid = code.isNotBlank() && normalized == null
    AppAlertDialog(
        show = true,
        onDismissRequest = onDismiss,
        title = strings.spaceOpenArticleReview,
        dismissLabel = strings.cancel,
        onDismiss = onDismiss,
        confirmLabel = strings.spaceOpen,
        onConfirm = { normalized?.let(onConfirm) },
        confirmEnabled = normalized != null,
    ) {
        Text(
            text = strings.articleInviteHint,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        AppTextField(
            value = code,
            onValueChange = { code = it },
            label = strings.spaceReviewOrEditorCode,
            singleLine = true,
            isError = invalid,
            errorText = if (invalid) strings.spaceReviewCodeInvalid else null,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
