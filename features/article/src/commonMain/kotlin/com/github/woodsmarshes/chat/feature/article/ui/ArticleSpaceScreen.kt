package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.breadcrumb
import com.github.woodsmarshes.chat.core.contract.dto.article.changes
import com.github.woodsmarshes.chat.core.contract.dto.article.moveEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.outline
import com.github.woodsmarshes.chat.core.contract.dto.article.withEntry
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

class ArticleSpaceViewModel(
    repository: ArticleSpaceRepository,
    userRepository: UserRepository,
) : ViewModel() {
    val controller = SpaceScreenStateHolder(repository)
    val user = userRepository.getMeFlow()

    fun load(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleSpaceScreen(
    spaceId: Uuid?,
    entryId: Uuid?,
    releaseId: Uuid?,
    mode: String,
    onBack: () -> Unit,
    onSpace: (Uuid, String, Uuid?, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
    viewModel: ArticleSpaceViewModel,
) {
    val controller = viewModel.controller
    val state by controller.state.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val run: (suspend () -> Unit) -> Unit = { action -> scope.launch { action() } }
    var title by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var edited by remember { mutableStateOf<SpaceEntry?>(null) }

    var tagArticle by remember { mutableStateOf<Uuid?>(null) }
    var tags by remember { mutableStateOf("") }
    val requester = user?.id.takeIf { spaceId == null || mode == "manage" }
    LaunchedEffect(spaceId, entryId, releaseId, mode, requester) {
        viewModel.load {
            when {
                mode == "feed" -> controller.feed(null)
                spaceId == null -> controller.list(requester != null)
                mode == "manage" && requester != null -> controller.manage(spaceId)
                mode != "manage" -> controller.read(spaceId, entryId, releaseId, mode == "restricted" || mode == "review")
            }
        }
    }
    val bookmarksRepository = koinInject<ArticleAnnotationRepository>()
    var bookmarks by remember(user?.id) { mutableStateOf<List<ArticleBookmark>?>(null) }
    var bookmarksError by remember(user?.id) { mutableStateOf(false) }
    val workspace = state.workspace.takeIf { requester != null }
    val draft = state.draft.takeIf { workspace != null }
    val release = state.release
    val chapter = state.chapter
    val chapterList =
        release
            ?.manifest
            ?.outline()
            ?.map { it.second }
            ?.filter { it.articleId != null }
            .orEmpty()
    val index = chapterList.indexOfFirst { it.id == entryId }
    val navigate: (SpaceEntry) -> Unit = { if (spaceId != null && release != null) onSpace(spaceId, mode, it.id, release.id) }
    Scaffold(topBar = {
        ChatTopAppBar(
            title = release?.manifest?.title ?: "Spaces",
            showBackButton = true,
            onBackClick = onBack,
        )
    }) { inset ->
        Column(Modifier.fillMaxSize().padding(inset).padding(12.dp)) {
            state.error?.let { Text(it) }
            if (state.busy) Text("Loading…")
            if (chapter != null && release != null) {
                Text(release.manifest.breadcrumb(entryId ?: return@Column).joinToString(" / ") { it.label })
                FlowRow {
                    TextButton(onClick = { onSpace(checkNotNull(spaceId), mode, null, release.id) }) { Text("Directory") }
                    chapterList.getOrNull(index - 1)?.let { item ->
                        TextButton(onClick = {
                            navigate(item)
                        }) {
                            Text("Previous: ${item.label}")
                        }
                    }
                    chapterList.getOrNull(index + 1)?.let { item ->
                        TextButton(onClick = {
                            navigate(item)
                        }) {
                            Text("Next: ${item.label}")
                        }
                    }
                }
                Text(chapter.article.title)
                val json = remember(chapter) { ProjectJson.encodeToString(JsonElement.serializer(), chapter.article.content) }
                val target =
                    chapter.article.publishedRevisionId?.let {
                        AnnotationTarget(chapter.article.id, it, spaceId, entryId, release.id, mode == "review")
                    }
                ArticleReader(json, target, user?.id, Modifier.weight(1f))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (mode == "feed") {
                        item {
                            FlowRow {
                                OutlinedTextField(tag, { tag = it }, label = { Text("Filter by tag") }, singleLine = true)
                                TextButton(
                                    onClick = {
                                        run {
                                            controller.feed(
                                                tag.trim().ifEmpty {
                                                    null
                                                },
                                            )
                                        }
                                    },
                                    enabled = !state.busy,
                                ) {
                                    Text("Filter")
                                }
                            }
                        }
                        items(state.feed, key = { it.id.toString() }) { item ->
                            FlowRow {
                                TextButton(onClick = {
                                    val group = item.spaceId
                                    if (group != null) onSpace(group, "public", item.entryId, null) else onArticle(item.id, item.author.id)
                                }) { Text(item.title) }
                                item.tags.forEach { label ->
                                    TextButton(onClick = {
                                        tag = label
                                        run { controller.feed(label) }
                                    }) { Text("#$label") }
                                }
                                if (item.spaceId == null && user?.id == item.author.id) {
                                    TextButton(onClick = {
                                        run {
                                            controller.getTags(item.id)?.let {
                                                tags = it.joinToString()
                                                tagArticle = item.id
                                            }
                                        }
                                    }) { Text("Tags") }
                                }
                            }
                        }
                        if (state.cursor != null) {
                            item {
                                TextButton(
                                    onClick = {
                                        run {
                                            controller.feed(
                                                state.filter,
                                                true,
                                            )
                                        }
                                    },
                                    enabled = !state.busy,
                                ) {
                                    Text("More")
                                }
                            }
                        }
                    } else if (spaceId == null) {
                        item {
                            TextButton(onClick = { onSpace(Uuid.NIL, "feed", null, null) }) { Text("Article feed") }
                            if (user != null) {
                                TextButton(onClick = {
                                    run {
                                        try {
                                            bookmarks = bookmarksRepository.bookmarks()
                                            bookmarksError = false
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (_: Exception) {
                                            bookmarksError = true
                                        }
                                    }
                                }) { Text("Bookmarks") }
                            }
                            if (bookmarksError) Text("Could not load bookmarks.")
                            bookmarks?.let { saved ->
                                if (saved.isEmpty()) Text("No bookmarks yet.")
                                saved.forEach { bookmark ->
                                    TextButton(onClick = {
                                        if (bookmark.spaceId !=
                                            null
                                        ) {
                                            onSpace(checkNotNull(bookmark.spaceId), "public", bookmark.entryId, null)
                                        } else {
                                            onArticle(bookmark.id, bookmark.authorId ?: Uuid.NIL)
                                        }
                                    }) { Text(bookmark.title) }
                                }
                            }

                            if (user != null) {
                                FlowRow {
                                    OutlinedTextField(title, { title = it }, label = { Text("Space title") }, singleLine = true)
                                    TextButton(
                                        onClick = {
                                            run {
                                                controller.create(title)?.let {
                                                    onSpace(
                                                        it,
                                                        "manage",
                                                        null,
                                                        null,
                                                    )
                                                }
                                            }
                                        },
                                        enabled = title.isNotBlank() && !state.busy,
                                    ) {
                                        Text("Create space")
                                    }
                                }
                            }
                            Text("My spaces")
                        }
                        items(state.mySpaces) { item ->
                            TextButton(onClick = {
                                onSpace(
                                    item.id,
                                    "manage",
                                    null,
                                    null,
                                )
                            }) {
                                Text(item.title)
                            }
                        }
                        item { Text("Public spaces") }
                        items(state.publicSpaces) { item ->
                            TextButton(onClick = {
                                onSpace(
                                    item.id,
                                    "public",
                                    null,
                                    null,
                                )
                            }) {
                                Text(item.title)
                            }
                        }
                    } else if (mode == "manage" && workspace != null) {
                        item {
                            Text("Workspace · ${workspace.role}")
                            TextButton(
                                enabled = !state.busy,
                                onClick = {
                                    run {
                                        controller.manage(spaceId)
                                    }
                                },
                            ) {
                                Text("Reload workspace")
                            }
                            if (workspace.published != null) {
                                TextButton(onClick = {
                                    onSpace(
                                        spaceId,
                                        "restricted",
                                        null,
                                        null,
                                    )
                                }) {
                                    Text("Read published space")
                                }
                            }
                        }
                        if (draft != null) {
                            item {
                                OutlinedTextField(
                                    draft.title,
                                    {
                                        controller.change(draft.copy(title = it))
                                    },
                                    label = {
                                        Text("Space title")
                                    },
                                )
                                FlowRow {
                                    if (workspace.role == SpaceRole.OWNER) {
                                        TextButton(onClick = {
                                            controller.change(
                                                draft.copy(
                                                    isPublic = !draft.isPublic,
                                                    discoverable = false,
                                                ),
                                            )
                                        }) {
                                            Text(if (draft.isPublic) "Public" else "Private")
                                        }
                                        TextButton(
                                            enabled = draft.isPublic,
                                            onClick = {
                                                controller.change(draft.copy(discoverable = !draft.discoverable))
                                            },
                                        ) {
                                            Text(if (draft.discoverable) "In feed" else "Not in feed")
                                        }
                                    }
                                    TextButton(
                                        enabled = !state.busy,
                                        onClick = {
                                            edited = SpaceEntry(Uuid.random(), "")
                                        },
                                    ) {
                                        Text("Add group")
                                    }
                                    TextButton(enabled = !state.busy && state.choices.isNotEmpty(), onClick = {
                                        state.choices
                                            .firstOrNull { choice ->
                                                draft.entries.none {
                                                    it.articleId == choice.articleId
                                                }
                                            }?.let {
                                                edited =
                                                    SpaceEntry(
                                                        Uuid.random(),
                                                        it.title,
                                                        articleId = it.articleId,
                                                        revisionId = it.revisionId,
                                                    )
                                            }
                                    }) { Text("Add chapter") }
                                }
                            }
                            items(draft.outline(), key = { it.second.id.toString() }) { (depth, item) ->
                                FlowRow(Modifier.padding(start = (depth * 14).dp)) {
                                    TextButton(onClick = { edited = item }) { Text(item.label) }
                                    TextButton(onClick = { controller.change(draft.moveEntry(item.id, -1)) }) { Text("Up") }
                                    TextButton(onClick = { controller.change(draft.moveEntry(item.id, 1)) }) { Text("Down") }
                                    TextButton(
                                        enabled =
                                            draft.entries.none {
                                                it.parentId == item.id
                                            },
                                        onClick = {
                                            controller.change(
                                                draft.copy(
                                                    entries =
                                                        draft.entries.filterNot {
                                                            it.id == item.id
                                                        },
                                                ),
                                            )
                                        },
                                    ) {
                                        Text("Remove")
                                    }
                                }
                            }
                            item {
                                FlowRow {
                                    TextButton(
                                        onClick = {
                                            run {
                                                controller.save(spaceId)
                                            }
                                        },
                                        enabled = !state.busy,
                                    ) {
                                        Text("Save directory")
                                    }
                                    TextButton(
                                        onClick = {
                                            run {
                                                controller.submit(spaceId)
                                            }
                                        },
                                        enabled = !state.busy,
                                    ) {
                                        Text("Submit directory for review")
                                    }
                                }
                            }
                        }
                        workspace.review?.let { review ->
                            item { Text("Review · ${review.state}") }
                            item {
                                FlowRow {
                                    if (review.state != SpaceReviewState.PUBLISHED &&
                                        (
                                            workspace.role == SpaceRole.REVIEWER || (
                                                workspace.role == SpaceRole.OWNER &&
                                                    workspace.members.none {
                                                        it.role == SpaceRole.REVIEWER
                                                    }
                                            )
                                        )
                                    ) {
                                        TextButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                run {
                                                    controller.decide(
                                                        spaceId,
                                                        true,
                                                    )
                                                }
                                            },
                                        ) {
                                            Text("Approve")
                                        }
                                        TextButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                run {
                                                    controller.decide(
                                                        spaceId,
                                                        false,
                                                    )
                                                }
                                            },
                                        ) {
                                            Text("Request changes")
                                        }
                                    }
                                    if (workspace.role == SpaceRole.OWNER &&
                                        review.state == SpaceReviewState.APPROVED
                                    ) {
                                        TextButton(
                                            enabled = !state.busy,
                                            onClick = {
                                                run {
                                                    controller.publish(spaceId)
                                                }
                                            },
                                        ) {
                                            Text("Publish space")
                                        }
                                    }
                                }
                            }
                            items(review.changes(workspace.published)) { Text(it) }
                            items(review.manifest.outline().filter { it.second.articleId != null }) { (depth, item) ->
                                TextButton(
                                    onClick = {
                                        onSpace(
                                            spaceId,
                                            "review",
                                            item.id,
                                            review.id,
                                        )
                                    },
                                    modifier = Modifier.padding(start = (depth * 14).dp),
                                ) {
                                    Text("Review: ${item.label}")
                                }
                            }
                        }
                        if (workspace.role == SpaceRole.OWNER) {
                            item {
                                Text("Members")
                                OutlinedTextField(username, { username = it }, singleLine = true, label = { Text("Username") })
                                FlowRow {
                                    listOf(SpaceRole.EDITOR, SpaceRole.REVIEWER, SpaceRole.READER, null).forEach { role ->
                                        TextButton(
                                            enabled = !state.busy && username.isNotBlank(),
                                            onClick = {
                                                run {
                                                    controller.member(
                                                        spaceId,
                                                        username,
                                                        role,
                                                    )
                                                }
                                            },
                                        ) {
                                            Text(role?.name ?: "Remove access")
                                        }
                                    }
                                }
                                workspace.members.forEach { Text("${it.username} · ${it.role}") }
                            }
                        }
                    } else if (release != null) {
                        items(release.manifest.outline()) { (depth, item) ->
                            if (item.articleId == null) {
                                Text(item.label, Modifier.padding(start = (depth * 14).dp))
                            } else {
                                TextButton(
                                    onClick = {
                                        navigate(item)
                                    },
                                    modifier = Modifier.padding(start = (depth * 14).dp),
                                ) {
                                    Text(item.label)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    edited?.let { item ->
        if (draft != null) {
            AlertDialog(
                onDismissRequest = { edited = null },
                title = { Text(if (item.articleId == null) "Group" else "Chapter") },
                text = {
                    Column {
                        OutlinedTextField(item.label, { edited = item.copy(label = it) }, label = { Text("Name") })
                        SpaceChoice(
                            "Parent: ${draft.entries.find { it.id == item.parentId }?.label ?: "Root"}",
                            listOf(null to "Root") +
                                draft
                                    .outline()
                                    .filter {
                                        (
                                            _,
                                            group,
                                        ),
                                        ->
                                        group.articleId == null &&
                                            draft.breadcrumb(group.id).none {
                                                it.id == item.id
                                            }
                                    }.map {
                                        (
                                            depth,
                                            group,
                                        ),
                                        ->
                                        group.id to ("  ".repeat(depth) + group.label)
                                    },
                        ) {
                            edited = item.copy(parentId = it)
                        }
                        if (item.articleId != null) {
                            val isNew = draft.entries.none { it.id == item.id }
                            val options =
                                state.choices.filter { choice ->
                                    if (isNew) {
                                        draft.entries.none {
                                            it.articleId == choice.articleId
                                        }
                                    } else {
                                        choice.articleId == item.articleId
                                    }
                                }
                            SpaceChoice(
                                "Version: ${item.revisionId.toString().take(8)}",
                                options.map {
                                    it to "${it.title} · ${it.revisionId.toString().take(8)}"
                                },
                            ) {
                                edited =
                                    item.copy(
                                        articleId = it.articleId,
                                        revisionId = it.revisionId,
                                        label = if (isNew) it.title else item.label,
                                    )
                            }
                            var text by remember(item.id) { mutableStateOf(item.tags.joinToString()) }
                            OutlinedTextField(text, {
                                text = it
                                edited = item.copy(tags = it.split(',').map(String::trim).filter(String::isNotEmpty))
                            }, label = { Text("Tags (comma separated)") })
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = item.label.isNotBlank(), onClick = {
                        controller.change(draft.withEntry(item))
                        edited = null
                    }) { Text("Apply") }
                },
                dismissButton = { TextButton(onClick = { edited = null }) { Text("Cancel") } },
            )
        }
    }
    tagArticle?.let { id ->
        AlertDialog(
            onDismissRequest = { tagArticle = null },
            title = { Text("Article tags") },
            text = { OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }) },
            confirmButton = {
                TextButton(onClick = {
                    run {
                        if (controller.setTags(
                                id,
                                tags.split(',').map(String::trim).filter(String::isNotEmpty),
                            ) != null
                        ) {
                            tagArticle = null
                            controller.feed(state.filter)
                        }
                    }
                }, enabled = !state.busy) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { tagArticle = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun <T> SpaceChoice(
    label: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = true }, enabled = options.isNotEmpty()) { Text(label) }
    DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
        options.forEach { (value, text) ->
            DropdownMenuItem(text = { Text(text) }, onClick = {
                expanded = false
                onSelect(value)
            })
        }
    }
}
