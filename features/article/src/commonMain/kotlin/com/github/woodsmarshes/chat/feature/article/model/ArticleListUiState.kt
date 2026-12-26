package com.github.woodsmarshes.chat.feature.article.model

import kotlin.uuid.Uuid

data class ArticleListNotice(
    val message: String,
    val isError: Boolean = false,
)

data class ArticleListUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val selectedTabIndex: Int = 0, // 0 = 全部, 1 = 我的
    val selectionMode: Boolean = false,
    val selectedArticleIds: Set<Uuid> = emptySet(),
    val pendingDeleteIds: Set<Uuid> = emptySet(),
    val deletingIds: Set<Uuid> = emptySet(),
    val notice: ArticleListNotice? = null,
) {
    val isDeleting: Boolean get() = deletingIds.isNotEmpty()
}
