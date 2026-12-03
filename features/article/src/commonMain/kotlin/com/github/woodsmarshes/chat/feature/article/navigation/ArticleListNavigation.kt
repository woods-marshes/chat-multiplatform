package com.github.woodsmarshes.chat.feature.article.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.github.woodsmarshes.chat.feature.article.ui.ArticleDetailScreen
import com.github.woodsmarshes.chat.feature.article.ui.ArticleListScreen
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

@Serializable
data object ArticleListNavKey : NavKey

@Serializable
data class ArticleDetailNavKey(
    val id: Uuid,
    val authorId: Uuid,
    val authorPreview: Boolean = false,
) : NavKey

fun EntryProviderScope<NavKey>.articleListEntry(
    onArticleClick: (id: Uuid, authorId: Uuid, authorPreview: Boolean) -> Unit,
    onCreateClick: () -> Unit,
    onReviewClick: (String) -> Unit,
    selectedArticleId: () -> Uuid? = { null },
    metadata: Map<String, Any> = emptyMap(),
) {
    entry<ArticleListNavKey>(metadata = metadata) {
        ArticleListScreen(
            onArticleClick = onArticleClick,
            onCreateClick = onCreateClick,
            onReviewClick = onReviewClick,
            selectedArticleId = selectedArticleId(),
        )
    }
}

fun EntryProviderScope<NavKey>.articleDetailEntry(
    onBack: () -> Unit,
    onEditClick: (Uuid) -> Unit,
    metadata: Map<String, Any> = emptyMap(),
) {
    entry<ArticleDetailNavKey>(metadata = metadata) { key ->
        ArticleDetailScreen(
            articleId = key.id,
            viewModel =
                koinViewModel(
                    key = "article_detail_${key.id}_${key.authorPreview}",
                    parameters = { parametersOf(key.id, key.authorId, key.authorPreview) },
                ),
            onBack = onBack,
            onEditClick = onEditClick,
        )
    }
}
