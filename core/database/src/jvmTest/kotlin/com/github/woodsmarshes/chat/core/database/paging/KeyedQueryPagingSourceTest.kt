package com.github.woodsmarshes.chat.core.database.paging

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import androidx.paging.PagingSource
import androidx.paging.PagingState
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.github.woodsmarshes.chat.core.database.dao.MessageDaoImpl
import com.github.woodsmarshes.chat.core.database.di.createDatabase
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.MessageStatus
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.UserRole
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.ConversationEntity
import io.github.woodsmarshes.chat.db.KeyedMessagesWithRelations
import io.github.woodsmarshes.chat.db.MessageEntity
import io.github.woodsmarshes.chat.db.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class KeyedQueryPagingSourceTest {
    private val userId = Uuid.parse("00000000-0000-0000-0000-0000000000f1")
    private val conversationId = Uuid.parse("00000000-0000-0000-0000-0000000000f2")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private fun messageId(number: Int): Uuid = Uuid.parse("00000000-0000-0000-0000-${number.toString(16).padStart(12, '0')}")

    private fun KeyedMessagesWithRelations.messageNumber(): Int = id.toString().substringAfterLast('-').toInt(16)

    private suspend fun withDatabase(block: suspend (ChatDatabase) -> Unit) {
        val driver =
            JdbcSqliteDriver(
                JdbcSqliteDriver.IN_MEMORY,
                Properties().apply { put("foreign_keys", "true") },
            )
        val db =
            createDatabase { schema ->
                schema.create(driver).await()
                driver
            }
        try {
            block(db)
        } finally {
            driver.close()
        }
    }

    private suspend fun seedConversation(db: ChatDatabase) {
        db.usersQueries.upsertUser(
            UserEntity(userId, "me", null, null, null, null, now, now, null, UserRole.MEMBER),
        )
        db.conversationsQueries.upsertConversation(
            ConversationEntity(
                conversationId,
                ConversationType.PRIVATE,
                null,
                null,
                now,
                now,
                null,
                unread_count = 0,
                archived_at = null,
            ),
        )
    }

    private suspend fun seedMessage(
        db: ChatDatabase,
        number: Int,
    ) {
        db.messagesQueries.upsertMessage(
            MessageEntity(
                id = messageId(number),
                conversation_id = conversationId,
                user_id = userId,
                category = MessageCategory.NORMAL,
                render_type = MessageRenderType.TEXT,
                content = TextContent("msg-$number"),
                reply_to_message_id = null,
                created_at = now,
                revoked_at = null,
                local_send_status = MessageStatus.SENT,
                in_timeline = true,
            ),
        )
    }

    private suspend fun PagingSource<Uuid, KeyedMessagesWithRelations>.refreshPage(
        key: Uuid? = null,
        loadSize: Int = 5,
    ): PagingSource.LoadResult.Page<Uuid, KeyedMessagesWithRelations> =
        load(PagingSource.LoadParams.Refresh(key, loadSize, false)) as PagingSource.LoadResult.Page

    private suspend fun PagingSource<Uuid, KeyedMessagesWithRelations>.appendPage(
        key: Uuid,
        loadSize: Int = 5,
    ): PagingSource.LoadResult.Page<Uuid, KeyedMessagesWithRelations> =
        load(PagingSource.LoadParams.Append(key, loadSize, false)) as PagingSource.LoadResult.Page

    private suspend fun PagingSource<Uuid, KeyedMessagesWithRelations>.prependPage(
        key: Uuid,
        loadSize: Int = 5,
    ): PagingSource.LoadResult.Page<Uuid, KeyedMessagesWithRelations> =
        load(PagingSource.LoadParams.Prepend(key, loadSize, false)) as PagingSource.LoadResult.Page

    @Test
    fun initialAndAdjacentLoadsSetAlignedBoundaries() =
        runBlocking {
            withDatabase { db ->
                seedConversation(db)
                for (number in 1..12) seedMessage(db, number)
                val dao = MessageDaoImpl({ db }, Dispatchers.Unconfined)
                val source = dao.pagingSource(conversationId, pageSize = 5)

                val page0 = source.refreshPage(loadSize = 5)
                assertEquals((12 downTo 8).toList(), page0.data.map { it.messageNumber() })
                assertNull(page0.prevKey)
                assertEquals(messageId(7), page0.nextKey)

                val page1 = source.appendPage(page0.nextKey!!, loadSize = 5)
                assertEquals((7 downTo 3).toList(), page1.data.map { it.messageNumber() })
                assertEquals(messageId(12), page1.prevKey)
                assertEquals(messageId(2), page1.nextKey)

                val page2 = source.appendPage(page1.nextKey!!, loadSize = 5)
                assertEquals(listOf(2, 1), page2.data.map { it.messageNumber() })
                assertEquals(messageId(7), page2.prevKey)
                assertNull(page2.nextKey)

                val prepended = source.prependPage(page2.prevKey!!, loadSize = 5)
                assertEquals((7 downTo 3).toList(), prepended.data.map { it.messageNumber() })
                assertEquals(messageId(12), prepended.prevKey)
                assertEquals(messageId(2), prepended.nextKey)
            }
        }

    @Test
    fun freshSourceRefreshKeyUsesAnchorAndAlignsToFullPage() =
        runBlocking {
            withDatabase { db ->
                seedConversation(db)
                for (number in 1..12) seedMessage(db, number)
                val dao = MessageDaoImpl({ db }, Dispatchers.Unconfined)
                val source = dao.pagingSource(conversationId, pageSize = 5)

                val page0 = source.refreshPage(loadSize = 5)
                val page1 = source.appendPage(page0.nextKey!!, loadSize = 5)
                val page2 = source.appendPage(page1.nextKey!!, loadSize = 5)
                val state =
                    PagingState(
                        pages = listOf(page0, page1, page2),
                        anchorPosition = 7,
                        config = PagingConfig(pageSize = 5, initialLoadSize = 5, enablePlaceholders = false),
                        leadingPlaceholderCount = 0,
                    )

                // Pager calls getRefreshKey on a fresh factory instance, not on
                // the instance that loaded the pages above.
                val fresh = dao.pagingSource(conversationId, pageSize = 5)
                val refreshKey = fresh.getRefreshKey(state)
                assertEquals(messageId(5), refreshKey)

                val refreshed = fresh.refreshPage(key = refreshKey, loadSize = 5)
                assertEquals((7 downTo 3).toList(), refreshed.data.map { it.messageNumber() })
                assertEquals(messageId(12), refreshed.prevKey)
                assertEquals(messageId(2), refreshed.nextKey)

                val olderPage = fresh.appendPage(refreshed.nextKey!!, loadSize = 5)
                assertEquals(listOf(2, 1), olderPage.data.map { it.messageNumber() })
                assertEquals(messageId(7), olderPage.prevKey)
                assertNull(olderPage.nextKey)

                val newerPage = fresh.prependPage(refreshed.prevKey!!, loadSize = 5)
                assertEquals((12 downTo 8).toList(), newerPage.data.map { it.messageNumber() })
                assertNull(newerPage.prevKey)
                assertEquals(messageId(7), newerPage.nextKey)
            }
        }

    @Test
    fun refreshKeyHandlesAlignedBoundaryDeletedAnchorAndMissingAnchor() =
        runBlocking {
            withDatabase { db ->
                seedConversation(db)
                for (number in 1..12) seedMessage(db, number)
                val dao = MessageDaoImpl({ db }, Dispatchers.Unconfined)
                val source = dao.pagingSource(conversationId, pageSize = 5)
                val page0 = source.refreshPage(loadSize = 5)
                val page1 = source.appendPage(page0.nextKey!!, loadSize = 5)
                val page2 = source.appendPage(page1.nextKey!!, loadSize = 5)
                val config = PagingConfig(pageSize = 5, initialLoadSize = 5, enablePlaceholders = false)
                val pages = listOf(page0, page1, page2)

                val alignedState =
                    PagingState(
                        pages = pages,
                        anchorPosition = 5,
                        config = config,
                        leadingPlaceholderCount = 0,
                    )
                val alignedSource = dao.pagingSource(conversationId, pageSize = 5)
                val alignedKey = alignedSource.getRefreshKey(alignedState)
                assertEquals(messageId(7), alignedKey)
                val alignedPage = alignedSource.refreshPage(key = alignedKey, loadSize = 5)
                assertEquals((12 downTo 3).toList(), alignedPage.data.map { it.messageNumber() })
                assertNull(alignedPage.prevKey)
                assertEquals(messageId(2), alignedPage.nextKey)

                // Adjacent loads after an anchor refresh rebuild the aligned
                // boundary grid lazily and continue from the returned keys.
                val appendedAfterAnchor = alignedSource.appendPage(alignedPage.nextKey!!, loadSize = 5)
                assertEquals(listOf(2, 1), appendedAfterAnchor.data.map { it.messageNumber() })
                assertEquals(messageId(7), appendedAfterAnchor.prevKey)
                assertNull(appendedAfterAnchor.nextKey)

                val tailState =
                    PagingState(
                        pages = pages,
                        anchorPosition = 11,
                        config = config,
                        leadingPlaceholderCount = 0,
                    )
                val tailSource = dao.pagingSource(conversationId, pageSize = 5)
                val tailKey = tailSource.getRefreshKey(tailState)
                assertEquals(messageId(1), tailKey)
                val tailPage = tailSource.refreshPage(key = tailKey, loadSize = 5)
                assertEquals(listOf(2, 1), tailPage.data.map { it.messageNumber() })
                assertEquals(messageId(7), tailPage.prevKey)
                assertNull(tailPage.nextKey)

                val missingSource = dao.pagingSource(conversationId, pageSize = 5)
                val missingPage = missingSource.refreshPage(key = messageId(0x99), loadSize = 5)
                assertEquals((12 downTo 8).toList(), missingPage.data.map { it.messageNumber() })
                assertNull(missingPage.prevKey)
                assertEquals(messageId(7), missingPage.nextKey)
            }
        }

    @Test
    fun emptyBoundariesAreObservedAndInsertionInvalidates() =
        runBlocking {
            withDatabase { db ->
                seedConversation(db)
                val dao = MessageDaoImpl({ db }, Dispatchers.Unconfined)
                val source = dao.pagingSource(conversationId, pageSize = 5)

                val emptyPage = source.refreshPage(loadSize = 5)
                assertTrue(emptyPage.data.isEmpty())
                assertNull(emptyPage.prevKey)
                assertNull(emptyPage.nextKey)
                assertFalse(source.invalid)

                seedMessage(db, 1)
                assertTrue(source.invalid, "insert must invalidate the observed empty boundary query")
            }
        }

    @Test
    fun pagerInvalidationRefreshesAroundAnchorInsteadOfResettingToFirstPage() =
        runTest {
            val driver =
                JdbcSqliteDriver(
                    JdbcSqliteDriver.IN_MEMORY,
                    Properties().apply { put("foreign_keys", "true") },
                )
            val db =
                createDatabase { schema ->
                    schema.create(driver).await()
                    driver
                }
            val dispatcher = StandardTestDispatcher(testScheduler)
            try {
                seedConversation(db)
                for (number in 1..12) seedMessage(db, number)
                val dao = MessageDaoImpl({ db }, dispatcher)
                val pager =
                    Pager(
                        config = PagingConfig(pageSize = 5, initialLoadSize = 5, enablePlaceholders = false),
                        pagingSourceFactory = { dao.pagingSource(conversationId, pageSize = 5) },
                    )
                val presenter =
                    object : PagingDataPresenter<KeyedMessagesWithRelations>(dispatcher) {
                        override suspend fun presentPagingDataEvent(event: PagingDataEvent<KeyedMessagesWithRelations>) = Unit
                    }
                val collector =
                    backgroundScope.launch {
                        pager.flow.collectLatest(presenter::collectFrom)
                    }
                try {
                    runCurrent()
                    assertEquals((12 downTo 8).toList(), presenter.snapshot().items.map { it.messageNumber() })

                    var attempts = 0
                    while (presenter.size < 12 && attempts < 10) {
                        presenter.get(presenter.size - 1)
                        runCurrent()
                        attempts++
                    }
                    assertEquals(12, presenter.size)

                    val anchor = presenter.get(7)
                    assertEquals(5, anchor?.messageNumber())
                    runCurrent()

                    seedMessage(db, 13)
                    runCurrent()

                    val refreshed = presenter.snapshot().items
                    assertTrue(
                        refreshed.any { it.messageNumber() == 5 },
                        "anchor message must remain after invalidation, got ${refreshed.map { it.messageNumber() }}",
                    )
                    assertEquals(
                        (8 downTo 4).toList(),
                        refreshed.take(5).map { it.messageNumber() },
                        "refresh should load the full page containing the anchor",
                    )
                } finally {
                    collector.cancelAndJoin()
                }
            } finally {
                driver.close()
            }
        }
}
