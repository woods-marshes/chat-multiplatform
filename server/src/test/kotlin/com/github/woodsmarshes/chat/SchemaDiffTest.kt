package com.github.woodsmarshes.chat

import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.repository.database.schema.ALL_SCHEMA_TABLES
import com.github.woodsmarshes.chat.repository.database.schema.AdminBootstrap
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceFeed
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.AuthSessions
import com.github.woodsmarshes.chat.repository.database.schema.ChatUploads
import com.github.woodsmarshes.chat.repository.database.schema.Conversations
import com.github.woodsmarshes.chat.repository.database.schema.Messages
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.repository.database.schema.migrateSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Schema
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.exists
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.jdbc.vendors.currentDialectMetadata
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

class SchemaDiffTest {
    @Test
    fun `fresh H2 startup creates schema and can be repeated`() {
        val db = Database.connect("jdbc:h2:mem:fresh-${Uuid.random()};DB_CLOSE_DELAY=-1;MODE=MySQL", driver = "org.h2.Driver")
        migrateSchema(db)
        migrateSchema(db)
        transaction(db) { assertTrue(ALL_SCHEMA_TABLES.all { it.exists() }) }
    }

    @Test
    fun `H2 upgrade preserves data and restores missing columns and indexes`() {
        val db = Database.connect("jdbc:h2:mem:upgrade-${Uuid.random()};DB_CLOSE_DELAY=-1;MODE=MySQL", driver = "org.h2.Driver")
        verifyUpgrade(db)
    }

    @Test
    fun `PostgreSQL upgrade preserves data and restores missing columns and indexes`() {
        val url = System.getenv("TEST_POSTGRES_URL")
        assumeTrue("TEST_POSTGRES_URL is required for the PostgreSQL migration test", !url.isNullOrBlank())
        val db =
            Database.connect(
                requireNotNull(url),
                "org.postgresql.Driver",
                "postgres",
                System.getenv("TEST_POSTGRES_PASSWORD").orEmpty(),
            )
        val schemaName = "migration_${Uuid.random().toString().replace("-", "")}"
        val schema = Schema(schemaName)
        transaction(db) { SchemaUtils.createSchema(schema) }
        try {
            val separator = if ('?' in url) '&' else '?'
            val isolated =
                Database.connect(
                    "$url${separator}currentSchema=$schemaName",
                    "org.postgresql.Driver",
                    "postgres",
                    System.getenv("TEST_POSTGRES_PASSWORD").orEmpty(),
                )
            verifyUpgrade(isolated)
            verifyArticleRevisionBackfill(isolated)
        } finally {
            transaction(db) { SchemaUtils.dropSchema(schema, cascade = true) }
        }
    }

    @Test
    fun articleUpgradeDoesNotPublishAuthorDraftOrInventHistory() {
        val db = Database.connect("jdbc:h2:mem:revision-${Uuid.random()};DB_CLOSE_DELAY=-1;MODE=MySQL", driver = "org.h2.Driver")
        verifyArticleRevisionBackfill(db)
    }

    private fun verifyArticleRevisionBackfill(db: Database) {
        val suffix = Uuid.random().toString()
        migrateSchema(db)
        val body = JsonObject(mapOf("type" to JsonPrimitive("doc")))
        val draftBody = JsonObject(emptyMap())
        val previous = PublishedArticle("Published", body, "Excerpt", null)
        val published = Uuid.random()
        val unpublished = Uuid.random()
        transaction(db) {
            val now = Clock.System.now()
            val author =
                Users
                    .insert {
                        it[username] = "author-$suffix"
                        it[email] = "author-$suffix@example.test"
                        it[salt] = ""
                        it[createdAt] = now
                        it[role] = UserRole.MEMBER
                    }[Users.id]
                    .value
            for (article in listOf(published, unpublished)) {
                Articles.insert {
                    it[id] = article
                    it[authorId] = author
                    it[title] = "Draft"
                    it[content] = draftBody
                    it[status] = ArticleStatus.DRAFT
                    it[createdAt] = now
                    it[publishedSnapshot] = previous.takeIf { article == published }
                }
            }
            SchemaUtils.drop(ArticleSpaceFeed, ArticleBranches, ArticlePublications, ArticleRevisions)
            execInBatch(Articles.publishedRevisionId.dropStatement())
        }

        migrateSchema(db)
        migrateSchema(db)

        transaction(db) {
            val articles = Articles.selectAll().associateBy { it[Articles.id].value }
            val migrated = articles.getValue(published)
            val revision = ArticleRevisions.selectAll().single()
            assertEquals(assertNotNull(migrated[Articles.publishedRevisionId]), revision[ArticleRevisions.id].value)
            assertEquals(previous, revision[ArticleRevisions.snapshot])
            assertNull(migrated[Articles.publishedAt])
            assertEquals(draftBody, migrated[Articles.content])
            assertNull(articles.getValue(unpublished)[Articles.publishedRevisionId])
        }
    }

    private fun verifyUpgrade(db: Database) {
        val columns =
            listOf(
                Articles.publishedSnapshot,
                Conversations.archivedAt,
                Conversations.activePrivatePair,
                ChatUploads.ready,
                Messages.attachmentKey,
                Messages.clientRequestId,
                Users.bannedAt,
                AuthSessions.deviceName,
                AuthSessions.deviceId,
                AuthSessions.userAgent,
                AuthSessions.ipAddress,
                AuthSessions.lastUsedAt,
            )
        val indexes = ALL_SCHEMA_TABLES.flatMap { table -> table.indices.filter { it.customName != null } }
        migrateSchema(db)
        transaction(db) {
            maxAttempts = 1
            execInBatch(indexes.flatMap { it.dropStatement() })
            execInBatch(columns.flatMap(Column<*>::dropStatement))
            SchemaUtils.drop(AdminBootstrap)
            exec("ALTER TABLE users ALTER COLUMN password_hash SET NOT NULL")
            exec("ALTER TABLE users ADD COLUMN legacy_note VARCHAR(64)")
            exec("CREATE INDEX legacy_users_note_idx ON users (legacy_note)")
            Users.insert {
                it[username] = "legacy"
                it[email] = "legacy@example.test"
                it[createdAt] = Clock.System.now()
                it[role] = UserRole.MEMBER
                it[passwordHash] = "old-hash"
                it[salt] = ""
            }
            exec("UPDATE users SET legacy_note = 'preserve me' WHERE username = 'legacy'")
        }
        migrateSchema(db)
        transaction(db) {
            val index = Messages.indices.single { it.customName == "idx_messages_client_request_id" }
            execInBatch(index.dropStatement() + index.copy(customName = "old_request_key").createStatement())
        }
        migrateSchema(db)
        transaction(db) {
            assertTrue(ALL_SCHEMA_TABLES.all { it.exists() })
            val storedColumns = currentDialectMetadata.tableColumns(*ALL_SCHEMA_TABLES.toTypedArray())
            columns.forEach { column ->
                assertTrue(storedColumns[column.table].orEmpty().any { it.name.equals(column.name, true) }, "Missing ${column.name}")
            }
            assertTrue(storedColumns[Users].orEmpty().single { it.name.equals("password_hash", true) }.nullable)
            val storedIndices = currentDialectMetadata.existingIndices(*ALL_SCHEMA_TABLES.toTypedArray())
            indexes.forEach { index ->
                assertTrue(
                    storedIndices[index.table].orEmpty().any { it.unique == index.unique && it.columns == index.columns },
                    index.indexName,
                )
            }
            assertTrue(storedIndices[Users].orEmpty().any { it.indexName.equals("legacy_users_note_idx", true) })
            val uniqueRequestIndexes =
                storedIndices[Messages].orEmpty().filter {
                    it.unique && it.columns == listOf(Messages.senderId, Messages.conversationId, Messages.clientRequestId)
                }
            assertTrue(uniqueRequestIndexes.single().indexName.startsWith("old_request_key", ignoreCase = true))
            val value =
                exec("SELECT legacy_note, password_hash FROM users WHERE username = 'legacy'") { rows ->
                    assertTrue(rows.next())
                    val result = rows.getString(1) to rows.getString(2)
                    assertFalse(rows.next())
                    result
                }
            assertEquals("preserve me" to "old-hash", value)
        }
    }
}
