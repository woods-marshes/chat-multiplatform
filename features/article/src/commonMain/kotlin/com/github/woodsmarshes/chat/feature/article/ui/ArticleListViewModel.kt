package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import com.github.woodsmarshes.chat.feature.article.model.ArticleListNotice
import com.github.woodsmarshes.chat.feature.article.model.ArticleListUiState
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

@Stable
class ArticleListViewModel(
    private val articleRepository: ArticleRepository,
    private val userRepository: UserRepository,
) : ViewModel() {
    private val log = KotlinLogging.logger {}
    private val strings = getLocaleStrings()

    private val _uiState = MutableStateFlow(ArticleListUiState())
    val uiState: StateFlow<ArticleListUiState> = _uiState.asStateFlow()

    // Bumping this re-creates both pagers so restored articles are fetched again.
    private val refreshTrigger = MutableStateFlow(0)

    /** All published articles */
    @OptIn(ExperimentalCoroutinesApi::class)
    val allArticles: Flow<PagingData<ArticleListUiModel>> =
        refreshTrigger
            .flatMapLatest { articleRepository.getArticles(getMyArticle = false) }
            .cachedIn(viewModelScope)

    /** Articles by the currently signed-in user */
    @OptIn(ExperimentalCoroutinesApi::class)
    val myArticles: Flow<PagingData<ArticleListUiModel>> =
        combine(
            userRepository
                .getMeFlow()
                .distinctUntilChanged() // Trigger only when the user identity changes
                .map { user -> user?.id }, // Extract the id (nullable)
            refreshTrigger,
        ) { authorId, _ ->
            authorId
        }.flatMapLatest { authorId ->
            if (authorId != null) {
                articleRepository.getArticles(
                    getMyArticle = true,
                    authorId = authorId,
                )
            } else {
                // User is signed out; return an empty stream
                emptyFlow()
            }
        }.cachedIn(viewModelScope)

    fun refreshArticles() {
        refreshTrigger.update { it + 1 }
    }

    fun selectTab(index: Int) {
        val state = _uiState.value
        if (state.selectionMode && index != state.selectedTabIndex) return
        _uiState.update { it.copy(selectedTabIndex = index) }
    }

    fun enterSelection(articleId: Uuid? = null) {
        if (_uiState.value.selectedTabIndex != 1) return
        _uiState.update {
            it.copy(
                selectionMode = true,
                selectedArticleIds = articleId?.let { setOf(it) } ?: emptySet(),
                notice = null,
            )
        }
    }

    fun toggleSelection(articleId: Uuid) {
        val state = _uiState.value
        if (state.selectedTabIndex != 1) return
        if (!state.selectionMode) {
            enterSelection(articleId)
            return
        }
        val updated =
            if (articleId in state.selectedArticleIds) {
                state.selectedArticleIds - articleId
            } else {
                state.selectedArticleIds + articleId
            }
        _uiState.update {
            it.copy(
                selectionMode = updated.isNotEmpty(),
                selectedArticleIds = updated,
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectionMode = false, selectedArticleIds = emptySet()) }
    }

    fun requestDelete(ids: Set<Uuid>) {
        if (ids.isEmpty() || _uiState.value.isDeleting) return
        _uiState.update { it.copy(pendingDeleteIds = ids) }
    }

    fun dismissDeleteRequest() {
        if (_uiState.value.isDeleting) return
        _uiState.update { it.copy(pendingDeleteIds = emptySet()) }
    }

    fun confirmDelete() {
        val state = _uiState.value
        if (state.isDeleting) return
        val ids = state.pendingDeleteIds
        if (ids.isEmpty()) return
        _uiState.update { it.copy(pendingDeleteIds = emptySet(), deletingIds = ids, notice = null) }
        viewModelScope.launch {
            val failed = mutableSetOf<Uuid>()
            for (id in ids) {
                val result = articleRepository.deleteArticle(id)
                if (result.isErr) {
                    failed += id
                    log.warn { "[article-list] delete article $id failed" }
                }
            }
            val deleted = ids - failed
            val notice =
                when {
                    failed.isEmpty() && deleted.size == 1 -> {
                        ArticleListNotice(strings.articleDeleted)
                    }

                    failed.isEmpty() -> {
                        ArticleListNotice(strings.articleDeletedCountFmt(deleted.size.toString()))
                    }

                    deleted.isNotEmpty() -> {
                        ArticleListNotice(strings.articleDeletePartialFailed, isError = true)
                    }

                    else -> {
                        ArticleListNotice(strings.articleDeleteFailed, isError = true)
                    }
                }
            _uiState.update { current ->
                val remaining = current.selectedArticleIds - deleted
                current.copy(
                    deletingIds = emptySet(),
                    selectedArticleIds = remaining,
                    selectionMode = current.selectionMode && remaining.isNotEmpty(),
                    notice = notice,
                )
            }
        }
    }

    fun consumeNotice() {
        _uiState.update { it.copy(notice = null) }
    }
}
