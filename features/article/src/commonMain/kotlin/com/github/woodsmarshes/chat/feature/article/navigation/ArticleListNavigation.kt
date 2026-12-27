package com.github.woodsmarshes.chat.feature.article.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMode
import com.github.woodsmarshes.chat.feature.article.ui.ArticleDetailScreen
import com.github.woodsmarshes.chat.feature.article.ui.ArticleListScreen
import com.github.woodsmarshes.chat.feature.article.ui.ArticleSpaceScreen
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
    onSpacesClick: () -> Unit,
    selectedArticleId: () -> Uuid? = { null },
    metadata: Map<String, Any> = emptyMap(),
) {
    entry<ArticleListNavKey>(metadata = metadata) {
        ArticleListScreen(
            onArticleClick = onArticleClick,
            onCreateClick = onCreateClick,
            onReviewClick = onReviewClick,
            onSpacesClick = onSpacesClick,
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
                    key = "article_detail_${key.id}_${key.authorId}_${key.authorPreview}",
                    parameters = { parametersOf(key.id, key.authorId, key.authorPreview) },
                ),
            onBack = onBack,
            onEditClick = onEditClick,
        )
    }
}

@Serializable
data class ArticleSpaceNavKey(
    val id: Uuid? = null,
    val mode: SpaceMode = SpaceMode.LIST,
    val entry: Uuid? = null,
    val release: Uuid? = null,
) : NavKey

fun EntryProviderScope<NavKey>.articleSpaceEntry(
    onBack: () -> Unit,
    onSpace: (Uuid?, SpaceMode, Uuid?, Uuid?) -> Unit,
    onArticle: (Uuid, Uuid) -> Unit,
    metadata: Map<String, Any>,
) {
    entry<ArticleSpaceNavKey>(metadata = metadata) { key ->
        ArticleSpaceScreen(
            key.id,
            key.entry,
            key.release,
            key.mode,
            onBack,
            { id, mode, entry, release -> onSpace(id, mode, entry, release) },
            onArticle,
            koinViewModel(key = "space_$key"),
        )
    }
}
