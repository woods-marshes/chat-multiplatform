package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * Covers the state holder's rules that are easy to regress silently: unsaved directory edits must
 * survive every reload that does not change the directory, a failed request must surface its mapped
 * error, and concurrent requests must queue instead of being dropped.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SpaceScreenStateHolderTest {
    private val spaceId = Uuid.parse("00000000-0000-0000-0000-0000000000c0")
    private val token = Uuid.parse("00000000-0000-0000-0000-0000000000c1")
    private val releaseId = Uuid.parse("00000000-0000-0000-0000-0000000000c2")

    private val saved = SpaceManifest(title = "Book", entries = listOf(entry(1, "Chapter one")))
    private val edited = saved.copy(title = "Edited locally")

    private fun entry(
        index: Int,
        label: String,
    ) = SpaceEntry(
        id = Uuid.parse("00000000-0000-0000-0000-0000000000d$index"),
        label = label,
        articleId = Uuid.parse("00000000-0000-0000-0000-0000000000e$index"),
        revisionId = Uuid.parse("00000000-0000-0000-0000-0000000000f$index"),
    )

    private fun workspace(review: SpaceRelease? = null) =
        SpaceWorkspace(
            role = SpaceRole.OWNER,
            draft = saved,
            draftToken = token,
            review = review,
            published = null,
            members = listOf(SpaceMember("alice", SpaceRole.OWNER)),
        )

    private fun release(state: SpaceReviewState = SpaceReviewState.PENDING) = SpaceRelease(releaseId, saved, state)

    // ── unsaved edits must survive reloads that do not touch the directory ──

    @Test
    fun `changing a member keeps unsaved directory edits`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            holder.member(spaceId, "bob", SpaceRole.EDITOR)

            assertEquals(edited, holder.state.value.draft, "member change discarded the unsaved directory")
            assertEquals(1, repository.memberCalls)
        }

    @Test
    fun `review decision keeps unsaved directory edits`() =
        runTest {
            val repository = FakeSpaceRepository(workspace(release()))
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            holder.decide(spaceId, approved = true)

            assertEquals(edited, holder.state.value.draft, "review decision discarded the unsaved directory")
            assertEquals(1, repository.decideCalls)
        }

    @Test
    fun `edits made while a save is in flight survive the reload`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeSpaceRepository(workspace(), saveGate = gate)
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            val saving = launch { holder.save(spaceId) }
            runCurrent()
            // The user keeps typing while the save is on the wire.
            val later = edited.copy(title = "Edited again")
            holder.change(later)
            gate.complete(Unit)
            saving.join()

            assertEquals(later, holder.state.value.draft)
            assertEquals(edited, repository.savedDraft, "the in-flight save must carry the draft it started with")
        }

    @Test
    fun `reopening the same workspace keeps unsaved local edits`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            holder.manage(spaceId)

            assertEquals(edited, holder.state.value.draft)
        }

    @Test
    fun `loading a different workspace trusts the server draft`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            val otherId = Uuid.parse("00000000-0000-0000-0000-0000000000c9")
            repository.workspace = workspace().copy(draft = saved, draftToken = token)
            holder.manage(otherId)

            assertEquals(saved, holder.state.value.draft)
            assertEquals(otherId, holder.state.value.activeSpaceId)
        }

    @Test
    fun `returning to a book restores its unsaved local draft`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            val otherId = Uuid.parse("00000000-0000-0000-0000-0000000000c9")
            holder.manage(otherId)
            assertEquals(saved, holder.state.value.draft)

            holder.manage(spaceId)

            assertEquals(edited, holder.state.value.draft)
            assertEquals(spaceId, holder.state.value.activeSpaceId)
        }

    // ── publish ──────────────────────────────────────────────────────────

    @Test
    fun `publish refuses while the local directory is unsaved`() =
        runTest {
            val repository = FakeSpaceRepository(workspace(release(SpaceReviewState.APPROVED)))
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)
            holder.change(edited)

            holder.publish(spaceId)

            assertEquals(SpaceRequestError.PublishSpace, holder.state.value.error)
            assertEquals(0, repository.publishCalls)
        }

    @Test
    fun `publish proceeds once the directory matches the server`() =
        runTest {
            val repository = FakeSpaceRepository(workspace(release(SpaceReviewState.APPROVED)))
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)

            holder.publish(spaceId)

            assertEquals(1, repository.publishCalls)
            assertNull(holder.state.value.error)
        }

    // ── errors and queueing ──────────────────────────────────────────────

    @Test
    fun `a failed request reports its mapped error and clears busy`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            repository.failure = IllegalStateException("boom")
            val holder = SpaceScreenStateHolder(repository)

            holder.manage(spaceId)

            assertEquals(SpaceRequestError.OpenWorkspace, holder.state.value.error)
            assertFalse(holder.state.value.busy)
            assertNull(holder.state.value.workspace)
        }

    @Test
    fun `concurrent requests queue instead of being dropped`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)

            val first = async { holder.list(signedIn = true) }
            val second = async { holder.list(signedIn = true) }

            assertNotNull(first.await())
            assertNotNull(second.await())
            // Each list() reads public spaces and my spaces, so two queued calls reach the repository four times.
            assertEquals(4, repository.listCalls)
        }

    @Test
    fun `errors are scoped and do not leak across features`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)
            repository.failure = IllegalStateException("create failed")

            holder.create("Book")

            assertEquals(SpaceRequestError.CreateSpace, holder.state.value.errorFor(SpaceErrorScope.Library))
            assertNull(holder.state.value.errorFor(SpaceErrorScope.Discover))

            repository.failure = null
            holder.feed(null)
            assertEquals(SpaceRequestError.CreateSpace, holder.state.value.errorFor(SpaceErrorScope.Library))
            assertNull(holder.state.value.errorFor(SpaceErrorScope.Discover))

            repository.failure = IllegalStateException("feed failed")
            holder.feed(null)
            assertEquals(SpaceRequestError.LoadFeed, holder.state.value.errorFor(SpaceErrorScope.Discover))
            assertEquals(SpaceRequestError.CreateSpace, holder.state.value.errorFor(SpaceErrorScope.Library))

            holder.clearError(SpaceErrorScope.Discover)
            assertNull(holder.state.value.errorFor(SpaceErrorScope.Discover))
            assertEquals(SpaceRequestError.CreateSpace, holder.state.value.errorFor(SpaceErrorScope.Library))
        }

    @Test
    fun `publish keeps directory edits made while the request is in flight`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeSpaceRepository(workspace(release(SpaceReviewState.APPROVED)), publishGate = gate)
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)

            val publishing = launch { holder.publish(spaceId) }
            runCurrent()
            assertTrue(holder.state.value.isPending(SpaceRequestError.PublishSpace))
            val later = saved.copy(title = "Edited during publish")
            holder.change(later)
            gate.complete(Unit)
            publishing.join()

            assertEquals(later, holder.state.value.draft)
            assertFalse(holder.state.value.isPending(SpaceRequestError.PublishSpace))
        }

    @Test
    fun `a failed read clears the previous release and reports a reader error`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            val holder = SpaceScreenStateHolder(repository)
            repository.readRelease = release()
            val otherId = Uuid.parse("00000000-0000-0000-0000-0000000000c9")

            holder.read(spaceId, null, null, restricted = false)
            assertEquals(spaceId, holder.state.value.releaseSpaceId)
            assertEquals(release(), holder.state.value.release)

            repository.readFailure = IllegalStateException("gone")
            holder.read(otherId, null, null, restricted = false)

            assertNull(holder.state.value.release)
            assertEquals(SpaceRequestError.Unavailable, holder.state.value.errorFor(SpaceErrorScope.Reader))
            assertFalse(holder.state.value.busy)
        }

    @Test
    fun `chapter preview failures stay in the chapter scope`() =
        runTest {
            val repository = FakeSpaceRepository(workspace())
            repository.draftChapterFailure = IllegalStateException("missing chapter")
            val holder = SpaceScreenStateHolder(repository)

            holder.loadDraftChapter(spaceId, Uuid.parse("00000000-0000-0000-0000-0000000000d1"))

            assertEquals(SpaceRequestError.LoadChapter, holder.state.value.errorFor(SpaceErrorScope.Chapter))
            assertNull(holder.state.value.errorFor(SpaceErrorScope.Workspace))
        }

    @Test
    fun `submitting without a draft token reports a submit error`() =
        runTest {
            val repository = FakeSpaceRepository(workspace().copy(draftToken = null))
            val holder = SpaceScreenStateHolder(repository)
            holder.manage(spaceId)

            holder.submit(spaceId)

            assertEquals(SpaceRequestError.SubmitDirectory, holder.state.value.errorFor(SpaceErrorScope.Workspace))
            assertEquals(0, repository.submitCalls)
        }

    private class FakeSpaceRepository(
        var workspace: SpaceWorkspace,
        private val saveGate: CompletableDeferred<Unit>? = null,
        private val publishGate: CompletableDeferred<Unit>? = null,
    ) : ArticleSpaceRepository {
        var failure: Exception? = null
        var readFailure: Exception? = null
        var draftChapterFailure: Exception? = null
        var readRelease: SpaceRelease? = null
        var listCalls = 0
        var memberCalls = 0
        var decideCalls = 0
        var publishCalls = 0
        var submitCalls = 0
        var savedDraft: SpaceManifest? = null

        private fun check() {
            failure?.let { throw it }
        }

        override suspend fun list(mine: Boolean): List<SpaceSummary> {
            check()
            listCalls++
            delay(5)
            return emptyList()
        }

        override suspend fun create(title: String): SpaceSummary {
            check()
            return SpaceSummary(Uuid.random(), title, SpaceRole.OWNER)
        }

        override suspend fun delete(id: Uuid) {
            check()
        }

        override suspend fun workspace(id: Uuid): SpaceWorkspace {
            check()
            return workspace
        }

        override suspend fun read(
            id: Uuid,
            restricted: Boolean,
            release: Uuid?,
        ): SpaceRelease {
            check()
            readFailure?.let { throw it }
            return readRelease ?: error("no release")
        }

        override suspend fun chapter(
            id: Uuid,
            entry: Uuid,
            release: Uuid?,
            restricted: Boolean,
        ): SpaceChapter = error("not used")

        override suspend fun choices(id: Uuid): List<SpaceArticleChoice> {
            check()
            return emptyList()
        }

        override suspend fun draftChapter(
            id: Uuid,
            entry: Uuid,
        ): SpaceDraftChapter {
            check()
            draftChapterFailure?.let { throw it }
            error("not used")
        }

        override suspend fun save(
            id: Uuid,
            draft: SaveSpaceDraft,
        ): Uuid {
            check()
            saveGate?.await()
            savedDraft = draft.manifest
            workspace = workspace.copy(draft = draft.manifest, draftToken = draft.token)
            return draft.token
        }

        override suspend fun member(
            id: Uuid,
            member: SpaceMember,
        ) {
            check()
            memberCalls++
            workspace = workspace.copy(members = workspace.members + member)
        }

        override suspend fun submit(
            id: Uuid,
            token: Uuid,
        ): SpaceRelease {
            check()
            submitCalls++
            return SpaceRelease(
                Uuid.parse("00000000-0000-0000-0000-0000000000c2"),
                workspace.draft ?: error("no draft"),
                SpaceReviewState.PENDING,
            )
        }

        override suspend fun decide(
            id: Uuid,
            release: Uuid,
            approved: Boolean,
        ): SpaceRelease {
            check()
            decideCalls++
            return SpaceRelease(release, workspace.draft ?: error("no draft"), SpaceReviewState.APPROVED)
        }

        override suspend fun publish(
            id: Uuid,
            release: Uuid,
        ): SpaceRelease {
            check()
            publishCalls++
            publishGate?.await()
            return SpaceRelease(release, workspace.draft ?: error("no draft"), SpaceReviewState.PUBLISHED)
        }

        override suspend fun feed(
            cursor: ArticleFeedCursor?,
            tag: String?,
            standalone: Boolean,
        ): ArticleFeedPage {
            check()
            return ArticleFeedPage(emptyList(), null)
        }

        override suspend fun tags(id: Uuid): List<String> {
            check()
            return emptyList()
        }

        override suspend fun tags(
            id: Uuid,
            tags: List<String>,
        ) {
            check()
        }
    }
}
