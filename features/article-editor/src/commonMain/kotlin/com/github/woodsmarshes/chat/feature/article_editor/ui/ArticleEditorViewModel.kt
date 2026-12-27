package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.compose.runtime.Stable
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
import com.github.woodsmarshes.chat.core.model.AuthSessionSnapshot
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.parseServerAddress
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import com.github.woodsmarshes.chat.feature.articleeditor.model.EditorUiState
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

@Stable
class ArticleEditorViewModel(
    private val articleRepository: ArticleRepository,
    private val userRepository: UserRepository,
    private val authRepository: AuthRepository,
    private val articleId: Uuid? = null,
    private val invitedRoom: String? = null,
    private val recoveryIndex: Pair<suspend (AuthSessionSnapshot, Uuid) -> Uuid?, suspend (AuthSessionSnapshot, Uuid, Uuid) -> Unit>,
) : ViewModel() {
    private val log = KotlinLogging.logger {}

    // User-facing strings for ViewModel-produced messages (no CompositionLocal here).
    private val strings = getLocaleStrings()

    private val _uiState = MutableStateFlow(EditorUiState(isNew = articleId == null))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val nativeEditorSessions =
        NativeEditorSessionHolder(
            tokenProvider = { _uiState.value.token },
            freshTokenProvider = { rejected -> refreshCollabToken(rejected) },
            onSaveReady = ::onSaveReady,
            onSaveResult = ::onSaveResult,
        )
    internal val nativeEditorSessionProvider: NativeEditorSessionProvider
        get() = nativeEditorSessions

    private var activeArticleId: Uuid? = articleId
    private var publishedRevisionId: Uuid? = null
    private var needsPublicationRefresh = false
    private var loadJob: Job? = null
    private var publicationJob: Job? = null
    private var pendingPublication: PublishArticleRevisionRequest? = null

    init {
        authRepository.observeAuthSession()?.let { updates ->
            viewModelScope.launch {
                updates.collect { session ->
                    val previous = _uiState.value
                    val changed = !session.isLoggedIn || previous.sessionGeneration != session.generation
                    if (previous.sessionGeneration != null && changed) {
                        loadJob?.cancel()
                        publicationJob?.cancel()
                        pendingPublication = null
                        nativeEditorSessions.closeActive()
                    }
                    _uiState.update { state ->
                        when {
                            state.sessionGeneration == null -> {
                                state
                            }

                            !session.isLoggedIn || state.sessionGeneration != session.generation -> {
                                EditorUiState(isLoading = false, error = strings.articleLoadFailed)
                            }

                            else -> {
                                state.copy(token = session.jwtToken)
                            }
                        }
                    }
                }
            }
        }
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
            val session = authRepository.observeAuthSession()?.first()
            val (url, token) = collaborationCredentials(session)
            if (url == null || token == null) {
                loadFailed()
                return@launch
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoaded = true,
                    isNew = false,
                    isProposalRoom = true,
                    collabUrl = url,
                    roomId = room,
                    token = token,
                    accountId = session?.user?.id?.toString(),
                    serverInstance = session?.serverBaseUrl,
                    sessionGeneration = session?.generation,
                )
            }
        }
    }

    private fun loadArticle(id: Uuid) {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                val started = TimeSource.Monotonic.markNow()
                articleRepository.getArticle(getMyArticle = true, articleId = id).collect { result ->
                    log.debug { "article-editor rest_ms=${started.elapsedNow().inWholeMilliseconds}" }
                    result
                        .onOk { article ->
                            if (article != null) openEditor(article) else loadFailed()
                        }.onErr { error ->
                            if (error is ArticleError.Unknown) openRecovery(id) else loadFailed()
                        }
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
        val session = authRepository.observeAuthSession()?.first()
        val user = session?.user ?: userRepository.getMeFlow().first()
        val (url, token) = collaborationCredentials(session)
        if (article.author.id != user?.id || url == null || token == null) {
            loadFailed()
            return
        }
        if (session != null && session.user?.id == user.id) {
            try {
                recoveryIndex.second(session, article.id, article.draftRoomId ?: article.id)
            } catch (
                error: CancellationException,
            ) {
                throw error
            } catch (_: Exception) {
                // Optional offline index.
            }
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                isLoaded = true,
                collabUrl = url,
                roomId = "draft:${article.draftRoomId ?: article.id}",
                token = token,
                accountId = user.id.toString(),
                serverInstance = session?.serverBaseUrl,
                sessionGeneration = session?.generation,
                userInfoName = user.displayName ?: user.username,
                userInfoColor = getHashColor(user.id.toString()),
            )
        }
    }

    private suspend fun openRecovery(id: Uuid) {
        val session = authRepository.observeAuthSession()?.first()
        val (url, token) = collaborationCredentials(session)
        if (session == null || url == null || token == null) {
            loadFailed()
            return
        }
        val room =
            try {
                recoveryIndex.first(session, id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        if (room == null) {
            loadFailed()
            return
        }
        _uiState.update {
            it.copy(
                isLoading = false,
                isLoaded = false,
                collabUrl = url,
                roomId = "draft:$room",
                token = token,
                accountId = session.user?.id?.toString(),
                serverInstance = session.serverBaseUrl,
                sessionGeneration = session.generation,
                error = strings.articleOfflineRecovery,
            )
        }
    }

    private fun loadFailed() {
        _uiState.update { it.copy(isLoading = false, error = strings.articleLoadFailed) }
    }

    fun onMainRoomChanged(room: String) {
        val state = _uiState.value
        val id = activeArticleId ?: return
        if (invitedRoom != null || !room.startsWith("draft:")) return
        val next = Uuid.parseOrNull(room.removePrefix("draft:")) ?: return
        _uiState.update { it.copy(isProposalRoom = false) }
        viewModelScope.launch {
            val session = authRepository.observeAuthSession()?.first() ?: return@launch
            if (session.generation != state.sessionGeneration || session.user?.id?.toString() != state.accountId ||
                session.serverBaseUrl != state.serverInstance
            ) {
                return@launch
            }
            try {
                recoveryIndex.second(session, id, next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn(e) { "Unable to update the recovery room" }
            }
        }
    }

    fun onSaveReady(ready: Boolean) {
        _uiState.update {
            // Recovery rooms start offline with isLoaded=false; once the collaboration session
            // reports ready the recovered draft may be saved like any loaded article.
            val offlineNotice = it.error == strings.articleOfflineRecovery
            it.copy(
                canSave = ready,
                error = if (ready && offlineNotice) null else it.error,
            )
        }
    }

    fun onProposalRoomOpened() {
        _uiState.update { it.copy(isProposalRoom = true) }
    }

    /**
     * Supplies a fresh collaboration JWT to the active editor session. Near-expiry tokens refresh
     * proactively; a rejected token rotates once after the server rejects it. Returns null when
     * the session is gone or superseded while the refresh was in flight.
     */
    suspend fun refreshCollabToken(rejectedAccessToken: String?): String? {
        val before = _uiState.value
        val accountId = before.accountId ?: return null
        val token = authRepository.refreshedAccessToken(rejectedAccessToken) ?: return null
        val current = _uiState.value
        if (current.accountId != accountId || current.sessionGeneration != before.sessionGeneration) {
            return null
        }
        if (current.token != token) {
            _uiState.update { it.copy(token = token) }
        }
        return token
    }

    fun saveArticle(status: ArticleStatus) {
        val state = _uiState.value
        if (!state.canSave || state.isSaving) return
        val publish = status == ArticleStatus.PUBLISHED
        if (publish && needsPublicationRefresh) {
            _uiState.update { it.copy(isSaving = true) }
            publicationJob = viewModelScope.launch { refreshConflictingPublication(checkNotNull(activeArticleId)) }
            return
        }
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
            delay(SAVE_CONFIRM_TIMEOUT_MS)
            if (_uiState.value.saveRequestId == id) saveUnconfirmed()
        }
    }

    /**
     * The bridge has not answered in time. This is not a failure: the request id stays armed so a
     * late receipt still resolves the save instead of being dropped as a mismatch.
     */
    private fun saveUnconfirmed() {
        _uiState.update { it.copy(isSaving = false, error = strings.articleSaveUnconfirmed) }
    }

    fun onSaveResult(
        requestId: String,
        revision: String?,
    ) {
        val state = _uiState.value
        if (state.saveRequestId != requestId) return
        _uiState.update { it.copy(saveRequestId = null, error = null) }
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
            pendingPublication = null
            viewModelScope.launch {
                activeArticleId?.let { articleRepository.refreshAuthorArticle(it) }
                _uiState.update { it.copy(isSaving = false, isNew = false) }
            }
        }
    }

    private fun finishPublication(request: PublishArticleRevisionRequest) {
        val id = checkNotNull(activeArticleId)
        publicationJob =
            viewModelScope.launch {
                articleRepository
                    .publish(id, request)
                    .onOk {
                        pendingPublication = null
                        publishedRevisionId = request.revisionId
                        articleRepository.refreshAuthorArticle(id)
                        _uiState.update { it.copy(isSaving = false, publishedArticleId = id, isNew = false) }
                    }.onErr {
                        log.warn { "[editor] publish article $id failed: $it" }
                        if (it == ArticleError.RevisionConflict) {
                            pendingPublication = null
                            needsPublicationRefresh = true
                            refreshConflictingPublication(id)
                        } else {
                            saveFailed()
                        }
                    }
            }
    }

    private suspend fun refreshConflictingPublication(id: Uuid) {
        articleRepository.getArticle(true, id).first().onOk { latest ->
            if (latest != null) {
                publishedRevisionId = latest.publishedRevisionId
                needsPublicationRefresh = false
            }
        }
        _uiState.update { it.copy(isSaving = false, error = strings.articlePublishConflict) }
    }

    private fun saveFailed() {
        _uiState.update { it.copy(isSaving = false, error = strings.articleSaveFailed) }
    }

    private fun collaborationCredentials(session: AuthSessionSnapshot?): Pair<String?, String?> {
        if (session == null) return null to null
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
        val index = kotlin.math.abs(hash.toLong()) % colors.size.toLong()
        return colors[index.toInt()]
    }

    override fun onCleared() {
        nativeEditorSessions.close()
        super.onCleared()
    }

    private companion object {
        /** How long to wait for the bridge receipt before showing "not confirmed yet". */
        const val SAVE_CONFIRM_TIMEOUT_MS = 12_000L
    }
}
