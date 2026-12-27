package com.github.woodsmarshes.chat.feature.article.model

import androidx.compose.runtime.Immutable
import com.github.woodsmarshes.chat.core.model.Article

@Immutable
data class ArticleDetailUiState(
    val article: Article? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
)
