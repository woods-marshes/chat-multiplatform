package com.github.woodsmarshes.chat.core.data.repository

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleSpaceApi
import org.koin.dsl.module
import kotlin.uuid.Uuid

interface ArticleSpaceRepository {
    suspend fun list(mine: Boolean): List<SpaceSummary>

    suspend fun create(title: String): SpaceSummary

    suspend fun delete(id: Uuid)

    suspend fun workspace(id: Uuid): SpaceWorkspace

    suspend fun read(
        id: Uuid,
        restricted: Boolean,
        release: Uuid?,
    ): SpaceRelease

    suspend fun chapter(
        id: Uuid,
        entry: Uuid,
        release: Uuid?,
        restricted: Boolean,
    ): SpaceChapter

    suspend fun choices(id: Uuid): List<SpaceArticleChoice>

    suspend fun draftChapter(
        id: Uuid,
        entry: Uuid,
    ): SpaceDraftChapter

    suspend fun save(
        id: Uuid,
        draft: SaveSpaceDraft,
    ): Uuid

    suspend fun member(
        id: Uuid,
        member: SpaceMember,
    )

    suspend fun submit(
        id: Uuid,
        token: Uuid,
    ): SpaceRelease

    suspend fun decide(
        id: Uuid,
        release: Uuid,
        approved: Boolean,
    ): SpaceRelease

    suspend fun publish(
        id: Uuid,
        release: Uuid,
    ): SpaceRelease

    suspend fun feed(
        cursor: ArticleFeedCursor?,
        tag: String?,
        standalone: Boolean = false,
    ): ArticleFeedPage

    suspend fun tags(id: Uuid): List<String>

    suspend fun tags(
        id: Uuid,
        tags: List<String>,
    )
}

class NetworkArticleSpaceRepository(
    private val api: ArticleSpaceApi,
) : ArticleSpaceRepository {
    override suspend fun list(mine: Boolean) = api.list(mine)

    override suspend fun create(title: String) = api.create(title)

    override suspend fun delete(id: Uuid) = api.delete(id)

    override suspend fun workspace(id: Uuid) = api.workspace(id)

    override suspend fun read(
        id: Uuid,
        restricted: Boolean,
        release: Uuid?,
    ) = api.read(id, restricted, release)

    override suspend fun chapter(
        id: Uuid,
        entry: Uuid,
        release: Uuid?,
        restricted: Boolean,
    ) = api.chapter(id, entry, release, restricted)

    override suspend fun choices(id: Uuid) = api.choices(id)

    override suspend fun draftChapter(
        id: Uuid,
        entry: Uuid,
    ) = api.draftChapter(id, entry)

    override suspend fun save(
        id: Uuid,
        draft: SaveSpaceDraft,
    ): Uuid = api.save(id, draft).token

    override suspend fun member(
        id: Uuid,
        member: SpaceMember,
    ) = api.member(id, member)

    override suspend fun submit(
        id: Uuid,
        token: Uuid,
    ) = api.submit(id, token)

    override suspend fun decide(
        id: Uuid,
        release: Uuid,
        approved: Boolean,
    ) = api.decide(id, release, approved)

    override suspend fun publish(
        id: Uuid,
        release: Uuid,
    ) = api.publish(id, release)

    override suspend fun feed(
        cursor: ArticleFeedCursor?,
        tag: String?,
        standalone: Boolean,
    ) = api.feed(cursor, tag, standalone)

    override suspend fun tags(id: Uuid) = api.tags(id).tags

    override suspend fun tags(
        id: Uuid,
        tags: List<String>,
    ) = api.tags(id, tags)
}

val articleSpaceDataModule =
    module {
        single<ArticleSpaceRepository> { NetworkArticleSpaceRepository(get()) }
        single<ArticleAnnotationRepository> { NetworkArticleAnnotationRepository(get()) }
    }
