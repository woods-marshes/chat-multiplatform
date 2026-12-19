package com.github.woodsmarshes.chat.routes

import com.github.michaelbull.result.get
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBranch
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticlePublicationReceipt
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleRevision
import com.github.woodsmarshes.chat.core.contract.dto.article.CreateArticleBranchRequest
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.contract.dto.article.UpdateArticleRequest
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.repository.ArticleDataSourceImpl
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.service.ArticleService
import com.github.woodsmarshes.chat.utils.dbQuery
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid

class ArticleRoutesTest {
    private suspend fun registerToken(client: HttpClient): String {
        val suffix = Uuid.random().toString().take(8)
        val response =
            client.post("/v1/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(RegisterRequest("article-$suffix", "article-$suffix@test.local", "password-123"))
            }
        assertEquals(HttpStatusCode.OK, response.status)
        return response.body<AuthResponse>().accessToken
    }

    @Test
    fun listIsPublicWhileMutationsRequireAuthentication() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client =
                createClient {
                    install(ContentNegotiation) { json(ProjectJson) }
                }

            client.get("/v1/articles").apply {
                assertEquals(HttpStatusCode.OK, status)
            }

            client.post("/v1/articles/create-blank").apply {
                assertEquals(HttpStatusCode.Unauthorized, status)
            }
        }

    @Test
    fun authorRoundTripCreatesListsAndDeletes() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client =
                createClient {
                    install(ContentNegotiation) { json(ProjectJson) }
                }
            val token = registerToken(client)

            val created = client.post("/v1/articles/create-blank") { bearerAuth(token) }.body<Article>()

            client.get("/v1/articles/my") { bearerAuth(token) }.apply {
                assertEquals(HttpStatusCode.OK, status)
                val mine = body<List<ArticleListResponse>>()
                assertTrue(mine.any { it.id == created.id }, "created article must appear in the author's list")
            }

            client.delete("/v1/articles/${created.id}") { bearerAuth(token) }.apply {
                assertEquals(HttpStatusCode.NoContent, status)
            }

            client.get("/v1/articles/${created.id}").apply {
                assertEquals(HttpStatusCode.NotFound, status)
            }
        }

    @Test
    fun publicReadReturnsTheSameRevisionForTheAuthorAndOtherReaders() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val author = registerToken(client)
            val reader = registerToken(client)
            val content = JsonObject(emptyMap())
            val published =
                ArticleService(ArticleDataSourceImpl())
                    .createArticle(
                        client
                            .post("/v1/articles/create-blank") { bearerAuth(author) }
                            .body<Article>()
                            .author.id,
                        "Public title",
                        content,
                        null,
                        ArticleStatus.PUBLISHED,
                    ).get()!!
            val revision = assertNotNull(published.publishedRevisionId)
            val articlePath = "/v1/articles/${published.id}"
            val previewPath = "/v1/articles/my/${published.id}"
            dbQuery { Articles.update({ Articles.id eq published.id }) { it[title] = "Draft title" } }

            val anonymous = client.get(articlePath).body<Article>()
            val authorPublic = client.get(articlePath) { bearerAuth(author) }.body<Article>()
            assertEquals(anonymous, authorPublic)
            assertEquals(revision, anonymous.publishedRevisionId)
            assertEquals("Public title", anonymous.title)
            assertEquals("Draft title", client.get(previewPath) { bearerAuth(author) }.body<Article>().title)
            assertEquals(HttpStatusCode.NotFound, client.get(previewPath) { bearerAuth(reader) }.status)
        }

    @Test
    fun proposalStartsFromAStoredRevisionAndCannotBePublishedDirectly() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val owner = registerToken(client)
            val outsider = registerToken(client)
            val article = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()
            val otherArticle = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()
            val root = Uuid.random()
            dbQuery {
                ArticleRevisions.insert {
                    it[id] = root
                    it[articleId] = article.id
                    it[createdBy] = article.author.id
                    it[createdAt] = Clock.System.now()
                    it[snapshot] = PublishedArticle("Unpublished base", JsonObject(emptyMap()), null, null)
                    it[draftRoomId] = article.id
                    it[checkpointState] = ExposedBlob(byteArrayOf(0, 0))
                }
            }

            suspend fun fork(
                articleId: Uuid,
                token: String,
            ) = client.post("/v1/articles/$articleId/branches") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(CreateArticleBranchRequest(root, "Editorial proposal"))
            }

            assertEquals(HttpStatusCode.NotFound, fork(article.id, outsider).status)
            assertEquals(HttpStatusCode.NotFound, fork(otherArticle.id, owner).status)
            val proposal = fork(article.id, owner).body<ArticleBranch>()
            assertTrue(proposal.roomId != article.id)
            assertEquals(root, proposal.headRevisionId)
            val branches = client.get("/v1/articles/${article.id}/branches") { bearerAuth(owner) }.body<List<ArticleBranch>>()
            assertEquals(setOf(article.id, proposal.id), branches.map { it.id }.toSet())
            val proposalHead = Uuid.random()
            dbQuery {
                ArticleRevisions.insert {
                    it[id] = proposalHead
                    it[articleId] = article.id
                    it[createdBy] = article.author.id
                    it[createdAt] = Clock.System.now()
                    it[snapshot] = PublishedArticle("Proposal only", JsonObject(emptyMap()), null, null)
                    it[draftRoomId] = proposal.roomId
                    it[parentId] = root
                }
            }
            val read = "/v1/articles/${article.id}/revisions/$proposalHead"
            assertEquals(HttpStatusCode.NotFound, client.get(read) { bearerAuth(outsider) }.status)
            val revision = client.get(read) { bearerAuth(owner) }.body<ArticleRevision>()
            assertEquals(root, revision.parentId)
            assertEquals(
                HttpStatusCode.Conflict,
                client
                    .post("/v1/articles/${article.id}/publish") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(PublishArticleRevisionRequest(proposalHead, Uuid.random()))
                    }.status,
            )
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/${article.id}").status)
        }

    @Test
    fun publicationUsesTheExactCheckpointAndRejectsStaleOrRetiredRequests() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val owner = registerToken(client)
            val outsider = registerToken(client)
            val article = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()
            val unrelated = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()
            val room = article.id
            val first = Uuid.random()
            val second = Uuid.random()
            dbQuery {
                for ((revision, title) in listOf(first to "Includes the deletion", second to "Later write")) {
                    ArticleRevisions.insert {
                        it[id] = revision
                        it[articleId] = article.id
                        it[createdBy] = article.author.id
                        it[createdAt] = Clock.System.now()
                        it[snapshot] = PublishedArticle(title, JsonObject(emptyMap()), null, null)
                        it[draftRoomId] = room
                        it[checkpointRequestId] = Uuid.random()
                    }
                }
            }

            suspend fun publish(
                request: PublishArticleRevisionRequest,
                token: String = owner,
                id: Uuid = article.id,
            ) = client.post("/v1/articles/$id/publish") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(request)
            }

            val legacySave =
                client.put("/v1/articles/${article.id}") {
                    bearerAuth(owner)
                    contentType(ContentType.Application.Json)
                    setBody(UpdateArticleRequest(title = "Legacy overwrite", status = ArticleStatus.PUBLISHED))
                }
            assertEquals(HttpStatusCode.NotFound, legacySave.status)
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/${article.id}").status)

            val request = PublishArticleRevisionRequest(first, Uuid.random())
            assertEquals(HttpStatusCode.NotFound, publish(request, outsider).status)
            assertEquals(HttpStatusCode.NotFound, publish(request, id = unrelated.id).status)
            val response = publish(request)
            assertEquals(HttpStatusCode.OK, response.status)
            val receipt = response.body<ArticlePublicationReceipt>()
            assertEquals(receipt, publish(request).body<ArticlePublicationReceipt>())
            assertEquals(HttpStatusCode.Conflict, publish(request.copy(revisionId = second)).status)
            assertEquals(HttpStatusCode.Conflict, publish(PublishArticleRevisionRequest(second, Uuid.random())).status)
            assertEquals("Includes the deletion", client.get("/v1/articles/${article.id}").body<Article>().title)

            dbQuery { ArticleDraftRooms.update({ ArticleDraftRooms.id eq room }) { it[retiredAt] = Clock.System.now() } }
            assertEquals(HttpStatusCode.Conflict, publish(PublishArticleRevisionRequest(second, Uuid.random(), first)).status)
            assertEquals(first, client.get("/v1/articles/${article.id}").body<Article>().publishedRevisionId)
        }
}
