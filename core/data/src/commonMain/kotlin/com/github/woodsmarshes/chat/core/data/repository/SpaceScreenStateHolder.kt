package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedItem
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.uuid.Uuid

enum class SpaceRequestError {
    LoadSpaces,
    CreateSpace,
    DeleteSpace,
    OpenWorkspace,
    SaveDirectory,
    SubmitDirectory,
    ReviewChanged,
    PublishSpace,
    UpdateMember,
    Unavailable,
    LoadFeed,
    LoadTags,
    SaveTags,
    LoadChapter,
}

data class SpaceScreenState(
    val publicSpaces: List<SpaceSummary> = emptyList(),
    val mySpaces: List<SpaceSummary> = emptyList(),
    val workspace: SpaceWorkspace? = null,
    val activeSpaceId: Uuid? = null,
    val draft: SpaceManifest? = null,
    val choices: List<SpaceArticleChoice> = emptyList(),
    val release: SpaceRelease? = null,
    val chapter: SpaceChapter? = null,
    val chapterEntryId: Uuid? = null,
    val draftChapter: SpaceDraftChapter? = null,
    val draftChapterEntryId: Uuid? = null,
    val feed: List<ArticleFeedItem> = emptyList(),
    val cursor: ArticleFeedCursor? = null,
    val filter: String? = null,
    val busy: Boolean = false,
    val error: SpaceRequestError? = null,
)

class SpaceScreenStateHolder(
    private val repository: ArticleSpaceRepository,
) {
    private val mutable = MutableStateFlow(SpaceScreenState())
    val state = mutable.asStateFlow()

    // Requests queue instead of being dropped: navigating while a request is in flight used to
    // leave the screen on stale data with no error at all.
    private val gate = Mutex()

    suspend fun list(signedIn: Boolean) =
        request(SpaceRequestError.LoadSpaces) {
            val public = repository.list(false)
            val mine = if (signedIn) repository.list(true) else emptyList()
            mutable.update { it.copy(publicSpaces = public, mySpaces = mine) }
        }

    suspend fun create(title: String): Uuid? = request(SpaceRequestError.CreateSpace) { repository.create(title).id }

    suspend fun delete(id: Uuid): Boolean =
        request(SpaceRequestError.DeleteSpace) {
            repository.delete(id)
            mutable.update { current ->
                current.copy(
                    mySpaces = current.mySpaces.filterNot { it.id == id },
                    publicSpaces = current.publicSpaces.filterNot { it.id == id },
                    activeSpaceId = current.activeSpaceId.takeUnless { it == id },
                    workspace = current.workspace.takeUnless { current.activeSpaceId == id },
                    draft = current.draft.takeUnless { current.activeSpaceId == id },
                    draftChapter = current.draftChapter.takeUnless { current.activeSpaceId == id },
                    draftChapterEntryId = current.draftChapterEntryId.takeUnless { current.activeSpaceId == id },
                )
            }
        } != null

    suspend fun manage(id: Uuid) =
        request(SpaceRequestError.OpenWorkspace) {
            // Returning from a preview routes through manage() again; keep unsaved local edits.
            val keepDraft = state.value.activeSpaceId == id
            reload(id, keepDraft = keepDraft)
            mutable.update {
                it.copy(
                    activeSpaceId = id,
                    draftChapter = it.draftChapter.takeIf { chapter -> keepDraft && it.draftChapterEntryId != null },
                    draftChapterEntryId = it.draftChapterEntryId.takeIf { keepDraft },
                )
            }
        }

    private suspend fun reload(
        id: Uuid,
        keepDraft: Boolean = false,
    ) {
        val workspace = repository.workspace(id)
        val choices = if (workspace.draft != null) repository.choices(id) else emptyList()
        // Edits made while a save was in flight must survive the reload.
        val local = state.value.draft
        val draft = if (keepDraft && local != null && workspace.draft != null) local else workspace.draft
        mutable.update { it.copy(workspace = workspace, draft = draft, choices = choices) }
    }

    fun clearError() {
        mutable.update { it.copy(error = null) }
    }

    fun change(draft: SpaceManifest) {
        mutable.update { it.copy(draft = draft) }
    }

    suspend fun save(id: Uuid) =
        request(SpaceRequestError.SaveDirectory) {
            saveCurrent(id)
            reload(id, keepDraft = true)
        }

    suspend fun submit(id: Uuid) =
        request(SpaceRequestError.SubmitDirectory) {
            val token = saveCurrent(id) ?: return@request
            repository.submit(id, token)
            reload(id, keepDraft = true)
        }

    private suspend fun saveCurrent(id: Uuid): Uuid? {
        val draft = state.value.draft ?: return null
        val workspace = state.value.workspace ?: return null
        val token = workspace.draftToken ?: return null
        if (draft == workspace.draft) return token
        val saved = repository.save(id, SaveSpaceDraft(token, draft))
        mutable.update { it.copy(workspace = workspace.copy(draft = draft, draftToken = saved)) }
        return saved
    }

    suspend fun decide(
        id: Uuid,
        approved: Boolean,
    ) = request(SpaceRequestError.ReviewChanged) {
        val release = state.value.workspace?.review ?: return@request
        repository.decide(id, release.id, approved)
        // A review decision never touches the directory, so local edits must survive the reload.
        reload(id, keepDraft = true)
    }

    suspend fun publish(id: Uuid) =
        request(SpaceRequestError.PublishSpace) {
            val workspace = state.value.workspace ?: return@request
            val release = workspace.review ?: return@request
            // Publishing pins the approved directory; unsaved local edits must be saved first.
            if (state.value.draft != workspace.draft) {
                mutable.update { it.copy(error = SpaceRequestError.PublishSpace) }
                return@request
            }
            repository.publish(id, release.id)
            reload(id)
        }

    suspend fun member(
        id: Uuid,
        username: String,
        role: SpaceRole?,
    ) = request(SpaceRequestError.UpdateMember) {
        repository.member(id, SpaceMember(username, role))
        // Changing a member never touches the directory: dropping unsaved local edits here
        // silently destroyed work whenever an owner edited the directory and then managed members.
        reload(id, keepDraft = true)
    }

    suspend fun read(
        id: Uuid,
        entry: Uuid?,
        release: Uuid?,
        restricted: Boolean,
    ) = request(SpaceRequestError.Unavailable) {
        if (entry == null) {
            val snapshot = repository.read(id, restricted, release)
            mutable.update { it.copy(release = snapshot, chapter = null, chapterEntryId = null) }
        } else {
            val chapter = repository.chapter(id, entry, release, restricted)
            mutable.update { it.copy(release = chapter.release, chapter = chapter, chapterEntryId = entry) }
        }
    }

    suspend fun loadDraftChapter(
        id: Uuid,
        entryId: Uuid,
    ) = request(SpaceRequestError.LoadChapter) {
        val chapter = repository.draftChapter(id, entryId)
        mutable.update { it.copy(draftChapter = chapter, draftChapterEntryId = entryId) }
    }

    fun clearDraftChapter() {
        mutable.update { it.copy(draftChapter = null, draftChapterEntryId = null) }
    }

    suspend fun feed(
        tag: String?,
        more: Boolean = false,
    ) = request(SpaceRequestError.LoadFeed) {
        val current = state.value
        if (more && current.cursor == null) return@request
        val result = repository.feed(current.cursor.takeIf { more }, tag, standalone = true)
        val items = (if (more) current.feed + result.items else result.items).distinctBy { it.id }
        mutable.update { it.copy(feed = items, cursor = result.next, filter = tag) }
    }

    suspend fun getTags(id: Uuid) = request(SpaceRequestError.LoadTags) { repository.tags(id) }

    suspend fun setTags(
        id: Uuid,
        tags: List<String>,
    ) = request(SpaceRequestError.SaveTags) { repository.tags(id, tags) }

    private suspend fun <T> request(
        error: SpaceRequestError,
        work: suspend () -> T,
    ): T? =
        gate.withLock {
            mutable.update { it.copy(busy = true, error = null) }
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutable.update { it.copy(error = error) }
                null
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
}
