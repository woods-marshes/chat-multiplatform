package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.dto.article.TextSelection
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.repository.ArticleDataSourceImpl
import com.github.woodsmarshes.chat.repository.ArticleImageReferenceRepository
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationMessages
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationReports
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationRequests
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotations
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftMigrationCandidates
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleReactions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceDetachedEntries
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceFeed
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceReleases
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaces
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.YjsDocuments
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.support.createBook
import com.github.woodsmarshes.chat.support.createPublished
import com.github.woodsmarshes.chat.support.sampleDoc
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleTrashCleanupDatabaseTest {
    private val articleRepository = ArticleDataSourceImpl()
    private val trashService = ArticleTrashService(ArticleTrashRepository())
    private val articleService = ArticleService(articleRepository, trashService)
    private val spaces = ArticleSpaceRepository()

    @BeforeTest
    fun freshDatabase() {
        TestDb.reset()
    }

    @Test
    fun permanentDeletionCleansEveryDependentTableAndKeepsUnrelatedBooksAnnotationsAndImageReferences(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val bob = TestDb.user("bob")
            val target = articleService.createPublished(alice, "target")
            val keeper = articleService.createPublished(alice, "keeper")
            val bobKeeper = articleService.createPublished(bob, "bob-keeper")
            val now = Instant.parse("2026-03-01T12:00:00Z")
            val group = SpaceEntry(Uuid.random(), "Volume")
            val entryTarget =
                SpaceEntry(
                    Uuid.random(),
                    "Target chapter",
                    parentId = group.id,
                    articleId = target.id,
                    revisionId = target.publishedRevisionId,
                )
            val entryKeep =
                SpaceEntry(
                    Uuid.random(),
                    "Keep chapter",
                    parentId = group.id,
                    articleId = keeper.id,
                    revisionId = keeper.publishedRevisionId,
                )
            val book = spaces.createBook(alice, "Shared Book", listOf(group, entryTarget, entryKeep))
            val release = spaces.submit(book.id, alice, book.token)
            val targetRevision = checkNotNull(target.publishedRevisionId)
            val keepRevision = checkNotNull(keeper.publishedRevisionId)
            val bobRevision = checkNotNull(bobKeeper.publishedRevisionId)
            val targetImage = "${Uuid.random()}.png"
            val keepImage = "${Uuid.random()}.png"
            dbQuery {
                Articles.update({ Articles.id eq target.id }) {
                    it[coverImage] = "/uploads/article/$targetImage"
                }
                Articles.update({ Articles.id eq keeper.id }) {
                    it[coverImage] = "/uploads/article/$keepImage"
                }
            }
            trashService.moveToTrash(alice, target.id, now).get()

            val targetScopes =
                listOf(
                    "article:${target.id}",
                    "chapter:${book.id}:${entryTarget.id}:${target.id}",
                    "review:${book.id}:${entryTarget.id}:${release.id}",
                )
            val keepScopes =
                listOf(
                    "article:${keeper.id}",
                    "chapter:${book.id}:${entryKeep.id}:${keeper.id}",
                    "review:${book.id}:${entryKeep.id}:${release.id}",
                )
            val removedThreads = mutableListOf<Uuid>()
            val keptThreads = mutableListOf<Uuid>()
            val keptRequests = mutableListOf<String>()
            dbQuery {
                fun thread(
                    scope: String,
                    revision: Uuid,
                ): Uuid =
                    ArticleAnnotations
                        .insert {
                            it[ArticleAnnotations.scope] = scope
                            it[ArticleAnnotations.author] = alice
                            it[ArticleAnnotations.original] = TextAnchor(revision, selection = TextSelection(0, 0, 5, "hello"))
                            it[ArticleAnnotations.anchors] = emptyList()
                            it[ArticleAnnotations.discussion] = true
                        }[ArticleAnnotations.id]
                        .value

                fun message(
                    threadId: Uuid,
                    body: String,
                ) {
                    ArticleAnnotationMessages.insert {
                        it[ArticleAnnotationMessages.thread] = threadId
                        it[ArticleAnnotationMessages.author] = bob
                        it[ArticleAnnotationMessages.body] = body
                    }
                }

                fun report(threadId: Uuid) {
                    ArticleAnnotationReports.insert {
                        it[ArticleAnnotationReports.thread] = threadId
                        it[ArticleAnnotationReports.actor] = bob
                    }
                }

                fun reaction(scope: String) {
                    for (kind in listOf("like", "save")) {
                        ArticleReactions.insert {
                            it[ArticleReactions.scope] = scope
                            it[ArticleReactions.actor] = bob
                            it[ArticleReactions.kind] = kind
                        }
                    }
                }

                fun request(
                    actor: Uuid,
                    targetPath: String,
                ) {
                    ArticleAnnotationRequests.insert {
                        it[ArticleAnnotationRequests.actor] = actor
                        it[ArticleAnnotationRequests.request] = Uuid.random()
                        it[ArticleAnnotationRequests.target] = targetPath
                        it[ArticleAnnotationRequests.digest] = "digest"
                    }
                }

                val targetArticleScope = targetScopes[0]
                val targetChapterScope = targetScopes[1]
                val targetReviewScope = targetScopes[2]
                for (scope in targetScopes) {
                    val threadId = thread(scope, targetRevision)
                    removedThreads += threadId
                    message(threadId, "target message")
                    report(threadId)
                    reaction(scope)
                }
                for (scope in keepScopes) {
                    val threadId = thread(scope, keepRevision)
                    keptThreads += threadId
                    message(threadId, "keeper message")
                    report(threadId)
                    reaction(scope)
                }
                request(alice, "$targetArticleScope:$targetRevision")
                request(bob, "forward:$targetArticleScope:$targetRevision")
                request(alice, "$targetChapterScope:$targetRevision")
                request(bob, "forward:$targetChapterScope:$targetRevision")
                request(alice, "$targetReviewScope:$targetRevision")
                request(bob, "forward:$targetReviewScope:$targetRevision")
                val keepRequests =
                    listOf(
                        "article:${keeper.id}:$keepRevision",
                        "chapter:${book.id}:${entryKeep.id}:${keeper.id}:$keepRevision",
                        "review:${book.id}:${entryKeep.id}:${release.id}:$keepRevision",
                        "article:${bobKeeper.id}:$bobRevision",
                    )
                keepRequests.forEach { path ->
                    request(alice, path)
                    keptRequests += path
                }

                val roomId = Uuid.random()
                val extraRevisionId = Uuid.random()
                ArticleDraftRooms.insert {
                    it[ArticleDraftRooms.id] = roomId
                    it[ArticleDraftRooms.articleId] = target.id
                    it[ArticleDraftRooms.state] = ExposedBlob(byteArrayOf(0, 0))
                    it[ArticleDraftRooms.updatedAt] = now
                }
                ArticleRevisions.insert {
                    it[ArticleRevisions.id] = extraRevisionId
                    it[ArticleRevisions.articleId] = target.id
                    it[ArticleRevisions.createdBy] = alice
                    it[ArticleRevisions.createdAt] = now
                    it[ArticleRevisions.snapshot] = PublishedArticle("Extra", sampleDoc, null, null)
                    it[ArticleRevisions.draftRoomId] = roomId
                }
                ArticleBranches.insert {
                    it[ArticleBranches.id] = Uuid.random()
                    it[ArticleBranches.articleId] = target.id
                    it[ArticleBranches.roomId] = roomId
                    it[ArticleBranches.name] = "alt"
                    it[ArticleBranches.headRevisionId] = extraRevisionId
                }
                ArticlePublications.insert {
                    it[ArticlePublications.articleId] = target.id
                    it[ArticlePublications.requestId] = Uuid.random()
                    it[ArticlePublications.revisionId] = extraRevisionId
                    it[ArticlePublications.expectedRevisionId] = null
                    it[ArticlePublications.publishedAt] = now
                }
                ArticleDraftMigrationCandidates.insert {
                    it[ArticleDraftMigrationCandidates.articleId] = target.id
                    it[ArticleDraftMigrationCandidates.sourceStatus] = "PUBLISHED"
                    it[ArticleDraftMigrationCandidates.legacyRest] = PublishedArticle("Legacy", sampleDoc, null, null)
                    it[ArticleDraftMigrationCandidates.legacyYjs] = ExposedBlob(byteArrayOf(1, 2, 3))
                }
                YjsDocuments.insert {
                    it[YjsDocuments.articleId] = target.id
                    it[YjsDocuments.state] = ExposedBlob(byteArrayOf(1, 2, 3))
                    it[YjsDocuments.updatedAt] = now
                }
                ArticleSpaceFeed.insert {
                    it[ArticleSpaceFeed.spaceId] = book.id
                    it[ArticleSpaceFeed.articleId] = target.id
                    it[ArticleSpaceFeed.entryId] = entryTarget.id
                    it[ArticleSpaceFeed.revisionId] = targetRevision
                    it[ArticleSpaceFeed.label] = entryTarget.label
                    it[ArticleSpaceFeed.announcedAt] = now
                    it[ArticleSpaceFeed.tags] = emptyList()
                }
                ArticleSpaceFeed.insert {
                    it[ArticleSpaceFeed.spaceId] = book.id
                    it[ArticleSpaceFeed.articleId] = keeper.id
                    it[ArticleSpaceFeed.entryId] = entryKeep.id
                    it[ArticleSpaceFeed.revisionId] = keepRevision
                    it[ArticleSpaceFeed.label] = entryKeep.label
                    it[ArticleSpaceFeed.announcedAt] = now
                    it[ArticleSpaceFeed.tags] = emptyList()
                }
            }

            // Preconditions: every dependent table has target rows and detach rows exist.
            dbQuery {
                assertEquals(
                    2,
                    ArticleSpaceDetachedEntries
                        .selectAll()
                        .where { ArticleSpaceDetachedEntries.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    1,
                    ArticleSpaceFeed
                        .selectAll()
                        .where { ArticleSpaceFeed.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    1,
                    ArticleBranches
                        .selectAll()
                        .where { ArticleBranches.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    1,
                    ArticlePublications
                        .selectAll()
                        .where { ArticlePublications.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    1,
                    ArticleDraftMigrationCandidates
                        .selectAll()
                        .where {
                            ArticleDraftMigrationCandidates.articleId eq target.id
                        }.count()
                        .toInt(),
                )
                assertEquals(
                    1,
                    YjsDocuments
                        .selectAll()
                        .where { YjsDocuments.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    3,
                    ArticleAnnotations
                        .selectAll()
                        .where { ArticleAnnotations.id inList removedThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    3,
                    ArticleAnnotations
                        .selectAll()
                        .where { ArticleAnnotations.id inList keptThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(10, ArticleAnnotationRequests.selectAll().count().toInt())
            }

            assertNull(trashService.permanentlyDelete(alice, target.id).getError())

            dbQuery {
                assertEquals(
                    0,
                    Articles
                        .selectAll()
                        .where { Articles.id eq target.id }
                        .count()
                        .toInt(),
                )
                assertNotNull(Articles.selectAll().where { Articles.id eq keeper.id }.singleOrNull())
                assertNotNull(Articles.selectAll().where { Articles.id eq bobKeeper.id }.singleOrNull())
                assertEquals(
                    1,
                    ArticleSpaceFeed
                        .selectAll()
                        .where { ArticleSpaceFeed.articleId eq keeper.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleSpaceFeed
                        .selectAll()
                        .where { ArticleSpaceFeed.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleBranches
                        .selectAll()
                        .where { ArticleBranches.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticlePublications
                        .selectAll()
                        .where { ArticlePublications.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleDraftRooms
                        .selectAll()
                        .where { ArticleDraftRooms.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleDraftMigrationCandidates
                        .selectAll()
                        .where {
                            ArticleDraftMigrationCandidates.articleId eq target.id
                        }.count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    YjsDocuments
                        .selectAll()
                        .where { YjsDocuments.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleSpaceDetachedEntries
                        .selectAll()
                        .where { ArticleSpaceDetachedEntries.articleId eq target.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    1,
                    ArticleRevisions
                        .selectAll()
                        .where { ArticleRevisions.articleId eq keeper.id }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleRevisions
                        .selectAll()
                        .where { ArticleRevisions.articleId eq target.id }
                        .count()
                        .toInt(),
                )

                assertEquals(
                    3,
                    ArticleAnnotations
                        .selectAll()
                        .where { ArticleAnnotations.id inList keptThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleAnnotations
                        .selectAll()
                        .where { ArticleAnnotations.id inList removedThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(3, ArticleAnnotations.selectAll().count().toInt())
                assertEquals(
                    3,
                    ArticleAnnotationMessages
                        .selectAll()
                        .where { ArticleAnnotationMessages.thread inList keptThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleAnnotationMessages
                        .selectAll()
                        .where { ArticleAnnotationMessages.thread inList removedThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    3,
                    ArticleAnnotationReports
                        .selectAll()
                        .where { ArticleAnnotationReports.thread inList keptThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleAnnotationReports
                        .selectAll()
                        .where { ArticleAnnotationReports.thread inList removedThreads }
                        .count()
                        .toInt(),
                )
                assertEquals(6, ArticleReactions.selectAll().count().toInt())
                for (scope in targetScopes) {
                    assertEquals(
                        0,
                        ArticleReactions
                            .selectAll()
                            .where { ArticleReactions.scope eq scope }
                            .count()
                            .toInt(),
                    )
                }
                for (scope in keepScopes) {
                    assertEquals(
                        2,
                        ArticleReactions
                            .selectAll()
                            .where { ArticleReactions.scope eq scope }
                            .count()
                            .toInt(),
                    )
                }
                assertEquals(
                    keptRequests.sorted(),
                    ArticleAnnotationRequests.selectAll().map { it[ArticleAnnotationRequests.target] }.sorted(),
                )

                val storedDraft = ArticleSpaces.selectAll().where { ArticleSpaces.id eq book.id }.single()[ArticleSpaces.draft]
                assertEquals(listOf(group, entryKeep), storedDraft.entries)
                val storedRelease = ArticleSpaceReleases.selectAll().where { ArticleSpaceReleases.id eq release.id }.single()
                assertEquals(listOf(group, entryKeep), storedRelease[ArticleSpaceReleases.manifest].entries)
            }

            // Image reference scan sees keeper's image; the purged article no longer contributes references.
            val referencedImages = ArticleImageReferenceRepository().collectReferencedFileNames()
            assertTrue(keepImage in referencedImages)
            assertFalse(targetImage in referencedImages)
            assertEquals(keeper.id, articleService.getArticle(keeper.id).get()!!.id)

            // Repeated permanent deletion is a no-op with the same 404 as a missing article;
            // an active article can never be permanently deleted directly.
            assertEquals(ArticleError.NotFound, trashService.permanentlyDelete(alice, target.id).getError())
            assertEquals(ArticleError.NotFound, trashService.permanentlyDelete(alice, keeper.id).getError())
            assertEquals(ArticleError.NotFound, trashService.permanentlyDelete(bob, keeper.id).getError())
            assertNotNull(articleRepository.getById(keeper.id))
        }

    @Test
    fun expiredCleanupUsesTheSameDependentPurgeAndKeepsBooks(): Unit =
        runBlocking {
            val alice = TestDb.user("alice")
            val target = articleService.createPublished(alice, "expired")
            val keeper = articleService.createPublished(alice, "keeper")
            val group = SpaceEntry(Uuid.random(), "Volume")
            val entryTarget =
                SpaceEntry(
                    Uuid.random(),
                    "Target",
                    parentId = group.id,
                    articleId = target.id,
                    revisionId = target.publishedRevisionId,
                )
            val entryKeep =
                SpaceEntry(
                    Uuid.random(),
                    "Keep",
                    parentId = group.id,
                    articleId = keeper.id,
                    revisionId = keeper.publishedRevisionId,
                )
            val book = spaces.createBook(alice, "Book", listOf(group, entryTarget, entryKeep))
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(alice, target.id, now - 31.days).get()
            val threadId =
                dbQuery {
                    val scope = "article:${target.id}"
                    val id =
                        ArticleAnnotations
                            .insert {
                                it[ArticleAnnotations.scope] = scope
                                it[ArticleAnnotations.author] = alice
                                it[ArticleAnnotations.original] =
                                    TextAnchor(checkNotNull(target.publishedRevisionId), selection = TextSelection(0, 0, 5, "hello"))
                                it[ArticleAnnotations.anchors] = emptyList()
                                it[ArticleAnnotations.discussion] = true
                            }[ArticleAnnotations.id]
                            .value
                    ArticleAnnotationMessages.insert {
                        it[ArticleAnnotationMessages.thread] = id
                        it[ArticleAnnotationMessages.author] = alice
                        it[ArticleAnnotationMessages.body] = "bye"
                    }
                    ArticleReactions.insert {
                        it[ArticleReactions.scope] = scope
                        it[ArticleReactions.actor] = alice
                        it[ArticleReactions.kind] = "like"
                    }
                    id
                }

            assertEquals(1, trashService.purgeExpired(now))
            dbQuery {
                assertEquals(
                    0,
                    Articles
                        .selectAll()
                        .where { Articles.id eq target.id }
                        .count()
                        .toInt(),
                )
                assertNotNull(Articles.selectAll().where { Articles.id eq keeper.id }.singleOrNull())
                assertEquals(
                    0,
                    ArticleAnnotations
                        .selectAll()
                        .where { ArticleAnnotations.id eq threadId }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleAnnotationMessages
                        .selectAll()
                        .where { ArticleAnnotationMessages.thread eq threadId }
                        .count()
                        .toInt(),
                )
                assertEquals(
                    0,
                    ArticleReactions
                        .selectAll()
                        .where { ArticleReactions.scope eq "article:${target.id}" }
                        .count()
                        .toInt(),
                )
                val storedDraft = ArticleSpaces.selectAll().where { ArticleSpaces.id eq book.id }.single()[ArticleSpaces.draft]
                assertEquals(listOf(group, entryKeep), storedDraft.entries)
            }
        }
}
