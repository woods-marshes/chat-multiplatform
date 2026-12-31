package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppPullToRefreshBox
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.components.feedback.AppSnackbarHost
import com.github.woodsmarshes.chat.core.ui.components.feedback.SnackbarType
import com.github.woodsmarshes.chat.core.ui.components.feedback.rememberAppSnackbarState
import com.github.woodsmarshes.chat.core.ui.components.isInListDetailScene
import com.github.woodsmarshes.chat.core.ui.components.state.EmptyContent
import com.github.woodsmarshes.chat.core.ui.components.state.ErrorContent
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import com.github.woodsmarshes.chat.lyricist.Strings
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults

/**
 * Trash listing with restore, permanent delete and empty-trash actions.
 *
 * The list is online-only and cursor-paginated by the server-provided
 * (deletedAt, id) pair; remaining retention time comes from the server so the
 * UI never depends on the device clock.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleTrashScreen(
    onBack: () -> Unit,
    onListChanged: () -> Unit,
    viewModel: ArticleTrashViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val inMultiPane = isInListDetailScene()
    val snackbarState = rememberAppSnackbarState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.notice) {
        val notice = uiState.notice ?: return@LaunchedEffect
        val type = if (notice.isError) SnackbarType.ERROR else SnackbarType.SUCCESS
        viewModel.consumeNotice()
        scope.launch { snackbarState.show(message = notice.message, type = type) }
    }

    LaunchedEffect(uiState.listRefreshRevision) {
        if (uiState.listRefreshRevision > 0) onListChanged()
    }

    // Load the next page once the last rows scroll into view; the ViewModel
    // drops duplicate or superseded requests.
    LaunchedEffect(listState, uiState.items.size, uiState.hasMore) {
        if (!uiState.hasMore) return@LaunchedEffect
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            layoutInfo.totalItemsCount > 0 && lastVisible >= layoutInfo.totalItemsCount - 2
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd) viewModel.loadMore()
        }
    }

    val pendingDelete = uiState.pendingPermanentDeleteItem
    if (pendingDelete != null) {
        AppAlertDialog(
            show = true,
            onDismissRequest = viewModel::dismissPermanentDelete,
            title = strings.articleTrashDeleteTitle,
            summary = strings.articleTrashDeleteConfirm,
            confirmLabel = strings.articleTrashDeleteConfirmAction,
            onConfirm = viewModel::confirmPermanentDelete,
            confirmEnabled = pendingDelete.id !in uiState.deletingIds,
            confirmDanger = true,
            dismissLabel = strings.cancel,
            onDismiss = viewModel::dismissPermanentDelete,
            dismissEnabled = pendingDelete.id !in uiState.deletingIds,
        )
    }

    if (uiState.showEmptyTrashConfirm) {
        AppAlertDialog(
            show = true,
            onDismissRequest = viewModel::dismissEmptyTrashConfirm,
            title = strings.articleTrashEmptyTitle,
            summary = strings.articleTrashEmptyConfirm,
            confirmLabel = strings.articleTrashEmptyConfirmAction,
            onConfirm = viewModel::confirmEmptyTrash,
            confirmEnabled = !uiState.isEmptying,
            confirmDanger = true,
            dismissLabel = strings.cancel,
            onDismiss = viewModel::dismissEmptyTrashConfirm,
            dismissEnabled = !uiState.isEmptying,
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { AppSnackbarHost(snackbarState) },
        topBar = {
            ChatTopAppBar(
                title = strings.articleTrashTitle,
                showBackButton = !inMultiPane,
                onBackClick = onBack,
                actions = {
                    ChatAppButton(
                        onClick = viewModel::requestEmptyTrash,
                        label = strings.articleTrashEmptyAction,
                        style = ButtonStyle.TEXT,
                        size = ButtonSize.SM,
                        enabled = uiState.items.isNotEmpty() && !uiState.isLoading && !uiState.isMutating,
                        isLoading = uiState.isEmptying,
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            when {
                uiState.isInitialLoading && uiState.items.isEmpty() -> {
                    LoadingContent(modifier = Modifier.fillMaxSize())
                }

                uiState.error != null && uiState.items.isEmpty() -> {
                    ErrorContent(
                        message = uiState.error ?: strings.articleTrashLoadFailed,
                        modifier = Modifier.fillMaxSize(),
                        onRetry = viewModel::retry,
                    )
                }

                else -> {
                    AppPullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = viewModel::refresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                        ) {
                            if (uiState.items.isEmpty()) {
                                item(key = "trash-empty") {
                                    EmptyContent(
                                        message = strings.articleTrashEmpty,
                                        modifier = Modifier.fillParentMaxSize(),
                                    )
                                }
                            } else {
                                item(key = "trash-hint") {
                                    Text(
                                        text = strings.articleTrashRetentionHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                                items(
                                    items = uiState.items,
                                    key = { it.id.toString() },
                                    contentType = { "trash-item" },
                                ) { item ->
                                    ArticleTrashItemCard(
                                        item = item,
                                        onRestore = { viewModel.restore(item.id) },
                                        onRequestDelete = { viewModel.requestPermanentDelete(item.id) },
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                        restoring = item.id in uiState.restoringIds,
                                        deleting = item.id in uiState.deletingIds,
                                        actionsEnabled = !uiState.isLoading && !uiState.isEmptying,
                                    )
                                }
                                when {
                                    uiState.loadMoreError -> {
                                        item(key = "trash-load-more-error") {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                ChatAppButton(
                                                    onClick = viewModel::loadMore,
                                                    label = strings.articleTrashLoadMoreFailed,
                                                    style = ButtonStyle.TEXT_DANGER,
                                                    size = ButtonSize.SM,
                                                    enabled = !uiState.isLoading && !uiState.isMutating,
                                                )
                                            }
                                        }
                                    }

                                    uiState.isLoadingMore -> {
                                        item(key = "trash-loading-more") {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                AppProgressIndicator(size = 20.dp, strokeWidth = 2.dp)
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = strings.articleTrashLoadingMore,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }

                                    uiState.hasMore -> {
                                        item(key = "trash-load-more") {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                ChatAppButton(
                                                    onClick = viewModel::loadMore,
                                                    label = strings.articleTrashLoadMore,
                                                    style = ButtonStyle.TEXT,
                                                    size = ButtonSize.SM,
                                                    enabled = !uiState.isLoading && !uiState.isMutating,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleTrashItemCard(
    item: ArticleTrashItem,
    onRestore: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier,
    restoring: Boolean = false,
    deleting: Boolean = false,
    actionsEnabled: Boolean = true,
) {
    val strings = LocalStrings.current
    val isMiuix = isMiuixTheme()
    var menuExpanded by remember { mutableStateOf(false) }
    val rowEnabled = actionsEnabled && !restoring && !deleting
    val title = item.title.ifBlank { strings.articleUntitled }
    val expiringSoon = item.remainingDays <= 1

    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            TrashCover(coverImage = item.coverImage, modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(top = 6.dp),
                    )
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            enabled = rowEnabled,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = strings.articleTrashMoreActionsCd,
                            )
                        }
                        AppDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            AppDropdownMenuItem(
                                text = strings.articleTrashDeletePermanently,
                                leadingIcon = Icons.Outlined.DeleteForever,
                                enabled = rowEnabled,
                                danger = true,
                                onClick = {
                                    menuExpanded = false
                                    onRequestDelete()
                                },
                            )
                        }
                    }
                }
                val excerpt = item.excerpt
                if (!excerpt.isNullOrBlank()) {
                    Text(
                        text = excerpt,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TrashTag(label = statusLabel(item.status, strings), color = statusColor(item.status))
                    TrashTag(
                        label = remainingLabel(item.remainingDays, strings),
                        color =
                            if (expiringSoon) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                    if (expiringSoon) {
                        Text(
                            text = strings.articleTrashExpiringSoon,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text =
                        "${strings.articleTrashDeletedAtFmt(formatTrashMoment(item.deletedAt, strings))} · " +
                            strings.articleTrashExpiresAtFmt(formatTrashMoment(item.expiresAt, strings)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAppButton(
                        onClick = onRestore,
                        label = strings.articleTrashRestore,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.SM,
                        enabled = actionsEnabled && !deleting,
                        isLoading = restoring,
                    )
                }
            }
        }
    }

    if (isMiuix) {
        MiuixCard(
            modifier = modifier,
            colors = MiuixCardDefaults.defaultColors(),
        ) {
            content()
        }
    } else {
        Card(
            modifier = modifier,
            colors = CardDefaults.cardColors(),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun TrashCover(
    coverImage: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.Article,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(28.dp),
        )
        if (!coverImage.isNullOrBlank()) {
            AsyncImage(
                model = coverImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun TrashTag(
    label: String,
    color: Color,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(color.copy(alpha = 0.12f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun statusColor(status: ArticleStatus) =
    when (status) {
        ArticleStatus.PUBLISHED -> MaterialTheme.colorScheme.primary
        ArticleStatus.DRAFT -> MaterialTheme.colorScheme.error
    }

private fun statusLabel(
    status: ArticleStatus,
    strings: Strings,
): String =
    when (status) {
        ArticleStatus.PUBLISHED -> strings.articleStatusPublished
        ArticleStatus.DRAFT -> strings.articleStatusDraft
    }

private fun remainingLabel(
    remainingDays: Int,
    strings: Strings,
): String =
    when {
        remainingDays <= 0 -> strings.articleTrashExpiresToday
        remainingDays == 1 -> strings.articleTrashRemainingUnderDay
        else -> strings.articleTrashRemainingDaysFmt(remainingDays.toString())
    }

private fun formatTrashMoment(
    instant: Instant,
    strings: Strings,
): String {
    val local = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    val date = local.date
    val month = date.month.number.toString()
    val day = date.day.toString()
    val hour =
        local.time.hour
            .toString()
            .padStart(2, '0')
    val minute =
        local.time.minute
            .toString()
            .padStart(2, '0')
    return "${strings.monthFmt(month)}${strings.dayFmt(day)} $hour:$minute"
}
