package com.github.woodsmarshes.chat.feature.article.model

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import kotlin.time.Instant
import kotlin.uuid.Uuid

data class ArticleTrashNotice(
    val message: String,
    val isError: Boolean = false,
)

data class ArticleTrashUiState(
    val items: List<ArticleTrashItem> = emptyList(),
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val loadMoreError: Boolean = false,
    val nextBeforeDeletedAt: Instant? = null,
    val nextBeforeId: Uuid? = null,
    val pendingPermanentDeleteId: Uuid? = null,
    val showEmptyTrashConfirm: Boolean = false,
    val restoringIds: Set<Uuid> = emptySet(),
    val deletingIds: Set<Uuid> = emptySet(),
    val isEmptying: Boolean = false,
    val notice: ArticleTrashNotice? = null,
    val listRefreshRevision: Int = 0,
) {
    val hasMore: Boolean get() = nextBeforeDeletedAt != null && nextBeforeId != null

    val isLoading: Boolean get() = isInitialLoading || isRefreshing

    val isMutating: Boolean get() = restoringIds.isNotEmpty() || deletingIds.isNotEmpty() || isEmptying

    val isEmpty: Boolean get() = items.isEmpty() && !isInitialLoading && error == null

    val pendingPermanentDeleteItem: ArticleTrashItem?
        get() =
            pendingPermanentDeleteId?.let { id ->
                items.firstOrNull { it.id == id }
            }
}
