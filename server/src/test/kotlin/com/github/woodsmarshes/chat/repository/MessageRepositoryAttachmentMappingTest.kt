package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageContent
import com.github.woodsmarshes.chat.core.model.MessageRenderType
import com.github.woodsmarshes.chat.core.model.PrivateMetadata
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.model.error.MessageError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.database.schema.ALL_SCHEMA_TABLES
import com.github.woodsmarshes.chat.repository.database.schema.Conversations
import com.github.woodsmarshes.chat.repository.database.schema.Messages
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.connectToH2Database
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class MessageRepositoryAttachmentMappingTest {
    private val database = connectToH2Database()
    private val repository = MessageDataSourceImpl()

    private val senderId = Uuid.random()
    private val conversationA = Uuid.random()
    private val conversationB = Uuid.random()
    private val now =
        kotlin.time.Clock.System
            .now()

    @BeforeTest
    fun seed() {
        runBlocking {
            transaction(database) {
                SchemaUtils.create(*ALL_SCHEMA_TABLES.toTypedArray())
                Users.insert {
                    it[id] = senderId
                    it[username] = "sender-$senderId"
                    it[email] = "sender-$senderId@test.local"
                    it[passwordHash] = "hash"
                    it[salt] = ""
                    it[role] = UserRole.MEMBER
                    it[createdAt] = now
                    it[updatedAt] = now
                }
                listOf(conversationA, conversationB).forEach { id ->
                    Conversations.insert {
                        it[this.id] = id
                        it[type] = ConversationType.PRIVATE
                        it[metadata] = PrivateMetadata()
                        it[createdAt] = now
                        it[updatedAt] = now
                    }
                }
            }
        }
    }

    @AfterTest
    fun tearDown() {
        runBlocking {
            transaction(database) {
                Messages.deleteWhere { Messages.conversationId inList listOf(conversationA, conversationB) }
                Conversations.deleteWhere { Conversations.id inList listOf(conversationA, conversationB) }
                Users.deleteWhere { Users.id eq senderId }
            }
        }
    }

    private fun fileContent(url: String): MessageContent =
        FileContent(url = url, fileName = "report.pdf", mimeType = "application/pdf", size = 3)

    private fun referencingConversations(fileName: String): List<Uuid> =
        transaction(database) {
            Messages
                .selectAll()
                .where { Messages.attachmentKey eq fileName }
                .map { it[Messages.conversationId].value }
        }

    @Test
    fun sendingAFileMessageDerivesTheAttachmentKey() {
        runBlocking {
            val url = "/v1/files/content/report-${Uuid.random()}.pdf"

            val inserted =
                repository.insertMessage(
                    conversationId = conversationA,
                    senderId = senderId,
                    content = fileContent(url),
                    category = MessageCategory.NORMAL,
                    renderType = MessageRenderType.FILE,
                )
            kotlin.test.assertNotNull(inserted)

            assertEquals(listOf(conversationA), referencingConversations(url.substringAfterLast('/')))
        }
    }

    @Test
    fun forwardingRetainsAReferenceInBothConversations() {
        runBlocking {
            val url = "/v1/files/content/forwarded-${Uuid.random()}.pdf"
            val fileName = url.substringAfterLast('/')

            repository.insertMessage(
                conversationId = conversationA,
                senderId = senderId,
                content = fileContent(url),
                category = MessageCategory.NORMAL,
                renderType = MessageRenderType.FILE,
            )
            repository.insertMessage(
                conversationId = conversationB,
                senderId = senderId,
                content = fileContent(url),
                category = MessageCategory.NORMAL,
                renderType = MessageRenderType.FILE,
            )

            assertEquals(setOf(conversationA, conversationB), referencingConversations(fileName).toSet())
        }
    }

    @Test
    fun textMentioningAnAttachmentUrlIsNotAReference() {
        runBlocking {
            repository.insertMessage(
                conversationId = conversationA,
                senderId = senderId,
                content = TextContent(text = "/v1/files/content/file_a.pdf"),
                category = MessageCategory.NORMAL,
                renderType = MessageRenderType.TEXT,
            )

            assertFalse(repository.hasLiveAttachmentReference("file_a.pdf"))
        }
    }

    @Test
    fun withdrawalClearsTheKeyWithoutConfusingSimilarFileNames() {
        runBlocking {
            val message =
                assertNotNull(
                    repository.insertMessage(
                        conversationA,
                        senderId,
                        fileContent("/v1/files/content/file_a.pdf"),
                        MessageCategory.NORMAL,
                        MessageRenderType.FILE,
                    ),
                ).first
            assertTrue(repository.hasLiveAttachmentReference("file_a.pdf"))
            assertFalse(repository.hasLiveAttachmentReference("fileXa.pdf"))
            assertTrue(repository.revokeMessage(message.id))
            val row = transaction(database) { Messages.selectAll().where { Messages.id eq message.id }.single() }
            assertNull(row[Messages.attachmentKey])
            assertEquals(TextContent(""), row[Messages.content])
            assertFalse(repository.hasLiveAttachmentReference("file_a.pdf"))
        }
    }

    @Test
    fun invalidMediaKeysAreRejectedBeforeInsert() {
        runBlocking {
            for (key in listOf("a".repeat(81), "_file.jpg", "file..jpg", "file.jpg?variant=preview", "file%25.jpg")) {
                val failure =
                    assertFailsWith<AppException> {
                        repository.insertMessage(
                            conversationA,
                            senderId,
                            fileContent("/v1/files/content/$key"),
                            MessageCategory.NORMAL,
                            MessageRenderType.FILE,
                        )
                    }
                assertEquals(MessageError.InvalidContent, failure.error)
            }
            assertTrue(repository.getHistory(conversationA, 10).isEmpty())
        }
    }
}
