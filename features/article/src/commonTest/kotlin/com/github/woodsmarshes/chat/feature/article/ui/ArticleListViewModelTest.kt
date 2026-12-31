package com.github.woodsmarshes.chat.feature.article.ui

import androidx.paging.PagingData
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.PrivacySetting
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.UserPreference
import com.github.woodsmarshes.chat.core.model.UserSetting
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.model.error.UserError
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleListViewModelTest {
    private val firstId = Uuid.parse("00000000-0000-0000-0000-0000000000b1")
    private val secondId = Uuid.parse("00000000-0000-0000-0000-0000000000b2")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun selectionTogglesOnMyTabAndClearsWhenEmpty() {
        val viewModel = ArticleListViewModel(FakeArticleRepository(), FakeUserRepository())

        viewModel.selectTab(1)
        viewModel.enterSelection(firstId)
        assertTrue(viewModel.uiState.value.selectionMode)
        assertEquals(setOf(firstId), viewModel.uiState.value.selectedArticleIds)

        viewModel.selectTab(0)
        assertEquals(1, viewModel.uiState.value.selectedTabIndex)

        viewModel.toggleSelection(secondId)
        assertEquals(setOf(firstId, secondId), viewModel.uiState.value.selectedArticleIds)

        viewModel.toggleSelection(firstId)
        assertEquals(setOf(secondId), viewModel.uiState.value.selectedArticleIds)
        assertTrue(viewModel.uiState.value.selectionMode)

        viewModel.toggleSelection(secondId)
        assertFalse(viewModel.uiState.value.selectionMode)
        assertTrue(
            viewModel.uiState.value.selectedArticleIds
                .isEmpty(),
        )

        viewModel.enterSelection(firstId)
        viewModel.clearSelection()
        assertFalse(viewModel.uiState.value.selectionMode)
        assertTrue(
            viewModel.uiState.value.selectedArticleIds
                .isEmpty(),
        )
    }

    @Test
    fun deletingSelectedArticlesKeepsFailedItemsSelected() =
        runTest {
            val deleted = mutableListOf<Uuid>()
            val repository =
                FakeArticleRepository { id ->
                    deleted += id
                    if (id == secondId) Err(ArticleError.Unknown("offline")) else Ok(Unit)
                }
            val viewModel = ArticleListViewModel(repository, FakeUserRepository())
            viewModel.selectTab(1)
            viewModel.enterSelection(firstId)
            viewModel.toggleSelection(secondId)
            viewModel.requestDelete(setOf(firstId, secondId))

            viewModel.confirmDelete()

            val state = viewModel.uiState.value
            assertEquals(listOf(firstId, secondId), deleted)
            assertTrue(state.selectionMode)
            assertEquals(setOf(secondId), state.selectedArticleIds)
            assertFalse(state.isDeleting)
            assertEquals(getLocaleStrings().articleDeletePartialFailed, assertNotNull(state.notice).message)
            assertTrue(assertNotNull(state.notice).isError)

            // Retry succeeds and exits selection mode with a count snackbar.
            val retryRepository = FakeArticleRepository()
            val retrying = ArticleListViewModel(retryRepository, FakeUserRepository())
            retrying.selectTab(1)
            retrying.enterSelection(firstId)
            retrying.toggleSelection(secondId)
            retrying.requestDelete(setOf(firstId, secondId))
            retrying.confirmDelete()
            val finished = retrying.uiState.value
            assertFalse(finished.selectionMode)
            assertTrue(finished.selectedArticleIds.isEmpty())
            assertEquals(getLocaleStrings().articleDeletedCountFmt("2"), finished.notice?.message)
        }

    @Test
    fun singleDeleteShowsMoveToTrashNoticeWithRetentionWindow() =
        runTest {
            val viewModel = ArticleListViewModel(FakeArticleRepository(), FakeUserRepository())
            viewModel.selectTab(1)
            viewModel.requestDelete(setOf(firstId))

            viewModel.confirmDelete()

            val state = viewModel.uiState.value
            val notice = assertNotNull(state.notice)
            assertFalse(notice.isError)
            assertEquals("已移入回收站，30 天后自动删除", notice.message)
            assertEquals(getLocaleStrings().articleDeleted, notice.message)
            assertFalse(state.selectionMode)
            assertTrue(state.selectedArticleIds.isEmpty())
        }

    @Test
    fun deleteCopyExplainsTrashRetentionAndImmediateEffects() {
        val strings = getLocaleStrings()
        assertEquals("移入回收站", strings.articleDelete)
        assertEquals("移入回收站", strings.articleDeleteAction)
        val confirm = strings.articleDeleteConfirmMsg
        assertTrue("30 天" in confirm)
        assertTrue("自动永久删除" in confirm)
        assertTrue("公开链接立即失效" in confirm)
        assertTrue("协作提案暂时不可访问" in confirm)
        assertEquals("移入回收站失败，请稍后重试", strings.articleDeleteFailed)
        assertEquals("部分文章移入回收站失败，请重试", strings.articleDeletePartialFailed)
        assertEquals("已将 %s 篇移入回收站，30 天后自动删除".replace("%s", "2"), strings.articleDeletedCountFmt("2"))
        assertTrue("移入回收站" in strings.articleDeleting)
    }

    @Test
    fun singleDeleteFailureShowsErrorAndConsumesNotice() =
        runTest {
            val repository = FakeArticleRepository { Err(ArticleError.Unknown("offline")) }
            val viewModel = ArticleListViewModel(repository, FakeUserRepository())
            viewModel.selectTab(1)
            viewModel.requestDelete(setOf(firstId))

            viewModel.confirmDelete()

            val state = viewModel.uiState.value
            assertFalse(state.selectionMode)
            assertEquals("移入回收站失败，请稍后重试", state.notice?.message)
            assertTrue(state.notice?.isError == true)

            viewModel.consumeNotice()
            assertEquals(null, viewModel.uiState.value.notice)
        }

    @Test
    fun refreshArticlesRecreatesPagersForRestoredContent() =
        runTest {
            val repository = FakeArticleRepository()
            val viewModel = ArticleListViewModel(repository, FakeUserRepository())

            assertNotNull(viewModel.allArticles.first())
            assertEquals(1, repository.articleStreamRequests)

            viewModel.refreshArticles()
            assertNotNull(viewModel.allArticles.first())
            assertEquals(2, repository.articleStreamRequests)
        }

    private class FakeArticleRepository(
        private val deleteHandler: suspend (Uuid) -> Result<Unit, ArticleError> = { Ok(Unit) },
    ) : ArticleRepository {
        var articleStreamRequests = 0
            private set

        override suspend fun getArticle(
            getMyArticle: Boolean,
            articleId: Uuid,
        ): Flow<Result<Article?, ArticleError>> = emptyFlow()

        override fun getArticles(
            getMyArticle: Boolean,
            limit: Int,
            authorId: Uuid?,
        ): Flow<PagingData<ArticleListUiModel>> {
            articleStreamRequests++
            return flowOf(PagingData.empty())
        }

        override suspend fun publish(
            id: Uuid,
            request: PublishArticleRevisionRequest,
        ): Result<Unit, ArticleError> = error("Not used")

        override suspend fun refreshAuthorArticle(id: Uuid): Result<Unit, ArticleError> = error("Not used")

        override suspend fun createBlankArticle(): Result<Article, ArticleError> = error("Not used")

        override suspend fun deleteArticle(id: Uuid): Result<Unit, ArticleError> = deleteHandler(id)

        override suspend fun listTrash(
            beforeDeletedAt: String?,
            beforeId: Uuid?,
            limit: Int,
        ): Result<ArticleTrashPage, ArticleError> = error("Not used")

        override suspend fun restoreArticle(id: Uuid): Result<Article, ArticleError> = error("Not used")

        override suspend fun permanentlyDeleteArticle(id: Uuid): Result<Unit, ArticleError> = error("Not used")

        override suspend fun emptyTrash(): Result<ArticleTrashPurgeResult, ArticleError> = error("Not used")
    }

    private class FakeUserRepository : UserRepository {
        override fun getMeFlow(): Flow<User?> = flowOf(null)

        override suspend fun syncMe(): Result<User, UserError> = error("Not used")

        override suspend fun updateMyProfile(
            displayName: String?,
            avatarUrl: String?,
            bio: String?,
        ): Result<User, UserError> = error("Not used")

        override fun getGlobalSettingsFlow(): Flow<UserSetting?> = emptyFlow()

        override suspend fun syncGlobalSettings(): Result<UserSetting, UserError> = error("Not used")

        override suspend fun updateGlobalSettings(
            privacy: PrivacySetting?,
            preferences: UserPreference?,
        ): Result<Unit, UserError> = error("Not used")

        override suspend fun fetchUserDetail(userId: Uuid): Result<User, UserError> = error("Not used")

        override fun getUserFlow(userId: Uuid): Flow<User?> = emptyFlow()

        override suspend fun searchUsers(keyword: String): Result<List<User>, UserError> = error("Not used")
    }
}
