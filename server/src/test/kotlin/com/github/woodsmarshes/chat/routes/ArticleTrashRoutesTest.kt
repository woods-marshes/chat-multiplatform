package com.github.woodsmarshes.chat.routes

import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.service.ArticleTrashService
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

class ArticleTrashRoutesTest {
    private suspend fun HttpClient.registerToken(): String {
        val suffix = Uuid.random().toString().take(8)
        val response =
            post("/v1/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(RegisterRequest("trash-$suffix", "trash-$suffix@test.local", "password-123"))
            }
        assertEquals(HttpStatusCode.OK, response.status)
        return response.body<AuthResponse>().accessToken
    }

    @Test
    fun trashEndpointsRequireAuthentication() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/articles/trash").status)
            assertEquals(HttpStatusCode.Unauthorized, client.delete("/v1/articles/trash").status)
            assertEquals(HttpStatusCode.Unauthorized, client.delete("/v1/articles/trash/${Uuid.random()}").status)
            assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/articles/trash/${Uuid.random()}/restore").status)
        }

    @Test
    fun authorRoundTripListsPagesRestoresRejectsForeignersAndEmptiesTrash() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val alice = client.registerToken()
            val bob = client.registerToken()

            suspend fun create(token: String): Article = client.post("/v1/articles/create-blank") { bearerAuth(token) }.body()

            val a1 = create(alice)
            val a2 = create(alice)
            val a3 = create(alice)

            // A non-author gets the same 404 as a missing article and cannot trash it.
            assertEquals(HttpStatusCode.NotFound, client.delete("/v1/articles/${a1.id}") { bearerAuth(bob) }.status)
            assertEquals(HttpStatusCode.OK, client.get("/v1/articles/my/${a1.id}") { bearerAuth(alice) }.status)

            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/articles/${a1.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/articles/${a2.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/articles/${a3.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/${a1.id}").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/my/${a1.id}") { bearerAuth(alice) }.status)
            val mine = client.get("/v1/articles/my") { bearerAuth(alice) }.body<List<ArticleListResponse>>()
            assertTrue(mine.none { it.id == a1.id || it.id == a2.id || it.id == a3.id })

            val firstPage = client.get("/v1/articles/trash?limit=2") { bearerAuth(alice) }.body<ArticleTrashPage>()
            assertEquals(2, firstPage.items.size)
            val nextTime = assertNotNull(firstPage.nextBeforeDeletedAt)
            val nextId = assertNotNull(firstPage.nextBeforeId)
            for (item in firstPage.items) {
                assertTrue(item.id == a1.id || item.id == a2.id || item.id == a3.id)
                assertEquals(ArticleStatus.DRAFT, item.status)
                assertEquals("Untitled", item.title)
                assertEquals(30, item.remainingDays)
                assertEquals(item.deletedAt + 30.days, item.expiresAt)
            }
            val secondPage =
                client
                    .get("/v1/articles/trash?limit=2&beforeDeletedAt=$nextTime&beforeId=$nextId") {
                        bearerAuth(alice)
                    }.body<ArticleTrashPage>()
            assertEquals(1, secondPage.items.size)
            assertNull(secondPage.nextBeforeDeletedAt)
            assertNull(secondPage.nextBeforeId)
            val listedIds = firstPage.items.map { it.id } + secondPage.items.map { it.id }
            assertEquals(3, listedIds.size)
            assertEquals(setOf(a1.id, a2.id, a3.id), listedIds.toSet())
            assertTrue(
                client
                    .get("/v1/articles/trash") { bearerAuth(bob) }
                    .body<ArticleTrashPage>()
                    .items
                    .isEmpty(),
                "another user's trash must stay private",
            )

            // Repeating the move-to-trash call does not restart the retention timer.
            val beforeRetry =
                client
                    .get("/v1/articles/trash?limit=50") { bearerAuth(alice) }
                    .body<ArticleTrashPage>()
                    .items
                    .single { it.id == a1.id }
            delay(20)
            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/articles/${a1.id}") { bearerAuth(alice) }.status)
            val afterRetry =
                client
                    .get("/v1/articles/trash?limit=50") { bearerAuth(alice) }
                    .body<ArticleTrashPage>()
                    .items
                    .single { it.id == a1.id }
            assertEquals(beforeRetry.deletedAt, afterRetry.deletedAt)
            assertEquals(beforeRetry.expiresAt, afterRetry.expiresAt)

            // Restore is author-only and preserves the article; restoring an active article is 404.
            assertEquals(HttpStatusCode.NotFound, client.post("/v1/articles/trash/${a1.id}/restore") { bearerAuth(bob) }.status)
            val restored =
                client.post("/v1/articles/trash/${a1.id}/restore") { bearerAuth(alice) }.body<Article>()
            assertEquals(a1.id, restored.id)
            assertEquals(ArticleStatus.DRAFT, restored.status)
            assertNull(restored.deletedAt)
            assertEquals(HttpStatusCode.OK, client.get("/v1/articles/my/${a1.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.NotFound, client.post("/v1/articles/trash/${a1.id}/restore") { bearerAuth(alice) }.status)

            // Permanent delete requires ownership and an article already in trash.
            assertEquals(HttpStatusCode.NotFound, client.delete("/v1/articles/trash/${a1.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.OK, client.get("/v1/articles/my/${a1.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.NotFound, client.delete("/v1/articles/trash/${a2.id}") { bearerAuth(bob) }.status)
            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/articles/trash/${a2.id}") { bearerAuth(alice) }.status)
            // Repeating the permanent delete is a state-idempotent no-op with the same 404 as missing.
            assertEquals(HttpStatusCode.NotFound, client.delete("/v1/articles/trash/${a2.id}") { bearerAuth(alice) }.status)
            val afterPermanent =
                client.get("/v1/articles/trash") { bearerAuth(alice) }.body<ArticleTrashPage>()
            assertEquals(listOf(a3.id), afterPermanent.items.map { it.id })

            val emptied = client.delete("/v1/articles/trash") { bearerAuth(alice) }.body<ArticleTrashPurgeResult>()
            assertEquals(1, emptied.purgedCount)
            assertTrue(
                client
                    .get("/v1/articles/trash") { bearerAuth(alice) }
                    .body<ArticleTrashPage>()
                    .items
                    .isEmpty(),
            )
            val emptyAgain = client.delete("/v1/articles/trash") { bearerAuth(alice) }.body<ArticleTrashPurgeResult>()
            assertEquals(0, emptyAgain.purgedCount)
            assertEquals(HttpStatusCode.OK, client.get("/v1/articles/my/${a1.id}") { bearerAuth(alice) }.status)

            assertEquals(
                HttpStatusCode.BadRequest,
                client.get("/v1/articles/trash?beforeDeletedAt=oops&beforeId=${Uuid.random()}") { bearerAuth(alice) }.status,
            )
        }

    @Test
    fun expiredTrashIsHiddenAndRestoreIsRejectedWithGone() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val alice = client.registerToken()
            val bob = client.registerToken()
            val article = client.post("/v1/articles/create-blank") { bearerAuth(alice) }.body<Article>()

            val trashService = ArticleTrashService(ArticleTrashRepository())
            runBlocking {
                val result = trashService.moveToTrash(article.author.id, article.id, Clock.System.now() - 31.days)
                assertNull(result.getError())
            }

            val listed = client.get("/v1/articles/trash") { bearerAuth(alice) }.body<ArticleTrashPage>()
            assertTrue(listed.items.none { it.id == article.id }, "expired items must be filtered before the worker runs")
            assertEquals(HttpStatusCode.NotFound, client.post("/v1/articles/trash/${article.id}/restore") { bearerAuth(bob) }.status)
            val restore = client.post("/v1/articles/trash/${article.id}/restore") { bearerAuth(alice) }
            assertEquals(HttpStatusCode.Gone, restore.status)
            assertTrue(restore.bodyAsText().contains("TrashExpired"))
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/${article.id}").status)

            // An expired row is still a trash row: the owner may clear it manually while the worker catches up.
            assertEquals(HttpStatusCode.NoContent, client.delete("/v1/articles/trash/${article.id}") { bearerAuth(alice) }.status)
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/my/${article.id}") { bearerAuth(alice) }.status)
        }
}
