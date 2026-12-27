package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedItem
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.data.repository.SpaceErrorScope
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlin.uuid.Uuid

private const val DISCOVER_ALL = 0
private const val DISCOVER_BOOKS = 1
private const val DISCOVER_ARTICLES = 2

/** Discover tab: public books and standalone public articles, with search, kind filter and tags. */
@Composable
internal fun SpaceDiscoverContent(
    state: SpaceScreenState,
    viewer: Uuid?,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    tagEditor: Pair<Uuid, String>?,
    onOpenTagEditor: (Uuid) -> Unit,
    onCloseTagEditor: () -> Unit,
    onSaveTags: (Uuid, List<String>) -> Unit,
    onOpenSpace: (Uuid, SpaceMode, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
) {
    val strings = LocalStrings.current
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableIntStateOf(DISCOVER_ALL) }
    val error = state.errorFor(SpaceErrorScope.Discover)
    val loadingFeed = state.isPending(SpaceRequestError.LoadFeed)
    val loadingSpaces = state.isPending(SpaceRequestError.LoadSpaces)
    val savingTags = state.isPending(SpaceRequestError.SaveTags)
    val selectedTag = state.filter
    val tags =
        remember(state.feed, selectedTag) {
            (listOfNotNull(selectedTag) + state.feed.flatMap { it.tags }).distinct().take(16)
        }
    val trimmedQuery = query.trim()
    val books =
        remember(state.publicSpaces, trimmedQuery, kind, selectedTag) {
            if (kind != DISCOVER_ARTICLES && selectedTag == null) {
                state.publicSpaces.filter { it.discoverable }.filter { book ->
                    trimmedQuery.isEmpty() ||
                        book.title.contains(trimmedQuery, ignoreCase = true) ||
                        book.description.contains(trimmedQuery, ignoreCase = true) ||
                        book.owner?.let {
                            it.username.contains(trimmedQuery, ignoreCase = true) ||
                                it.displayName.orEmpty().contains(trimmedQuery, ignoreCase = true)
                        } == true
                }
            } else {
                emptyList()
            }
        }
    val articles =
        remember(state.feed, trimmedQuery, kind) {
            if (kind != DISCOVER_BOOKS) {
                state.feed.filter { item ->
                    trimmedQuery.isEmpty() ||
                        item.title.contains(trimmedQuery, ignoreCase = true) ||
                        item.author.username.contains(trimmedQuery, ignoreCase = true) ||
                        item.author.displayName
                            .orEmpty()
                            .contains(trimmedQuery, ignoreCase = true) ||
                        item.tags.any { it.contains(trimmedQuery, ignoreCase = true) }
                }
            } else {
                emptyList()
            }
        }
    val loadingInitial =
        (loadingFeed || loadingSpaces) &&
            state.publicSpaces.isEmpty() &&
            state.feed.isEmpty() &&
            error == null
    val filtered = trimmedQuery.isNotEmpty() || selectedTag != null || kind != DISCOVER_ALL
    val emptyResult =
        !loadingInitial &&
            !loadingFeed &&
            !loadingSpaces &&
            error == null &&
            books.isEmpty() &&
            articles.isEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = strings.spaceSearchPlaceholder,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = spaceMutedColor(),
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SpaceChipRow {
                    SpaceChip(
                        label = strings.spaceFilterAll,
                        selected = kind == DISCOVER_ALL,
                        onClick = { kind = DISCOVER_ALL },
                    )
                    SpaceChip(
                        label = strings.spaceFilterBooks,
                        selected = kind == DISCOVER_BOOKS,
                        onClick = { kind = DISCOVER_BOOKS },
                    )
                    SpaceChip(
                        label = strings.spaceFilterArticles,
                        selected = kind == DISCOVER_ARTICLES,
                        onClick = { kind = DISCOVER_ARTICLES },
                    )
                }
                if (tags.isNotEmpty()) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tags.forEach { tag ->
                            SpaceChip(
                                label = "#$tag",
                                selected = tag == selectedTag,
                                onClick = {
                                    if (tag == selectedTag) {
                                        runAction { controller.feed(null) }
                                    } else {
                                        kind = DISCOVER_ARTICLES
                                        runAction { controller.feed(tag) }
                                    }
                                },
                            )
                        }
                        if (selectedTag != null) {
                            ChatAppButton(
                                onClick = { runAction { controller.feed(null) } },
                                label = strings.spaceClearTagFilter,
                                style = ButtonStyle.TEXT,
                                size = ButtonSize.SM,
                            )
                        }
                    }
                }
            }
        }

        if (error != null) {
            item(key = "error") {
                val retryable = error == SpaceRequestError.LoadFeed
                SpaceNotice(
                    text = strings.errorLabel(error),
                    isError = true,
                    actionLabel = if (retryable) strings.retry else null,
                    onAction =
                        if (retryable) {
                            { runAction { controller.feed(state.filter) } }
                        } else {
                            null
                        },
                )
            }
        }

        if (loadingInitial) {
            item(key = "loading") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    AppProgressIndicator(size = 28.dp)
                }
            }
        } else if (emptyResult) {
            item(key = "empty") {
                if (filtered) {
                    SpaceEmptyState(
                        icon = Icons.Outlined.CollectionsBookmark,
                        title = strings.spaceDiscoverNoResultsTitle,
                        body = strings.spaceNoMatchingArticles,
                        actionLabel = strings.spaceClearFilters,
                        onAction = {
                            query = ""
                            kind = DISCOVER_ALL
                            if (selectedTag != null) runAction { controller.feed(null) }
                        },
                    )
                } else {
                    SpaceEmptyState(
                        icon = Icons.Outlined.CollectionsBookmark,
                        title = strings.spaceDiscoverEmptyTitle,
                        body = strings.spaceDiscoverEmptyBody,
                    )
                }
            }
        } else {
            if (books.isNotEmpty()) {
                item(key = "books-header") {
                    SectionHeader(title = strings.spaceSectionBooks, count = books.size)
                }
                items(books, key = { "book-${it.id}" }, contentType = { "book" }) { book ->
                    PublicBookCard(
                        book = book,
                        onClick = { onOpenSpace(book.id, SpaceMode.PUBLIC, null) },
                    )
                }
            }
            if (articles.isNotEmpty()) {
                item(key = "articles-header") {
                    SectionHeader(title = strings.spaceSectionArticles, count = articles.size)
                }
                items(articles, key = { "article-${it.id}" }, contentType = { "article" }) { item ->
                    val canTag = item.spaceId == null && viewer != null && viewer == item.author.id
                    DiscoverArticleRow(
                        item = item,
                        canTag = canTag,
                        onOpen = {
                            val spaceId = item.spaceId
                            if (spaceId != null) {
                                onOpenSpace(spaceId, SpaceMode.PUBLIC, item.entryId)
                            } else {
                                onArticle(item.id, item.author.id)
                            }
                        },
                        onTag = { tag ->
                            kind = DISCOVER_ARTICLES
                            runAction { controller.feed(tag) }
                        },
                        onEditTags = { onOpenTagEditor(item.id) },
                    )
                }
            }
            if (state.cursor != null && kind != DISCOVER_BOOKS) {
                item(key = "more") {
                    ChatAppButton(
                        onClick = { runAction { controller.feed(state.filter, true) } },
                        label = strings.spaceMore,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                        enabled = !loadingFeed,
                        isLoading = loadingFeed,
                        fullWidth = true,
                    )
                }
            }
        }
    }

    if (tagEditor != null) {
        val (article, initial) = tagEditor
        var draft by remember(article) { mutableStateOf(initial) }
        SpaceDialog(
            title = strings.spaceArticleTags,
            onDismiss = onCloseTagEditor,
            confirmLabel = strings.save,
            onConfirm = {
                onSaveTags(
                    article,
                    draft.split(',', '，').map(String::trim).filter(String::isNotEmpty),
                )
            },
            confirmEnabled = !savingTags,
            dismissLabel = strings.cancel,
            busy = savingTags,
        ) {
            val tagError = state.errorFor(SpaceErrorScope.Discover) == SpaceRequestError.SaveTags
            AppTextField(
                value = draft,
                onValueChange = { draft = it },
                label = strings.spaceTagsCommaSeparated,
                singleLine = true,
                enabled = !savingTags,
                isError = tagError,
                errorText = if (tagError) strings.errorLabel(SpaceRequestError.SaveTags) else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = spaceSectionStyle(),
            color = spaceOnSurfaceColor(),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString(),
            style = spaceLabelStyle(),
            color = spaceMutedColor(),
        )
    }
}

@Composable
private fun PublicBookCard(
    book: SpaceSummary,
    onClick: () -> Unit,
) {
    val strings = LocalStrings.current
    SpaceCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpaceCover(
                title = book.title,
                modifier = Modifier.width(60.dp).height(82.dp),
                charSize = 24.sp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = book.title.ifBlank { strings.spaceChapterUntitled },
                    style = spaceItemStyle(),
                    color = spaceOnSurfaceColor(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                book.owner?.let { owner ->
                    Text(
                        text = owner.displayNameOrUsername(),
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (book.description.isNotBlank()) {
                    Text(
                        text = book.description,
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = strings.spaceVolumeCount(book.volumeCount.toString(), book.chapterCount.toString()),
                    style = spaceLabelStyle(),
                    color = spaceMutedColor(),
                )
            }
        }
    }
}

@Composable
private fun DiscoverArticleRow(
    item: ArticleFeedItem,
    canTag: Boolean,
    onOpen: () -> Unit,
    onTag: (String) -> Unit,
    onEditTags: () -> Unit,
) {
    val strings = LocalStrings.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onOpen)
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = item.title,
                style = spaceItemStyle(),
                color = spaceOnSurfaceColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.author.displayNameOrUsername(),
                    style = spaceSmallStyle(),
                    color = spaceMutedColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = strings.spaceFeedDateSuffix(formatSpaceDate(item.publishedAt)),
                    style = spaceLabelStyle(),
                    color = spaceMutedColor(),
                )
            }
            if (item.tags.isNotEmpty() || canTag) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item.tags.forEach { tag ->
                            Text(
                                text = "#$tag",
                                style = spaceLabelStyle().copy(fontWeight = FontWeight.Medium),
                                color = spaceAccentColor(),
                                modifier =
                                    Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) { onTag(tag) }
                                        .padding(horizontal = 4.dp, vertical = 12.dp),
                                maxLines = 1,
                            )
                        }
                    }
                    if (canTag) {
                        ChatAppButton(
                            onClick = onEditTags,
                            label = strings.spaceTags,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                        )
                    }
                }
            }
        }
        AppHorizontalDivider()
    }
}
