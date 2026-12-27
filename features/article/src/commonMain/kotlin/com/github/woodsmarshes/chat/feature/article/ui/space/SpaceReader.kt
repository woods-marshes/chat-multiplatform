package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.chapterNumbers
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.data.repository.SpaceErrorScope
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenState
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.article.ui.ArticleReader
import kotlin.uuid.Uuid

/** Reading a book: its cover, directory, and one chapter at a time. */
@Composable
internal fun SpaceReader(
    spaceId: Uuid,
    mode: SpaceMode,
    entryId: Uuid?,
    releaseId: Uuid?,
    state: SpaceScreenState,
    controller: SpaceScreenStateHolder,
    runAction: (suspend () -> Unit) -> Unit,
    onOpen: (SpaceMode, Uuid?, Uuid?) -> Unit,
) {
    val strings = LocalStrings.current
    val release = state.release
    val error = state.errorFor(SpaceErrorScope.Reader)

    if (release == null) {
        if (error != null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = strings.spaceErrorUnavailable,
                    body = strings.errorLabel(error),
                    actionLabel = strings.retry,
                    onAction = {
                        runAction { controller.read(spaceId, entryId, releaseId, mode.restricted) }
                    },
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AppProgressIndicator(size = 28.dp)
            }
        }
        return
    }

    val chapters =
        remember(release.manifest.entries) {
            release.manifest
                .outline()
                .map { it.second }
                .filter { it.articleId != null }
        }
    val numbers = remember(release.manifest.entries) { release.manifest.chapterNumbers() }
    val chapter = state.chapter?.takeIf { entryId != null && state.chapterEntryId == entryId }
    val inReview = release.state != SpaceReviewState.PUBLISHED || mode == SpaceMode.REVIEW
    val authorName = release.author?.displayNameOrUsername()

    if (entryId == null) {
        SpaceBookPage(
            manifest = release.manifest,
            authorName = authorName,
            badgeText = if (inReview) strings.spaceReviewVersionBadge else strings.spacePublishedVersionBadge,
            badgeTone = if (inReview) SpaceBadgeTone.WARNING else SpaceBadgeTone.SUCCESS,
            onChapterClick = { onOpen(mode, it.id, release.id) },
            onStartReading = chapters.firstOrNull()?.let { first -> { onOpen(mode, first.id, release.id) } },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    if (chapter == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error != null) {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = strings.spaceErrorUnavailable,
                    body = strings.errorLabel(error),
                    actionLabel = strings.retry,
                    onAction = { runAction { controller.read(spaceId, entryId, release.id, mode.restricted) } },
                )
            } else {
                AppProgressIndicator(size = 28.dp)
            }
        }
        return
    }

    val entry = release.manifest.entries.firstOrNull { it.id == entryId }
    val index = chapters.indexOfFirst { it.id == entryId }
    val breadcrumb =
        release.manifest
            .breadcrumb(entryId)
            .joinToString(" / ") { item ->
                if (item.articleId == null) {
                    item.label
                } else {
                    val number = numbers[item.id]
                    if (number != null) "${strings.spaceChapterPrefix(number.toString())} ${item.label}" else item.label
                }
            }
    val target =
        chapter.article.publishedRevisionId?.let {
            AnnotationTarget(chapter.article.id, it, spaceId, entryId, release.id, mode == SpaceMode.REVIEW)
        }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 0.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChatAppButton(
                    onClick = { onOpen(mode, null, release.id) },
                    label = strings.spaceBackToDirectory,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
                )
                if (index >= 0) {
                    Text(
                        text = strings.spaceChapterProgress((index + 1).toString(), chapters.size.toString()),
                        style = spaceLabelStyle(),
                        color = spaceMutedColor(),
                    )
                }
                if (inReview) {
                    SpaceBadge(text = strings.spaceReviewVersionBadge, tone = SpaceBadgeTone.WARNING)
                }
            }
            Text(
                text = breadcrumb,
                style = spaceSmallStyle(),
                color = spaceMutedColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ArticleReader(
            content = chapter.article.content,
            target = target,
            modifier = Modifier.weight(1f),
            title = entry?.label?.ifBlank { chapter.article.title } ?: chapter.article.title,
            author = chapter.article.author.displayNameOrUsername(),
            date = null,
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            AppHorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                    onClick = { onOpen(mode, null, release.id) },
                    label = strings.spaceBackToDirectory,
                    style = ButtonStyle.TEXT,
                    size = ButtonSize.SM,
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
}
