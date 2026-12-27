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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceErrorScope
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** One screen inside the article space entry's internal back stack. */
@Immutable
internal data class SpaceRoute(
    val spaceId: Uuid? = null,
    val mode: SpaceMode = SpaceMode.LIST,
    val entryId: Uuid? = null,
    val releaseId: Uuid? = null,
) {
    val effectiveMode: SpaceMode
        get() =
            when {
                mode == SpaceMode.FEED -> SpaceMode.FEED
                spaceId == null -> SpaceMode.LIST
                mode == SpaceMode.LIST -> SpaceMode.MANAGE
                else -> mode
            }

    val stateKey: String
        get() =
            when (effectiveMode) {
                SpaceMode.FEED, SpaceMode.LIST -> {
                    "home"
                }

                SpaceMode.MANAGE -> {
                    "manage-$spaceId"
                }

                else -> {
                    if (entryId == null) {
                        "read-$spaceId-${effectiveMode.name}-catalog"
                    } else {
                        "read-$spaceId-${effectiveMode.name}-${releaseId ?: "latest"}-$entryId"
                    }
                }
            }

    fun normalized(): SpaceRoute = copy(mode = effectiveMode)
}

/** Returns the next internal stack for [route], replacing chapters on previous/next and returning to an existing catalog. */
internal fun pushSpaceRoute(
    stack: List<SpaceRoute>,
    route: SpaceRoute,
): List<SpaceRoute> {
    val target = route.normalized()
    val top = stack.lastOrNull()
    return when {
        target.effectiveMode.reads &&
            target.entryId != null &&
            top?.effectiveMode?.reads == true &&
            top.spaceId == target.spaceId &&
            top.effectiveMode == target.effectiveMode &&
            top.entryId != null -> {
            stack.dropLast(1) + target
        }

        target.effectiveMode.reads && target.entryId == null -> {
            val catalogIndex =
                stack.indexOfLast {
                    it.effectiveMode.reads &&
                        it.spaceId == target.spaceId &&
                        it.effectiveMode == target.effectiveMode &&
                        it.entryId == null
                }
            if (catalogIndex >= 0) stack.take(catalogIndex + 1) else stack + target
        }

        else -> {
            stack + target
        }
    }
}

@Stable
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

    private val routeFlow = MutableStateFlow<List<SpaceRoute>>(emptyList())
    internal val routes: StateFlow<List<SpaceRoute>> = routeFlow.asStateFlow()

    private val homeTabFlow = MutableStateFlow(SpaceHomeTab.BOOKS)
    internal val homeTab: StateFlow<SpaceHomeTab> = homeTabFlow.asStateFlow()

    private var routeLoadJob: Job? = null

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

    internal fun initializeRoute(route: SpaceRoute) {
        val normalized = route.normalized()
        if (routeFlow.value.isEmpty()) {
            routeFlow.value = listOf(normalized)
        }
        if (normalized.effectiveMode == SpaceMode.FEED) {
            homeTabFlow.value = SpaceHomeTab.DISCOVER
        }
    }

    internal fun selectHomeTab(tab: SpaceHomeTab) {
        homeTabFlow.value = tab
    }

    /** Pushes a route, replacing the current chapter on previous/next navigation. */
    internal fun navigate(route: SpaceRoute) {
        routeFlow.update { stack -> pushSpaceRoute(stack, route) }
    }

    internal fun back(): Boolean {
        val stack = routeFlow.value
        if (stack.size <= 1) return false
        routeFlow.value = stack.dropLast(1)
        return true
    }

    internal fun loadRoute(
        route: SpaceRoute,
        signedIn: Boolean,
    ) {
        routeLoadJob?.cancel()
        routeLoadJob =
            viewModelScope.launch {
                val homeFilter = controller.state.value.filter
                when (route.effectiveMode) {
                    SpaceMode.FEED, SpaceMode.LIST -> {
                        controller.list(signedIn)
                        controller.feed(homeFilter)
                    }

                    SpaceMode.MANAGE -> {
                        route.spaceId?.let { id -> if (signedIn) controller.manage(id) }
                    }

                    SpaceMode.PUBLIC, SpaceMode.RESTRICTED, SpaceMode.REVIEW -> {
                        route.spaceId?.let { id ->
                            controller.read(id, route.entryId, route.releaseId, route.effectiveMode.restricted)
                        }
                    }
                }
            }
    }

    /** Runs route work in the ViewModel scope so resizes and pane moves cannot cancel writes. */
    fun runAction(action: suspend () -> Unit) {
        viewModelScope.launch { action() }
    }

    fun clearError(scope: SpaceErrorScope? = null) {
        controller.clearError(scope)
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
 * Entry point for the book hub, book workspace and book reader. Owns the internal back stack,
 * resolves the current route, loads it once per destination, and owns the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleSpaceScreen(
    spaceId: Uuid?,
    entryId: Uuid?,
    releaseId: Uuid?,
    mode: SpaceMode,
    onBack: () -> Unit,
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
    val routes by viewModel.routes.collectAsStateWithLifecycle()
    val homeTab by viewModel.homeTab.collectAsStateWithLifecycle()
    val runAction = viewModel::runAction
    val viewer = user?.id
    val signedIn = viewer != null
    val initialRoute = remember(spaceId, entryId, releaseId, mode) { SpaceRoute(spaceId, mode, entryId, releaseId).normalized() }
    val route = routes.lastOrNull() ?: initialRoute
    val readerState =
        if (
            state.releaseSpaceId == route.spaceId &&
            state.releaseRestricted == route.effectiveMode.restricted &&
            (route.releaseId == null || state.release?.id == route.releaseId)
        ) {
            state
        } else {
            state.copy(release = null, chapter = null, chapterEntryId = null)
        }
    val workspaceState =
        if (state.activeSpaceId == route.spaceId) {
            state
        } else {
            state.copy(
                workspace = null,
                draft = null,
                choices = emptyList(),
                draftChapter = null,
                draftChapterEntryId = null,
            )
        }
    val release = readerState.release
    var creating by rememberSaveable(signedIn) { mutableStateOf(false) }
    var deletingValue by rememberSaveable { mutableStateOf<String?>(null) }
    val deleting = deletingValue?.let(Uuid::parseOrNull)
    val saveableStateHolder = rememberSaveableStateHolder()
    val navigationEventState = rememberNavigationEventState(NavigationEventInfo.None)

    LaunchedEffect(initialRoute) {
        viewModel.initializeRoute(initialRoute)
    }

    val authDependentLoad = route.spaceId == null || route.effectiveMode == SpaceMode.MANAGE
    val loadSignedIn = if (authDependentLoad) signedIn else false
    LaunchedEffect(route, userLoaded, loadSignedIn) {
        if (!userLoaded) return@LaunchedEffect
        val signedInNow = viewModel.user.value != null
        viewModel.loadRoute(route, signedInNow)
    }

    LaunchedEffect(createdSpaceId) {
        val id = createdSpaceId ?: return@LaunchedEffect
        viewModel.clearCreatedSpace(id)
        creating = false
        viewModel.navigate(SpaceRoute(spaceId = id, mode = SpaceMode.MANAGE))
    }

    LaunchedEffect(deletedSpaceId) {
        val id = deletedSpaceId ?: return@LaunchedEffect
        viewModel.clearDeletedSpace(id)
        if (deleting == id) deletingValue = null
    }

    NavigationBackHandler(
        state = navigationEventState,
        isBackEnabled = routes.size > 1,
        onBackCompleted = { viewModel.back() },
    )

    val heading =
        when (route.effectiveMode) {
            SpaceMode.FEED -> {
                strings.spaceTabDiscover
            }

            SpaceMode.LIST -> {
                strings.spaceSpaces
            }

            SpaceMode.MANAGE -> {
                workspaceState.draft?.title
                    ?: workspaceState.workspace
                        ?.published
                        ?.manifest
                        ?.title
                    ?: strings.spaceSpaces
            }

            else -> {
                release?.manifest?.title ?: strings.spaceSpaces
            }
        }

    Scaffold(
        topBar = {
            ChatTopAppBar(
                title = heading,
                showBackButton = true,
                onBackClick = {
                    if (!viewModel.back()) {
                        onBack()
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
            saveableStateHolder.SaveableStateProvider(route.stateKey) {
                when (route.effectiveMode) {
                    SpaceMode.FEED, SpaceMode.LIST -> {
                        SpaceHome(
                            state = state,
                            signedIn = signedIn,
                            viewer = viewer,
                            controller = controller,
                            runAction = runAction,
                            selectedTab = homeTab,
                            onSelectTab = viewModel::selectHomeTab,
                            onCreate = { creating = true },
                            onDelete = { deletingValue = it.toString() },
                            onOpenSpace = { id, nextMode, entry ->
                                viewModel.navigate(SpaceRoute(spaceId = id, mode = nextMode, entryId = entry))
                            },
                            onArticle = onArticle,
                            tagEditor = tagEditor,
                            onOpenTagEditor = viewModel::openTagEditor,
                            onCloseTagEditor = viewModel::closeTagEditor,
                            onSaveTags = viewModel::saveTags,
                        )
                    }

                    SpaceMode.MANAGE -> {
                        val currentSpaceId = route.spaceId
                        if (signedIn && currentSpaceId != null) {
                            SpaceWorkspace(
                                spaceId = currentSpaceId,
                                state = workspaceState,
                                controller = controller,
                                runAction = runAction,
                                onOpen = { next, entry, nextRelease ->
                                    viewModel.navigate(
                                        SpaceRoute(
                                            spaceId = currentSpaceId,
                                            mode = next,
                                            entryId = entry,
                                            releaseId = nextRelease,
                                        ),
                                    )
                                },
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
                        val currentSpaceId = route.spaceId
                        if (currentSpaceId != null) {
                            SpaceReader(
                                spaceId = currentSpaceId,
                                mode = route.effectiveMode,
                                entryId = route.entryId,
                                releaseId = route.releaseId,
                                state = readerState,
                                controller = controller,
                                runAction = runAction,
                                onOpen = { next, entry, nextRelease ->
                                    viewModel.navigate(
                                        SpaceRoute(
                                            spaceId = currentSpaceId,
                                            mode = next,
                                            entryId = entry,
                                            releaseId = nextRelease,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    val creatingPending = state.isPending(SpaceRequestError.CreateSpace)
    val deletingPending = state.isPending(SpaceRequestError.DeleteSpace)
    if (creating && signedIn) {
        SpaceTextInputDialog(
            title = strings.spaceCreateSpace,
            label = strings.spaceSpaceTitle,
            confirmLabel = strings.spaceCreateSpace,
            initialValue = "",
            onConfirm = viewModel::createSpace,
            onDismiss = {
                if (!creatingPending) {
                    creating = false
                    viewModel.clearError(SpaceErrorScope.Library)
                }
            },
            errorText =
                if (state.errorFor(SpaceErrorScope.Library) == SpaceRequestError.CreateSpace) {
                    strings.errorLabel(SpaceRequestError.CreateSpace)
                } else {
                    null
                },
            busy = creatingPending,
        )
    }

    deleting?.let { id ->
        com.github.woodsmarshes.chat.feature.article.ui.space.SpaceDialog(
            title = strings.spaceDeleteSpace,
            summary = strings.spaceDeleteConfirm,
            onDismiss = {
                if (!deletingPending) {
                    deletingValue = null
                    viewModel.clearError(SpaceErrorScope.Library)
                }
            },
            confirmLabel = strings.spaceDeleteSpace,
            onConfirm = { viewModel.deleteSpace(id) },
            confirmEnabled = !deletingPending,
            confirmDanger = true,
            dismissLabel = strings.cancel,
            busy = deletingPending,
        ) {
            if (state.errorFor(SpaceErrorScope.Library) == SpaceRequestError.DeleteSpace) {
                SpaceNotice(
                    text = strings.errorLabel(SpaceRequestError.DeleteSpace),
                    isError = true,
                )
            }
        }
    }
}
