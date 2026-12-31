package com.github.woodsmarshes.chat.feature.article.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.data.repository.UserRepository
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.PrivacySetting
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.core.model.ThemeBrand
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.UserPreference
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.UserSetting
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.model.error.UserError
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.theme.LocalThemeConfig
import com.github.woodsmarshes.chat.core.ui.theme.ThemeConfig
import com.github.woodsmarshes.chat.lyricist.ZhStrings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val uiFirstId = Uuid.parse("00000000-0000-0000-0000-0000000000f1")
private val uiSecondId = Uuid.parse("00000000-0000-0000-0000-0000000000f2")
private val uiThirdId = Uuid.parse("00000000-0000-0000-0000-0000000000f3")
private val uiAuthorId = Uuid.parse("00000000-0000-0000-0000-0000000000f8")
private val uiNow = Instant.fromEpochSeconds(1_790_000_000)

private fun uiTrashItem(
    id: Uuid,
    title: String,
    remainingDays: Int = 10,
    status: ArticleStatus = ArticleStatus.DRAFT,
    excerpt: String? = null,
) = ArticleTrashItem(
    id = id,
    title = title,
    excerpt = excerpt,
    coverImage = null,
    status = status,
    deletedAt = uiNow,
    expiresAt = uiNow + remainingDays.days,
    remainingDays = remainingDays,
)

private fun uiRestoredArticle(id: Uuid) =
    Article(
        id = id,
        title = "Restored",
        content = JsonObject(emptyMap()),
        author =
            SimpleUser(
                id = uiAuthorId,
                username = "author",
                displayName = null,
                avatarUrl = null,
                createdAt = uiNow,
                updatedAt = uiNow,
                deletedAt = null,
                role = UserRole.MEMBER,
            ),
        status = ArticleStatus.DRAFT,
        createdAt = uiNow,
        updatedAt = uiNow,
    )

private class FakeScreenTrashRepository(
    private val listHandler: suspend (String?, Uuid?, Int) -> Result<ArticleTrashPage, ArticleError> =
        { _, _, _ -> Ok(ArticleTrashPage(emptyList())) },
    private val restoreHandler: suspend (Uuid) -> Result<Article, ArticleError> = { Ok(uiRestoredArticle(it)) },
    private val deleteHandler: suspend (Uuid) -> Result<Unit, ArticleError> = { Ok(Unit) },
    private val emptyHandler: suspend () -> Result<ArticleTrashPurgeResult, ArticleError> =
        { Ok(ArticleTrashPurgeResult(0)) },
) : ArticleRepository {
    val restoreCalls = mutableListOf<Uuid>()
    val deleteCalls = mutableListOf<Uuid>()
    var emptyCalls = 0
    var articleStreamRequests = 0
        private set

    override suspend fun listTrash(
        beforeDeletedAt: String?,
        beforeId: Uuid?,
        limit: Int,
    ): Result<ArticleTrashPage, ArticleError> = listHandler(beforeDeletedAt, beforeId, limit)

    override suspend fun restoreArticle(id: Uuid): Result<Article, ArticleError> {
        restoreCalls += id
        return restoreHandler(id)
    }

    override suspend fun permanentlyDeleteArticle(id: Uuid): Result<Unit, ArticleError> {
        deleteCalls += id
        return deleteHandler(id)
    }

    override suspend fun emptyTrash(): Result<ArticleTrashPurgeResult, ArticleError> {
        emptyCalls++
        return emptyHandler()
    }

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

    override suspend fun deleteArticle(id: Uuid): Result<Unit, ArticleError> = error("Not used")
}

private class FakeListUserRepository : UserRepository {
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

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ArticleTrashScreenUiTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun moreMenuOpensTrashFromArticleList() =
        runComposeUiTest {
            val viewModel = ArticleListViewModel(FakeScreenTrashRepository(), FakeListUserRepository())
            var trashClicks = 0
            setContent {
                MaterialTheme {
                    ArticleListScreen(
                        onArticleClick = { _, _, _ -> },
                        onCreateClick = {},
                        onReviewClick = {},
                        onSpacesClick = {},
                        onTrashClick = { trashClicks++ },
                        viewModel = viewModel,
                    )
                }
            }

            onNodeWithContentDescription(ZhStrings.spaceMoreActions).performClick()
            onNodeWithText(ZhStrings.articleTrashTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashTitle).performClick()
            waitForIdle()
            assertEquals(1, trashClicks)
        }

    @Test
    fun emptyTrashRendersEmptyStateAndDisabledClearAction() =
        runComposeUiTest {
            val viewModel = ArticleTrashViewModel(FakeScreenTrashRepository())
            setContent {
                MaterialTheme {
                    ArticleTrashScreen(
                        onBack = {},
                        onListChanged = {},
                        viewModel = viewModel,
                    )
                }
            }

            onNodeWithText(ZhStrings.articleTrashTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashEmpty).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashEmptyAction).assertIsDisplayed().assertIsNotEnabled()
        }

    @Test
    fun refreshVersionReloadsArticleListStreams() =
        runComposeUiTest {
            val repository = FakeScreenTrashRepository()
            val viewModel = ArticleListViewModel(repository, FakeListUserRepository())
            var refreshVersion by mutableStateOf(0)
            setContent {
                MaterialTheme {
                    ArticleListScreen(
                        onArticleClick = { _, _, _ -> },
                        onCreateClick = {},
                        onReviewClick = {},
                        onSpacesClick = {},
                        onTrashClick = {},
                        refreshVersion = refreshVersion,
                        viewModel = viewModel,
                    )
                }
            }
            waitForIdle()
            assertEquals(1, repository.articleStreamRequests)

            refreshVersion = 1
            waitForIdle()
            assertEquals(2, repository.articleStreamRequests)
        }

    @Test
    fun firstLoadShowsProgressThenContent() =
        runComposeUiTest {
            val gate = CompletableDeferred<Result<ArticleTrashPage, ArticleError>>()
            val repository = FakeScreenTrashRepository(listHandler = { _, _, _ -> gate.await() })
            val viewModel = ArticleTrashViewModel(repository)
            setContent {
                MaterialTheme {
                    ArticleTrashScreen(
                        onBack = {},
                        onListChanged = {},
                        viewModel = viewModel,
                    )
                }
            }

            onNodeWithText(ZhStrings.loading).assertIsDisplayed()
            gate.complete(Ok(ArticleTrashPage(listOf(uiTrashItem(uiFirstId, "First Article")))))
            waitForIdle()
            onNodeWithText("First Article").assertIsDisplayed()
        }

    @Test
    fun loadFailureOffersRetryAndRecovers() =
        runComposeUiTest {
            var attempts = 0
            val repository =
                FakeScreenTrashRepository(
                    listHandler = { _, _, _ ->
                        attempts++
                        if (attempts == 1) {
                            Err(ArticleError.Unknown("offline"))
                        } else {
                            Ok(ArticleTrashPage(listOf(uiTrashItem(uiFirstId, "First Article"))))
                        }
                    },
                )
            val viewModel = ArticleTrashViewModel(repository)
            setContent {
                MaterialTheme {
                    ArticleTrashScreen(
                        onBack = {},
                        onListChanged = {},
                        viewModel = viewModel,
                    )
                }
            }

            onNodeWithText(ZhStrings.articleTrashLoadFailed).assertIsDisplayed()
            onNodeWithText(ZhStrings.retry).performClick()
            waitForIdle()
            onNodeWithText("First Article").assertIsDisplayed()
            assertEquals(2, attempts)
        }

    @Test
    fun listRendersRetentionStateAndRestoresRow() =
        runComposeUiTest {
            val repository =
                FakeScreenTrashRepository(
                    listHandler = { _, _, _ ->
                        Ok(
                            ArticleTrashPage(
                                listOf(
                                    uiTrashItem(
                                        id = uiFirstId,
                                        title = "First Article",
                                        remainingDays = 12,
                                        status = ArticleStatus.PUBLISHED,
                                        excerpt = "Short excerpt",
                                    ),
                                    uiTrashItem(
                                        id = uiSecondId,
                                        title = "Second Article",
                                        remainingDays = 1,
                                        status = ArticleStatus.DRAFT,
                                    ),
                                    uiTrashItem(
                                        id = uiThirdId,
                                        title = "Third Article",
                                        remainingDays = 0,
                                    ),
                                ),
                            ),
                        )
                    },
                )
            val viewModel = ArticleTrashViewModel(repository)
            var listChanges = 0
            setContent {
                MaterialTheme {
                    ArticleTrashScreen(
                        onBack = {},
                        onListChanged = { listChanges++ },
                        viewModel = viewModel,
                    )
                }
            }

            onNodeWithText(ZhStrings.articleTrashRetentionHint).assertIsDisplayed()
            onNodeWithText("First Article").assertIsDisplayed()
            onNodeWithText("Short excerpt").assertIsDisplayed()
            onNodeWithText(ZhStrings.articleStatusPublished).assertIsDisplayed()
            onNodeWithText("剩余 12 天").assertIsDisplayed()
            onNodeWithText("Second Article").assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashRemainingUnderDay).assertIsDisplayed()
            onNodeWithText("Third Article").assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashExpiresToday).assertIsDisplayed()
            // Both the 1-day and 0-day rows highlight the expiring-soon state.
            onAllNodesWithText(ZhStrings.articleTrashExpiringSoon).onFirst().assertIsDisplayed()

            onAllNodesWithText(ZhStrings.articleTrashRestore).onFirst().performClick()
            waitForIdle()
            assertEquals(listOf(uiFirstId), repository.restoreCalls)
            onNodeWithText("First Article").assertDoesNotExist()
            onNodeWithText("Second Article").assertIsDisplayed()
            assertEquals(1, listChanges)
        }

    @Test
    fun permanentDeleteRequiresConfirmation() =
        runComposeUiTest {
            val repository =
                FakeScreenTrashRepository(
                    listHandler = { _, _, _ ->
                        Ok(
                            ArticleTrashPage(
                                listOf(
                                    uiTrashItem(uiFirstId, "First Article"),
                                    uiTrashItem(uiSecondId, "Second Article"),
                                ),
                            ),
                        )
                    },
                )
            val viewModel = ArticleTrashViewModel(repository)
            var listChanges = 0
            setContent {
                MaterialTheme {
                    ArticleTrashScreen(
                        onBack = {},
                        onListChanged = { listChanges++ },
                        viewModel = viewModel,
                    )
                }
            }

            onAllNodesWithContentDescription(ZhStrings.articleTrashMoreActionsCd).onFirst().performClick()
            onNodeWithText(ZhStrings.articleTrashDeletePermanently).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleTrashDeleteTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashDeleteConfirm).assertIsDisplayed()
            assertTrue(repository.deleteCalls.isEmpty())

            onNodeWithText(ZhStrings.cancel).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleTrashDeleteTitle).assertDoesNotExist()
            assertTrue(repository.deleteCalls.isEmpty())

            onAllNodesWithContentDescription(ZhStrings.articleTrashMoreActionsCd).onFirst().performClick()
            onNodeWithText(ZhStrings.articleTrashDeletePermanently).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleTrashDeleteConfirmAction).performClick()
            waitForIdle()
            assertEquals(listOf(uiFirstId), repository.deleteCalls)
            onNodeWithText("First Article").assertDoesNotExist()
            onNodeWithText("Second Article").assertIsDisplayed()
            assertEquals(1, listChanges)
        }

    @Test
    fun emptyTrashRequiresConfirmationAndShowsEmptyState() =
        runComposeUiTest {
            val repository =
                FakeScreenTrashRepository(
                    listHandler = { _, _, _ ->
                        Ok(ArticleTrashPage(listOf(uiTrashItem(uiFirstId, "First Article"))))
                    },
                    emptyHandler = { Ok(ArticleTrashPurgeResult(1)) },
                )
            val viewModel = ArticleTrashViewModel(repository)
            var listChanges = 0
            setContent {
                MaterialTheme {
                    ArticleTrashScreen(
                        onBack = {},
                        onListChanged = { listChanges++ },
                        viewModel = viewModel,
                    )
                }
            }

            onNodeWithText(ZhStrings.articleTrashEmptyAction).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleTrashEmptyTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashEmptyConfirm).assertIsDisplayed()
            assertEquals(0, repository.emptyCalls)

            onNodeWithText(ZhStrings.articleTrashEmptyConfirmAction).performClick()
            waitForIdle()
            assertEquals(1, repository.emptyCalls)
            onNodeWithText(ZhStrings.articleTrashEmpty).assertIsDisplayed()
            onNodeWithText("First Article").assertDoesNotExist()
            onNodeWithText(ZhStrings.articleTrashEmptyAction).assertIsNotEnabled()
            assertEquals(1, listChanges)
        }

    @Test
    fun material3ThemeRendersListAndConfirmationDialog() =
        runComposeUiTest {
            val repository =
                FakeScreenTrashRepository(
                    listHandler = { _, _, _ ->
                        Ok(ArticleTrashPage(listOf(uiTrashItem(uiFirstId, "First Article"))))
                    },
                )
            val viewModel = ArticleTrashViewModel(repository)
            setContent {
                CompositionLocalProvider(
                    LocalThemeConfig provides ThemeConfig(themeBrand = ThemeBrand.MATERIAL3),
                ) {
                    MaterialTheme {
                        ArticleTrashScreen(
                            onBack = {},
                            onListChanged = {},
                            viewModel = viewModel,
                        )
                    }
                }
            }

            onNodeWithText("First Article").assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashRestore).assertIsDisplayed()
            onNodeWithText(ZhStrings.articleTrashEmptyAction).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleTrashEmptyTitle).assertIsDisplayed()
            onNodeWithText(ZhStrings.cancel).performClick()
            waitForIdle()
            onNodeWithText(ZhStrings.articleTrashEmptyTitle).assertDoesNotExist()
            assertEquals(0, repository.emptyCalls)
        }
}
