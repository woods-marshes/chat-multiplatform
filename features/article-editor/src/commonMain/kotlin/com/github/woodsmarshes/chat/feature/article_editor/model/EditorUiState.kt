package com.github.woodsmarshes.chat.feature.articleeditor.model

import androidx.compose.runtime.Immutable
import kotlin.uuid.Uuid

@Immutable
data class EditorUiState(
    val isLoading: Boolean = true,
    val isLoaded: Boolean = false,
    val canSave: Boolean = false,
    val saveRequestId: String? = null,
    val publishRequested: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
    val publishedArticleId: Uuid? = null,
    val isProposalRoom: Boolean = false,
    val isNew: Boolean = true,
    val collabUrl: String? = null,
    val roomId: String? = null,
    val token: String? = null,
    val userInfoName: String? = null,
    val userInfoColor: String? = null,
    val accountId: String? = null,
    val serverInstance: String? = null,
    val sessionGeneration: Long? = null,
)
