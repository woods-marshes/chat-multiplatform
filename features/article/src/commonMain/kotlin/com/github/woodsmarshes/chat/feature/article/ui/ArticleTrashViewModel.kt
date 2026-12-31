package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.michaelbull.result.onErr
import com.github.michaelbull.result.onOk
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import com.github.woodsmarshes.chat.feature.article.model.ArticleTrashNotice
import com.github.woodsmarshes.chat.feature.article.model.ArticleTrashUiState
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

private const val PAGE_SIZE = 50

@Stable
class ArticleTrashViewModel(
    private val articleRepository: ArticleRepository,
) : ViewModel() {
    private val log = KotlinLogging.logger {}
    private val strings = getLocaleStrings()

    private val _uiState = MutableStateFlow(ArticleTrashUiState())
    val uiState: StateFlow<ArticleTrashUiState> = _uiState.asStateFlow()

    private var firstPageJob: Job? = null
    private var appendJob: Job? = null

    // Bumped whenever a first-page load, refresh or mutation starts so superseded
    // page responses are dropped instead of overwriting newer state.
    private var pageEpoch = 0

    init {
        loadFirstPage(initial = true)
    }

    fun refresh() {
        val state = _uiState.value
        if (state.isLoading || state.isMutating) return
        loadFirstPage(initial = false)
    }

    fun retry() {
        val state = _uiState.value
        if (state.isLoading || state.isMutating) return
        loadFirstPage(initial = state.items.isEmpty())
    }

    fun loadMore() {
        val state = _uiState.value
        if (!state.hasMore || state.isLoadingMore || state.isLoading || state.isMutating) return
        val beforeDeletedAt = state.nextBeforeDeletedAt ?: return
        val beforeId = state.nextBeforeId ?: return
        val epoch = pageEpoch
        _uiState.update { it.copy(isLoadingMore = true, loadMoreError = false) }
        appendJob =
            viewModelScope.launch {
                val result =
                    articleRepository.listTrash(
                        beforeDeletedAt = beforeDeletedAt.toString(),
                        beforeId = beforeId,
                        limit = PAGE_SIZE,
                    )
                if (epoch != pageEpoch) return@launch
                result
                    .onOk { page ->
                        val hasCursor = page.nextBeforeDeletedAt != null && page.nextBeforeId != null
                        _uiState.update { current ->
                            if (epoch != pageEpoch) {
                                current
                            } else {
                                val existingIds = current.items.mapTo(HashSet()) { it.id }
                                current.copy(
                                    items = current.items + page.items.filterNot { it.id in existingIds },
                                    isLoadingMore = false,
                                    loadMoreError = false,
                                    nextBeforeDeletedAt = if (hasCursor) page.nextBeforeDeletedAt else null,
                                    nextBeforeId = if (hasCursor) page.nextBeforeId else null,
                                )
                            }
                        }
                    }.onErr {
                        log.warn { "[article-trash] load more failed" }
                        _uiState.update { current ->
                            if (epoch != pageEpoch) current else current.copy(isLoadingMore = false, loadMoreError = true)
                        }
                    }
            }
    }

    fun restore(id: Uuid) {
        val state = _uiState.value
        if (state.isLoading || state.isEmptying || id in state.restoringIds || id in state.deletingIds) return
        val item = state.items.firstOrNull { it.id == id } ?: return
        pageEpoch++
        appendJob?.cancel()
        _uiState.update {
            it.copy(
                restoringIds = it.restoringIds + id,
                isLoadingMore = false,
                loadMoreError = false,
                notice = null,
            )
        }
        viewModelScope.launch {
            articleRepository
                .restoreArticle(id)
                .onOk {
                    _uiState.update { current ->
                        current.copy(
                            items = current.items.filterNot { it.id == id },
                            restoringIds = current.restoringIds - id,
                            notice = ArticleTrashNotice(strings.articleTrashRestoredFmt(item.displayTitle())),
                            listRefreshRevision = current.listRefreshRevision + 1,
                        )
                    }
                    reloadWhenDepletedWithMorePages()
                }.onErr { error ->
                    val expired = error == ArticleError.TrashExpired
                    log.warn { "[article-trash] restore $id failed: $error" }
                    _uiState.update { current ->
                        current.copy(
                            items = if (expired) current.items.filterNot { it.id == id } else current.items,
                            restoringIds = current.restoringIds - id,
                            notice =
                                ArticleTrashNotice(
                                    message =
                                        if (expired) {
                                            strings.articleTrashExpiredFmt(item.displayTitle())
                                        } else {
                                            strings.articleTrashRestoreFailed
                                        },
                                    isError = true,
                                ),
                        )
                    }
                    if (expired) reloadWhenDepletedWithMorePages()
                }
        }
    }

    fun requestPermanentDelete(id: Uuid) {
        val state = _uiState.value
        if (state.isLoading || state.isEmptying || id in state.restoringIds || id in state.deletingIds) return
        if (state.items.none { it.id == id }) return
        _uiState.update { it.copy(pendingPermanentDeleteId = id, notice = null) }
    }

    fun dismissPermanentDelete() {
        val state = _uiState.value
        if (state.pendingPermanentDeleteId == null) return
        if (state.pendingPermanentDeleteId in state.deletingIds) return
        _uiState.update { it.copy(pendingPermanentDeleteId = null) }
    }

    fun confirmPermanentDelete() {
        val state = _uiState.value
        val id = state.pendingPermanentDeleteId ?: return
        if (state.isLoading || state.isEmptying || id in state.deletingIds || id in state.restoringIds) return
        val item = state.items.firstOrNull { it.id == id }
        if (item == null) {
            _uiState.update { it.copy(pendingPermanentDeleteId = null) }
            return
        }
        pageEpoch++
        appendJob?.cancel()
        _uiState.update {
            it.copy(
                pendingPermanentDeleteId = null,
                deletingIds = it.deletingIds + id,
                isLoadingMore = false,
                loadMoreError = false,
                notice = null,
            )
        }
        viewModelScope.launch {
            articleRepository
                .permanentlyDeleteArticle(id)
                .onOk {
                    _uiState.update { current ->
                        current.copy(
                            items = current.items.filterNot { it.id == id },
                            deletingIds = current.deletingIds - id,
                            notice = ArticleTrashNotice(strings.articleTrashDeletedFmt(item.displayTitle())),
                            listRefreshRevision = current.listRefreshRevision + 1,
                        )
                    }
                    reloadWhenDepletedWithMorePages()
                }.onErr {
                    log.warn { "[article-trash] permanent delete $id failed" }
                    _uiState.update { current ->
                        current.copy(
                            deletingIds = current.deletingIds - id,
                            notice = ArticleTrashNotice(strings.articleTrashDeleteFailed, isError = true),
                        )
                    }
                }
        }
    }

    fun requestEmptyTrash() {
        val state = _uiState.value
        if (state.items.isEmpty() || state.isLoading || state.isMutating) return
        _uiState.update { it.copy(showEmptyTrashConfirm = true, notice = null) }
    }

    fun dismissEmptyTrashConfirm() {
        if (_uiState.value.isEmptying) return
        _uiState.update { it.copy(showEmptyTrashConfirm = false) }
    }

    fun confirmEmptyTrash() {
        val state = _uiState.value
        if (state.isEmptying || state.isLoading || state.isMutating || state.items.isEmpty()) {
            _uiState.update { it.copy(showEmptyTrashConfirm = false) }
            return
        }
        pageEpoch++
        appendJob?.cancel()
        _uiState.update {
            it.copy(
                showEmptyTrashConfirm = false,
                isEmptying = true,
                isLoadingMore = false,
                loadMoreError = false,
                notice = null,
            )
        }
        viewModelScope.launch {
            articleRepository
                .emptyTrash()
                .onOk {
                    _uiState.update { current ->
                        current.copy(
                            items = emptyList(),
                            isEmptying = false,
                            nextBeforeDeletedAt = null,
                            nextBeforeId = null,
                            pendingPermanentDeleteId = null,
                            restoringIds = emptySet(),
                            deletingIds = emptySet(),
                            notice = ArticleTrashNotice(strings.articleTrashEmptied),
                            listRefreshRevision = current.listRefreshRevision + 1,
                        )
                    }
                }.onErr {
                    log.warn { "[article-trash] empty trash failed" }
                    _uiState.update { current ->
                        current.copy(
                            isEmptying = false,
                            notice = ArticleTrashNotice(strings.articleTrashEmptyFailed, isError = true),
                        )
                    }
                }
        }
    }

    fun consumeNotice() {
        _uiState.update { it.copy(notice = null) }
    }

    private fun loadFirstPage(
        initial: Boolean,
        preserveNotice: Boolean = false,
    ) {
        val epoch = ++pageEpoch
        appendJob?.cancel()
        firstPageJob?.cancel()
        _uiState.update { state ->
            state.copy(
                isInitialLoading = initial,
                isRefreshing = !initial,
                isLoadingMore = false,
                loadMoreError = false,
                error = null,
                notice = if (preserveNotice) state.notice else null,
            )
        }
        firstPageJob =
            viewModelScope.launch {
                val result = articleRepository.listTrash(limit = PAGE_SIZE)
                if (epoch != pageEpoch) return@launch
                result
                    .onOk { page ->
                        val hasCursor = page.nextBeforeDeletedAt != null && page.nextBeforeId != null
                        _uiState.update { state ->
                            if (epoch != pageEpoch) {
                                state
                            } else {
                                state.copy(
                                    items = page.items.distinctBy { it.id },
                                    isInitialLoading = false,
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                    loadMoreError = false,
                                    error = null,
                                    nextBeforeDeletedAt = if (hasCursor) page.nextBeforeDeletedAt else null,
                                    nextBeforeId = if (hasCursor) page.nextBeforeId else null,
                                )
                            }
                        }
                    }.onErr {
                        log.warn { "[article-trash] load failed" }
                        _uiState.update { state ->
                            if (epoch != pageEpoch) {
                                state
                            } else {
                                val keepItems = state.items.isNotEmpty()
                                state.copy(
                                    isInitialLoading = false,
                                    isRefreshing = false,
                                    error = if (keepItems) null else strings.articleTrashLoadFailed,
                                    notice =
                                        if (keepItems) {
                                            ArticleTrashNotice(strings.articleTrashRefreshFailed, isError = true)
                                        } else {
                                            state.notice
                                        },
                                )
                            }
                        }
                    }
            }
    }

    private fun reloadWhenDepletedWithMorePages() {
        val state = _uiState.value
        if (state.items.isEmpty() && state.hasMore && !state.isMutating) {
            loadFirstPage(initial = false, preserveNotice = true)
        }
    }

    private fun ArticleTrashItem.displayTitle(): String = title.ifBlank { strings.articleUntitled }
}
