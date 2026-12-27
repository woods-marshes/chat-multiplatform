package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.chapterNumbers
import com.github.woodsmarshes.chat.core.contract.dto.article.descendantChapterCount
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.volumeChapterCounts
import com.github.woodsmarshes.chat.core.contract.dto.article.volumeCount
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlin.uuid.Uuid

/**
 * Reader-facing book page shared by the published/review reader and the workspace preview tab.
 *
 * Uses the same manifest outline and derived chapter numbers so the author preview always matches
 * what readers see after publishing.
 */
@Composable
internal fun SpaceBookPage(
    manifest: SpaceManifest,
    authorName: String?,
    onChapterClick: (SpaceEntry) -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTone: SpaceBadgeTone = SpaceBadgeTone.NEUTRAL,
    onStartReading: (() -> Unit)? = null,
    topContent: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    scrollContent: (@Composable () -> Unit)? = null,
) {
    val strings = LocalStrings.current
    val outline = remember(manifest.entries, manifest.title) { manifest.outline() }
    val numbers = remember(manifest.entries) { manifest.chapterNumbers() }
    val chapters = remember(outline) { outline.map { it.second }.filter { it.articleId != null } }
    val volumes = remember(outline) { outline.filter { it.second.articleId == null }.map { it.second } }
    val hasVolumes = volumes.isNotEmpty()
    val chapterCountsByVolume = remember(manifest.entries) { manifest.volumeChapterCounts() }
    var collapsed by remember(manifest.title) { mutableStateOf(setOf<Uuid>()) }

    val rows =
        remember(outline, collapsed, hasVolumes, chapterCountsByVolume) {
            buildList {
                var unnumberedAdded = false
                outline.forEach { (depth, entry) ->
                    val ancestors = manifest.breadcrumb(entry.id).dropLast(1)
                    if (ancestors.any { it.id in collapsed }) return@forEach
                    if (hasVolumes && depth == 0 && entry.articleId != null && !unnumberedAdded) {
                        unnumberedAdded = true
                        add(BookRow.Unnumbered)
                    }
                    if (entry.articleId == null) {
                        val childCount = chapterCountsByVolume[entry.id] ?: 0
                        add(BookRow.Volume(entry, entry.id in collapsed, childCount, depth))
                    } else {
                        add(BookRow.Chapter(entry, depth))
                    }
                }
            }
        }
    val chapterCount = chapters.size
    val volumeCount = volumes.size

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        if (topContent != null) {
            item(key = "top") {
                Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) { topContent() }
            }
        }
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SpaceCover(
                        title = manifest.title,
                        modifier = Modifier.width(84.dp).height(112.dp),
                        charSize = 32.sp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = manifest.title,
                            style = spaceHeadlineStyle(),
                            color = spaceOnSurfaceColor(),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!authorName.isNullOrBlank()) {
                            Text(
                                text = strings.spaceReaderByAuthor(authorName),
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
                            if (!badgeText.isNullOrBlank()) {
                                SpaceBadge(text = badgeText, tone = badgeTone)
                            }
                            if (volumeCount > 0) {
                                Text(
                                    text = strings.spaceVolumeCount(volumeCount.toString(), chapterCount.toString()),
                                    style = spaceLabelStyle(),
                                    color = spaceMutedColor(),
                                )
                            } else {
                                Text(
                                    text = strings.spaceChapterCount(chapterCount.toString()),
                                    style = spaceLabelStyle(),
                                    color = spaceMutedColor(),
                                )
                            }
                        }
                        if (manifest.description.isNotBlank()) {
                            Text(
                                text = manifest.description,
                                style = spaceSmallStyle(),
                                color = spaceOnSurfaceColor(),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (onStartReading != null && chapterCount > 0) {
                    ChatAppButton(
                        onClick = onStartReading,
                        label = strings.spaceStartReading,
                        style = ButtonStyle.PRIMARY,
                        size = ButtonSize.MD,
                    )
                }
            }
        }
        item(key = "toc-title") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.spaceTabDirectory,
                    style = spaceSectionStyle(),
                    color = spaceOnSurfaceColor(),
                    modifier = Modifier.weight(1f),
                )
                if (chapterCount > 0) {
                    Text(
                        text = strings.spaceChapterCount(chapterCount.toString()),
                        style = spaceLabelStyle(),
                        color = spaceMutedColor(),
                    )
                }
            }
        }
        if (rows.isEmpty()) {
            item(key = "empty") {
                SpaceEmptyState(
                    icon = Icons.Outlined.CollectionsBookmark,
                    title = strings.spaceDirectoryEmptyPublic,
                    body = strings.spaceDirectoryEmptyPublicBody,
                )
            }
        }
        items(
            items = rows,
            key = { row ->
                when (row) {
                    BookRow.Unnumbered -> "unnumbered"
                    is BookRow.Volume -> "volume-${row.entry.id}"
                    is BookRow.Chapter -> "chapter-${row.entry.id}"
                }
            },
        ) { row ->
            when (row) {
                BookRow.Unnumbered -> {
                    Text(
                        text = strings.spaceUnnumbered,
                        style = spaceLabelStyle().copy(fontWeight = FontWeight.Medium),
                        color = spaceMutedColor(),
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                }

                is BookRow.Volume -> {
                    val expanded = !row.collapsed
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    collapsed =
                                        if (row.collapsed) {
                                            collapsed - row.entry.id
                                        } else {
                                            collapsed + row.entry.id
                                        }
                                }.semantics {
                                    stateDescription = if (expanded) strings.spaceStateExpanded else strings.spaceStateCollapsed
                                    role = Role.Button
                                }.heightIn(min = 48.dp)
                                .padding(start = (row.depth * 16).dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = spaceMutedColor(),
                            modifier =
                                Modifier
                                    .size(20.dp)
                                    .graphicsLayer { rotationZ = if (expanded) 0f else -90f },
                        )
                        Text(
                            text = row.entry.label,
                            style = spaceItemStyle(),
                            color = spaceOnSurfaceColor(),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!row.entry.numbered) {
                            SpaceBadge(text = strings.spaceOptOutNumbering, tone = SpaceBadgeTone.NEUTRAL)
                        }
                        Text(
                            text = strings.spaceVolumeChapterCount(row.childCount.toString()),
                            style = spaceLabelStyle(),
                            color = spaceMutedColor(),
                        )
                    }
                }

                is BookRow.Chapter -> {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onChapterClick(row.entry) }
                                .heightIn(min = 48.dp)
                                .padding(start = (row.depth * 16).dp, top = 11.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val number = numbers[row.entry.id]
                        Text(
                            text = if (number != null) strings.spaceChapterPrefix(number.toString()) else "—",
                            style = spaceLabelStyle(),
                            color = spaceMutedColor(),
                            modifier = Modifier.width(52.dp),
                            maxLines = 1,
                        )
                        Text(
                            text = row.entry.label.ifBlank { strings.spaceChapterUntitled },
                            style = spaceBodyStyle().copy(fontWeight = FontWeight.Medium),
                            color = spaceOnSurfaceColor(),
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = spaceMutedColor().copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    AppHorizontalDivider()
                }
            }
        }
        scrollContent?.let { extra ->
            item(key = "extra") { extra() }
        }
    }
}

@Immutable
private sealed interface BookRow {
    data object Unnumbered : BookRow

    @Immutable
    data class Volume(
        val entry: SpaceEntry,
        val collapsed: Boolean,
        val childCount: Int,
        val depth: Int,
    ) : BookRow

    @Immutable
    data class Chapter(
        val entry: SpaceEntry,
        val depth: Int,
    ) : BookRow
}
