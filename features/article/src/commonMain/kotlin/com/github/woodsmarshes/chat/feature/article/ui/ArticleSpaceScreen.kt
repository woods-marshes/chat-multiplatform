package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceRequestError
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceEmptyState
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceHome
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceHomeTab
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceNotice
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceReader
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceTextInputDialog
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceWorkspace
import com.github.woodsmarshes.chat.feature.article.ui.space.errorLabel
import com.github.woodsmarshes.chat.feature.article.ui.space.spacePageColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

class ArticleSpaceViewModel(
    repository: ArticleSpaceRepository,
    userRepository: UserRepository,
) : ViewModel() {
    val controller = SpaceScreenStateHolder(repository)

    private val _user = MutableStateFlow<User?>(null)
    val user: StateFlow<User?> = _user.asStateFlow()

    private val _userLoaded = MutableStateFlow(false)
    val userLoaded: StateFlow<Boolean> = _userLoaded.asStateFlow()

    private val _createdSpaceId = MutableStateFlow<Uuid?>(null)
    val createdSpaceId: StateFlow<Uuid?> = _createdSpaceId.asStateFlow()

    private val _deletedSpaceId = MutableStateFlow<Uuid?>(null)
    val deletedSpaceId: StateFlow<Uuid?> = _deletedSpaceId.asStateFlow()

    private val _tagEditor = MutableStateFlow<Pair<Uuid, String>?>(null)
    val tagEditor: StateFlow<Pair<Uuid, String>?> = _tagEditor.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                userRepository.getMeFlow().collect { user ->
                    _user.value = user
                    _userLoaded.value = true
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Fall back to the signed-out view when the user flow fails.
            } finally {
                _userLoaded.value = true
            }
        }
    }

    /** Runs route work in the ViewModel scope so resizes and pane moves cannot cancel writes. */
    fun runAction(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }

    fun clearError() {
        controller.clearError()
    }

    fun createSpace(title: String) =
        runAction {
            controller.create(title.trim())?.let { id -> _createdSpaceId.value = id }
        }

    fun clearCreatedSpace(id: Uuid) {
        _createdSpaceId.update { if (it == id) null else it }
    }

    fun deleteSpace(id: Uuid) =
        runAction {
            if (controller.delete(id)) _deletedSpaceId.value = id
        }

    fun clearDeletedSpace(id: Uuid) {
        _deletedSpaceId.update { if (it == id) null else it }
    }

    fun openTagEditor(articleId: Uuid) =
        runAction {
            controller.getTags(articleId)?.let { tags -> _tagEditor.value = articleId to tags.joinToString() }
        }

    fun closeTagEditor() {
        _tagEditor.value = null
    }

    fun saveTags(
        articleId: Uuid,
        tags: List<String>,
    ) = runAction {
        if (controller.setTags(articleId, tags) != null) {
            _tagEditor.value = null
            controller.feed(controller.state.value.filter)
        }
    }
}

/**
 * Entry point for the book hub, book workspace and book reader. Resolves the mode, loads once per
 * destination, and owns the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleSpaceScreen(
    spaceId: Uuid?,
    entryId: Uuid?,
    releaseId: Uuid?,
    mode: SpaceMode,
    onBack: () -> Unit,
    onSpace: (Uuid?, SpaceMode, Uuid?, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
    viewModel: ArticleSpaceViewModel,
) {
    val strings = LocalStrings.current
    val controller = viewModel.controller
    val state by controller.state.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle()
    val userLoaded by viewModel.userLoaded.collectAsStateWithLifecycle()
    val createdSpaceId by viewModel.createdSpaceId.collectAsStateWithLifecycle()
    val deletedSpaceId by viewModel.deletedSpaceId.collectAsStateWithLifecycle()
    val tagEditor by viewModel.tagEditor.collectAsStateWithLifecycle()
    val runAction = viewModel::runAction
    val viewer = user?.id
    val signedIn = viewer != null
    val release = state.release
    var creating by rememberSaveable(signedIn) { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Uuid?>(null) }

    val authDependentLoad = spaceId == null || mode == SpaceMode.MANAGE
    val loadSignedIn = if (authDependentLoad) signedIn else false
    LaunchedEffect(spaceId, entryId, releaseId, mode, userLoaded, loadSignedIn) {
        if (!userLoaded) return@LaunchedEffect
        val signedInNow = viewModel.user.value != null
        viewModel.runAction {
            val homeFilter = controller.state.value.filter
            when {
                mode == SpaceMode.FEED -> {
                    controller.list(signedInNow)
                    controller.feed(homeFilter)
                }

                spaceId == null -> {
                    controller.list(signedInNow)
                    controller.feed(homeFilter)
                }

                mode == SpaceMode.MANAGE -> {
                    if (signedInNow) controller.manage(spaceId)
                }

                mode.reads -> {
                    controller.read(spaceId, entryId, releaseId, mode.restricted)
                }
            }
        }
    }

    LaunchedEffect(createdSpaceId) {
        val id = createdSpaceId ?: return@LaunchedEffect
        viewModel.clearCreatedSpace(id)
        creating = false
        onSpace(id, SpaceMode.MANAGE, null, null)
    }

    LaunchedEffect(deletedSpaceId) {
        val id = deletedSpaceId ?: return@LaunchedEffect
        viewModel.clearDeletedSpace(id)
        if (deleting == id) deleting = null
    }

    val heading =
        when {
            mode == SpaceMode.FEED -> {
                strings.spaceTabDiscover
            }

            release != null -> {
                release.manifest.title
            }

            spaceId == null -> {
                strings.spaceSpaces
            }

            mode == SpaceMode.MANAGE -> {
                state.draft?.title ?: state.workspace
                    ?.published
                    ?.manifest
                    ?.title ?: strings.spaceSpaces
            }

            else -> {
                strings.spaceSpaces
            }
        }

    Scaffold(
        topBar = {
            ChatTopAppBar(
                title = heading,
                showBackButton = true,
                onBackClick = {
                    when {
                        spaceId != null && mode.reads && entryId != null && release != null -> {
                            onSpace(spaceId, mode, null, release.id)
                        }

                        spaceId != null -> {
                            onSpace(null, SpaceMode.LIST, null, null)
                        }

                        else -> {
                            onBack()
                        }
                    }
                },
            )
        },
    ) { inset ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(spacePageColor())
                    .padding(inset)
                    .consumeWindowInsets(inset),
        ) {
            when {
                mode == SpaceMode.FEED || spaceId == null -> {
                    SpaceHome(
                        state = state,
                        signedIn = signedIn,
                        viewer = viewer,
                        controller = controller,
                        runAction = runAction,
                        initialTab = if (mode == SpaceMode.FEED) SpaceHomeTab.DISCOVER else SpaceHomeTab.BOOKS,
                        onCreate = { creating = true },
                        onDelete = { deleting = it },
                        onOpenSpace = { id, nextMode, entry -> onSpace(id, nextMode, entry, null) },
                        onArticle = onArticle,
                        tagEditor = tagEditor,
                        onOpenTagEditor = viewModel::openTagEditor,
                        onCloseTagEditor = viewModel::closeTagEditor,
                        onSaveTags = viewModel::saveTags,
                    )
                }

                mode == SpaceMode.MANAGE -> {
                    if (signedIn) {
                        SpaceWorkspace(
                            spaceId = spaceId,
                            state = state,
                            controller = controller,
                            runAction = runAction,
                            onOpen = { next, entry, nextRelease -> onSpace(spaceId, next, entry, nextRelease) },
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                            SpaceEmptyState(
                                icon = Icons.Outlined.CollectionsBookmark,
                                title = heading,
                                body = strings.spaceSignInToManage,
                            )
                        }
                    }
                }

                else -> {
                    SpaceReader(
                        spaceId = spaceId,
                        mode = mode,
                        entryId = entryId,
                        state = state,
                        controller = controller,
                        runAction = runAction,
                        onOpen = { next, entry, nextRelease -> onSpace(spaceId, next, entry, nextRelease) },
                    )
                }
            }
        }
    }

    if (creating && signedIn) {
        SpaceTextInputDialog(
            title = strings.spaceCreateSpace,
            label = strings.spaceSpaceTitle,
            confirmLabel = strings.spaceCreateSpace,
            initialValue = "",
            onConfirm = viewModel::createSpace,
            onDismiss = {
                if (!state.busy) {
                    creating = false
                    viewModel.clearError()
                }
            },
            errorText =
                if (state.error == SpaceRequestError.CreateSpace) {
                    strings.errorLabel(SpaceRequestError.CreateSpace)
                } else {
                    null
                },
            busy = state.busy,
        )
    }

    deleting?.let { id ->
        com.github.woodsmarshes.chat.feature.article.ui.space.SpaceDialog(
            title = strings.spaceDeleteSpace,
            summary = strings.spaceDeleteConfirm,
            onDismiss = {
                if (!state.busy) {
                    deleting = null
                    viewModel.clearError()
                }
            },
            confirmLabel = strings.spaceDeleteSpace,
            onConfirm = { viewModel.deleteSpace(id) },
            confirmEnabled = !state.busy,
            confirmDanger = true,
            dismissLabel = strings.cancel,
            busy = state.busy,
        ) {
            if (state.error == SpaceRequestError.DeleteSpace) {
                SpaceNotice(
                    text = strings.errorLabel(SpaceRequestError.DeleteSpace),
                    isError = true,
                )
            }
        }
    }
}
