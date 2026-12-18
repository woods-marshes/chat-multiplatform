package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.ui.components.ChatTopAppBar
import com.github.woodsmarshes.chat.core.ui.components.isInListDetailScene
import com.github.woodsmarshes.chat.core.ui.components.state.EmptyContent
import com.github.woodsmarshes.chat.core.ui.components.state.ErrorContent
import com.github.woodsmarshes.chat.core.ui.components.state.LoadingContent
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import kotlinx.serialization.json.JsonElement
import kotlin.uuid.Uuid

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleDetailScreen(
    articleId: Uuid,
    onBack: () -> Unit,
    onEditClick: (Uuid) -> Unit,
    viewModel: ArticleDetailViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val actor by viewModel.user.collectAsStateWithLifecycle(initialValue = null)
    val isOwnArticle by viewModel.isOwnArticle.collectAsStateWithLifecycle()

    val article = uiState.article
    val canEdit = article != null && isOwnArticle

    val inMultiPane = isInListDetailScene()

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatTopAppBar(
                title =
                    when {
                        viewModel.authorPreview -> LocalStrings.current.articleAuthorPreview
                        article != null -> article.title
                        else -> LocalStrings.current.articleTitle
                    },
                showBackButton = !inMultiPane,
                onBackClick = onBack,
                actions = {
                    if (canEdit) {
                        IconButton(onClick = { onEditClick(articleId) }) { Icon(Icons.Outlined.Edit, LocalStrings.current.articleEditFab) }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            when {
                uiState.isLoading -> {
                    LoadingContent(modifier = Modifier.fillMaxSize())
                }

                uiState.error != null -> {
                    ErrorContent(
                        message = uiState.error ?: LocalStrings.current.articleLoadFailed,
                        modifier = Modifier.fillMaxSize(),
                        onRetry = viewModel::retry,
                    )
                }

                article != null -> {
                    val jsonStr =
                        remember(article) {
                            ProjectJson.encodeToString(JsonElement.serializer(), article.content)
                        }
                    ArticleReader(
                        content = jsonStr,
                        title = article.title,
                        author = article.author.displayName ?: article.author.username,
                        date = article.publishedAt?.toString(),
                        target =
                            article.publishedRevisionId?.takeUnless { viewModel.authorPreview }?.let {
                                AnnotationTarget(
                                    article.id,
                                    it,
                                )
                            },
                        actor = actor?.id,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    EmptyContent(
                        message = LocalStrings.current.articleNotFound,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
