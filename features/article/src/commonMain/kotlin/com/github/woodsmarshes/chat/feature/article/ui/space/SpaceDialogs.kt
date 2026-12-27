package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.volumeChapterCounts
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlin.uuid.Uuid

/** Single-field dialog used for creating a book and naming volumes or chapters. */
@Composable
internal fun SpaceTextInputDialog(
    title: String,
    label: String,
    confirmLabel: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    summary: String? = null,
    placeholder: String? = null,
    errorText: String? = null,
    busy: Boolean = false,
) {
    val strings = LocalStrings.current
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val trimmed = value.trim()
    SpaceDialog(
        title = title,
        summary = summary,
        onDismiss = onDismiss,
        confirmLabel = confirmLabel,
        onConfirm = { onConfirm(trimmed) },
        confirmEnabled = trimmed.isNotEmpty() && !busy,
        dismissLabel = strings.cancel,
        busy = busy,
    ) {
        AppTextField(
            value = value,
            onValueChange = { value = it },
            label = label,
            placeholder = placeholder,
            singleLine = true,
            enabled = !busy,
            isError = !errorText.isNullOrBlank(),
            errorText = errorText,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Pick a saved article for a new chapter; the latest saved version is used. */
@Composable
internal fun SpaceArticlePickerDialog(
    draft: SpaceManifest,
    choices: List<SpaceArticleChoice>,
    onSelect: (SpaceArticleChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    var query by remember { mutableStateOf("") }
    val alreadyAdded = remember(draft.entries) { draft.entries.mapNotNull { it.articleId }.toSet() }
    val articles =
        remember(choices, query) {
            val trimmed = query.trim()
            choices
                .distinctBy { it.articleId }
                .filter { choice -> trimmed.isEmpty() || choice.title.contains(trimmed, ignoreCase = true) }
        }
    SpaceDialog(
        title = strings.spaceAddChapter,
        summary = strings.spacePickerSummary,
        onDismiss = onDismiss,
        dismissLabel = strings.cancel,
    ) {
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
        if (articles.isEmpty()) {
            SpaceNotice(text = strings.spaceNoAvailableArticles)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(articles, key = { it.articleId.toString() }) { choice ->
                    val added = choice.articleId in alreadyAdded
                    val subtitle =
                        if (added) {
                            strings.spaceArticleAlreadyAdded
                        } else {
                            choice.createdAt?.let { savedAt ->
                                strings.spaceVersionSavedAt(formatSpaceDate(savedAt))
                            } ?: strings.spaceVersionUnknownTime
                        }
                    SpaceSelectableRow(
                        title = choice.title,
                        subtitle = subtitle,
                        selected = false,
                        enabled = !added,
                        role = Role.Button,
                        onClick = { onSelect(choice) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SpaceChapterEditDialog(
    entry: SpaceEntry,
    busy: Boolean,
    onSave: (label: String, tags: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    var label by remember(entry.id) { mutableStateOf(entry.label) }
    var tags by remember(entry.id) { mutableStateOf(entry.tags.joinToString()) }
    val trimmed = label.trim()
    SpaceDialog(
        title = strings.spaceEditChapter,
        summary = strings.spaceChapterEditorSummary,
        onDismiss = onDismiss,
        confirmLabel = strings.spaceApply,
        onConfirm = {
            onSave(
                trimmed,
                tags.split(',', '，').map(String::trim).filter(String::isNotEmpty),
            )
        },
        confirmEnabled = trimmed.isNotEmpty() && !busy,
        dismissLabel = strings.cancel,
        busy = busy,
    ) {
        AppTextField(
            value = label,
            onValueChange = { label = it },
            label = strings.spaceChapterName,
            singleLine = true,
            enabled = !busy,
            isError = label.isNotEmpty() && trimmed.isEmpty(),
            errorText = if (label.isNotEmpty() && trimmed.isEmpty()) strings.spaceChapterNameRequired else null,
            modifier = Modifier.fillMaxWidth(),
        )
        AppTextField(
            value = tags,
            onValueChange = { tags = it },
            label = strings.spaceTagsCommaSeparated,
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SpaceVersionPickerDialog(
    entry: SpaceEntry,
    versions: List<SpaceArticleChoice>,
    onSelect: (SpaceArticleChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    SpaceDialog(
        title = strings.spaceChangeVersionAction,
        summary = strings.spaceVersionPickerSummary,
        onDismiss = onDismiss,
        dismissLabel = strings.cancel,
    ) {
        if (versions.isEmpty()) {
            SpaceNotice(text = strings.spaceNoAvailableArticles)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(versions, key = { it.revisionId.toString() }) { choice ->
                    SpaceSelectableRow(
                        title = choice.title,
                        subtitle = strings.versionLabel(choice),
                        selected = choice.revisionId == entry.revisionId,
                        onClick = { onSelect(choice) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SpaceMoveChapterDialog(
    entry: SpaceEntry,
    draft: SpaceManifest,
    onMove: (Uuid?) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val volumeCounts = remember(draft.entries) { draft.volumeChapterCounts() }
    val volumes =
        remember(draft.entries) {
            draft
                .outline()
                .filter { (_, item) -> item.articleId == null }
                .map { (depth, item) -> item to depth }
        }
    SpaceDialog(
        title = strings.spaceMoveToTitle,
        summary = strings.spaceMoveChapterTitle(entry.label),
        onDismiss = onDismiss,
        dismissLabel = strings.cancel,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SpaceSelectableRow(
                title = strings.spaceMoveToRoot,
                selected = entry.parentId == null,
                enabled = entry.parentId != null,
                onClick = { onMove(null) },
            )
            volumes.forEach { (volume, depth) ->
                SpaceSelectableRow(
                    title = volume.label,
                    subtitle =
                        strings.spaceVolumeChapterCount(
                            (volumeCounts[volume.id] ?: 0).toString(),
                        ),
                    selected = entry.parentId == volume.id,
                    enabled = entry.parentId != volume.id,
                    modifier = Modifier.padding(start = (depth * 12).dp),
                    onClick = { onMove(volume.id) },
                )
            }
        }
    }
}

@Composable
internal fun SpaceSelectableRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    role: Role = Role.RadioButton,
    leading: (@Composable () -> Unit)? = null,
) {
    val container = if (selected) spaceSelectedColor() else spaceControlTrackColor().copy(alpha = 0.55f)
    val content = if (selected) spaceOnSelectedColor() else spaceOnSurfaceColor()
    val interaction =
        if (role == Role.RadioButton) {
            Modifier.selectable(
                selected = selected,
                enabled = enabled,
                role = role,
                onClick = onClick,
            )
        } else {
            Modifier.clickable(enabled = enabled, role = role, onClick = onClick)
        }
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .heightIn(min = 48.dp)
                .then(interaction),
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = content,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            leading?.invoke()
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = spaceBodyStyle().copy(fontWeight = FontWeight.Medium),
                    color = if (enabled) content else spaceMutedColor().copy(alpha = 0.6f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = spaceSmallStyle(),
                        color = spaceMutedColor(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = spaceAccentColor(),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
