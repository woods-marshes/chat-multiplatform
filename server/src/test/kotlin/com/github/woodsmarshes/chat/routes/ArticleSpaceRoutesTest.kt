package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationAction
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleShareConversation
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftToken
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewDecision
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceStatus
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceTitle
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.RegisterRequest
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.Conversation
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationMessages
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.Messages
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.utils.dbQuery
import io.ktor.client.HttpClient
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
import kotlin.test.assertTrue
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
                                    PublishedArticle(
                                        title,
                                        Json.parseToJsonElement(
                                            """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":"intro"},
                                          "content":[{"type":"text","text":"$title"}]}]}""",
                                        ),
                                        null,
                                        null,
                                    )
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
            val annotationBase = "/v1/annotations?articleId=${a.id}"
            val independent = "$annotationBase&revisionId=$v2"
            val chapterMarks = "$annotationBase&revisionId=$v1&spaceId=${space.id}&entryId=${first.id}&releaseId=${firstRelease.id}"
            val reviewMarks = "$chapterMarks&review=true"
            val discussion = checkVisibility(client, independent, chapterMarks, reviewMarks, owner, reviewer, reader)
            checkArticleInteractions(client, independent, owner, reader)
            checkForward(client, independent, owner, reader)
            assertEquals(HttpStatusCode.Forbidden, decide(firstRelease.id, owner).status)
            assertEquals(HttpStatusCode.OK, decide(firstRelease.id, reviewer).status)
            assertEquals(HttpStatusCode.OK, publish(firstRelease.id).status)
            assertEquals(emptyList(), client.get(chapterMarks).body<AnnotationView>().annotations)
            checkReplies(client, chapterMarks, owner, reader, discussion)
            val firstFeed =
                client
                    .get("/v1/article-feed?tag=browse-$suffix")
                    .body<ArticleFeedPage>()
                    .items
                    .single()
            assertEquals(second.id, firstFeed.entryId)
            val after =
                client
                    .get(
                        "/v1/article-feed?tag=browse-$suffix&beforeTime=${firstFeed.publishedAt}&beforeId=${firstFeed.id}",
                    ).body<ArticleFeedPage>()
            assertEquals(emptyList(), after.items)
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
            assertEquals(HttpStatusCode.NotFound, client.get(chapterMarks).status)
            assertEquals(HttpStatusCode.NotFound, client.get(reviewMarks) { bearerAuth(reviewer) }.status)
            assertEquals(
                1,
                client
                    .get(independent)
                    .body<AnnotationView>()
                    .annotations
                    .count { !it.fullArticle },
            )
            verifyPrivateOrigins(client, base, annotationBase, hidden, owner, first.id, v2)
            assertEquals(b.id, client.get("/v1/articles/my/${b.id}") { bearerAuth(owner) }.body<Article>().id)
        }

    @Test
    fun versionChoicesCarryReadableLabelsAndThePublishedFlag() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val suffix = Uuid.random().toString().take(8)
            val owner =
                client
                    .post("/v1/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody(RegisterRequest("choices-owner-$suffix", "choices-$suffix@test.local", "password-123"))
                    }.body<AuthResponse>()
                    .accessToken

            val article = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()

            suspend fun commit(
                title: String,
                standalone: Boolean,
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
                                    PublishedArticle(
                                        title,
                                        Json.parseToJsonElement(
                                            """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":"intro"},
                                          "content":[{"type":"text","text":"$title"}]}]}""",
                                        ),
                                        null,
                                        null,
                                    )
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

            val older = commit("Choices v1", standalone = false)
            val published = commit("Choices standalone v2", standalone = true)
            val space =
                client
                    .post("/v1/spaces") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SpaceTitle("Choices $suffix"))
                    }.body<SpaceSummary>()

            val choices = client.get("/v1/spaces/${space.id}/choices") { bearerAuth(owner) }.body<List<SpaceArticleChoice>>()

            // Both versions of the chain are offered, newest first, and every version is readable
            // without exposing a raw revision id.
            assertEquals(listOf(published, older), choices.map { it.revisionId })
            assertEquals(listOf("Choices standalone v2", "Choices v1"), choices.map { it.title })
            assertTrue(choices.all { it.createdAt != null }, "every version must carry its save time")
            assertEquals(listOf(true, false), choices.map { it.published })
            assertTrue(choices.all { it.articleId == article.id })
        }

    @Test
    fun bookSummaryDraftPreviewStaleReviewAndStandaloneFeed() =
        testApplication {
            environment { config = ApplicationConfig("application-test.conf") }
            val client = createClient { install(ContentNegotiation) { json(ProjectJson) } }
            val suffix = Uuid.random().toString().take(8)

            suspend fun signUp(name: String): String =
                client
                    .post("/v1/auth/register") {
                        contentType(ContentType.Application.Json)
                        setBody(RegisterRequest(name, "$name@test.local", "password-123"))
                    }.body<AuthResponse>()
                    .accessToken
            val ownerName = "book-owner-$suffix"
            val owner = signUp(ownerName)
            val other = signUp("book-other-$suffix")

            suspend fun blank() = client.post("/v1/articles/create-blank") { bearerAuth(owner) }.body<Article>()

            suspend fun commit(
                article: Article,
                title: String,
                standalone: Boolean,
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
                                    PublishedArticle(
                                        title,
                                        Json.parseToJsonElement(
                                            """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":"intro"},
                                              "content":[{"type":"text","text":"$title"}]}]}""",
                                        ),
                                        null,
                                        null,
                                    )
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

            val chapterArticle = blank()
            val chapterRevision = commit(chapterArticle, "Chapter v1", standalone = false)
            val standaloneArticle = blank()
            val feedTag = "booktag-$suffix"
            commit(standaloneArticle, "Standalone story", standalone = true)
            dbQuery {
                Articles.update({ Articles.id eq standaloneArticle.id }) { it[Articles.tags] = listOf(feedTag) }
            }
            val space =
                client
                    .post("/v1/spaces") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SpaceTitle("Book $suffix"))
                    }.body<SpaceSummary>()
            assertEquals(SpaceStatus.DRAFT, space.status)
            assertEquals(ownerName, space.owner?.username)
            val base = "/v1/spaces/${space.id}"

            suspend fun workspace() = client.get("$base/workspace") { bearerAuth(owner) }.body<SpaceWorkspace>()

            suspend fun mine() = client.get("/v1/spaces/mine") { bearerAuth(owner) }.body<List<SpaceSummary>>().single { it.id == space.id }

            val volume = SpaceEntry(Uuid.random(), "Volume 1")
            val chapter = SpaceEntry(Uuid.random(), "Opening", volume.id, chapterArticle.id, chapterRevision, listOf(feedTag))
            val description = "A short description"
            val manifest =
                SpaceManifest(
                    title = "Book $suffix",
                    isPublic = true,
                    discoverable = true,
                    entries = listOf(volume, chapter),
                    description = description,
                )
            val token =
                client
                    .post("$base/draft") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SaveSpaceDraft(checkNotNull(workspace().draftToken), manifest))
                    }.body<SpaceDraftToken>()
                    .token
            val summary = mine()
            assertEquals(description, summary.description)
            assertEquals(1, summary.chapterCount)
            assertEquals(1, summary.volumeCount)
            assertEquals(SpaceStatus.DRAFT, summary.status)
            assertEquals(ownerName, summary.owner?.username)
            assertNotNull(summary.updatedAt)

            val preview =
                client.get("$base/draft/chapters/${chapter.id}") { bearerAuth(owner) }.body<SpaceDraftChapter>()
            assertEquals("Chapter v1", preview.article.title)
            assertEquals(chapter, preview.entry)
            assertEquals(HttpStatusCode.NotFound, client.get("$base/draft/chapters/${chapter.id}") { bearerAuth(other) }.status)

            val review =
                client
                    .post("$base/review") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SpaceDraftToken(token))
                    }.body<SpaceRelease>()
            assertEquals(SpaceStatus.IN_REVIEW, mine().status)
            assertFalse(workspace().reviewStale)

            val updatedDescription = "Updated description"
            val newToken =
                client
                    .post("$base/draft") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SaveSpaceDraft(token, manifest.copy(description = updatedDescription)))
                    }.body<SpaceDraftToken>()
                    .token
            val stale = workspace()
            assertTrue(stale.reviewStale)
            assertEquals(updatedDescription, stale.draft?.description)
            assertEquals(HttpStatusCode.Conflict, decide(client, base, review.id, owner).status)

            val second =
                client
                    .post("$base/review") {
                        bearerAuth(owner)
                        contentType(ContentType.Application.Json)
                        setBody(SpaceDraftToken(newToken))
                    }.body<SpaceRelease>()
            assertEquals(HttpStatusCode.OK, decide(client, base, second.id, owner).status)
            assertEquals(SpaceStatus.APPROVED, mine().status)
            assertEquals(HttpStatusCode.OK, client.post("$base/publish/${second.id}") { bearerAuth(owner) }.status)
            val published = mine()
            assertEquals(SpaceStatus.PUBLISHED, published.status)
            assertTrue(published.isPublic)
            assertTrue(published.discoverable)

            val publicSummary = client.get("/v1/spaces").body<List<SpaceSummary>>().single { it.id == space.id }
            assertEquals(updatedDescription, publicSummary.description)
            assertNull(publicSummary.role)
            assertEquals(ownerName, publicSummary.owner?.username)
            assertEquals(1, publicSummary.chapterCount)

            val normalFeed = client.get("/v1/article-feed?tag=$feedTag").body<ArticleFeedPage>().items
            assertTrue(normalFeed.any { it.id == standaloneArticle.id && it.spaceId == null })
            assertTrue(normalFeed.any { it.id == chapterArticle.id && it.spaceId == space.id })
            val standaloneFeed =
                client.get("/v1/article-feed?tag=$feedTag&standalone=true").body<ArticleFeedPage>().items
            assertEquals(listOf(standaloneArticle.id), standaloneFeed.map { it.id })

            val chapterUrl =
                "/v1/annotations?articleId=${chapterArticle.id}&revisionId=$chapterRevision" +
                    "&spaceId=${space.id}&entryId=${chapter.id}&releaseId=${second.id}"
            assertEquals(
                HttpStatusCode.OK,
                annotate(client, chapterUrl, other, AnnotationCommand(Uuid.random(), AnnotationAction.SAVE)).status,
            )
            val bookmark =
                client.get("/v1/article-bookmarks") { bearerAuth(other) }.body<List<ArticleBookmark>>().single()
            assertEquals(chapter.label, bookmark.title)
            assertEquals("Book $suffix", bookmark.spaceTitle)
            assertEquals(ownerName, bookmark.authorName)
            assertEquals(chapter.id, bookmark.entryId)
        }

    private suspend fun decide(
        client: HttpClient,
        base: String,
        release: Uuid,
        token: String,
    ): io.ktor.client.statement.HttpResponse =
        client.post("$base/review/$release") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(SpaceReviewDecision(true))
        }

    private suspend fun verifyPrivateOrigins(
        client: HttpClient,
        base: String,
        annotations: String,
        hidden: SpaceRelease,
        owner: String,
        entry: Uuid,
        revision: Uuid,
    ) {
        val space = base.substringAfterLast('/')
        val query = "$annotations&revisionId=$revision&spaceId=$space&entryId=$entry"
        val hid = "$query&releaseId=${hidden.id}"
        val command =
            AnnotationCommand(Uuid.random(), AnnotationAction.DISCUSS, selection = TextSelection(0, 0, 7, "Install"), text = "Private only")
        assertEquals(HttpStatusCode.OK, annotate(client, hid, owner, command).status)

        suspend fun workspace() = client.get("$base/workspace") { bearerAuth(owner) }.body<SpaceWorkspace>()
        val changed =
            client
                .post("$base/draft") {
                    bearerAuth(owner)
                    contentType(ContentType.Application.Json)
                    setBody(SaveSpaceDraft(checkNotNull(workspace().draftToken), hidden.manifest.copy(isPublic = true)))
                }.body<SpaceDraftToken>()
        val review =
            client
                .post("$base/review") {
                    bearerAuth(owner)
                    contentType(ContentType.Application.Json)
                    setBody(changed)
                }.body<SpaceRelease>()
        val assigned = workspace().members.single { it.role == SpaceRole.REVIEWER }
        client.post("$base/members") {
            bearerAuth(owner)
            contentType(ContentType.Application.Json)
            setBody(SpaceMember(assigned.username, null))
        }
        val approved =
            client.post("$base/review/${review.id}") {
                bearerAuth(owner)
                contentType(ContentType.Application.Json)
                setBody(SpaceReviewDecision(true))
            }
        assertEquals(HttpStatusCode.OK, approved.status)
        assertEquals(HttpStatusCode.OK, client.post("$base/publish/${review.id}") { bearerAuth(owner) }.status)
        val visible = client.get("$query&releaseId=${review.id}").body<AnnotationView>().annotations
        assertEquals(emptyList(), visible.flatMap { it.messages }.filter { it.text == "Private only" })
        assertEquals(HttpStatusCode.NotFound, client.get(hid).status)
    }

    private suspend fun checkForward(
        client: HttpClient,
        relative: String,
        owner: String,
        reader: String,
    ) {
        val chat =
            client
                .post("/v1/conversations") {
                    bearerAuth(owner)
                    contentType(ContentType.Application.Json)
                    setBody("""{"type":"GROUP","name":"Article share"}""")
                }.body<Conversation>()
        val choices = client.get("/v1/article-share-conversations") { bearerAuth(owner) }.body<List<ArticleShareConversation>>()
        assertEquals(chat.id, choices.single { it.title == "Article share" }.id)
        val request = AnnotationCommand(Uuid.random(), AnnotationAction.FORWARD, conversationId = chat.id)
        val url = "http://localhost$relative"
        assertEquals(HttpStatusCode.Forbidden, annotate(client, url, reader, request).status)
        assertEquals(HttpStatusCode.OK, annotate(client, url, owner, request).status)
        assertEquals(HttpStatusCode.OK, annotate(client, url, owner, request).status)
        val changed = request.copy(conversationId = Uuid.random())
        assertEquals(HttpStatusCode.Conflict, annotate(client, url, owner, changed).status)
        val count = dbQuery { Messages.selectAll().where { Messages.clientRequestId eq request.requestId }.count() }
        assertEquals(1L, count)
    }

    private suspend fun checkArticleInteractions(
        client: HttpClient,
        url: String,
        owner: String,
        reader: String,
    ) {
        suspend fun send(
            actor: String,
            action: AnnotationAction,
            thread: Uuid? = null,
            text: String? = null,
        ) = annotate(client, url, actor, AnnotationCommand(Uuid.random(), action, threadId = thread, text = text))
        assertEquals(1L, send(reader, AnnotationAction.LIKE).body<AnnotationView>().likes)
        assertEquals(1L, send(reader, AnnotationAction.LIKE).body<AnnotationView>().likes)
        assertEquals(0L, send(reader, AnnotationAction.UNLIKE).body<AnnotationView>().likes)
        assertEquals(true, send(reader, AnnotationAction.SAVE).body<AnnotationView>().saved)
        assertFalse(client.get(url) { bearerAuth(owner) }.body<AnnotationView>().saved)
        assertEquals(1, client.get("/v1/article-bookmarks") { bearerAuth(reader) }.body<List<ArticleBookmark>>().size)
        assertEquals(emptyList(), client.get("/v1/article-bookmarks") { bearerAuth(owner) }.body<List<ArticleBookmark>>())
        assertEquals(false, send(reader, AnnotationAction.UNSAVE).body<AnnotationView>().saved)
        val mark =
            send(reader, AnnotationAction.COMMENT, text = "Full article comment").body<AnnotationView>().annotations.single {
                it.fullArticle
            }
        val source = url.substringBefore('?') + "/${mark.id}/replies?" + url.substringAfter('?')
        assertEquals(
            "Full article comment",
            client
                .get(source)
                .body<AnnotationReplies>()
                .messages
                .single()
                .text,
        )
        dbQuery {
            val author =
                ArticleAnnotationMessages
                    .selectAll()
                    .where { ArticleAnnotationMessages.thread eq mark.id }
                    .single()
                    .get(ArticleAnnotationMessages.author)
            repeat(41) { index ->
                ArticleAnnotationMessages.insert {
                    it[thread] = mark.id
                    it[ArticleAnnotationMessages.author] = author
                    it[body] = "Reply $index"
                }
            }
        }
        val latest = client.get(source).body<AnnotationReplies>()
        assertEquals(40, latest.messages.size)
        val preview =
            client
                .get(url)
                .body<AnnotationView>()
                .annotations
                .single { it.id == mark.id }
        assertEquals(42, preview.messageCount)
        assertEquals(1, preview.commenters.size)
        assertEquals(latest.messages, preview.messages)
        assertEquals(latest.next, preview.olderMessage)
        val older = client.get("$source&beforeMessage=${assertNotNull(latest.next)}").body<AnnotationReplies>()
        assertEquals(listOf("Full article comment", "Reply 0"), older.messages.map { it.text })
        assertNull(mark.position)
        assertEquals("Full article comment", mark.messages.single().text)
        assertEquals(HttpStatusCode.Forbidden, send(reader, AnnotationAction.HIDE, mark.id).status)
        assertEquals(HttpStatusCode.OK, send(reader, AnnotationAction.REPORT, mark.id).status)
        assertEquals(HttpStatusCode.OK, send(reader, AnnotationAction.REPORT, mark.id).status)
        assertEquals(
            1,
            client
                .get(url) { bearerAuth(owner) }
                .body<AnnotationView>()
                .annotations
                .single { it.id == mark.id }
                .reportCount,
        )
        assertEquals(HttpStatusCode.OK, send(owner, AnnotationAction.HIDE, mark.id).status)
        assertFalse(
            client
                .get(url)
                .body<AnnotationView>()
                .annotations
                .any { it.id == mark.id },
        )
        assertEquals(HttpStatusCode.OK, send(owner, AnnotationAction.RESTORE, mark.id).status)
        assertEquals(
            true,
            client
                .get(url)
                .body<AnnotationView>()
                .annotations
                .any { it.id == mark.id },
        )
        val request = AnnotationCommand(Uuid.random(), AnnotationAction.DELETE, threadId = mark.id, messageId = mark.messages.single().id)
        assertEquals(HttpStatusCode.OK, annotate(client, url, reader, request).status)
    }

    private suspend fun checkVisibility(
        client: HttpClient,
        independent: String,
        chapterMarks: String,
        reviewMarks: String,
        owner: String,
        reviewer: String,
        reader: String,
    ): AnnotationCommand {
        val selected = TextSelection(0, 0, 7, "Install")
        val highlight = AnnotationCommand(Uuid.random(), AnnotationAction.HIGHLIGHT, selection = selected)
        val discussion = AnnotationCommand(Uuid.random(), AnnotationAction.DISCUSS, selection = selected, text = "Question")
        assertEquals(HttpStatusCode.OK, annotate(client, independent, owner, highlight).status)
        assertEquals(HttpStatusCode.OK, annotate(client, independent, owner, highlight).status)
        assertEquals(HttpStatusCode.OK, annotate(client, independent, owner, highlight.copy(requestId = Uuid.random())).status)
        val shared = client.get(independent).body<AnnotationView>()
        assertFalse(shared.canWrite)
        assertEquals(1, shared.annotations.size)
        assertEquals(
            shared.annotations.single().id,
            client
                .get(independent) { bearerAuth(reader) }
                .body<AnnotationView>()
                .annotations
                .single()
                .id,
        )
        assertEquals(HttpStatusCode.NotFound, client.get(chapterMarks).status)
        assertEquals(HttpStatusCode.NotFound, client.get(reviewMarks).status)
        assertEquals(HttpStatusCode.OK, annotate(client, reviewMarks, reviewer, discussion).status)
        assertEquals(HttpStatusCode.NotFound, client.get(reviewMarks) { bearerAuth(reader) }.status)
        return discussion
    }

    private suspend fun checkReplies(
        client: HttpClient,
        chapterMarks: String,
        owner: String,
        reader: String,
        discussion: AnnotationCommand,
    ) {
        val publicDiscussion = discussion.copy(requestId = Uuid.random())
        val thread = annotate(client, chapterMarks, reader, publicDiscussion).body<AnnotationView>().annotations.single()
        val originalMessage = thread.messages.single().id
        val reply = AnnotationCommand(Uuid.random(), AnnotationAction.REPLY, threadId = thread.id, text = "Reply")
        assertEquals(
            2,
            annotate(client, chapterMarks, owner, reply)
                .body<AnnotationView>()
                .annotations
                .single()
                .messages.size,
        )
        assertEquals(
            2,
            annotate(client, chapterMarks, owner, reply)
                .body<AnnotationView>()
                .annotations
                .single()
                .messages.size,
        )
        val delete = AnnotationCommand(Uuid.random(), AnnotationAction.DELETE, threadId = thread.id, messageId = originalMessage)
        assertEquals(HttpStatusCode.Forbidden, annotate(client, chapterMarks, owner, delete).status)
        val remaining =
            annotate(client, chapterMarks, reader, delete)
                .body<AnnotationView>()
                .annotations
                .single()
                .messages
        assertNull(remaining.first().text)
        assertEquals("Reply", remaining.last().text)
        val resolve = AnnotationCommand(Uuid.random(), AnnotationAction.RESOLVE, threadId = thread.id)
        assertEquals(
            true,
            annotate(client, chapterMarks, owner, resolve)
                .body<AnnotationView>()
                .annotations
                .single()
                .resolved,
        )
        val reopen = AnnotationCommand(Uuid.random(), AnnotationAction.REOPEN, threadId = thread.id)
        assertEquals(
            false,
            annotate(client, chapterMarks, reader, reopen)
                .body<AnnotationView>()
                .annotations
                .single()
                .resolved,
        )
    }

    suspend fun annotate(
        client: HttpClient,
        url: String,
        token: String,
        request: AnnotationCommand,
    ) = client.post(url) {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(request)
    }
}
