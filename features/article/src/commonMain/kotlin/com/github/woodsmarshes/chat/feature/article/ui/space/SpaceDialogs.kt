package com.github.woodsmarshes.chat.feature.article.ui.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlin.uuid.Uuid

/** The entry being created or edited, plus whether it points at an article. */
internal data class EntryEditor(
    val entry: SpaceEntry,
    val chapter: Boolean,
)

/**
 * Create / edit one directory entry.
 *
 * Adding a chapter used to silently take the first unused article. The article and the exact
 * version are now explicit choices, labelled by save time instead of a truncated UUID.
 */
@Composable
internal fun SpaceEntryDialog(
    draft: SpaceManifest,
    editor: EntryEditor,
    choices: List<SpaceArticleChoice>,
    onChange: (EntryEditor) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val entry = editor.entry
    val isNew = draft.entries.none { it.id == entry.id }
    val articles =
        choices
            .groupBy { it.articleId }
            .map { (articleId, versions) -> articleId to versions.first() }
            .filter { (articleId, _) ->
                if (isNew) draft.entries.none { it.articleId == articleId } else articleId == entry.articleId
            }
    val versions = choices.filter { it.articleId == entry.articleId }
    var tags by remember(entry.id) { mutableStateOf(entry.tags.joinToString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editor.chapter) strings.spaceChapter else strings.spaceGroup) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = entry.label,
                    onValueChange = { onChange(editor.copy(entry = entry.copy(label = it))) },
                    label = { Text(strings.spaceName) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SpaceDropdown(
                    label = "${strings.spaceParent} · ${draft.entries.find { it.id == entry.parentId }?.label ?: strings.spaceRoot}",
                    options =
                        buildList<Pair<Uuid?, String>> {
                            add(null to strings.spaceRoot)
                            draft
                                .outline()
                                .filter { (_, group) ->
                                    group.articleId == null && draft.breadcrumb(group.id).none { it.id == entry.id }
                                }.forEach { (depth, group) -> add(group.id to ("— ".repeat(depth) + group.label)) }
                        },
                    onSelect = { onChange(editor.copy(entry = entry.copy(parentId = it))) },
                )
                if (editor.chapter) {
                    if (articles.isEmpty()) {
                        SpaceNotice(text = strings.spaceNoAvailableArticles)
                    } else {
                        val articleLabel = articles.firstOrNull { it.first == entry.articleId }?.second?.title ?: "—"
                        val versionLabel = versions.firstOrNull { it.revisionId == entry.revisionId }?.let(strings::versionLabel) ?: "—"
                        SpaceDropdown(
                            label = "${strings.spacePickArticle} · $articleLabel",
                            options = articles.map { (articleId, choice) -> articleId to choice.title },
                            onSelect = { articleId ->
                                val newest = choices.firstOrNull { it.articleId == articleId }
                                if (newest != null) {
                                    onChange(
                                        editor.copy(
                                            entry =
                                                entry.copy(
                                                    articleId = articleId,
                                                    revisionId = newest.revisionId,
                                                    label = if (isNew) newest.title else entry.label,
                                                ),
                                        ),
                                    )
                                }
                            },
                        )
                        SpaceDropdown(
                            label = "${strings.spaceArticleVersion} · $versionLabel",
                            options = versions.map { it.revisionId to strings.versionLabel(it) },
                            onSelect = { revisionId ->
                                onChange(editor.copy(entry = entry.copy(revisionId = revisionId)))
                            },
                        )
                    }
                    OutlinedTextField(
                        value = tags,
                        onValueChange = {
                            tags = it
                            onChange(
                                editor.copy(
                                    entry = entry.copy(tags = it.split(',').map(String::trim).filter(String::isNotEmpty)),
                                ),
                            )
                        },
                        label = { Text(strings.spaceTagsCommaSeparated) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = entry.label.isNotBlank() && (!editor.chapter || entry.articleId != null),
                onClick = onConfirm,
            ) { Text(strings.spaceApply) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
    )
}

@Composable
internal fun <T> SpaceDropdown(
    label: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = true }, enabled = options.isNotEmpty()) { Text(label) }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        options.forEach { (value, text) ->
            DropdownMenuItem(
                text = { Text(text) },
                onClick = {
                    expanded = false
                    onSelect(value)
                },
            )
        }
    }
}
