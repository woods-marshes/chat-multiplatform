package com.github.woodsmarshes.chat.feature.article.ui

import androidx.paging.PagingData
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.data.repository.ArticleRepository
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.SimpleUser
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.core.model.presentation.ArticleListUiModel
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid

private val trashFirstId = Uuid.parse("00000000-0000-0000-0000-0000000000d1")
private val trashSecondId = Uuid.parse("00000000-0000-0000-0000-0000000000d2")
private val trashThirdId = Uuid.parse("00000000-0000-0000-0000-0000000000d3")
private val trashCursorId = Uuid.parse("00000000-0000-0000-0000-0000000000c9")
private val trashAuthorId = Uuid.parse("00000000-0000-0000-0000-0000000000c8")
private val trashNow = Instant.fromEpochSeconds(1_790_000_000)
private val trashCursorTime = Instant.fromEpochSeconds(1_800_000_000)

private fun trashItem(
    id: Uuid,
    title: String,
    remainingDays: Int = 10,
    status: ArticleStatus = ArticleStatus.DRAFT,
) = ArticleTrashItem(
    id = id,
    title = title,
    excerpt = "Excerpt of $title",
    coverImage = null,
    status = status,
    deletedAt = trashNow,
    expiresAt = trashNow + remainingDays.days,
    remainingDays = remainingDays,
)

private fun trashPage(
    items: List<ArticleTrashItem> = emptyList(),
    nextDeletedAt: Instant? = null,
    nextId: Uuid? = null,
) = ArticleTrashPage(
    items = items,
    nextBeforeDeletedAt = nextDeletedAt,
    nextBeforeId = nextId,
)

private fun restoredArticle(id: Uuid) =
    Article(
        id = id,
        title = "Restored",
        content = JsonObject(emptyMap()),
        author =
            SimpleUser(
                id = trashAuthorId,
                username = "author",
                displayName = null,
                avatarUrl = null,
                createdAt = trashNow,
                updatedAt = trashNow,
                deletedAt = null,
                role = UserRole.MEMBER,
            ),
        status = ArticleStatus.DRAFT,
        createdAt = trashNow,
        updatedAt = trashNow,
    )

private class FakeTrashRepository(
    private val listHandler: suspend (String?, Uuid?, Int) -> Result<ArticleTrashPage, ArticleError> =
        { _, _, _ -> Ok(trashPage()) },
    private val restoreHandler: suspend (Uuid) -> Result<Article, ArticleError> = { Ok(restoredArticle(it)) },
    private val deleteHandler: suspend (Uuid) -> Result<Unit, ArticleError> = { Ok(Unit) },
    private val emptyHandler: suspend () -> Result<ArticleTrashPurgeResult, ArticleError> =
        { Ok(ArticleTrashPurgeResult(0)) },
) : ArticleRepository {
    val listCalls = mutableListOf<Triple<String?, Uuid?, Int>>()
    val restoreCalls = mutableListOf<Uuid>()
    val deleteCalls = mutableListOf<Uuid>()
    var emptyCalls = 0

    override suspend fun listTrash(
        beforeDeletedAt: String?,
        beforeId: Uuid?,
        limit: Int,
    ): Result<ArticleTrashPage, ArticleError> {
        listCalls += Triple(beforeDeletedAt, beforeId, limit)
        return listHandler(beforeDeletedAt, beforeId, limit)
    }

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
    ): Flow<PagingData<ArticleListUiModel>> = emptyFlow()

    override suspend fun publish(
        id: Uuid,
        request: PublishArticleRevisionRequest,
    ): Result<Unit, ArticleError> = error("Not used")

    override suspend fun refreshAuthorArticle(id: Uuid): Result<Unit, ArticleError> = error("Not used")

    override suspend fun createBlankArticle(): Result<Article, ArticleError> = error("Not used")

    override suspend fun deleteArticle(id: Uuid): Result<Unit, ArticleError> = error("Not used")
}

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleTrashViewModelTest {
    private val first = trashItem(trashFirstId, title = "First")
    private val second = trashItem(trashSecondId, title = "Second")
    private val third = trashItem(trashThirdId, title = "Third")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialEmptyLoadShowsEmptyState() {
        val repository = FakeTrashRepository()
        val viewModel = ArticleTrashViewModel(repository)

        val state = viewModel.uiState.value
        assertEquals(listOf<Triple<String?, Uuid?, Int>>(Triple(null, null, 50)), repository.listCalls)
        assertFalse(state.isInitialLoading)
        assertFalse(state.isRefreshing)
        assertFalse(state.isLoadingMore)
        assertTrue(state.isEmpty)
        assertNull(state.error)
        assertTrue(state.items.isEmpty())
        assertFalse(state.hasMore)
    }

    @Test
    fun initialLoadFailureShowsErrorAndRetryRecovers() {
        var attempts = 0
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ ->
                    attempts++
                    if (attempts == 1) Err(ArticleError.Unknown("offline")) else Ok(trashPage(listOf(first)))
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        val failed = viewModel.uiState.value
        assertEquals(getLocaleStrings().articleTrashLoadFailed, failed.error)
        assertFalse(failed.isInitialLoading)
        assertFalse(failed.isEmpty)
        assertTrue(failed.items.isEmpty())

        viewModel.retry()
        val recovered = viewModel.uiState.value
        assertNull(recovered.error)
        assertFalse(recovered.isInitialLoading)
        assertEquals(listOf(trashFirstId), recovered.items.map { it.id })
        assertEquals(2, repository.listCalls.size)
    }

    @Test
    fun refreshFailureFromEmptyListShowsRetryableError() {
        var attempts = 0
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ ->
                    attempts++
                    if (attempts == 1) Ok(trashPage()) else Err(ArticleError.Unknown("offline"))
                },
            )
        val viewModel = ArticleTrashViewModel(repository)
        assertTrue(viewModel.uiState.value.isEmpty)

        viewModel.refresh()
        val state = viewModel.uiState.value
        assertEquals(getLocaleStrings().articleTrashLoadFailed, state.error)
        assertFalse(state.isRefreshing)
        assertTrue(state.items.isEmpty())
    }

    @Test
    fun loadMoreUsesCompositeCursorAndDedupesAppendedItems() {
        val nextCursorTime = trashCursorTime + 1.hours
        val secondCursorId = trashThirdId
        val repository =
            FakeTrashRepository(
                listHandler = { beforeDeletedAt, beforeId, _ ->
                    when {
                        beforeDeletedAt == null -> {
                            Ok(trashPage(listOf(first, second), trashCursorTime, trashCursorId))
                        }

                        beforeDeletedAt == trashCursorTime.toString() && beforeId == trashCursorId -> {
                            Ok(trashPage(listOf(second, third), nextCursorTime, secondCursorId))
                        }

                        else -> {
                            Ok(trashPage())
                        }
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)
        assertTrue(viewModel.uiState.value.hasMore)
        assertEquals(
            listOf(trashFirstId, trashSecondId),
            viewModel.uiState.value.items
                .map { it.id },
        )

        viewModel.loadMore()
        val appended = viewModel.uiState.value
        assertEquals(2, repository.listCalls.size)
        assertEquals(trashCursorTime.toString(), repository.listCalls[1].first)
        assertEquals(trashCursorId, repository.listCalls[1].second)
        assertEquals(50, repository.listCalls[1].third)
        assertEquals(listOf(trashFirstId, trashSecondId, trashThirdId), appended.items.map { it.id })
        assertTrue(appended.hasMore)
        assertEquals(nextCursorTime, appended.nextBeforeDeletedAt)
        assertEquals(secondCursorId, appended.nextBeforeId)

        viewModel.loadMore()
        val exhausted = viewModel.uiState.value
        assertEquals(nextCursorTime.toString(), repository.listCalls[2].first)
        assertEquals(secondCursorId, repository.listCalls[2].second)
        assertFalse(exhausted.hasMore)
        assertFalse(exhausted.isLoadingMore)
        assertEquals(listOf(trashFirstId, trashSecondId, trashThirdId), exhausted.items.map { it.id })

        val callsBeforeExtra = repository.listCalls.size
        viewModel.loadMore()
        assertEquals(callsBeforeExtra, repository.listCalls.size)
    }

    @Test
    fun loadMoreFailureKeepsItemsAndRetryAppends() {
        var appendAttempts = 0
        val repository =
            FakeTrashRepository(
                listHandler = { beforeDeletedAt, _, _ ->
                    if (beforeDeletedAt == null) {
                        Ok(trashPage(listOf(first), trashCursorTime, trashCursorId))
                    } else {
                        appendAttempts++
                        if (appendAttempts == 1) {
                            Err(ArticleError.Unknown("offline"))
                        } else {
                            Ok(trashPage(listOf(second)))
                        }
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.loadMore()
        val failed = viewModel.uiState.value
        assertTrue(failed.loadMoreError)
        assertFalse(failed.isLoadingMore)
        assertTrue(failed.hasMore)
        assertEquals(listOf(trashFirstId), failed.items.map { it.id })

        viewModel.loadMore()
        val recovered = viewModel.uiState.value
        assertFalse(recovered.loadMoreError)
        assertFalse(recovered.hasMore)
        assertEquals(listOf(trashFirstId, trashSecondId), recovered.items.map { it.id })
    }

    @Test
    fun duplicateLoadMoreWhileInFlightRequestsOnlyOnePage() {
        val gate = CompletableDeferred<Result<ArticleTrashPage, ArticleError>>()
        val repository =
            FakeTrashRepository(
                listHandler = { beforeDeletedAt, _, _ ->
                    if (beforeDeletedAt == null) {
                        Ok(trashPage(listOf(first), trashCursorTime, trashCursorId))
                    } else {
                        gate.await()
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.loadMore()
        viewModel.loadMore()
        assertTrue(viewModel.uiState.value.isLoadingMore)
        assertEquals(2, repository.listCalls.size)

        gate.complete(Ok(trashPage(listOf(second))))
        val state = viewModel.uiState.value
        assertFalse(state.isLoadingMore)
        assertEquals(listOf(trashFirstId, trashSecondId), state.items.map { it.id })
    }

    @Test
    fun refreshReplacesItemsAndKeepsListOnFailure() {
        var attempts = 0
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ ->
                    attempts++
                    when (attempts) {
                        1 -> Ok(trashPage(listOf(first, second), trashCursorTime, trashCursorId))
                        2 -> Err(ArticleError.Unknown("offline"))
                        else -> Ok(trashPage(listOf(third)))
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.refresh()
        val failed = viewModel.uiState.value
        assertEquals(listOf(trashFirstId, trashSecondId), failed.items.map { it.id })
        assertFalse(failed.isRefreshing)
        assertNull(failed.error)
        val notice = assertNotNull(failed.notice)
        assertTrue(notice.isError)
        assertEquals(getLocaleStrings().articleTrashRefreshFailed, notice.message)

        viewModel.consumeNotice()
        assertNull(viewModel.uiState.value.notice)

        viewModel.refresh()
        val replaced = viewModel.uiState.value
        assertEquals(listOf(trashThirdId), replaced.items.map { it.id })
        assertFalse(replaced.hasMore)
        assertNull(replaced.notice)
    }

    @Test
    fun staleLoadMoreResultIsDroppedAfterRefresh() {
        val gate = CompletableDeferred<Result<ArticleTrashPage, ArticleError>>()
        var firstPageCalls = 0
        val repository =
            FakeTrashRepository(
                listHandler = { beforeDeletedAt, _, _ ->
                    if (beforeDeletedAt == null) {
                        firstPageCalls++
                        if (firstPageCalls == 1) {
                            Ok(trashPage(listOf(first), trashCursorTime, trashCursorId))
                        } else {
                            Ok(trashPage(listOf(third)))
                        }
                    } else {
                        gate.await()
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.loadMore()
        assertTrue(viewModel.uiState.value.isLoadingMore)

        viewModel.refresh()
        val refreshed = viewModel.uiState.value
        assertFalse(refreshed.isLoadingMore)
        assertFalse(refreshed.isRefreshing)
        assertEquals(listOf(trashThirdId), refreshed.items.map { it.id })

        gate.complete(Ok(trashPage(listOf(second), trashCursorTime, trashCursorId)))
        val state = viewModel.uiState.value
        assertEquals(listOf(trashThirdId), state.items.map { it.id })
        assertFalse(state.isLoadingMore)
    }

    @Test
    fun restoreSuccessRemovesRowAndPublishesNotice() {
        val repository = FakeTrashRepository(listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second))) })
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.restore(trashFirstId)
        val state = viewModel.uiState.value
        assertEquals(listOf(trashFirstId), repository.restoreCalls)
        assertEquals(listOf(trashSecondId), state.items.map { it.id })
        assertTrue(state.restoringIds.isEmpty())
        val notice = assertNotNull(state.notice)
        assertFalse(notice.isError)
        assertEquals("已恢复《First》", notice.message)
        assertEquals(1, state.listRefreshRevision)

        // Removing the row prevents a second restore of the same item.
        viewModel.restore(trashFirstId)
        assertEquals(1, repository.restoreCalls.size)
    }

    @Test
    fun trashExpiredRemovesRowAndExplainsItCannotBeRestored() {
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second))) },
                restoreHandler = { Err(ArticleError.TrashExpired) },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.restore(trashFirstId)
        val state = viewModel.uiState.value
        assertEquals(listOf(trashSecondId), state.items.map { it.id })
        assertTrue(state.restoringIds.isEmpty())
        val notice = assertNotNull(state.notice)
        assertTrue(notice.isError)
        assertEquals("《First》已超过 30 天保留期，无法恢复，已从回收站移除", notice.message)
        assertEquals(0, state.listRefreshRevision)
    }

    @Test
    fun restoreFailureKeepsRowAndAllowsRetry() {
        var attempts = 0
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first))) },
                restoreHandler = { id ->
                    attempts++
                    if (attempts == 1) Err(ArticleError.Unknown("offline")) else Ok(restoredArticle(id))
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.restore(trashFirstId)
        val failed = viewModel.uiState.value
        assertEquals(listOf(trashFirstId), failed.items.map { it.id })
        assertTrue(failed.restoringIds.isEmpty())
        val notice = assertNotNull(failed.notice)
        assertTrue(notice.isError)
        assertEquals(getLocaleStrings().articleTrashRestoreFailed, notice.message)

        viewModel.restore(trashFirstId)
        val recovered = viewModel.uiState.value
        assertTrue(recovered.items.isEmpty())
        assertTrue(recovered.restoringIds.isEmpty())
        assertEquals("已恢复《First》", recovered.notice?.message)
        assertEquals(2, repository.restoreCalls.size)
    }

    @Test
    fun removingLastLoadedRowWithMorePagesReloadsFirstPage() {
        var firstPageCalls = 0
        val repository =
            FakeTrashRepository(
                listHandler = { beforeDeletedAt, _, _ ->
                    if (beforeDeletedAt == null) {
                        firstPageCalls++
                        if (firstPageCalls == 1) {
                            Ok(trashPage(listOf(first), trashCursorTime, trashCursorId))
                        } else {
                            Ok(trashPage(listOf(second)))
                        }
                    } else {
                        Ok(trashPage())
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.restore(trashFirstId)
        val state = viewModel.uiState.value
        assertEquals(2, repository.listCalls.size)
        assertEquals(listOf(trashSecondId), state.items.map { it.id })
        assertFalse(state.hasMore)
        assertFalse(state.isRefreshing)
        assertTrue(state.restoringIds.isEmpty())
        assertEquals("已恢复《First》", state.notice?.message)
        assertEquals(1, state.listRefreshRevision)
    }

    @Test
    fun restoreInFlightBlocksDuplicateAndCompetingActions() {
        val gate = CompletableDeferred<Result<Article, ArticleError>>()
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second), trashCursorTime, trashCursorId)) },
                restoreHandler = { gate.await() },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.restore(trashFirstId)
        val busy = viewModel.uiState.value
        assertEquals(setOf(trashFirstId), busy.restoringIds)
        assertTrue(busy.isMutating)
        assertEquals(1, repository.restoreCalls.size)

        viewModel.restore(trashFirstId)
        viewModel.refresh()
        viewModel.loadMore()
        viewModel.requestEmptyTrash()
        assertEquals(1, repository.restoreCalls.size)
        assertEquals(1, repository.listCalls.size)
        assertFalse(viewModel.uiState.value.showEmptyTrashConfirm)
        assertEquals(0, repository.emptyCalls)

        gate.complete(Ok(restoredArticle(trashFirstId)))
        val settled = viewModel.uiState.value
        assertTrue(settled.restoringIds.isEmpty())
        assertEquals(listOf(trashSecondId), settled.items.map { it.id })
        assertEquals("已恢复《First》", settled.notice?.message)
    }

    @Test
    fun permanentDeleteRequiresConfirmationAndHandlesFailure() {
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second))) },
                deleteHandler = { id ->
                    if (id == trashSecondId) Err(ArticleError.Unknown("offline")) else Ok(Unit)
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.requestPermanentDelete(trashFirstId)
        assertEquals(trashFirstId, viewModel.uiState.value.pendingPermanentDeleteId)
        assertTrue(repository.deleteCalls.isEmpty())
        viewModel.dismissPermanentDelete()
        assertNull(viewModel.uiState.value.pendingPermanentDeleteId)
        assertTrue(repository.deleteCalls.isEmpty())

        viewModel.requestPermanentDelete(trashFirstId)
        viewModel.confirmPermanentDelete()
        val deleted = viewModel.uiState.value
        assertNull(deleted.pendingPermanentDeleteId)
        assertEquals(listOf(trashFirstId), repository.deleteCalls)
        assertEquals(listOf(trashSecondId), deleted.items.map { it.id })
        assertTrue(deleted.deletingIds.isEmpty())
        val notice = assertNotNull(deleted.notice)
        assertFalse(notice.isError)
        assertEquals("已永久删除《First》", notice.message)
        assertEquals(1, deleted.listRefreshRevision)

        viewModel.requestPermanentDelete(trashSecondId)
        viewModel.confirmPermanentDelete()
        val failed = viewModel.uiState.value
        assertEquals(listOf(trashSecondId), failed.items.map { it.id })
        assertTrue(failed.deletingIds.isEmpty())
        val failure = assertNotNull(failed.notice)
        assertTrue(failure.isError)
        assertEquals(getLocaleStrings().articleTrashDeleteFailed, failure.message)
        assertEquals(1, failed.listRefreshRevision)
    }

    @Test
    fun permanentDeleteInFlightBlocksDuplicateActions() {
        val gate = CompletableDeferred<Result<Unit, ArticleError>>()
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second), trashCursorTime, trashCursorId)) },
                deleteHandler = { gate.await() },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.requestPermanentDelete(trashFirstId)
        viewModel.confirmPermanentDelete()
        val busy = viewModel.uiState.value
        assertNull(busy.pendingPermanentDeleteId)
        assertEquals(setOf(trashFirstId), busy.deletingIds)
        assertEquals(1, repository.deleteCalls.size)

        viewModel.requestPermanentDelete(trashFirstId)
        // A second confirmation has no pending id left to act on.
        viewModel.confirmPermanentDelete()
        viewModel.restore(trashFirstId)
        viewModel.requestEmptyTrash()
        viewModel.refresh()
        viewModel.loadMore()
        assertEquals(1, repository.deleteCalls.size)
        assertEquals(1, repository.listCalls.size)
        assertEquals(0, repository.emptyCalls)
        assertEquals(0, repository.restoreCalls.size)
        assertNull(viewModel.uiState.value.pendingPermanentDeleteId)
        assertFalse(viewModel.uiState.value.showEmptyTrashConfirm)

        gate.complete(Ok(Unit))
        val settled = viewModel.uiState.value
        assertTrue(settled.deletingIds.isEmpty())
        assertEquals(listOf(trashSecondId), settled.items.map { it.id })
        assertEquals("已永久删除《First》", settled.notice?.message)
    }

    @Test
    fun emptyTrashRequiresConfirmationAndHandlesFailure() {
        var attempts = 0
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second), trashCursorTime, trashCursorId)) },
                emptyHandler = {
                    attempts++
                    if (attempts == 1) {
                        Err(ArticleError.Unknown("offline"))
                    } else {
                        Ok(ArticleTrashPurgeResult(2))
                    }
                },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.requestEmptyTrash()
        assertTrue(viewModel.uiState.value.showEmptyTrashConfirm)
        viewModel.dismissEmptyTrashConfirm()
        assertFalse(viewModel.uiState.value.showEmptyTrashConfirm)
        assertEquals(0, repository.emptyCalls)

        viewModel.requestEmptyTrash()
        viewModel.confirmEmptyTrash()
        val failed = viewModel.uiState.value
        assertFalse(failed.showEmptyTrashConfirm)
        assertFalse(failed.isEmptying)
        assertEquals(listOf(trashFirstId, trashSecondId), failed.items.map { it.id })
        assertTrue(failed.hasMore)
        val failure = assertNotNull(failed.notice)
        assertTrue(failure.isError)
        assertEquals(getLocaleStrings().articleTrashEmptyFailed, failure.message)

        viewModel.requestEmptyTrash()
        viewModel.confirmEmptyTrash()
        val cleared = viewModel.uiState.value
        assertEquals(2, repository.emptyCalls)
        assertFalse(cleared.isEmptying)
        assertTrue(cleared.items.isEmpty())
        assertFalse(cleared.hasMore)
        assertNull(cleared.nextBeforeDeletedAt)
        assertNull(cleared.nextBeforeId)
        val notice = assertNotNull(cleared.notice)
        assertFalse(notice.isError)
        assertEquals(getLocaleStrings().articleTrashEmptied, notice.message)
        assertEquals(1, cleared.listRefreshRevision)

        viewModel.requestEmptyTrash()
        assertFalse(viewModel.uiState.value.showEmptyTrashConfirm)
    }

    @Test
    fun emptyTrashInFlightBlocksDuplicateMutationAndRefresh() {
        val gate = CompletableDeferred<Result<ArticleTrashPurgeResult, ArticleError>>()
        val repository =
            FakeTrashRepository(
                listHandler = { _, _, _ -> Ok(trashPage(listOf(first, second))) },
                emptyHandler = { gate.await() },
            )
        val viewModel = ArticleTrashViewModel(repository)

        viewModel.requestEmptyTrash()
        viewModel.confirmEmptyTrash()
        val busy = viewModel.uiState.value
        assertTrue(busy.isEmptying)
        assertTrue(busy.isMutating)
        assertEquals(listOf(trashFirstId, trashSecondId), busy.items.map { it.id })

        viewModel.confirmEmptyTrash()
        viewModel.requestEmptyTrash()
        viewModel.restore(trashFirstId)
        viewModel.requestPermanentDelete(trashFirstId)
        viewModel.refresh()
        viewModel.loadMore()
        assertEquals(1, repository.emptyCalls)
        assertEquals(1, repository.listCalls.size)
        assertEquals(0, repository.restoreCalls.size)
        assertEquals(0, repository.deleteCalls.size)
        assertNull(viewModel.uiState.value.pendingPermanentDeleteId)
        assertFalse(viewModel.uiState.value.showEmptyTrashConfirm)

        gate.complete(Ok(ArticleTrashPurgeResult(2)))
        val settled = viewModel.uiState.value
        assertFalse(settled.isEmptying)
        assertTrue(settled.items.isEmpty())
        assertEquals(getLocaleStrings().articleTrashEmptied, settled.notice?.message)
    }
}
