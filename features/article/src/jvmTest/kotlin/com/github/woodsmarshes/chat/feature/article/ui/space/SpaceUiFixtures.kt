package com.github.woodsmarshes.chat.feature.article.ui.space

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationReplies
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBookmark
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleShareConversation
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
import com.github.woodsmarshes.chat.core.data.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.core.data.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.core.data.repository.SpaceScreenStateHolder
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Fixtures for the offscreen render tests. Nothing here talks to a network: the state holder is
 * built on a repository that answers with these values, so a test only exercises composition.
 */
internal object SpaceFixtures {
    val spaceId: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a1")
    val draftToken: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a2")
    val releaseId: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a3")
    val articleId: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a4")
    val olderRevision: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a5")
    val publishedRevision: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a6")
    val groupId: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a7")
    val chapterId: Uuid = Uuid.parse("00000000-0000-0000-0000-0000000000a8")
    val savedAt: Instant = Instant.fromEpochSeconds(1_767_614_400)

    const val SPACE_TITLE = "Guide"
    const val ARTICLE_TITLE = "Install"
    const val GROUP_LABEL = "Part one"
    const val CHAPTER_LABEL = "Install"

    fun group(): SpaceEntry = SpaceEntry(groupId, GROUP_LABEL)

    fun chapter(): SpaceEntry = SpaceEntry(chapterId, CHAPTER_LABEL, groupId, articleId, publishedRevision)

    fun manifest(entries: List<SpaceEntry> = listOf(group(), chapter())): SpaceManifest =
        SpaceManifest(SPACE_TITLE, isPublic = true, discoverable = true, entries = entries)

    fun workspace(
        draft: SpaceManifest = manifest(),
        review: SpaceRelease? = null,
        published: SpaceRelease? = null,
    ): SpaceWorkspace =
        SpaceWorkspace(
            role = SpaceRole.OWNER,
            draft = draft,
            draftToken = draftToken,
            review = review,
            published = published,
            members = emptyList(),
        )

    fun release(manifest: SpaceManifest = manifest()): SpaceRelease = SpaceRelease(releaseId, manifest, SpaceReviewState.PUBLISHED)

    /** Newest first, exactly as the server orders them. */
    fun choices(): List<SpaceArticleChoice> =
        listOf(
            SpaceArticleChoice(articleId, ARTICLE_TITLE, publishedRevision, savedAt, published = true),
            SpaceArticleChoice(articleId, ARTICLE_TITLE, olderRevision, savedAt, published = false),
        )

    fun controller(): SpaceScreenStateHolder = SpaceScreenStateHolder(StubSpaceRepository(workspace()))
}

internal class StubSpaceRepository(
    private val workspace: SpaceWorkspace,
) : ArticleSpaceRepository {
    override suspend fun list(mine: Boolean): List<SpaceSummary> = emptyList()

    override suspend fun create(title: String): SpaceSummary = SpaceSummary(SpaceFixtures.spaceId, title, SpaceRole.OWNER)

    override suspend fun delete(id: Uuid) = Unit

    override suspend fun workspace(id: Uuid): SpaceWorkspace = workspace

    override suspend fun read(
        id: Uuid,
        restricted: Boolean,
        release: Uuid?,
    ): SpaceRelease = SpaceFixtures.release()

    override suspend fun chapter(
        id: Uuid,
        entry: Uuid,
        release: Uuid?,
        restricted: Boolean,
    ): SpaceChapter = error("the offscreen tests never open a chapter WebView")

    override suspend fun choices(id: Uuid): List<SpaceArticleChoice> = SpaceFixtures.choices()

    override suspend fun draftChapter(
        id: Uuid,
        entry: Uuid,
    ): SpaceDraftChapter = error("the offscreen tests never load draft chapter content")

    override suspend fun save(
        id: Uuid,
        draft: SaveSpaceDraft,
    ): Uuid = draft.token

    override suspend fun member(
        id: Uuid,
        member: SpaceMember,
    ) = Unit

    override suspend fun submit(
        id: Uuid,
        token: Uuid,
    ): SpaceRelease = SpaceFixtures.release()

    override suspend fun decide(
        id: Uuid,
        release: Uuid,
        approved: Boolean,
    ): SpaceRelease = SpaceFixtures.release()

    override suspend fun publish(
        id: Uuid,
        release: Uuid,
    ): SpaceRelease = SpaceFixtures.release()

    override suspend fun feed(
        cursor: ArticleFeedCursor?,
        tag: String?,
        standalone: Boolean,
    ): ArticleFeedPage = ArticleFeedPage(emptyList(), null)

    override suspend fun tags(id: Uuid): List<String> = emptyList()

    override suspend fun tags(
        id: Uuid,
        tags: List<String>,
    ) = Unit
}

/** SpaceHome resolves this through Koin, so the tests provide an inert one. */
internal class StubAnnotationRepository : ArticleAnnotationRepository {
    override suspend fun replies(
        target: AnnotationTarget,
        id: Uuid,
        cursor: Uuid,
    ): AnnotationReplies = error("not used")

    override suspend fun bookmarks(): List<ArticleBookmark> = emptyList()

    override suspend fun conversations(): List<ArticleShareConversation> = emptyList()

    override suspend fun list(
        target: AnnotationTarget,
        before: Uuid?,
    ): AnnotationView = AnnotationView(emptyList())

    override suspend fun apply(
        target: AnnotationTarget,
        command: AnnotationCommand,
    ): AnnotationView = AnnotationView(emptyList())
}
