package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

/**
 * Space home: what you can read, and the books you are building.
 *
 * The old screen stacked a hero card, a bookmark dump and two unstyled lists in one column.
 * Each concern now has its own card with one clear action.
 */
@Composable
internal fun SpaceHome(
    state: SpaceScreenState,
    signedIn: Boolean,
    onFeed: () -> Unit,
    onCreate: () -> Unit,
    onOpen: (Uuid, SpaceMode) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
) {
    val strings = LocalStrings.current
    val bookmarksRepository = koinInject<ArticleAnnotationRepository>()
    val scope = rememberCoroutineScope()
    val error = state.error
    var bookmarks by remember(signedIn) { mutableStateOf<List<ArticleBookmark>?>(null) }
    var bookmarksFailed by remember(signedIn) { mutableStateOf(false) }
    var bookmarksBusy by remember(signedIn) { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SpaceCard {
                Text(
                    text = strings.spaceHomeTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = strings.spaceHomeSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = spaceMuted(),
                )
                ChatAppButton(
                    onClick = onFeed,
                    label = strings.spaceArticleFeed,
                    style = ButtonStyle.PRIMARY,
                    size = ButtonSize.SM,
                )
            }
        }

        if (error != null && state.mySpaces.isEmpty() && state.publicSpaces.isEmpty()) {
            item {
                SpaceCard {
                    SpaceNotice(text = strings.errorLabel(error), isError = true)
                }
            }
        }

        if (signedIn) {
            item {
                SpaceCard {
                    SpaceSectionHeader(title = strings.spaceBookmarks)
                    when {
                        bookmarksFailed -> {
                            SpaceNotice(
                                text = strings.spaceCouldNotLoadBookmarks,
                                isError = true,
                                actionLabel = strings.retry,
                                onAction = { bookmarksFailed = false },
                            )
                        }

                        bookmarks == null -> {
                            ChatAppButton(
                                onClick = {
                                    scope.launch {
                                        bookmarksBusy = true
                                        try {
                                            bookmarks = bookmarksRepository.bookmarks()
                                            bookmarksFailed = false
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (_: Exception) {
                                            bookmarksFailed = true
                                        } finally {
                                            bookmarksBusy = false
                                        }
                                    }
                                },
                                label = strings.spaceBookmarks,
                                style = ButtonStyle.SECONDARY,
                                size = ButtonSize.SM,
                                isLoading = bookmarksBusy,
                            )
                        }

                        bookmarks?.isEmpty() == true -> {
                            SpaceNotice(text = strings.spaceNoBookmarksYet)
                        }

                        else -> {
                            bookmarks?.forEach { bookmark ->
                                SpaceLinkRow(
                                    title = bookmark.title,
                                    onClick = {
                                        val space = bookmark.spaceId
                                        if (space != null) {
                                            onOpen(space, SpaceMode.PUBLIC)
                                        } else {
                                            onArticle(bookmark.id, bookmark.authorId ?: Uuid.NIL)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item {
                SpaceSectionHeader(
                    title = strings.spaceMySpaces,
                    trailing = {
                        ChatAppButton(
                            onClick = onCreate,
                            label = strings.spaceCreateSpace,
                            style = ButtonStyle.SECONDARY,
                            size = ButtonSize.SM,
                        )
                    },
                )
            }
            if (state.mySpaces.isEmpty() && !state.busy && state.error == null) {
                item { SpaceNotice(text = strings.spaceMySpacesEmpty) }
            }
            items(state.mySpaces, key = { "mine-${it.id}" }) { space ->
                SpaceSummaryRow(
                    space = space,
                    badge = strings.roleLabel(space.role),
                    onClick = { onOpen(space.id, SpaceMode.MANAGE) },
                )
            }
        }

        item { SpaceSectionHeader(title = strings.spacePublicSpaces) }
        if (state.publicSpaces.isEmpty() && !state.busy && state.error == null) {
            item { SpaceNotice(text = strings.spacePublicEmpty) }
        }
        items(state.publicSpaces, key = { "public-${it.id}" }) { space ->
            SpaceSummaryRow(
                space = space,
                badge = strings.spacePublic,
                onClick = { onOpen(space.id, SpaceMode.PUBLIC) },
            )
        }
    }
}

@Composable
private fun SpaceSummaryRow(
    space: SpaceSummary,
    badge: String,
    onClick: () -> Unit,
) {
    SpaceCard(modifier = Modifier.fillMaxWidth()) {
        SpaceLinkRow(title = space.title, badge = badge, onClick = onClick)
    }
}

@Composable
internal fun SpaceLinkRow(
    title: String,
    onClick: () -> Unit,
    badge: String? = null,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        badge?.let { SpaceBadge(it) }
    }
}
