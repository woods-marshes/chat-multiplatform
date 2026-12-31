package com.github.woodsmarshes.chat.feature.conversations.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.GroupProfile
import com.github.woodsmarshes.chat.core.ui.components.AppAlertDialog
import com.github.woodsmarshes.chat.core.ui.components.AppFloatingActionButton
import com.github.woodsmarshes.chat.core.ui.components.AppHorizontalDivider
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.AppPullToRefreshBox
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.ChatAppCard
import com.github.woodsmarshes.chat.core.ui.components.LocalAccountAffordance
import com.github.woodsmarshes.chat.core.ui.components.avatar.UserAvatar
import com.github.woodsmarshes.chat.core.ui.components.isInListDetailScene
import com.github.woodsmarshes.chat.core.ui.components.item.ConversationItem
import com.github.woodsmarshes.chat.core.ui.components.item.SettingsItemWithSwitch
import com.github.woodsmarshes.chat.core.ui.components.search.AdaptiveSearchBar
import com.github.woodsmarshes.chat.core.ui.components.search.rememberFreshSearchBarState
import com.github.woodsmarshes.chat.core.ui.components.shimmer.ConversationSkeleton
import com.github.woodsmarshes.chat.core.ui.components.shimmer.ListSkeleton
import com.github.woodsmarshes.chat.core.ui.components.state.EmptyContent
import com.github.woodsmarshes.chat.core.ui.components.state.ErrorContent
import com.github.woodsmarshes.chat.core.ui.components.state.ListScreenScaffold
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

private val log = KotlinLogging.logger {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    onConversationClick: (conversationId: String, isGroup: Boolean, title: String?, avatarUrl: String?) -> Unit,
    onGroupInfoClick: (profile: GroupProfile) -> Unit,
    modifier: Modifier = Modifier,
    selectedConversationId: String? = null,
    onMenuClick: (() -> Unit)? = null,
    viewModel: ConversationsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val searchBarState = rememberFreshSearchBarState()
    val scope = rememberCoroutineScope()
    val strings = LocalStrings.current
    var showingArchived by rememberSaveable { mutableStateOf(false) }
    val archivedConversationsCount = uiState.conversations.count { it.isArchived }
    val visibleConversations = uiState.conversations.filter { it.isArchived == showingArchived }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val inMultiPane = isInListDetailScene()

    val avatarPickerLauncher =
        rememberFilePickerLauncher(
            type = FileKitType.Image,
            mode = FileKitMode.Single,
            onResult = { file ->
                if (file != null) {
                    scope.launch {
                        val bytes =
                            try {
                                file.readBytes()
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (e: Throwable) {
                                log.warn(e) { "failed to read picked group avatar" }
                                return@launch
                            }
                        viewModel.onGroupAvatarSelected(bytes)
                    }
                }
            },
        )

    Scaffold(
        topBar = {
            AdaptiveSearchBar(
                onQueryChange = { searchQuery = it },
                onSearchQuery = viewModel::onSearchQuery,
                state = searchBarState,
                placeholder = strings.searchConversationsPlaceholder,
                navigationIcon = if (onMenuClick != null) Icons.Default.Menu else null,
                onNavigationIconClick = onMenuClick,
                trailingAffordance = LocalAccountAffordance.current,
                searchViewContent = {
                    when {
                        uiState.isSearching && uiState.searchResults.isEmpty() -> {
                            LoadingContent(
                                message = strings.loading,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        uiState.searchError != null && uiState.searchResults.isEmpty() -> {
                            ErrorContent(
                                message = uiState.searchError ?: strings.searchFailed,
                                modifier = Modifier.fillMaxSize(),
                                onRetry = viewModel::retrySearch,
                            )
                        }

                        uiState.searchResults.isEmpty() -> {
                            EmptyContent(
                                message = if (searchQuery.isNotBlank()) strings.searchNoResults else strings.searchPrompt,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        else -> {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(
                                    items = uiState.searchResults,
                                    key = { it.id },
                                ) { conv ->
                                    ConversationItem(
                                        conversation = conv,
                                        onClick = {
                                            scope.launch {
                                                searchBarState.animateToCollapsed()
                                                uiState.searchProfiles[conv.id]?.let(onGroupInfoClick)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            AppFloatingActionButton(
                onClick = viewModel::showCreateGroup,
                icon = Icons.Default.Add,
                contentDescription = strings.createGroupTitle,
            )
        },
    ) { innerPadding ->
        ListScreenScaffold(
            isLoading = uiState.isLoading,
            error = uiState.error,
            isEmpty = uiState.conversations.isEmpty() && !showingArchived,
            emptyMessage = strings.noConversations,
            onRetry = viewModel::refresh,
            loadingContent = {
                ListSkeleton(count = 8, skeleton = { ConversationSkeleton() })
            },
            modifier =
                modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            AppPullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "archived_conversations_entry") {
                        ArchivedConversationsEntry(
                            showingArchived = showingArchived,
                            archivedCount = archivedConversationsCount,
                            onClick = { showingArchived = !showingArchived },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                        )
                    }
                    if (showingArchived && visibleConversations.isEmpty()) {
                        item(key = "archived_conversations_empty") {
                            Text(
                                text = strings.archivedConversationsEmpty,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 48.dp),
                            )
                        }
                    }
                    items(
                        items = visibleConversations,
                        key = { it.id },
                    ) { conv ->
                        ConversationItem(
                            conversation = conv,
                            selected = inMultiPane && conv.id.toString() == selectedConversationId,
                            onClick = {
                                onConversationClick(
                                    conv.id.toString(),
                                    conv.type == ConversationType.GROUP,
                                    conv.name,
                                    conv.avatarUrl,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    // ---- Create group dialog ----
    val canConfirmCreate =
        !uiState.isCreating &&
            uiState.groupName.isNotBlank() &&
            !uiState.isCheckingHandle &&
            (uiState.groupHandle.isBlank() || uiState.isHandleAvailable != false)

    AppAlertDialog(
        show = uiState.showCreateGroup,
        onDismissRequest = viewModel::dismissCreateGroup,
        title = strings.createGroupTitle,
        confirmLabel = strings.create,
        onConfirm = {
            viewModel.createGroup { createdId ->
                onConversationClick(createdId, true, null, null)
            }
        },
        confirmEnabled = canConfirmCreate,
        dismissLabel = strings.cancel,
        onDismiss = viewModel::dismissCreateGroup,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
        ) {
            val errorMsg = uiState.createError
            if (errorMsg != null) {
                Text(
                    text = errorMsg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            // Group Avatar selector
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(role = Role.Button) { avatarPickerLauncher.launch() }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.avatarBytes != null) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector =
                            if (uiState.avatarBytes != null) {
                                Icons.Default.Check
                            } else {
                                Icons.Default.PhotoCamera
                            },
                        contentDescription = strings.changeAvatar,
                        tint =
                            if (uiState.avatarBytes != null) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (uiState.avatarBytes != null) strings.groupAvatarSelected else strings.changeAvatar,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    if (uiState.avatarBytes != null) {
                        Text(
                            text = "${uiState.avatarBytes!!.size / 1024} KB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            AppTextField(
                value = uiState.groupName,
                onValueChange = viewModel::onGroupNameChanged,
                label = strings.groupNameLabel,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            AppTextField(
                value = uiState.groupHandle,
                onValueChange = viewModel::onGroupHandleChanged,
                label = strings.groupHandleLabel,
                singleLine = true,
                isError = uiState.isHandleAvailable == false,
                errorText = if (uiState.isHandleAvailable == false) strings.groupHandleTaken else null,
                inputTransformation = remember { groupHandleInputTransformation() },
                modifier = Modifier.fillMaxWidth(),
            )
            if (uiState.groupHandle.isNotBlank()) {
                val statusText =
                    when {
                        uiState.isCheckingHandle -> strings.groupHandleChecking
                        uiState.isHandleAvailable == true -> strings.groupHandleAvailable
                        else -> null
                    }
                if (statusText != null) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (uiState.isHandleAvailable == true) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            AppTextField(
                value = uiState.groupDescription,
                onValueChange = viewModel::onGroupDescriptionChanged,
                label = strings.groupDescriptionHint,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))
            AppHorizontalDivider()
            SettingsItemWithSwitch(
                icon = Icons.Default.VerifiedUser,
                title = strings.groupJoinApprovalRequired,
                subtitle = strings.groupJoinApprovalRequiredDesc,
                checked = uiState.joinApprovalRequired,
                onCheckedChange = viewModel::onJoinApprovalRequiredChanged,
            )
            SettingsItemWithSwitch(
                icon = Icons.Default.PersonAdd,
                title = strings.groupAllowMemberInvite,
                subtitle = strings.groupAllowMemberInviteDesc,
                checked = uiState.allowMemberInvite,
                onCheckedChange = viewModel::onAllowMemberInviteChanged,
            )

            if (uiState.availableFriends.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                AppHorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.groupSelectMembersLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (uiState.selectedMemberIds.isNotEmpty()) {
                        Text(
                            text = strings.groupSelectedMembersFmt(uiState.selectedMemberIds.size.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                uiState.availableFriends.forEach { friend ->
                    val isSelected = friend.id in uiState.selectedMemberIds
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .toggleable(
                                    value = isSelected,
                                    role = Role.Checkbox,
                                    onValueChange = { viewModel.onToggleMemberSelection(friend.id) },
                                ).padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UserAvatar(
                            name = friend.displayName ?: friend.username,
                            avatarUrl = friend.avatarUrl,
                            size = 36.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = friend.displayName ?: friend.username,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "@${friend.username}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = null,
                        )
                    }
                }
            }

            if (uiState.isCreating) {
                Spacer(Modifier.height(12.dp))
                AppProgressIndicator(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    size = 24.dp,
                    strokeWidth = 2.dp,
                )
            }
        }
    }
}

@Composable
private fun ArchivedConversationsEntry(
    showingArchived: Boolean,
    archivedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val enabled = showingArchived || archivedCount > 0
    val accent = MaterialTheme.colorScheme.primary
    val subtitle =
        if (archivedCount > 0) {
            strings.archivedConversationsCountFmt(archivedCount.toString())
        } else {
            strings.archivedConversationsEmpty
        }

    ChatAppCard(
        onClick = if (enabled) onClick else null,
        modifier = modifier.alpha(if (enabled) 1f else 0.64f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = if (showingArchived) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector =
                        if (showingArchived) {
                            Icons.AutoMirrored.Filled.ArrowBack
                        } else {
                            Icons.Default.Archive
                        },
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = accent,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        if (showingArchived) {
                            strings.activeConversations
                        } else {
                            strings.archivedConversations
                        },
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!showingArchived && archivedCount > 0) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
