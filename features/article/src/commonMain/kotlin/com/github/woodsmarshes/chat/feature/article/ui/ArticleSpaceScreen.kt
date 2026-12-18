package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceFeed
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceHome
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceNotice
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceReader
import com.github.woodsmarshes.chat.feature.article.ui.space.SpaceWorkspace
import com.github.woodsmarshes.chat.feature.article.ui.space.errorLabel
import kotlinx.coroutines.launch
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

/**
 * Entry point for every space face. Each face lives in its own composable under `ui.space`;
 * this shell only resolves the mode, loads once per destination and owns the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleSpaceScreen(
    spaceId: Uuid?,
    entryId: Uuid?,
    releaseId: Uuid?,
    mode: SpaceMode,
    onBack: () -> Unit,
    onSpace: (Uuid, SpaceMode, Uuid?, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
    viewModel: ArticleSpaceViewModel,
) {
    val strings = LocalStrings.current
    val controller = viewModel.controller
    val state by controller.state.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val viewer = user?.id
    val signedIn = viewer != null
    val release = state.release
    var creating by rememberSaveable(signedIn) { mutableStateOf(false) }
    var title by rememberSaveable(signedIn) { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Uuid?>(null) }

    LaunchedEffect(spaceId, entryId, releaseId, mode, signedIn) {
        viewModel.load {
            when {
                mode == SpaceMode.FEED -> controller.feed(null)
                spaceId == null -> controller.list(signedIn)
                mode == SpaceMode.MANAGE -> if (signedIn) controller.manage(spaceId)
                mode.reads -> controller.read(spaceId, entryId, releaseId, mode.restricted)
            }
        }
    }

    val heading =
        when {
            mode == SpaceMode.FEED -> strings.spaceArticleFeed
            release != null -> release.manifest.title
            else -> strings.spaceSpaces
        }

    Scaffold(
        topBar = {
            ChatTopAppBar(
                title = heading,
                showBackButton = true,
                onBackClick = onBack,
            )
        },
    ) { inset ->
        Box(modifier = Modifier.fillMaxSize().padding(inset).consumeWindowInsets(inset)) {
            when {
                mode == SpaceMode.FEED -> {
                    SpaceFeed(
                        state = state,
                        controller = controller,
                        viewer = viewer,
                        onOpen = { id, next, entry -> onSpace(id, next, entry, null) },
                        onArticle = onArticle,
                    )
                }

                spaceId == null -> {
                    SpaceHome(
                        state = state,
                        signedIn = signedIn,
                        onFeed = { onSpace(Uuid.NIL, SpaceMode.FEED, null, null) },
                        onCreate = { creating = true },
                        onDelete = { deleting = it },
                        onOpen = { id, next -> onSpace(id, next, null, null) },
                        onArticle = onArticle,
                    )
                }

                mode == SpaceMode.MANAGE -> {
                    if (signedIn) {
                        SpaceWorkspace(
                            spaceId = spaceId,
                            state = state,
                            controller = controller,
                            onOpen = { next, entry, nextRelease -> onSpace(spaceId, next, entry, nextRelease) },
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                            SpaceNotice(text = strings.spaceSignInToManage)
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
                        viewer = viewer,
                        onOpen = { next, entry, nextRelease -> onSpace(spaceId, next, entry, nextRelease) },
                    )
                }
            }
        }
    }

    if (creating && signedIn) {
        AlertDialog(
            onDismissRequest = { if (!state.busy) creating = false },
            title = { Text(strings.spaceCreateSpace) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(strings.spaceSpaceTitle) },
                )
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank() && !state.busy,
                    onClick = {
                        scope.launch {
                            controller.create(title.trim())?.let {
                                creating = false
                                title = ""
                                onSpace(it, SpaceMode.MANAGE, null, null)
                            }
                        }
                    },
                ) { Text(strings.spaceCreateSpace) }
            },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = { creating = false }) { Text(strings.cancel) }
            },
        )
    }

    deleting?.let { id ->
        AlertDialog(
            onDismissRequest = { if (!state.busy) deleting = null },
            title = { Text(strings.spaceDeleteSpace) },
            text = {
                Column {
                    Text(strings.spaceDeleteConfirm)
                    if (state.error == SpaceRequestError.DeleteSpace) {
                        Text(
                            strings.errorLabel(SpaceRequestError.DeleteSpace),
                            Modifier.padding(top = 8.dp),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !state.busy,
                    onClick = {
                        scope.launch {
                            if (controller.delete(id)) deleting = null
                        }
                    },
                ) { Text(strings.spaceDeleteSpace) }
            },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = { deleting = null }) { Text(strings.cancel) }
            },
        )
    }
}
