package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.michaelbull.result.onErr
import com.github.michaelbull.result.onOk
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.data.repository.AuthRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.parseServerAddress
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import com.github.woodsmarshes.chat.feature.articleeditor.model.EditorUiState
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

class ArticleEditorViewModel(
    private val articleRepository: ArticleRepository,
    private val userRepository: UserRepository,
    private val authRepository: AuthRepository,
    private val articleId: Uuid? = null,
    private val invitedRoom: String? = null,
) : ViewModel() {
    private val log = KotlinLogging.logger {}

    // User-facing strings for ViewModel-produced messages (no CompositionLocal here).
    private val strings = getLocaleStrings()

    private val _uiState = MutableStateFlow(EditorUiState(isNew = articleId == null))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var activeArticleId: Uuid? = articleId
    private var publishedRevisionId: Uuid? = null
    private var pendingPublication: PublishArticleRevisionRequest? = null

    init {
        if (invitedRoom != null) {
            openReview(invitedRoom)
        } else if (articleId != null) {
            loadArticle(articleId)
        } else {
            createBlankArticle()
        }
    }

    /** Re-run the initial load after a failure so the screen can offer a retry. */
    fun reload() {
        _uiState.update { it.copy(error = null, isLoading = true) }
        if (invitedRoom != null) {
            openReview(invitedRoom)
            return
        }
        val id = articleId ?: activeArticleId
        if (id != null) loadArticle(id) else createBlankArticle()
    }

    private fun openReview(room: String) {
        viewModelScope.launch {
            val (url, token) = collaborationCredentials()
            if (url == null || token == null) {
                loadFailed()
                return@launch
            }
            _uiState.update {
                it.copy(isLoading = false, isLoaded = true, isNew = false, collabUrl = url, roomId = room, token = token)
            }
        }
    }

    private fun loadArticle(id: Uuid) {
        viewModelScope.launch {
            articleRepository.getArticle(getMyArticle = true, articleId = id).collect { result ->
                result
                    .onOk { article ->
                        if (article != null) openEditor(article) else loadFailed()
                    }.onErr { loadFailed() }
            }
        }
    }

    private fun createBlankArticle() {
        viewModelScope.launch {
            articleRepository.createBlankArticle().onOk { openEditor(it) }.onErr { loadFailed() }
        }
    }

    private suspend fun openEditor(article: Article) {
        activeArticleId = article.id
        publishedRevisionId = article.publishedRevisionId
        val user = userRepository.getMeFlow().first()
        val (url, token) = collaborationCredentials()
        if (article.author.id != user?.id || url == null || token == null) {
            loadFailed()
            return
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                isLoaded = true,
                collabUrl = url,
                roomId = "draft:${article.draftRoomId ?: article.id}",
                token = token,
                userInfoName = user.displayName ?: user.username,
                userInfoColor = getHashColor(user.id.toString()),
            )
        }
    }

    private fun loadFailed() {
        _uiState.update { it.copy(isLoading = false, error = strings.articleLoadFailed) }
    }

    fun onSaveReady(ready: Boolean) {
        _uiState.update { it.copy(canSave = ready && it.isLoaded) }
    }

    fun saveArticle(status: ArticleStatus) {
        val state = _uiState.value
        if (!state.canSave || state.isSaving) return
        val publish = status == ArticleStatus.PUBLISHED
        val retry = pendingPublication.takeIf { publish }
        if (retry != null) {
            _uiState.update { it.copy(isSaving = true, error = null) }
            finishPublication(retry)
            return
        }
        val id = Uuid.random().toString()
        _uiState.update {
            it.copy(saveRequestId = id, publishRequested = publish, isSaving = true, error = null)
        }
        viewModelScope.launch {
            delay(12_000)
            if (_uiState.value.saveRequestId == id) onSaveResult(id, null)
        }
    }

    fun onSaveResult(
        requestId: String,
        revision: String?,
    ) {
        val state = _uiState.value
        if (state.saveRequestId != requestId) return
        _uiState.update { it.copy(saveRequestId = null) }
        if (revision == null) {
            saveFailed()
        } else if (state.publishRequested) {
            val id = Uuid.parseOrNull(revision)
            if (id == null) {
                saveFailed()
                return
            }
            val request = PublishArticleRevisionRequest(id, Uuid.parse(requestId), publishedRevisionId)
            pendingPublication = request
            finishPublication(request)
        } else {
            viewModelScope.launch {
                activeArticleId?.let { articleRepository.refreshAuthorArticle(it) }
                _uiState.update { it.copy(isSaving = false, isSaved = true, isNew = false) }
            }
        }
    }

    private fun finishPublication(request: PublishArticleRevisionRequest) {
        val id = checkNotNull(activeArticleId)
        viewModelScope.launch {
            articleRepository
                .publish(id, request)
                .onOk {
                    pendingPublication = null
                    publishedRevisionId = request.revisionId
                    articleRepository.refreshAuthorArticle(id)
                    _uiState.update { it.copy(isSaving = false, isSaved = true, isNew = false) }
                }.onErr {
                    log.warn { "[editor] publish article $id failed: $it" }
                    saveFailed()
                }
        }
    }

    private fun saveFailed() {
        _uiState.update { it.copy(isSaving = false, error = strings.articleSaveFailed) }
    }

    private suspend fun collaborationCredentials(): Pair<String?, String?> {
        val session = authRepository.observeAuthSession()?.first() ?: return null to null
        val endpoint = session.serverBaseUrl?.let { parseServerAddress(it).getOrNull() } ?: return null to null
        val token = session.jwtToken ?: return null to null
        return resolveCollabUrl(endpoint) to token
    }

    private fun resolveCollabUrl(networkConfig: NetworkConfig): String {
        val host = networkConfig.hostForUrl
        val isLocal = networkConfig.host == "localhost" || networkConfig.host == "127.0.0.1"
        val wsProtocol = if (networkConfig.useTls) "wss" else "ws"

        return if (isLocal) {
            "ws://127.0.0.1:1234"
        } else {
            val portStr = if (networkConfig.port == if (networkConfig.useTls) 443 else 80) "" else ":${networkConfig.port}"
            "$wsProtocol://$host$portStr/collab"
        }
    }

    private fun getHashColor(seed: String): String {
        val colors =
            listOf(
                "#f87171",
                "#fb923c",
                "#fbbf24",
                "#34d399",
                "#60a5fa",
                "#818cf8",
                "#a78bfa",
                "#f472b6",
            )
        val hash = seed.hashCode()
        val index = kotlin.math.abs(hash) % colors.size
        return colors[index]
    }
}
