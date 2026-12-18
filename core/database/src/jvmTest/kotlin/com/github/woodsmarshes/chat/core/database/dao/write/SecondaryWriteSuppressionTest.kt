package com.github.woodsmarshes.chat.core.database.dao.write

import app.cash.sqldelight.Query
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.github.woodsmarshes.chat.core.database.dao.ArticleDaoImpl
import com.github.woodsmarshes.chat.core.database.dao.ContactDaoImpl
import com.github.woodsmarshes.chat.core.database.dao.ContactRequestDaoImpl
import com.github.woodsmarshes.chat.core.database.dao.GroupJoinRequestDaoImpl
import com.github.woodsmarshes.chat.core.database.di.createDatabase
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.ContactStatus
import com.github.woodsmarshes.chat.core.model.RequestStatus
import com.github.woodsmarshes.chat.core.model.UserRole
import io.github.woodsmarshes.chat.db.Article
import io.github.woodsmarshes.chat.db.ChatDatabase
import io.github.woodsmarshes.chat.db.ContactEntity
import io.github.woodsmarshes.chat.db.ContactRequestEntity
import io.github.woodsmarshes.chat.db.GroupJoinRequestEntity
import io.github.woodsmarshes.chat.db.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class SecondaryWriteSuppressionTest {
    private val userId = Uuid.parse("00000000-0000-0000-0000-0000000000d1")
    private val peerId = Uuid.parse("00000000-0000-0000-0000-0000000000d2")
    private val requestId = Uuid.parse("00000000-0000-0000-0000-0000000000d3")
    private val joinRequestId = Uuid.parse("00000000-0000-0000-0000-0000000000d4")
    private val articleId = Uuid.parse("00000000-0000-0000-0000-0000000000d5")
    private val conversationId = Uuid.parse("00000000-0000-0000-0000-0000000000d6")
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    private fun user(
        id: Uuid,
        username: String,
    ): UserEntity = UserEntity(id, username, null, null, null, null, now, now, null, UserRole.MEMBER)

    private fun contact(
        id: Uuid = userId,
        status: ContactStatus = ContactStatus.FRIEND,
        alias: String? = "alias",
    ): ContactEntity =
        ContactEntity(
            contact_id = id,
            status = status,
            nickname = "nickname",
            alias = alias,
            created_at = now,
            updated_at = now,
        )

    private fun contactRequest(
        message: String? = "hello",
        status: RequestStatus = RequestStatus.PENDING,
        updatedAt: Instant = now,
    ): ContactRequestEntity =
        ContactRequestEntity(
            id = requestId,
            sender_id = userId,
            receiver_id = peerId,
            message = message,
            status = status,
            created_at = now,
            updated_at = updatedAt,
        )

    private fun groupJoinRequest(
        message: String? = "join",
        status: RequestStatus = RequestStatus.PENDING,
        updatedAt: Instant = now,
    ): GroupJoinRequestEntity =
        GroupJoinRequestEntity(
            id = joinRequestId,
            conversation_id = conversationId,
            applicant_id = userId,
            message = message,
            status = status,
            handled_by = null,
            created_at = now,
            updated_at = updatedAt,
        )

    private fun article(
        title: String = "Title",
        updatedAt: Instant = now,
        deletedAt: Instant? = null,
    ): Article =
        Article(
            id = articleId,
            is_author_copy = 0L,
            title = title,
            content = null,
            author_id = userId,
            status = ArticleStatus.PUBLISHED,
            excerpt = "excerpt",
            created_at = now,
            updated_at = updatedAt,
            published_at = null,
            cover_image = null,
            deleted_at = deletedAt,
            slug = null,
            stats = null,
        )

    @Test
    fun contactAndRequestSemanticsMatchSql() {
        val existingContact = contact()
        val updatedContact = existingContact.copy(alias = null, nickname = "changed")
        assertEquals("changed", updatedContact.mergedForUpsert(existingContact).nickname)
        assertEquals(null, updatedContact.mergedForUpsert(existingContact).alias)
        assertTrue(updatedContact.wouldChangeOnUpsert(existingContact))
        assertFalse(existingContact.wouldChangeOnUpsert(existingContact))

        val existingRequest = contactRequest(status = RequestStatus.ACCEPTED, updatedAt = now + 1.milliseconds)
        val seeded = existingRequest.copy(message = null, status = RequestStatus.PENDING, updated_at = now)
        val mergedSeed = seeded.mergedForSeed(existingRequest)
        assertEquals("hello", mergedSeed.message)
        assertEquals(RequestStatus.ACCEPTED, mergedSeed.status)
        assertEquals(now, mergedSeed.updated_at)
        assertTrue(seeded.wouldChangeOnSeed(existingRequest))

        val unchangedSeed = existingRequest.copy(message = null, updated_at = existingRequest.updated_at)
        assertFalse(unchangedSeed.wouldChangeOnSeed(existingRequest))

        val replaced = existingRequest.copy(message = "new", status = RequestStatus.PENDING)
        val mergedReplace = replaced.mergedForUpsert(existingRequest)
        assertEquals("new", mergedReplace.message)
        assertEquals(RequestStatus.PENDING, mergedReplace.status)
        assertTrue(replaced.wouldChangeOnUpsert(existingRequest))
    }

    @Test
    fun groupJoinRequestAndArticleSemanticsMatchSql() {
        val existingJoin = groupJoinRequest(status = RequestStatus.ACCEPTED, updatedAt = now + 1.milliseconds)
        val seedJoin = existingJoin.copy(message = null, status = RequestStatus.PENDING, updated_at = now)
        val mergedSeed = seedJoin.mergedForSeed(existingJoin)
        assertEquals("join", mergedSeed.message)
        assertEquals(RequestStatus.ACCEPTED, mergedSeed.status)
        assertTrue(seedJoin.wouldChangeOnSeed(existingJoin))

        val existingArticle = article()
        val stale = existingArticle.copy(updated_at = now - 1.milliseconds, title = "Stale")
        assertEquals(existingArticle, stale.mergedForUpsert(existingArticle))
        assertFalse(stale.wouldChangeOnUpsert(existingArticle))

        val refreshed = existingArticle.copy(title = "New", updated_at = now + 1.milliseconds)
        val merged = refreshed.mergedForUpsert(existingArticle)
        assertEquals("New", merged.title)
        assertEquals(refreshed.updated_at, merged.updated_at)
        assertEquals(existingArticle.created_at, merged.created_at)
        assertTrue(refreshed.wouldChangeOnUpsert(existingArticle))

        val deletedExisting = existingArticle.copy(deleted_at = now)
        assertEquals(deletedExisting, refreshed.mergedForUpsert(deletedExisting))
        assertFalse(refreshed.wouldChangeOnUpsert(deletedExisting))
    }

    private class TableNotifications(
        db: ChatDatabase,
        contactId: Uuid,
        requestId: Uuid,
        joinRequestId: Uuid,
        articleId: Uuid,
    ) {
        var contacts = 0
        var contactRequests = 0
        var groupJoinRequests = 0
        var articles = 0

        private val contactQuery = db.contactsQueries.getContactById(contactId)
        private val contactRequestQuery = db.contactRequestsQueries.getContactRequestById(requestId)
        private val groupJoinRequestQuery = db.groupJoinRequestsQueries.getGroupJoinRequestById(joinRequestId)
        private val articleQuery = db.articleQueries.getArticleForWrite(articleId, 0L)

        private val contactListener = Query.Listener { contacts++ }
        private val contactRequestListener = Query.Listener { contactRequests++ }
        private val groupJoinRequestListener = Query.Listener { groupJoinRequests++ }
        private val articleListener = Query.Listener { articles++ }

        init {
            contactQuery.addListener(contactListener)
            contactRequestQuery.addListener(contactRequestListener)
            groupJoinRequestQuery.addListener(groupJoinRequestListener)
            articleQuery.addListener(articleListener)
        }

        fun reset() {
            contacts = 0
            contactRequests = 0
            groupJoinRequests = 0
            articles = 0
        }

        fun close() {
            contactQuery.removeListener(contactListener)
            contactRequestQuery.removeListener(contactRequestListener)
            groupJoinRequestQuery.removeListener(groupJoinRequestListener)
            articleQuery.removeListener(articleListener)
        }
    }

    private class Fixture(
        val db: ChatDatabase,
        contactId: Uuid,
        requestId: Uuid,
        joinRequestId: Uuid,
        articleId: Uuid,
    ) {
        val notifications = TableNotifications(db, contactId, requestId, joinRequestId, articleId)
        val contactDao = ContactDaoImpl({ db }, Dispatchers.Unconfined)
        val contactRequestDao = ContactRequestDaoImpl({ db }, Dispatchers.Unconfined)
        val groupJoinRequestDao = GroupJoinRequestDaoImpl({ db }, Dispatchers.Unconfined)
        val articleDao = ArticleDaoImpl({ db }, Dispatchers.Unconfined)

        fun close() {
            notifications.close()
        }
    }

    private suspend fun withFixture(block: suspend (Fixture) -> Unit) {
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
        db.usersQueries.upsertUser(user(userId, "user"))
        db.usersQueries.upsertUser(user(peerId, "peer"))
        val fixture = Fixture(db, userId, requestId, joinRequestId, articleId)
        try {
            block(fixture)
        } finally {
            fixture.close()
            driver.close()
        }
    }

    @Test
    fun contactWritesSkipNoOp() =
        runBlocking {
            withFixture { fixture ->
                val contact = contact()
                fixture.contactDao.insertContact(contact)
                assertEquals(1, fixture.notifications.contacts)
                fixture.contactDao.insertContact(contact)
                assertEquals(1, fixture.notifications.contacts)

                val peerContact = contact(peerId, alias = "peer")
                fixture.notifications.reset()
                fixture.contactDao.insertContacts(listOf(contact, peerContact))
                assertEquals(1, fixture.notifications.contacts)
                fixture.notifications.reset()
                fixture.contactDao.insertContacts(listOf(contact, peerContact))
                assertEquals(0, fixture.notifications.contacts)

                fixture.contactDao.updateAlias(userId, "alias", now)
                assertEquals(0, fixture.notifications.contacts)
                fixture.contactDao.updateAlias(userId, "new-alias", now)
                assertEquals(1, fixture.notifications.contacts)
                fixture.contactDao.updateStatus(userId, ContactStatus.FRIEND, now)
                assertEquals(1, fixture.notifications.contacts)
                fixture.contactDao.updateStatus(userId, ContactStatus.BLOCKED, now)
                assertEquals(2, fixture.notifications.contacts)
                assertEquals(
                    ContactStatus.BLOCKED,
                    fixture.db.contactsQueries
                        .getContactById(userId)
                        .executeAsOne()
                        .status,
                )

                fixture.notifications.reset()
                fixture.contactDao.deleteContact(userId)
                assertEquals(1, fixture.notifications.contacts)
                fixture.contactDao.deleteContact(userId)
                assertEquals(1, fixture.notifications.contacts)
                fixture.contactDao.deleteContacts(listOf(userId))
                assertEquals(1, fixture.notifications.contacts)
            }
        }

    @Test
    fun contactRequestWritesSkipNoOp() =
        runBlocking {
            withFixture { fixture ->
                val request = contactRequest()
                fixture.contactRequestDao.upsertContactRequest(request)
                assertEquals(1, fixture.notifications.contactRequests)
                fixture.contactRequestDao.upsertContactRequest(request)
                assertEquals(1, fixture.notifications.contactRequests)

                fixture.contactRequestDao.seedContactRequest(request.copy(message = null))
                assertEquals(1, fixture.notifications.contactRequests)
                fixture.contactRequestDao.seedContactRequest(
                    request.copy(
                        message = "seeded",
                        status = RequestStatus.ACCEPTED,
                        updated_at = now + 1.milliseconds,
                    ),
                )
                assertEquals(2, fixture.notifications.contactRequests)
                val seeded =
                    fixture.db.contactRequestsQueries
                        .getContactRequestById(requestId)
                        .executeAsOne()
                assertEquals("seeded", seeded.message)
                assertEquals(RequestStatus.PENDING, seeded.status)

                fixture.notifications.reset()
                fixture.contactRequestDao.upsertContactRequests(listOf(seeded))
                assertEquals(0, fixture.notifications.contactRequests)
                val replaced = seeded.copy(message = "replaced", status = RequestStatus.REJECTED)
                fixture.contactRequestDao.upsertContactRequests(listOf(seeded, replaced))
                assertEquals(1, fixture.notifications.contactRequests)
                fixture.notifications.reset()
                fixture.contactRequestDao.updateContactRequestStatus(
                    requestId,
                    RequestStatus.REJECTED,
                    seeded.updated_at,
                )
                assertEquals(0, fixture.notifications.contactRequests)
                fixture.contactRequestDao.updateContactRequestStatus(
                    requestId,
                    RequestStatus.ACCEPTED,
                    now + 2.milliseconds,
                )
                assertEquals(1, fixture.notifications.contactRequests)

                fixture.notifications.reset()
                fixture.contactRequestDao.deleteContactRequest(requestId)
                assertEquals(1, fixture.notifications.contactRequests)
                fixture.contactRequestDao.deleteContactRequest(requestId)
                assertEquals(1, fixture.notifications.contactRequests)
            }
        }

    @Test
    fun groupJoinRequestWritesSkipNoOp() =
        runBlocking {
            withFixture { fixture ->
                val request = groupJoinRequest()
                fixture.groupJoinRequestDao.upsertGroupJoinRequest(request)
                assertEquals(1, fixture.notifications.groupJoinRequests)
                fixture.groupJoinRequestDao.upsertGroupJoinRequest(request)
                assertEquals(1, fixture.notifications.groupJoinRequests)

                fixture.groupJoinRequestDao.seedGroupJoinRequest(request.copy(message = null))
                assertEquals(1, fixture.notifications.groupJoinRequests)
                fixture.groupJoinRequestDao.seedGroupJoinRequest(
                    request.copy(
                        message = "seeded",
                        updated_at = now + 1.milliseconds,
                    ),
                )
                assertEquals(2, fixture.notifications.groupJoinRequests)
                val seeded =
                    fixture.db.groupJoinRequestsQueries
                        .getGroupJoinRequestById(joinRequestId)
                        .executeAsOne()
                assertEquals("seeded", seeded.message)

                fixture.notifications.reset()
                fixture.groupJoinRequestDao.upsertGroupJoinRequests(listOf(seeded))
                assertEquals(0, fixture.notifications.groupJoinRequests)
                fixture.groupJoinRequestDao.updateGroupJoinRequestStatus(
                    joinRequestId,
                    RequestStatus.PENDING,
                    null,
                    seeded.updated_at,
                )
                assertEquals(0, fixture.notifications.groupJoinRequests)
                fixture.groupJoinRequestDao.updateGroupJoinRequestStatus(
                    joinRequestId,
                    RequestStatus.ACCEPTED,
                    peerId,
                    now + 2.milliseconds,
                )
                assertEquals(1, fixture.notifications.groupJoinRequests)

                fixture.notifications.reset()
                fixture.groupJoinRequestDao.deleteGroupJoinRequestsForConversation(conversationId)
                assertEquals(1, fixture.notifications.groupJoinRequests)
                fixture.groupJoinRequestDao.deleteGroupJoinRequestsForConversation(conversationId)
                assertEquals(1, fixture.notifications.groupJoinRequests)
            }
        }

    @Test
    fun articleWritesSkipNoOp() =
        runBlocking {
            withFixture { fixture ->
                val article = article()
                fixture.articleDao.upsert(article)
                assertEquals(1, fixture.notifications.articles)
                fixture.articleDao.upsert(article)
                assertEquals(1, fixture.notifications.articles)

                val stale = article.copy(title = "Stale", updated_at = now - 1.milliseconds)
                fixture.articleDao.upsert(stale)
                assertEquals(1, fixture.notifications.articles)
                assertEquals(
                    "Title",
                    fixture.db.articleQueries
                        .getArticleForWrite(articleId, 0L)
                        .executeAsOne()
                        .title,
                )

                fixture.articleDao.upsert(article.copy(title = "Changed"))
                assertEquals(2, fixture.notifications.articles)

                fixture.notifications.reset()
                fixture.articleDao.softDelete(articleId, now + 1.milliseconds)
                assertEquals(1, fixture.notifications.articles)
                fixture.articleDao.softDelete(articleId, now + 1.milliseconds)
                assertEquals(1, fixture.notifications.articles)
                fixture.articleDao.upsert(
                    article.copy(title = "AfterDelete", updated_at = now + 2.milliseconds),
                )
                assertEquals(1, fixture.notifications.articles)
                val stored =
                    fixture.db.articleQueries
                        .getArticleForWrite(articleId, 0L)
                        .executeAsOne()
                assertEquals("Changed", stored.title)
                assertEquals(now + 1.milliseconds, stored.deleted_at)
            }
        }
}
