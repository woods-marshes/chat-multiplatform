package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedItem
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** Discoverable articles, filterable by tag. */
@Composable
internal fun SpaceFeed(
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    viewer: Uuid?,
    onOpen: (Uuid, SpaceMode, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val error = state.error
    var tag by remember { mutableStateOf(state.filter.orEmpty()) }
    var editingTags by remember { mutableStateOf<Pair<Uuid, String>?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SpaceCard {
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    label = { Text(strings.spaceFilterByTag) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChatAppButton(
                        onClick = { scope.launch { controller.feed(tag.trim().ifEmpty { null }) } },
                        label = strings.spaceFilter,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.SM,
                        enabled = !state.busy,
                    )
                    if (state.filter != null) {
                        ChatAppButton(
                            onClick = {
                                tag = ""
                                scope.launch { controller.feed(null) }
                            },
                            label = strings.spaceClearFilter,
                            style = ButtonStyle.TEXT,
                            size = ButtonSize.SM,
                            enabled = !state.busy,
                        )
                    }
                }
            }
        }

        if (error != null && state.feed.isEmpty()) {
            item {
                SpaceCard {
                    SpaceNotice(text = strings.errorLabel(error), isError = true)
                }
            }
        }
        if (state.feed.isEmpty() && !state.busy && state.error == null) {
            item { SpaceNotice(text = strings.spaceNoMatchingArticles) }
        }

        items(state.feed, key = { it.id.toString() }) { item ->
            FeedStory(
                item = item,
                canTag = item.spaceId == null && viewer != null && viewer == item.author.id,
                onOpen = {
                    val space = item.spaceId
                    if (space != null) onOpen(space, SpaceMode.PUBLIC, item.entryId) else onArticle(item.id, item.author.id)
                },
                onTag = { label ->
                    tag = label
                    scope.launch { controller.feed(label) }
                },
                onEditTags = {
                    scope.launch {
                        controller.getTags(item.id)?.let { editingTags = item.id to it.joinToString() }
                    }
                },
            )
        }

        if (state.cursor != null) {
            item {
                ChatAppButton(
                    onClick = { scope.launch { controller.feed(state.filter, true) } },
                    label = strings.spaceMore,
                    style = ButtonStyle.SECONDARY,
                    size = ButtonSize.SM,
                    enabled = !state.busy,
                    isLoading = state.busy,
                    fullWidth = true,
                )
            }
        }
    }

    editingTags?.let { (article, value) ->
        var draft by remember(article) { mutableStateOf(value) }
        AlertDialog(
            onDismissRequest = { editingTags = null },
            title = { Text(strings.spaceArticleTags) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(strings.spaceTagsCommaSeparated) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    onClick = {
                        scope.launch {
                            val saved =
                                controller.setTags(
                                    article,
                                    draft.split(',').map(String::trim).filter(String::isNotEmpty),
                                )
                            if (saved != null) {
                                editingTags = null
                                controller.feed(state.filter)
                            }
                        }
                    },
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { editingTags = null }) { Text(strings.cancel) } },
        )
    }
}

@Composable
private fun FeedStory(
    item: ArticleFeedItem,
    canTag: Boolean,
    onOpen: () -> Unit,
    onTag: (String) -> Unit,
    onEditTags: () -> Unit,
) {
    val strings = LocalStrings.current
    SpaceCard {
        Text(
            text = item.author.displayName ?: item.author.username,
            style = MaterialTheme.typography.labelMedium,
            color = spaceMuted(),
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        )
        if (item.tags.isNotEmpty() || canTag) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item.tags.forEach { label ->
                    TextButton(onClick = { onTag(label) }) { Text("#$label") }
                }
                if (canTag) {
                    ChatAppButton(
                        onClick = onEditTags,
                        label = strings.spaceTags,
                        style = ButtonStyle.SECONDARY,
                        size = ButtonSize.SM,
                    )
                }
            }
        }
    }
}
