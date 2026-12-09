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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.article.ui.ArticleReader
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlin.uuid.Uuid

/**
 * Reading a space: its directory, and one chapter at a time.
 *
 * The old reader hid the chapter position and buried "back to directory" among text buttons.
 * The chapter view now states where you are and puts the three moves you actually make —
 * directory, previous, next — in one bar.
 */
@Composable
internal fun SpaceReader(
    spaceId: Uuid,
    mode: SpaceMode,
    entryId: Uuid?,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    viewer: Uuid?,
    onOpen: (SpaceMode, Uuid?, Uuid?) -> Unit,
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    val release = state.release
    val chapter = state.chapter
    val error = state.error

    if (release == null) {
        if (error != null) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                SpaceNotice(
                    text = strings.errorLabel(error),
                    isError = true,
                    actionLabel = strings.retry,
                    onAction = { scope.launch { controller.read(spaceId, entryId, null, mode.restricted) } },
                )
            }
        } else {
            LoadingContent(modifier = Modifier.fillMaxSize())
        }
        return
    }

    val chapters =
        release.manifest
            .outline()
            .map { it.second }
            .filter { it.articleId != null }

    if (chapter == null || entryId == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SpaceCard {
                    Text(
                        text = release.manifest.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SpaceBadge(
                            text =
                                if (release.state == SpaceReviewState.PUBLISHED) {
                                    strings.spacePublished
                                } else {
                                    strings.spaceReadingReview
                                },
                            emphasized = release.state != SpaceReviewState.PUBLISHED,
                        )
                        if (chapters.isNotEmpty()) {
                            Text(
                                strings.spaceChapterCount(chapters.size.toString()),
                                style = MaterialTheme.typography.bodySmall,
                                color = spaceMuted(),
                            )
                        }
                    }
                    if (chapters.isEmpty()) {
                        SpaceNotice(text = strings.spaceDirectoryEmptyPublic)
                    } else {
                        ChatAppButton(
                            onClick = { onOpen(mode, chapters.first().id, release.id) },
                            label = strings.spaceStartReading,
                            style = ButtonStyle.PRIMARY,
                            size = ButtonSize.SM,
                        )
                    }
                }
            }
            items(release.manifest.outline(), key = { it.second.id.toString() }) { (depth, item) ->
                if (item.articleId == null) {
                    Text(
                        text = item.label,
                        modifier = Modifier.padding(start = (depth * 16).dp, top = 6.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = spaceMuted(),
                    )
                } else {
                    val number = chapters.indexOfFirst { it.id == item.id } + 1
                    SpaceCard(modifier = Modifier.padding(start = (depth * 16).dp)) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpen(mode, item.id, release.id) }
                                    .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = number.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = spaceMuted(),
                            )
                            Text(
                                text = item.label,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val index = chapters.indexOfFirst { it.id == entryId }
    val json = remember(chapter) { ProjectJson.encodeToString(JsonElement.serializer(), chapter.article.content) }
    val target =
        chapter.article.publishedRevisionId?.let {
            AnnotationTarget(chapter.article.id, it, spaceId, entryId, release.id, mode == SpaceMode.REVIEW)
        }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = release.manifest.breadcrumb(entryId).joinToString(" / ") { it.label },
                style = MaterialTheme.typography.labelMedium,
                color = spaceMuted(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (index >= 0) {
                Text(
                    text = "${strings.spaceChapterPosition((index + 1).toString())} / ${chapters.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = spaceMuted(),
                )
            }
            if (mode == SpaceMode.REVIEW) {
                SpaceBadge(text = strings.spaceReadingReview, emphasized = true)
            }
        }
        ArticleReader(
            content = json,
            target = target,
            actor = viewer,
            modifier = Modifier.weight(1f),
            title = chapter.article.title,
            author = chapter.article.author.displayName ?: chapter.article.author.username,
            date = chapter.article.publishedAt?.toString(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatAppButton(
                onClick = { onOpen(mode, null, release.id) },
                label = strings.spaceBackToDirectory,
                style = ButtonStyle.TEXT,
                size = ButtonSize.SM,
            )
            val previous = chapters.getOrNull(index - 1)
            val next = chapters.getOrNull(index + 1)
            ChatAppButton(
                onClick = { previous?.let { onOpen(mode, it.id, release.id) } },
                label = strings.spacePrevious,
                style = ButtonStyle.SECONDARY,
                size = ButtonSize.SM,
                enabled = previous != null,
                modifier = Modifier.weight(1f),
            )
            ChatAppButton(
                onClick = { next?.let { onOpen(mode, it.id, release.id) } },
                label = strings.spaceNext,
                style = ButtonStyle.PRIMARY,
                size = ButtonSize.SM,
                enabled = next != null,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
