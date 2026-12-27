package com.github.woodsmarshes.chat.feature.article.ui.space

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceErrorScope
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppTabRow
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.coroutines.CancellationException
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

internal enum class SpaceHomeTab { BOOKS, DISCOVER, BOOKMARKS }

/** Book hub with three concrete tabs: my books, discover, and bookmarks. */
@Composable
internal fun SpaceHome(
    state: SpaceScreenState,
    signedIn: Boolean,
    viewer: Uuid?,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    selectedTab: SpaceHomeTab = SpaceHomeTab.BOOKS,
    onSelectTab: (SpaceHomeTab) -> Unit = {},
    onCreate: () -> Unit,
    onDelete: (Uuid) -> Unit,
    onOpenSpace: (Uuid, SpaceMode, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
    tagEditor: Pair<Uuid, String>?,
    onOpenTagEditor: (Uuid) -> Unit,
    onCloseTagEditor: () -> Unit,
    onSaveTags: (Uuid, List<String>) -> Unit,
) {
    val strings = LocalStrings.current
    val tab = selectedTab
    val bookmarkRepository = koinInject<ArticleAnnotationRepository>()
    var bookmarks by remember(signedIn) { mutableStateOf<List<ArticleBookmark>?>(null) }
    var bookmarksFailed by remember(signedIn) { mutableStateOf(false) }
    var bookmarksReload by remember(signedIn) { mutableIntStateOf(0) }

    LaunchedEffect(tab, signedIn, bookmarksReload) {
        if (tab != SpaceHomeTab.BOOKMARKS || !signedIn || bookmarks != null) return@LaunchedEffect
        bookmarksFailed = false
        try {
            bookmarks = bookmarkRepository.bookmarks()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            bookmarksFailed = true
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(spacePageColor())) {
        AppTabRow(
            tabs =
                listOf(
                    strings.spaceTabMyBooks,
                    strings.spaceTabDiscover,
                    strings.spaceTabBookmarks,
                ),
            selectedTabIndex = tab.ordinal,
            onTabSelected = { onSelectTab(SpaceHomeTab.entries[it]) },
        )
        AppHorizontalDivider()
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                SpaceHomeTab.BOOKS -> {
                    MyBooksTab(
                        state = state,
                        signedIn = signedIn,
                        onCreate = onCreate,
                        onDelete = onDelete,
                        onOpenSpace = onOpenSpace,
                        onRetry = {
                            runAction {
                                controller.list(signedIn)
                                controller.feed(state.filter)
                            }
                        },
                    )
                }

                SpaceHomeTab.DISCOVER -> {
                    SpaceDiscoverContent(
                        state = state,
                        viewer = viewer,
                        controller = controller,
                        runAction = runAction,
                        tagEditor = tagEditor,
                        onOpenTagEditor = onOpenTagEditor,
                        onCloseTagEditor = onCloseTagEditor,
                        onSaveTags = onSaveTags,
                        onOpenSpace = onOpenSpace,
                        onArticle = onArticle,
                    )
                }

                SpaceHomeTab.BOOKMARKS -> {
                    BookmarksTab(
                        signedIn = signedIn,
                        bookmarks = bookmarks,
                        failed = bookmarksFailed,
                        onRetry = { bookmarksReload++ },
                        onOpenSpace = onOpenSpace,
                        onArticle = onArticle,
                        onGoDiscover = { onSelectTab(SpaceHomeTab.DISCOVER) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MyBooksTab(
    state: SpaceScreenState,
    signedIn: Boolean,
    onCreate: () -> Unit,
    onDelete: (Uuid) -> Unit,
    onOpenSpace: (Uuid, SpaceMode, Uuid?) -> Unit,
    onRetry: () -> Unit,
) {
    val strings = LocalStrings.current
    val error = state.errorFor(SpaceErrorScope.Library)
    if (!signedIn) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpaceEmptyState(
                icon = Icons.Outlined.CollectionsBookmark,
                title = strings.spaceTabMyBooks,
                body = strings.spaceSignedOutBooks,
            )
        }
        return
    }
    val owned = remember(state.mySpaces) { state.mySpaces.filter { it.role == null || it.role == SpaceRole.OWNER } }
    val participated = remember(state.mySpaces) { state.mySpaces.filter { it.role != null && it.role != SpaceRole.OWNER } }
    if (state.isPending(SpaceRequestError.LoadSpaces) && state.mySpaces.isEmpty() && error == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AppProgressIndicator(size = 28.dp)
        }
        return
    }
    if (error == SpaceRequestError.LoadSpaces && state.mySpaces.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpaceEmptyState(
                icon = Icons.Outlined.CollectionsBookmark,
                title = strings.spaceErrorLoadSpaces,
                body = strings.errorLabel(SpaceRequestError.LoadSpaces),
                actionLabel = strings.retry,
                onAction = onRetry,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.mySpaces.isEmpty()) {
            item {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = strings.spaceMyBooksEmptyTitle,
                    body = strings.spaceMyBooksEmptyBody,
                    actionLabel = strings.spaceCreateSpace,
                    onAction = onCreate,
                    modifier = Modifier.fillParentMaxHeight(0.75f),
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.spaceBookCount(state.mySpaces.size.toString()),
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                        modifier = Modifier.weight(1f),
                    )
                    ChatAppButton(
                        onClick = onCreate,
                        label = strings.spaceCreateSpace,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.SM,
                    )
                }
            }
            if (error != null) {
                item {
                    SpaceNotice(
                        text = strings.errorLabel(error),
                        isError = true,
                    )
                }
            }
            if (owned.isNotEmpty()) {
                items(owned, key = { "owned-${it.id}" }, contentType = { "book" }) { book ->
                    BookCard(
                        book = book,
                        onClick = { onOpenSpace(book.id, SpaceMode.MANAGE, null) },
                        onDelete = if (book.role == SpaceRole.OWNER) ({ onDelete(book.id) }) else null,
                    )
                }
            }
            if (participated.isNotEmpty()) {
                item {
                    Text(
                        text = strings.spaceParticipatedBooks,
                        style = spaceSectionStyle(),
                        color = spaceOnSurfaceColor(),
                        modifier = Modifier.padding(top = if (owned.isEmpty()) 0.dp else 8.dp),
                    )
                }
                items(participated, key = { "member-${it.id}" }, contentType = { "book" }) { book ->
                    BookCard(
                        book = book,
                        onClick = {
                            val targetMode =
                                when (book.role) {
                                    SpaceRole.READER -> SpaceMode.RESTRICTED
                                    SpaceRole.REVIEWER, SpaceRole.EDITOR -> SpaceMode.MANAGE
                                    else -> SpaceMode.PUBLIC
                                }
                            onOpenSpace(book.id, targetMode, null)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCard(
    book: SpaceSummary,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val strings = LocalStrings.current
    var menu by remember(book.id) { mutableStateOf(false) }
    SpaceCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SpaceCover(
                title = book.title,
                modifier = Modifier.width(56.dp).height(76.dp),
                charSize = 22.sp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = book.title.ifBlank { strings.spaceChapterUntitled },
                        style = spaceItemStyle(),
                        color = spaceOnSurfaceColor(),
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    book.role?.takeIf { it != SpaceRole.OWNER }?.let { role ->
                        SpaceBadge(text = strings.roleLabel(role), tone = SpaceBadgeTone.ACCENT)
                    }
                }
                if (book.description.isNotBlank()) {
                    Text(
                        text = book.description,
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SpaceBadge(
                        text = strings.statusLabel(book.status),
                        tone = spaceStatusTone(book.status),
                    )
                    SpaceBadge(
                        text = strings.bookVisibilityLabel(book.isPublic, book.discoverable),
                        tone = if (book.isPublic) SpaceBadgeTone.ACCENT else SpaceBadgeTone.NEUTRAL,
                    )
                }
                val meta =
                    buildString {
                        append(
                            book.updatedAt?.let { updated ->
                                strings.spaceBookMetaWithDate(
                                    strings.spaceVolumeCount(book.volumeCount.toString(), book.chapterCount.toString()),
                                    formatSpaceDate(updated),
                                )
                            } ?: strings.spaceVolumeCount(book.volumeCount.toString(), book.chapterCount.toString()),
                        )
                    }
                Text(
                    text = meta,
                    style = spaceLabelStyle(),
                    color = spaceMutedColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onDelete != null) {
                Box {
                    SpaceIconButton(
                        icon = Icons.Filled.MoreVert,
                        contentDescription = strings.spaceMoreActions,
                        onClick = { menu = true },
                    )
                    AppDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        AppDropdownMenuItem(
                            text = strings.spaceDeleteSpace,
                            onClick = {
                                menu = false
                                onDelete()
                            },
                            danger = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksTab(
    signedIn: Boolean,
    bookmarks: List<ArticleBookmark>?,
    failed: Boolean,
    onRetry: () -> Unit,
    onOpenSpace: (Uuid, SpaceMode, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
    onGoDiscover: () -> Unit,
) {
    val strings = LocalStrings.current
    if (!signedIn) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpaceEmptyState(
                icon = Icons.Outlined.BookmarkBorder,
                title = strings.spaceTabBookmarks,
                body = strings.spaceSignedOutBookmarks,
            )
        }
        return
    }
    if (failed) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpaceEmptyState(
                icon = Icons.Outlined.BookmarkBorder,
                title = strings.spaceCouldNotLoadBookmarks,
                body = strings.spaceBookmarksLoadFailedBody,
                actionLabel = strings.retry,
                onAction = onRetry,
            )
        }
        return
    }
    if (bookmarks == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AppProgressIndicator(size = 28.dp)
        }
        return
    }
    if (bookmarks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SpaceEmptyState(
                icon = Icons.Outlined.BookmarkBorder,
                title = strings.spaceBookmarksEmptyTitle,
                body = strings.spaceNoBookmarksYet,
                actionLabel = strings.spaceGoDiscover,
                onAction = onGoDiscover,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            bookmarks,
            key = { "${it.spaceId ?: "article"}-${it.entryId ?: ""}-${it.id}" },
            contentType = { if (it.spaceId != null) "chapter" else "article" },
        ) { bookmark ->
            SpaceCard(
                onClick = {
                    val spaceId = bookmark.spaceId
                    if (spaceId != null) {
                        onOpenSpace(spaceId, SpaceMode.PUBLIC, bookmark.entryId)
                    } else {
                        onArticle(bookmark.id, bookmark.authorId ?: Uuid.NIL)
                    }
                },
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SpaceBadge(
                            text = if (bookmark.spaceId != null) strings.spaceChapter else strings.spaceSectionArticles,
                            tone = if (bookmark.spaceId != null) SpaceBadgeTone.ACCENT else SpaceBadgeTone.NEUTRAL,
                        )
                        bookmark.spaceTitle?.takeIf { it.isNotBlank() }?.let { title ->
                            Text(
                                text = strings.spaceBookTitleQuoted(title),
                                style = spaceLabelStyle(),
                                color = spaceMutedColor(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = bookmark.title,
                        style = spaceItemStyle(),
                        color = spaceOnSurfaceColor(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    bookmark.authorName?.takeIf { it.isNotBlank() }?.let { author ->
                        Text(
                            text = author,
                            style = spaceSmallStyle(),
                            color = spaceMutedColor(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
