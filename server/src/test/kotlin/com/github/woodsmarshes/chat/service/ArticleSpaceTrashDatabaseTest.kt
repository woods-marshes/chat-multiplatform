package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.ArticleDataSourceImpl
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceDetachedEntries
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceReleases
import com.github.woodsmarshes.chat.support.TestDb
import com.github.woodsmarshes.chat.support.createBook
import com.github.woodsmarshes.chat.support.createPublished
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleSpaceTrashDatabaseTest {
    private val articleRepository = ArticleDataSourceImpl()
    private val trashService = ArticleTrashService(ArticleTrashRepository())
    private val articleService = ArticleService(articleRepository, trashService)
    private val spaces = ArticleSpaceRepository()

    @BeforeTest
    fun freshDatabase() {
        TestDb.reset()
    }

    private suspend fun draftManifest(
        spaceId: Uuid,
        owner: Uuid,
    ): SpaceManifest = spaces.workspace(spaceId, owner).draft!!

    private suspend fun releaseManifest(releaseId: Uuid): SpaceManifest =
        dbQuery {
            ArticleSpaceReleases
                .selectAll()
                .where { ArticleSpaceReleases.id eq releaseId }
                .single()[ArticleSpaceReleases.manifest]
        }

    private suspend fun detachRows(articleId: Uuid) =
        dbQuery {
            ArticleSpaceDetachedEntries
                .selectAll()
                .where { ArticleSpaceDetachedEntries.articleId eq articleId }
                .toList()
        }

    @Test
    fun trashingDetachesFromDraftAndEveryReleaseAndRestoreReattachesInPlace(): Unit =
        runBlocking {
            val owner = TestDb.user("owner")
            val a = articleService.createPublished(owner, "A")
            val b = articleService.createPublished(owner, "B")
            val c = articleService.createPublished(owner, "C")
            val group1 = SpaceEntry(Uuid.random(), "Volume 1")
            val entryA1 =
                SpaceEntry(Uuid.random(), "Chapter A", parentId = group1.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val entryB1 =
                SpaceEntry(Uuid.random(), "Chapter B", parentId = group1.id, articleId = b.id, revisionId = b.publishedRevisionId)
            val entryC1 =
                SpaceEntry(Uuid.random(), "Chapter C", parentId = group1.id, articleId = c.id, revisionId = c.publishedRevisionId)
            val book1 = spaces.createBook(owner, "Book One", listOf(group1, entryA1, entryB1, entryC1))
            val release1 = spaces.submit(book1.id, owner, book1.token)
            spaces.decide(book1.id, release1.id, owner, true)
            spaces.publish(book1.id, release1.id, owner)
            val token2 =
                spaces.saveDraft(
                    book1.id,
                    owner,
                    SaveSpaceDraft(book1.token, SpaceManifest("Book One", entries = listOf(group1, entryC1, entryB1, entryA1))),
                )
            val release2 = spaces.submit(book1.id, owner, token2)

            val group2 = SpaceEntry(Uuid.random(), "Volume 2")
            val entryB2 =
                SpaceEntry(Uuid.random(), "B in two", parentId = group2.id, articleId = b.id, revisionId = b.publishedRevisionId)
            val entryA2 =
                SpaceEntry(Uuid.random(), "A in two", parentId = group2.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val book2 = spaces.createBook(owner, "Book Two", listOf(group2, entryB2, entryA2))
            val release3 = spaces.submit(book2.id, owner, book2.token)

            val draft1Before = draftManifest(book1.id, owner)
            val release1Before = releaseManifest(release1.id)
            val release2Before = releaseManifest(release2.id)
            val draft2Before = draftManifest(book2.id, owner)
            val release3Before = releaseManifest(release3.id)
            assertEquals(listOf(group1, entryC1, entryB1, entryA1), draft1Before.entries)
            assertEquals(listOf(group1, entryC1, entryB1, entryA1), release2Before.entries)
            val now = Instant.parse("2026-03-01T12:00:00Z")

            assertNull(trashService.moveToTrash(owner, a.id, now).getError())

            // Every draft and every release loses only the chapter that points at A.
            assertEquals(listOf(group1, entryC1, entryB1), draftManifest(book1.id, owner).entries)
            assertEquals(listOf(group1, entryB1, entryC1), releaseManifest(release1.id).entries)
            assertEquals(listOf(group1, entryC1, entryB1), releaseManifest(release2.id).entries)
            assertEquals(listOf(group2, entryB2), draftManifest(book2.id, owner).entries)
            assertEquals(listOf(group2, entryB2), releaseManifest(release3.id).entries)
            val detachedToken1 = spaces.workspace(book1.id, owner).draftToken!!
            val detachedToken2 = spaces.workspace(book2.id, owner).draftToken!!
            assertNotEquals(token2, detachedToken1)
            assertNotEquals(book2.token, detachedToken2)

            val rows = detachRows(a.id)
            assertEquals(5, rows.size)
            val draft1Row =
                rows.single {
                    it[ArticleSpaceDetachedEntries.releaseId] == null &&
                        it[ArticleSpaceDetachedEntries.spaceId] == book1.id
                }
            assertEquals(entryA1.id, draft1Row[ArticleSpaceDetachedEntries.entryId])
            assertEquals(entryA1, draft1Row[ArticleSpaceDetachedEntries.entry])
            assertEquals(3, draft1Row[ArticleSpaceDetachedEntries.entryIndex])
            assertEquals(entryB1.id, draft1Row[ArticleSpaceDetachedEntries.previousEntryId])
            assertNull(draft1Row[ArticleSpaceDetachedEntries.nextEntryId])
            assertEquals(group1.id, draft1Row[ArticleSpaceDetachedEntries.parentId])
            val release1Row =
                rows.single {
                    it[ArticleSpaceDetachedEntries.spaceId] == book1.id &&
                        it[ArticleSpaceDetachedEntries.releaseId] == release1.id
                }
            assertEquals(entryA1.id, release1Row[ArticleSpaceDetachedEntries.entryId])
            assertEquals(1, release1Row[ArticleSpaceDetachedEntries.entryIndex])
            assertEquals(group1.id, release1Row[ArticleSpaceDetachedEntries.previousEntryId])
            assertEquals(entryB1.id, release1Row[ArticleSpaceDetachedEntries.nextEntryId])
            val release2Row =
                rows.single {
                    it[ArticleSpaceDetachedEntries.spaceId] == book1.id &&
                        it[ArticleSpaceDetachedEntries.releaseId] == release2.id
                }
            assertEquals(entryA1.id, release2Row[ArticleSpaceDetachedEntries.entryId])
            assertEquals(3, release2Row[ArticleSpaceDetachedEntries.entryIndex])
            assertEquals(entryB1.id, release2Row[ArticleSpaceDetachedEntries.previousEntryId])
            assertNull(release2Row[ArticleSpaceDetachedEntries.nextEntryId])
            val draft2Row =
                rows.single {
                    it[ArticleSpaceDetachedEntries.releaseId] == null &&
                        it[ArticleSpaceDetachedEntries.spaceId] == book2.id
                }
            assertEquals(2, draft2Row[ArticleSpaceDetachedEntries.entryIndex])
            assertEquals(entryB2.id, draft2Row[ArticleSpaceDetachedEntries.previousEntryId])
            assertNull(draft2Row[ArticleSpaceDetachedEntries.nextEntryId])

            assertEquals(ArticleError.NotFound, articleService.getArticle(a.id).getError())
            val chapterError = assertFailsWith<AppException> { spaces.chapter(book1.id, entryA1.id, null, owner) }
            assertEquals(ArticleError.NotFound, chapterError.error)

            val restored = trashService.restore(owner, a.id, now + 1.days).get()!!
            assertNull(restored.deletedAt)
            assertEquals(a, restored)
            assertEquals(draft1Before, draftManifest(book1.id, owner))
            assertEquals(release1Before, releaseManifest(release1.id))
            assertEquals(release2Before, releaseManifest(release2.id))
            assertEquals(draft2Before, draftManifest(book2.id, owner))
            assertEquals(release3Before, releaseManifest(release3.id))
            assertNotEquals(detachedToken1, spaces.workspace(book1.id, owner).draftToken)
            assertNotEquals(detachedToken2, spaces.workspace(book2.id, owner).draftToken)
            assertEquals(0, detachRows(a.id).size)
            assertEquals(a.id, spaces.chapter(book1.id, entryA1.id, null, owner).article.id)
        }

    @Test
    fun staleDraftSavesCannotWriteATrashedChapterBackIntoTheManifest(): Unit =
        runBlocking {
            val owner = TestDb.user("owner")
            val a = articleService.createPublished(owner, "A")
            val b = articleService.createPublished(owner, "B")
            val group = SpaceEntry(Uuid.random(), "Volume")
            val entryA =
                SpaceEntry(Uuid.random(), "Chapter A", parentId = group.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val entryB =
                SpaceEntry(Uuid.random(), "Chapter B", parentId = group.id, articleId = b.id, revisionId = b.publishedRevisionId)
            val oldManifest = SpaceManifest("Stale Book", entries = listOf(group, entryA, entryB))
            val book = spaces.createBook(owner, "Stale Book", listOf(group, entryA, entryB))
            val oldToken = book.token
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(owner, a.id, now).get()
            val detachedToken = spaces.workspace(book.id, owner).draftToken!!
            assertNotEquals(oldToken, detachedToken)
            assertEquals(listOf(group, entryB), draftManifest(book.id, owner).entries)

            // A client still holding the pre-trash token is rejected before validation.
            val staleTokenError =
                assertFailsWith<AppException> {
                    spaces.saveDraft(book.id, owner, SaveSpaceDraft(oldToken, oldManifest))
                }
            assertEquals(ArticleError.RevisionConflict, staleTokenError.error)
            // Even with the fresh token, a manifest carrying the trashed chapter is rejected.
            val staleManifestError =
                assertFailsWith<AppException> {
                    spaces.saveDraft(book.id, owner, SaveSpaceDraft(detachedToken, oldManifest))
                }
            assertEquals(ArticleError.InvalidSpace, staleManifestError.error)
            val submitError = assertFailsWith<AppException> { spaces.submit(book.id, owner, oldToken) }
            assertEquals(ArticleError.RevisionConflict, submitError.error)

            assertEquals(listOf(group, entryB), draftManifest(book.id, owner).entries)
            assertEquals(detachedToken, spaces.workspace(book.id, owner).draftToken)
            assertEquals(1, detachRows(a.id).size)

            trashService.restore(owner, a.id, now + 1.days).get()
            assertEquals(oldManifest, draftManifest(book.id, owner))
            assertEquals(0, detachRows(a.id).size)
            // Once restored, the chapter can be edited normally again.
            val saved =
                spaces.saveDraft(
                    book.id,
                    owner,
                    SaveSpaceDraft(
                        spaces.workspace(book.id, owner).draftToken!!,
                        SpaceManifest("Stale Book", entries = listOf(group, entryB, entryA)),
                    ),
                )
            assertNotNull(saved)
            assertEquals(listOf(group, entryB, entryA), draftManifest(book.id, owner).entries)
        }

    @Test
    fun restoreFallsBackToPositionWhenNeighborsAreGoneAndDropsAMissingParentVolume(): Unit =
        runBlocking {
            val owner = TestDb.user("owner")
            val a = articleService.createPublished(owner, "A")
            val b = articleService.createPublished(owner, "B")
            val c = articleService.createPublished(owner, "C")
            val group1 = SpaceEntry(Uuid.random(), "Volume 1")
            val group2 = SpaceEntry(Uuid.random(), "Volume 2")
            val entryA =
                SpaceEntry(Uuid.random(), "Chapter A", parentId = group1.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val entryB =
                SpaceEntry(Uuid.random(), "Chapter B", parentId = group1.id, articleId = b.id, revisionId = b.publishedRevisionId)
            val entryC =
                SpaceEntry(Uuid.random(), "Chapter C", parentId = group2.id, articleId = c.id, revisionId = c.publishedRevisionId)
            val book1 =
                spaces.createBook(
                    owner,
                    "Book One",
                    listOf(group1, group2, entryA, entryB, entryC),
                )
            val group3 = SpaceEntry(Uuid.random(), "Volume 3")
            val entryA2 =
                SpaceEntry(Uuid.random(), "Lone A", parentId = group3.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val book2 = spaces.createBook(owner, "Book Two", listOf(group3, entryA2))
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(owner, a.id, now).get()
            assertEquals(listOf(group1, group2, entryB, entryC), draftManifest(book1.id, owner).entries)
            assertEquals(listOf(group3), draftManifest(book2.id, owner).entries)

            // The original parent volume is gone, so B moves under volume 2; A's parent disappears.
            val token1 =
                spaces.saveDraft(
                    book1.id,
                    owner,
                    SaveSpaceDraft(
                        spaces.workspace(book1.id, owner).draftToken!!,
                        SpaceManifest(
                            "Book One",
                            entries = listOf(group2, entryB.copy(parentId = group2.id), entryC),
                        ),
                    ),
                )
            // Both neighbours and the parent of A2 are gone: fall back to the stored index, clamped.
            val token2 =
                spaces.saveDraft(
                    book2.id,
                    owner,
                    SaveSpaceDraft(
                        spaces.workspace(book2.id, owner).draftToken!!,
                        SpaceManifest("Book Two", entries = emptyList()),
                    ),
                )
            assertNotNull(token1)
            assertNotNull(token2)

            trashService.restore(owner, a.id, now + 1.days).get()
            assertEquals(
                listOf(group2, entryA.copy(parentId = null), entryB.copy(parentId = group2.id), entryC),
                draftManifest(book1.id, owner).entries,
            )
            assertEquals(listOf(entryA2.copy(parentId = null)), draftManifest(book2.id, owner).entries)
        }

    @Test
    fun restoreSkipsADeletedSpaceOrReleaseAndCleansEveryDetachRow(): Unit =
        runBlocking {
            val owner = TestDb.user("owner")
            val a = articleService.createPublished(owner, "A")
            val b = articleService.createPublished(owner, "B")
            val group1 = SpaceEntry(Uuid.random(), "Volume 1")
            val entryA =
                SpaceEntry(Uuid.random(), "Chapter A", parentId = group1.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val entryB =
                SpaceEntry(Uuid.random(), "Chapter B", parentId = group1.id, articleId = b.id, revisionId = b.publishedRevisionId)
            val book1 = spaces.createBook(owner, "Book One", listOf(group1, entryA, entryB))
            val release1 = spaces.submit(book1.id, owner, book1.token)
            val group2 = SpaceEntry(Uuid.random(), "Volume 2")
            val entryA2 =
                SpaceEntry(Uuid.random(), "A two", parentId = group2.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val book2 = spaces.createBook(owner, "Book Two", listOf(group2, entryA2))
            val release2 = spaces.submit(book2.id, owner, book2.token)
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(owner, a.id, now).get()
            assertEquals(4, detachRows(a.id).size)

            // Books stay independent: deleting the whole second book leaves the article in trash.
            spaces.delete(book2.id, owner)
            assertNotNull(articleRepository.getById(a.id)?.deletedAt)
            // Simulate a missing release row while its space still exists.
            dbQuery { ArticleSpaceReleases.deleteWhere { ArticleSpaceReleases.id eq release1.id } }
            assertEquals(4, detachRows(a.id).size)

            val restored = trashService.restore(owner, a.id, now + 1.days).get()!!
            assertNull(restored.deletedAt)
            assertEquals(listOf(group1, entryA, entryB), draftManifest(book1.id, owner).entries)
            assertEquals(0, detachRows(a.id).size)
            assertNull(dbQuery { ArticleSpaceReleases.selectAll().where { ArticleSpaceReleases.id eq release1.id }.singleOrNull() })
            assertNull(dbQuery { ArticleSpaceReleases.selectAll().where { ArticleSpaceReleases.id eq release2.id }.singleOrNull() })
        }

    @Test
    fun restoreDoesNotInsertADuplicateWhenTheDetachedEntryIdAlreadyExists(): Unit =
        runBlocking {
            val owner = TestDb.user("owner")
            val a = articleService.createPublished(owner, "A")
            val b = articleService.createPublished(owner, "B")
            val group = SpaceEntry(Uuid.random(), "Volume")
            val entryA =
                SpaceEntry(Uuid.random(), "Chapter A", parentId = group.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val entryB =
                SpaceEntry(Uuid.random(), "Chapter B", parentId = group.id, articleId = b.id, revisionId = b.publishedRevisionId)
            val book = spaces.createBook(owner, "Book", listOf(group, entryA, entryB))
            val now = Instant.parse("2026-03-01T12:00:00Z")
            trashService.moveToTrash(owner, a.id, now).get()
            val taken = SpaceEntry(id = entryA.id, label = "Taken id", parentId = null)
            val rewrite =
                spaces.saveDraft(
                    book.id,
                    owner,
                    SaveSpaceDraft(
                        spaces.workspace(book.id, owner).draftToken!!,
                        SpaceManifest("Book", entries = listOf(group, entryB, taken)),
                    ),
                )
            val tokenBeforeRestore = spaces.workspace(book.id, owner).draftToken!!

            val restored = trashService.restore(owner, a.id, now + 1.days).get()!!
            assertNull(restored.deletedAt)
            val entries = draftManifest(book.id, owner).entries
            assertEquals(listOf(group, entryB, taken), entries)
            assertEquals(1, entries.count { it.id == entryA.id })
            assertEquals(tokenBeforeRestore, spaces.workspace(book.id, owner).draftToken)
            assertEquals(0, detachRows(a.id).size)
            assertNotNull(rewrite)
        }

    @Test
    fun deletingABookNeverDeletesItsArticlesOrRevisions(): Unit =
        runBlocking {
            val owner = TestDb.user("owner")
            val a = articleService.createPublished(owner, "A")
            val group = SpaceEntry(Uuid.random(), "Volume")
            val entryA =
                SpaceEntry(Uuid.random(), "Chapter A", parentId = group.id, articleId = a.id, revisionId = a.publishedRevisionId)
            val book = spaces.createBook(owner, "Book", listOf(group, entryA))
            val release = spaces.submit(book.id, owner, book.token)

            spaces.delete(book.id, owner)

            val stored = assertNotNull(articleRepository.getById(a.id))
            assertNull(stored.deletedAt)
            assertEquals(a.id, articleService.getArticle(a.id).get()!!.id)
            assertTrue(detachRows(a.id).isEmpty())
            val releaseError = assertFailsWith<AppException> { spaces.read(book.id, owner, release.id) }
            assertEquals(ArticleError.NotFound, releaseError.error)
        }
}
