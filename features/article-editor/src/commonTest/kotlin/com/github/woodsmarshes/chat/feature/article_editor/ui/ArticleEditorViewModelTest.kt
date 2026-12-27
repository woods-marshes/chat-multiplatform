package com.github.woodsmarshes.chat.feature.articleeditor.ui

import androidx.paging.PagingData
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.data.repository.AuthRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.AuthSessionSnapshot
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.UserPreference
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.UserSetting
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.model.error.AuthError
import com.github.woodsmarshes.chat.core.model.error.UserError
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.network.api.rest.isRetryableArticleRead
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The editor body defaults to a valid-looking `{}`, so a save issued before the
 * document arrived — or after the load failed — would overwrite the stored
 * article with that placeholder. These tests pin the gate that prevents it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArticleEditorViewModelTest {
    private val articleId = Uuid.parse("00000000-0000-0000-0000-0000000000a1")
    private val authorId = Uuid.parse("00000000-0000-0000-0000-0000000000a2")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private val storedDocument: JsonElement =
        Json.parseToJsonElement("""{"type":"doc","content":[]}""")

    private val published = mutableListOf<Uuid>()

    private val noRecoveryIndex:
        Pair<suspend (AuthSessionSnapshot, Uuid) -> Uuid?, suspend (AuthSessionSnapshot, Uuid, Uuid) -> Unit> =
        Pair({ _, _ -> null }, { _, _, _ -> })

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun saveIsRefusedWhenTheArticleFailedToLoad() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val viewModel = editorViewModel(loadResult = Err(ArticleError.NotFound))
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoaded, "a failed load must not mark the editor ready")
            assertNotNull(viewModel.uiState.value.error, "the screen still reports the load failure")

            viewModel.saveArticle(ArticleStatus.DRAFT)
            advanceUntilIdle()

            assertEquals(
                emptyList(),
                published,
                "saving after a failed load would overwrite the stored article with the placeholder",
            )
        }

    @Test
    fun saveIsRefusedWhileTheDocumentHasNotArrivedYet() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            // The load neither succeeds nor fails: the document is simply not here yet.
            val viewModel = editorViewModel(loadResult = null)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoaded)

            viewModel.saveArticle(ArticleStatus.PUBLISHED)
            advanceUntilIdle()

            assertEquals(emptyList(), published, "nothing may be persisted before the document arrives")
        }

    @Test
    fun savingDraftDoesNotNavigateOrPublish() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val vm = editorViewModel(loadResult = Ok(storedArticle()))
            vm.onSaveReady(true)
            vm.saveArticle(ArticleStatus.DRAFT)
            vm.onSaveResult(assertNotNull(vm.uiState.value.saveRequestId), "")
            advanceUntilIdle()
            assertNull(vm.uiState.value.publishedArticleId)
            assertFalse(vm.uiState.value.isSaving)
            assertTrue(published.isEmpty())
        }

    @Test
    fun publishingWaitsForTheMatchingPersistenceReceipt() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val viewModel = editorViewModel(loadResult = Ok(storedArticle()))
            viewModel.onSaveReady(true)
            viewModel.saveArticle(ArticleStatus.PUBLISHED)
            val requestId = assertNotNull(viewModel.uiState.value.saveRequestId)
            val revision = Uuid.random()
            viewModel.onSaveResult(Uuid.random().toString(), revision.toString())
            assertTrue(published.isEmpty())
            viewModel.onSaveResult(requestId, revision.toString())
            advanceUntilIdle()
            assertEquals(listOf(revision), published)
            assertEquals(articleId, viewModel.uiState.value.publishedArticleId)
        }

    @Test
    fun rotatingTokenKeepsRoomButSwitchingAccountDropsPendingSave() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val snapshot = AuthSessionSnapshot(1, me(), "http://127.0.0.1:9051", "old-token")
            val sessions = MutableStateFlow(snapshot)
            val vm =
                ArticleEditorViewModel(
                    FakeArticleRepository(Ok(storedArticle())),
                    FakeUserRepository(me()),
                    FakeAuthRepository(sessions),
                    articleId,
                    recoveryIndex = noRecoveryIndex,
                )
            val room = assertNotNull(vm.uiState.value.roomId)
            sessions.value = snapshot.copy(jwtToken = "new-token")
            assertEquals(room, vm.uiState.value.roomId)
            assertEquals("new-token", vm.uiState.value.token)
            vm.onSaveReady(true)
            vm.saveArticle(ArticleStatus.PUBLISHED)
            val id = assertNotNull(vm.uiState.value.saveRequestId)
            sessions.value = snapshot.copy(generation = 2, user = me().copy(id = Uuid.random()))
            assertNull(vm.uiState.value.roomId)
            vm.onSaveResult(id, Uuid.random().toString())
            assertTrue(published.isEmpty())
        }

    @Test
    fun conflictRequiresAnotherPublishWithTheRefreshedBase() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val competing = Uuid.random()
            val requests = mutableListOf<PublishArticleRevisionRequest>()
            val repo =
                object : ArticleRepository by FakeArticleRepository(Ok(storedArticle())) {
                    override suspend fun getArticle(
                        getMyArticle: Boolean,
                        articleId: Uuid,
                    ): Flow<Result<Article?, ArticleError>> =
                        flowOf(Ok(storedArticle().copy(publishedRevisionId = competing.takeIf { requests.isNotEmpty() })))

                    override suspend fun publish(
                        id: Uuid,
                        request: PublishArticleRevisionRequest,
                    ): Result<Unit, ArticleError> {
                        requests += request
                        return if (requests.size == 1) Err(ArticleError.RevisionConflict) else Ok(Unit)
                    }
                }
            val vm =
                ArticleEditorViewModel(repo, FakeUserRepository(me()), FakeAuthRepository(), articleId, recoveryIndex = noRecoveryIndex)
            vm.onSaveReady(true)
            repeat(2) {
                vm.saveArticle(ArticleStatus.PUBLISHED)
                vm.onSaveResult(assertNotNull(vm.uiState.value.saveRequestId), Uuid.random().toString())
                advanceUntilIdle()
                assertEquals(it + 1, requests.size)
            }
            assertNull(requests.first().expectedPublishedRevisionId)
            assertEquals(competing, requests.last().expectedPublishedRevisionId)
            assertEquals(articleId, vm.uiState.value.publishedArticleId)
        }

    @Test
    fun temporaryHttpFailuresAllowRecoveryButMissingOrDeniedArticlesDoNot() {
        listOf(408, 429, 500, 502, 503, 504).forEach { assertTrue(isRetryableArticleRead(it)) }
        listOf(400, 401, 403, 404, 410).forEach { assertFalse(isRetryableArticleRead(it)) }
    }

    @Test
    fun offlineReopenUsesRotatedMainRoom() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val auth = FakeAuthRepository(flowOf(AuthSessionSnapshot(1, me(), "http://127.0.0.1:9051", "token")))
            val rooms = mutableMapOf<Uuid, Uuid>()

            fun editor(result: Result<Article?, ArticleError>) =
                ArticleEditorViewModel(
                    FakeArticleRepository(result),
                    FakeUserRepository(me()),
                    auth,
                    articleId,
                    recoveryIndex = Pair({ _, id -> rooms[id] }, { _, id, room -> rooms[id] = room }),
                )
            val vm = editor(Ok(storedArticle()))
            val next = Uuid.random()
            vm.onMainRoomChanged("draft:$next")
            val offline = editor(Err(ArticleError.Unknown("unavailable")))
            assertEquals("draft:$next", offline.uiState.value.roomId)
            assertNull(editor(Err(ArticleError.PermissionDenied)).uiState.value.roomId)
        }

    @Test
    fun offlineRecoveryCanSaveAfterSessionReadyAndClearsOfflineNotice() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val auth = FakeAuthRepository(flowOf(AuthSessionSnapshot(1, me(), "http://127.0.0.1:9051", "token")))
            val room = Uuid.random()
            val vm =
                ArticleEditorViewModel(
                    FakeArticleRepository(Err(ArticleError.Unknown("unavailable"))),
                    FakeUserRepository(me()),
                    auth,
                    articleId,
                    recoveryIndex = Pair({ _, _ -> room }, { _, _, _ -> }),
                )
            advanceUntilIdle()
            assertFalse(vm.uiState.value.isLoaded)
            assertNotNull(vm.uiState.value.error)
            assertFalse(vm.uiState.value.canSave)

            vm.onSaveReady(true)
            assertTrue(vm.uiState.value.canSave)
            assertNull(vm.uiState.value.error)

            vm.onSaveReady(false)
            assertFalse(vm.uiState.value.canSave)
        }

    @Test
    fun refreshCollabTokenUpdatesTokenAndForwardsRejectedToken() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val rejectedTokens = mutableListOf<String?>()
            val auth =
                FakeAuthRepository(
                    sessions = flowOf(AuthSessionSnapshot(1, me(), "http://127.0.0.1:9051", "token")),
                    refreshResult = { rejected ->
                        rejectedTokens += rejected
                        "refreshed-token"
                    },
                )
            val vm =
                ArticleEditorViewModel(
                    FakeArticleRepository(Ok(storedArticle())),
                    FakeUserRepository(me()),
                    auth,
                    articleId,
                    recoveryIndex = noRecoveryIndex,
                )
            advanceUntilIdle()
            assertEquals("token", vm.uiState.value.token)

            assertEquals("refreshed-token", vm.refreshCollabToken(rejectedAccessToken = "token"))
            assertEquals(listOf<String?>("token"), rejectedTokens)
            assertEquals("refreshed-token", vm.uiState.value.token)
        }

    @Test
    fun savingNewDraftDropsStalePendingPublicationRetry() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val publishRequests = mutableListOf<PublishArticleRevisionRequest>()
            val repo =
                object : ArticleRepository by FakeArticleRepository(Ok(storedArticle())) {
                    override suspend fun publish(
                        id: Uuid,
                        request: PublishArticleRevisionRequest,
                    ): Result<Unit, ArticleError> {
                        publishRequests += request
                        return Err(ArticleError.Unknown("offline"))
                    }
                }
            val vm =
                ArticleEditorViewModel(repo, FakeUserRepository(me()), FakeAuthRepository(), articleId, recoveryIndex = noRecoveryIndex)
            vm.onSaveReady(true)
            vm.saveArticle(ArticleStatus.PUBLISHED)
            vm.onSaveResult(assertNotNull(vm.uiState.value.saveRequestId), Uuid.random().toString())
            advanceUntilIdle()
            assertEquals(1, publishRequests.size)

            vm.saveArticle(ArticleStatus.DRAFT)
            vm.onSaveResult(assertNotNull(vm.uiState.value.saveRequestId), Uuid.random().toString())
            advanceUntilIdle()

            vm.saveArticle(ArticleStatus.PUBLISHED)
            assertNotNull(vm.uiState.value.saveRequestId, "a new publish must save a fresh revision")
            assertEquals(1, publishRequests.size, "the stale revision request must not be retried")
        }

    @Test
    fun invitedDraftRoomOpensAsEditableProposalRoom() =
        runTest {
            Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
            val room = "draft:${Uuid.random()}"
            val vm =
                ArticleEditorViewModel(
                    FakeArticleRepository(Ok(storedArticle())),
                    FakeUserRepository(me()),
                    FakeAuthRepository(),
                    articleId = null,
                    invitedRoom = room,
                    recoveryIndex = noRecoveryIndex,
                )
            advanceUntilIdle()
            val state = vm.uiState.value
            assertTrue(state.isLoaded)
            assertTrue(state.isProposalRoom)
            assertEquals(room, state.roomId)
        }

    /** [loadResult] null models a load that emits nothing at all. */
    private fun editorViewModel(loadResult: Result<Article?, ArticleError>?) =
        ArticleEditorViewModel(
            articleRepository = FakeArticleRepository(loadResult),
            userRepository = FakeUserRepository(me()),
            authRepository = FakeAuthRepository(),
            articleId = articleId,
            recoveryIndex = noRecoveryIndex,
        )

    private fun storedArticle() =
        Article(
            id = articleId,
            title = "Stored title",
            content = storedDocument,
            author =
                SimpleUser(
                    id = authorId,
                    username = "author",
                    displayName = "Author",
                    avatarUrl = null,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                    role = UserRole.MEMBER,
                ),
            status = ArticleStatus.DRAFT,
            excerpt = null,
            createdAt = now,
            updatedAt = now,
            publishedAt = null,
        )

    /** The signed-in user is also the author, so the editor is not in collaborative mode. */
    private fun me() =
        User(
            id = authorId,
            username = "author",
            email = null,
            displayName = "Author",
            avatarUrl = null,
            bio = null,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )

    private inner class FakeArticleRepository(
        private val loadResult: Result<Article?, ArticleError>?,
    ) : ArticleRepository {
        override suspend fun getArticle(
            getMyArticle: Boolean,
            articleId: Uuid,
        ): Flow<Result<Article?, ArticleError>> = loadResult?.let { flowOf(it) } ?: emptyFlow()

        override fun getArticles(
            getMyArticle: Boolean,
            limit: Int,
            authorId: Uuid?,
        ): Flow<PagingData<ArticleListUiModel>> = emptyFlow()

        override suspend fun publish(
            id: Uuid,
            request: PublishArticleRevisionRequest,
        ): Result<Unit, ArticleError> {
            published += request.revisionId
            return Ok(Unit)
        }

        override suspend fun refreshAuthorArticle(id: Uuid): Result<Unit, ArticleError> = Ok(Unit)

        override suspend fun createBlankArticle(): Result<Article, ArticleError> = Ok(storedArticle())

        override suspend fun deleteArticle(id: Uuid): Result<Unit, ArticleError> = Ok(Unit)
    }

    private class FakeUserRepository(
        private val user: User,
    ) : UserRepository {
        override fun getMeFlow(): Flow<User?> = flowOf(user)

        override suspend fun syncMe(): Result<User, UserError> = error("not used")

        override suspend fun updateMyProfile(
            displayName: String?,
            avatarUrl: String?,
            bio: String?,
        ): Result<User, UserError> = error("not used")

        override fun getGlobalSettingsFlow(): Flow<UserSetting?> = emptyFlow()

        override suspend fun syncGlobalSettings(): Result<UserSetting, UserError> = error("not used")

        override suspend fun updateGlobalSettings(
            privacy: com.github.woodsmarshes.chat.core.model.PrivacySetting?,
            preferences: UserPreference?,
        ): Result<Unit, UserError> = error("not used")

        override suspend fun fetchUserDetail(userId: Uuid): Result<User, UserError> = error("not used")

        override fun getUserFlow(userId: Uuid): Flow<User?> = emptyFlow()

        override suspend fun searchUsers(keyword: String): Result<List<User>, UserError> = error("not used")
    }

    private class FakeAuthRepository(
        private val sessions: Flow<AuthSessionSnapshot> =
            flowOf(AuthSessionSnapshot(serverBaseUrl = "http://127.0.0.1:9051", jwtToken = "test-token")),
        private val refreshResult: suspend (String?) -> String? = { null },
    ) : AuthRepository {
        override fun observeAuthSession() = sessions

        override val jwtToken: Flow<String?> = flowOf("test-token")

        override fun observeIsLoggedIn(): Flow<Boolean> = flowOf(true)

        override suspend fun refreshedAccessToken(rejectedAccessToken: String?): String? = refreshResult(rejectedAccessToken)

        override suspend fun login(
            email: String,
            password: String,
            endpoint: NetworkConfig,
        ): Result<User, AuthError> = error("not used")

        override suspend fun register(
            username: String,
            email: String,
            password: String,
            endpoint: NetworkConfig,
        ): Result<User, AuthError> = error("not used")

        override suspend fun logout() = Unit

        override suspend fun tryAutoLogin(): Result<User, AuthError> = error("not used")
    }
}
