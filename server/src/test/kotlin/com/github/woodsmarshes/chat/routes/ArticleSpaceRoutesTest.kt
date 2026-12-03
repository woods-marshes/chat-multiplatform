package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftToken
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewDecision
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceTitle
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.utils.dbQuery
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.uuid.Uuid

class ArticleSpaceRoutesTest {
    @Test
    fun reviewedReleaseIsAtomicPinnedAndNotASecondStandalonePublication() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }

            suspend fun signUp(name: String): String =
                client
                    .post("/v1/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody(RegisterRequest(name, "$name@test.local", "password-123"))
                    }.body<AuthResponse>()
                    .accessToken
            val suffix = Uuid.random().toString().take(8)
            val owner = signUp("space-owner-$suffix")
            val reviewerName = "space-review-$suffix"
            val reviewer = signUp(reviewerName)
            val reader = signUp("space-reader-$suffix")

            suspend fun blank() = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()

            suspend fun commit(
                article: Article,
                title: String,
                standalone: Boolean = false,
            ): Uuid =
                dbQuery {
                    val now = Clock.System.now()
                    val parent =
                        ArticleBranches
                            .selectAll()
                            .where { ArticleBranches.id eq article.id }
                            .single()[ArticleBranches.headRevisionId]
                            ?.value
                    val revision =
                        ArticleRevisions
                            .insert {
                                it[articleId] = article.id
                                it[createdBy] = article.author.id
                                it[createdAt] = now
                                it[parentId] = parent
                                it[snapshot] =
                                    PublishedArticle(title, Json.parseToJsonElement("""{"type":"doc","content":[]}"""), null, null)
                                it[draftRoomId] = article.id
                            }[ArticleRevisions.id]
                            .value
                    ArticleBranches.update({ ArticleBranches.id eq article.id }) { it[headRevisionId] = revision }
                    if (standalone) {
                        Articles.update({ Articles.id eq article.id }) {
                            it[publishedRevisionId] = revision
                            it[publishedAt] = now
                        }
                    }
                    revision
                }
            val a = blank()
            val b = blank()
            val v1 = commit(a, "Install v1")
            val v2 = commit(a, "Install standalone v2", standalone = true)
            val guide = commit(b, "Private while draft")
            val space =
                client
                    .post("/v1/spaces") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SpaceTitle("Guide $suffix"))
                    }.body<SpaceSummary>()
            val base = "/v1/spaces/${space.id}"

            suspend fun workspace(token: String = owner) = client.get("$base/workspace") { bearerAuth(token) }.body<SpaceWorkspace>()

            suspend fun save(
                manifest: SpaceManifest,
                token: Uuid,
            ) = client.post("$base/draft") {
                bearerAuth(owner)
                contentType(ContentType.Application.Json)
                setBody(SaveSpaceDraft(token, manifest))
            }

            suspend fun submit(token: Uuid) =
                client.post("$base/review") {
                    bearerAuth(owner)
                    contentType(ContentType.Application.Json)
                    setBody(SpaceDraftToken(token))
                }

            suspend fun decide(
                release: Uuid,
                token: String,
            ) = client.post("$base/review/$release") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(SpaceReviewDecision(true))
            }

            suspend fun publish(release: Uuid) = client.post("$base/publish/$release") { bearerAuth(owner) }
            val group = SpaceEntry(Uuid.random(), "Start")
            val nested = SpaceEntry(Uuid.random(), "Nested", group.id)
            val first = SpaceEntry(Uuid.random(), "Install", group.id, a.id, v1)
            val second = SpaceEntry(Uuid.random(), "Usage", group.id, b.id, guide, listOf("browse-$suffix"))
            val initial = SpaceManifest(space.title, true, true, listOf(group, nested, first, second))
            val initialToken = assertNotNull(workspace().draftToken)
            assertEquals(
                HttpStatusCode.BadRequest,
                save(initial.copy(entries = listOf(group.copy(parentId = nested.id), nested)), initialToken).status,
            )
            val token = save(initial, initialToken).body<SpaceDraftToken>().token
            assertEquals(HttpStatusCode.Conflict, submit(initialToken).status)
            val firstRelease = submit(token).body<SpaceRelease>()
            assertEquals(
                HttpStatusCode.NoContent,
                client
                    .post("$base/members") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SpaceMember(reviewerName, SpaceRole.REVIEWER))
                    }.status,
            )
            assertNull(workspace(reviewer).draft)
            assertEquals(HttpStatusCode.NotFound, client.get("$base/chapters/${second.id}?releaseId=${firstRelease.id}").status)
            assertEquals(
                HttpStatusCode.NotFound,
                client
                    .get("$base/restricted/chapters/${second.id}?releaseId=${firstRelease.id}") {
                        bearerAuth(reader)
                    }.status,
            )
            assertEquals(
                guide,
                client
                    .get("$base/restricted/chapters/${second.id}?releaseId=${firstRelease.id}") {
                        bearerAuth(reviewer)
                    }.body<SpaceChapter>()
                    .article.publishedRevisionId,
            )
            assertEquals(HttpStatusCode.Forbidden, decide(firstRelease.id, owner).status)
            assertEquals(HttpStatusCode.OK, decide(firstRelease.id, reviewer).status)
            assertEquals(HttpStatusCode.OK, publish(firstRelease.id).status)
            val firstFeed =
                client
                    .get("/v1/article-feed?tag=browse-$suffix")
                    .body<ArticleFeedPage>()
                    .items
                    .single()
            assertEquals(second.id, firstFeed.entryId)
            assertEquals(
                v1,
                client
                    .get("$base/chapters/${first.id}")
                    .body<SpaceChapter>()
                    .article.publishedRevisionId,
            )
            assertEquals(v2, client.get("/v1/articles/${a.id}").body<Article>().publishedRevisionId)
            assertEquals(HttpStatusCode.NotFound, client.get("/v1/articles/${b.id}").status)

            val moved = initial.copy(entries = listOf(group, nested, second.copy(parentId = nested.id), first.copy(revisionId = v2)))
            val movedToken = save(moved, token).body<SpaceDraftToken>().token
            assertEquals(firstRelease.id, client.get(base).body<SpaceRelease>().id)
            val movedRelease = submit(movedToken).body<SpaceRelease>()
            assertEquals(HttpStatusCode.OK, decide(movedRelease.id, reviewer).status)
            val private = moved.copy(isPublic = false, discoverable = false)
            val privateToken = save(private, movedToken).body<SpaceDraftToken>().token
            assertEquals(HttpStatusCode.Conflict, publish(movedRelease.id).status)
            assertEquals(
                v1,
                client
                    .get("$base/chapters/${first.id}")
                    .body<SpaceChapter>()
                    .article.publishedRevisionId,
            )
            val movedAgainToken = save(moved, privateToken).body<SpaceDraftToken>().token
            val released = submit(movedAgainToken).body<SpaceRelease>()
            decide(released.id, reviewer)
            assertEquals(HttpStatusCode.OK, publish(released.id).status)
            assertEquals(
                firstFeed,
                client
                    .get("/v1/article-feed?tag=browse-$suffix")
                    .body<ArticleFeedPage>()
                    .items
                    .single(),
            )
            assertEquals(
                v2,
                client
                    .get("$base/chapters/${first.id}")
                    .body<SpaceChapter>()
                    .article.publishedRevisionId,
            )
            val feed = client.get("/v1/article-feed").body<ArticleFeedPage>().items
            assertEquals(1, feed.count { it.id == a.id })
            assertNull(feed.first { it.id == a.id }.spaceId)

            val hiddenToken =
                save(
                    private.copy(entries = listOf(group, nested, first.copy(revisionId = v2))),
                    movedAgainToken,
                ).body<SpaceDraftToken>().token
            val hidden = submit(hiddenToken).body<SpaceRelease>()
            decide(hidden.id, reviewer)
            assertEquals(HttpStatusCode.OK, publish(hidden.id).status)
            assertEquals(HttpStatusCode.NotFound, client.get(base).status)
            assertEquals(HttpStatusCode.NotFound, client.get("$base/chapters/${second.id}?releaseId=${released.id}").status)
            assertFalse(
                client
                    .get("/v1/article-feed?tag=browse-$suffix")
                    .body<ArticleFeedPage>()
                    .items
                    .any(),
            )
            assertEquals(b.id, client.get("/v1/articles/my/${b.id}") { bearerAuth(owner) }.body<Article>().id)
        }
}
