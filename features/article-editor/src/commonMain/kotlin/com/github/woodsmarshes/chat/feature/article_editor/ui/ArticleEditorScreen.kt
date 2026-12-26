package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.ui.components.AppProgressIndicator
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.components.state.ErrorContent
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleEditorScreen(
    onBack: () -> Unit,
    onPublished: (Uuid, Uuid) -> Unit,
    modifier: Modifier = Modifier,
    articleId: Uuid? = null,
    invitedRoom: String? = null,
    viewModel: ArticleEditorViewModel = koinViewModel { parametersOf(articleId, invitedRoom) },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val currentOnPublished by rememberUpdatedState(onPublished)

    val canSave = uiState.canSave && !uiState.isSaving
    val imageUploadUrl = uiState.serverInstance?.trimEnd('/')?.let { "$it/v1/files/article-image" }
    val isReviewInvite = invitedRoom?.startsWith("review:") == true
    val canEdit = !isReviewInvite
    val canPublish = invitedRoom == null && !uiState.isProposalRoom

    Scaffold(
        modifier = modifier,
        topBar = {
            ChatTopAppBar(
                title =
                    when {
                        isReviewInvite -> strings.spaceReview
                        invitedRoom != null -> strings.articleEditTitle
                        uiState.isNew -> strings.articleNewTitle
                        else -> strings.articleEditTitle
                    },
                showBackButton = true,
                onBackClick = onBack,
                actions = {
                    if (canEdit) {
                        TextButton(
                            onClick = { viewModel.saveArticle(ArticleStatus.DRAFT) },
                            enabled = canSave,
                        ) { Text(strings.articleSaveVersion) }
                    }
                    if (canPublish) {
                        androidx.compose.material3.Button(
                            onClick = { viewModel.saveArticle(ArticleStatus.PUBLISHED) },
                            enabled = canSave,
                        ) { Text(strings.articlePublish) }
                    }
                },
            )
        },
    ) { innerPadding ->
        val loadFailed = uiState.error != null && uiState.roomId == null
        if (uiState.isLoading) {
            LoadingContent(modifier = Modifier.fillMaxSize().padding(innerPadding))
        } else if (loadFailed) {
            ErrorContent(
                message = uiState.error.orEmpty(),
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                onRetry = viewModel::reload,
            )
        } else {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding(),
            ) {
                key(uiState.sessionGeneration, uiState.serverInstance, uiState.accountId, uiState.roomId) {
                    if (isNativeArticleEditorEnabled()) {
                        NativeArticleEditorHost(
                            initialTitle = "",
                            initialJsonStr = "{}",
                            saveRequestId = uiState.saveRequestId,
                            onSaveReady = viewModel::onSaveReady,
                            onSaveResult = viewModel::onSaveResult,
                            onMainRoomChanged = viewModel::onMainRoomChanged,
                            onProposalRoomOpened = viewModel::onProposalRoomOpened,
                            collabUrl = uiState.collabUrl,
                            roomId = uiState.roomId,
                            token = uiState.token,
                            refreshToken = viewModel::refreshCollabToken,
                            imageUploadUrl = imageUploadUrl,
                            userInfoName = uiState.userInfoName,
                            userInfoColor = uiState.userInfoColor,
                            modifier = Modifier.fillMaxSize(),
                            recoveryActor = uiState.accountId,
                            recoveryInstance = uiState.serverInstance,
                            offlineEntry = !uiState.isLoaded,
                        )
                    } else {
                        TiptapEditorWebView(
                            initialTitle = "",
                            initialJsonStr = "{}",
                            saveRequestId = uiState.saveRequestId,
                            onSaveReady = viewModel::onSaveReady,
                            onSaveResult = viewModel::onSaveResult,
                            onMainRoomChanged = viewModel::onMainRoomChanged,
                            collabUrl = uiState.collabUrl,
                            roomId = uiState.roomId,
                            token = uiState.token,
                            imageUploadUrl = imageUploadUrl,
                            userInfoName = uiState.userInfoName,
                            userInfoColor = uiState.userInfoColor,
                            modifier = Modifier.fillMaxSize(),
                            recoveryActor = uiState.accountId,
                            recoveryInstance = uiState.serverInstance,
                            offlineEntry = !uiState.isLoaded,
                        )
                    }
                }
                val error = uiState.error
                if (error != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = 56.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        tonalElevation = 2.dp,
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier =
                                Modifier
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(uiState.publishedArticleId) {
        val id = uiState.publishedArticleId ?: return@LaunchedEffect
        uiState.accountId?.let(Uuid::parseOrNull)?.let { currentOnPublished(id, it) }
    }
}
