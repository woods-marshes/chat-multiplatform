package com.github.woodsmarshes.chat.feature.search.model

import com.github.woodsmarshes.chat.core.model.presentation.ContactUiModel
import com.github.woodsmarshes.chat.core.model.presentation.ConversationUiModel

/** Minimum trimmed query length shared by the global search bar and ViewModel. */
const val SEARCH_MIN_QUERY_LENGTH: Int = 2

/** A rendered row of the search result list, keyed by search type. */
sealed interface SearchResultUiModel {
    data class Contact(
        val contact: ContactUiModel,
    ) : SearchResultUiModel

    data class Conversation(
        val conversation: ConversationUiModel,
    ) : SearchResultUiModel
}

data class SearchUiState(
    val query: String = "",
    val results: List<SearchResultUiModel> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)
