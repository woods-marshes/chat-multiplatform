package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedItem
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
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
import kotlin.uuid.Uuid

data class SpaceScreenState(
    val publicSpaces: List<SpaceSummary> = emptyList(),
    val mySpaces: List<SpaceSummary> = emptyList(),
    val workspace: SpaceWorkspace? = null,
    val draft: SpaceManifest? = null,
    val choices: List<SpaceArticleChoice> = emptyList(),
    val release: SpaceRelease? = null,
    val chapter: SpaceChapter? = null,
    val feed: List<ArticleFeedItem> = emptyList(),
    val cursor: ArticleFeedCursor? = null,
    val filter: String? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

class SpaceScreenStateHolder(
    private val repository: ArticleSpaceRepository,
) {
    private val mutable = MutableStateFlow(SpaceScreenState())
    val state = mutable.asStateFlow()

    suspend fun list(signedIn: Boolean) =
        request("Could not load spaces.") {
            val public = repository.list(false)
            val mine = if (signedIn) repository.list(true) else emptyList()
            mutable.update { it.copy(publicSpaces = public, mySpaces = mine) }
        }

    suspend fun create(title: String): Uuid? = request("Could not create the space. Enter a title.") { repository.create(title).id }

    suspend fun manage(id: Uuid) = request("Could not open this workspace.") { reload(id) }

    private suspend fun reload(id: Uuid) {
        val workspace = repository.workspace(id)
        val choices = if (workspace.draft != null) repository.choices(id) else emptyList()
        mutable.update { it.copy(workspace = workspace, draft = workspace.draft, choices = choices) }
    }

    fun change(draft: SpaceManifest) {
        mutable.update { if (it.busy) it else it.copy(draft = draft) }
    }

    suspend fun save(id: Uuid) =
        request("Could not save the directory. Check names, membership and versions, or reload a changed draft.") {
            saveCurrent(id)
            reload(id)
        }

    suspend fun submit(id: Uuid) =
        request("Could not submit this directory. Check the selected chapters and versions.") {
            val token = saveCurrent(id) ?: return@request
            repository.submit(id, token)
            reload(id)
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
    ) = request("This review is no longer current, or you are not its reviewer.") {
        val release = state.value.workspace?.review ?: return@request
        repository.decide(id, release.id, approved)
        reload(id)
    }

    suspend fun publish(id: Uuid) =
        request("Could not publish. Approve the current directory and make sure its chapters still exist.") {
            val workspace = state.value.workspace ?: return@request
            val release = workspace.review ?: return@request
            check(state.value.draft == workspace.draft)
            repository.publish(id, release.id)
            reload(id)
        }

    suspend fun member(
        id: Uuid,
        username: String,
        role: SpaceRole?,
    ) = request("Could not update the member. Check the username.") {
        repository.member(id, SpaceMember(username, role))
        reload(id)
    }

    suspend fun read(
        id: Uuid,
        entry: Uuid?,
        release: Uuid?,
        restricted: Boolean,
    ) = request("This space or chapter is not available.") {
        if (entry == null) {
            val snapshot = repository.read(id, restricted, release)
            mutable.update { it.copy(release = snapshot, chapter = null) }
        } else {
            val chapter = repository.chapter(id, entry, release, restricted)
            mutable.update { it.copy(release = chapter.release, chapter = chapter) }
        }
    }

    suspend fun feed(
        tag: String?,
        more: Boolean = false,
    ) = request("Could not load the article feed.") {
        val current = state.value
        if (more && current.cursor == null) return@request
        val result = repository.feed(current.cursor.takeIf { more }, tag)
        val items = (if (more) current.feed + result.items else result.items).distinctBy { it.id }
        mutable.update { it.copy(feed = items, cursor = result.next, filter = tag) }
    }

    suspend fun getTags(id: Uuid) = request("Could not load tags.") { repository.tags(id) }

    suspend fun setTags(
        id: Uuid,
        tags: List<String>,
    ) = request("Could not save tags for this published article.") { repository.tags(id, tags) }

    private suspend fun <T> request(
        error: String,
        work: suspend () -> T,
    ): T? {
        val prior = mutable.value
        if (prior.busy || !mutable.compareAndSet(prior, prior.copy(busy = true, error = null))) return null
        return try {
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
