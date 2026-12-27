package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedCursor
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleFeedPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTags
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceArticleChoice
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftChapter
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftToken
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRelease
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewDecision
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceSummary
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceTitle
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceWorkspace
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.resources.delete
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.request.setBody
import kotlin.uuid.Uuid

class ArticleSpaceApi(
    private val client: HttpClient,
) {
    suspend fun list(mine: Boolean): List<SpaceSummary> = if (mine) client.get(V1.Spaces.Mine()).body() else client.get(V1.Spaces()).body()

    suspend fun create(title: String): SpaceSummary = client.post(V1.Spaces()) { setBody(SpaceTitle(title)) }.body()

    suspend fun delete(id: Uuid) {
        client.delete(V1.Spaces.Id(id = id))
    }

    suspend fun workspace(id: Uuid): SpaceWorkspace = client.get(V1.Spaces.Id.Workspace(V1.Spaces.Id(id = id))).body()

    suspend fun read(
        id: Uuid,
        restricted: Boolean,
        release: Uuid?,
    ): SpaceRelease {
        val space = V1.Spaces.Id(id = id)
        return when {
            restricted && release != null -> {
                client
                    .get(
                        V1.Spaces.Id.Restricted
                            .Release(V1.Spaces.Id.Restricted(space), release),
                    ).body()
            }

            restricted -> {
                client.get(V1.Spaces.Id.Restricted(space)).body()
            }

            release != null -> {
                client.get(V1.Spaces.Id.Release(space, release)).body()
            }

            else -> {
                client.get(space).body()
            }
        }
    }

    suspend fun chapter(
        id: Uuid,
        entryId: Uuid,
        releaseId: Uuid?,
        restricted: Boolean,
    ): SpaceChapter {
        val space = V1.Spaces.Id(id = id)
        return if (restricted) {
            client
                .get(
                    V1.Spaces.Id.Restricted
                        .Chapter(V1.Spaces.Id.Restricted(space), entryId, releaseId),
                ).body()
        } else {
            client.get(V1.Spaces.Id.Chapter(space, entryId, releaseId)).body()
        }
    }

    suspend fun choices(id: Uuid): List<SpaceArticleChoice> = client.get(V1.Spaces.Id.Choices(V1.Spaces.Id(id = id))).body()

    suspend fun save(
        id: Uuid,
        draft: SaveSpaceDraft,
    ): SpaceDraftToken = client.post(V1.Spaces.Id.Draft(V1.Spaces.Id(id = id))) { setBody(draft) }.body()

    suspend fun draftChapter(
        id: Uuid,
        entryId: Uuid,
    ): SpaceDraftChapter =
        client
            .get(
                V1.Spaces.Id.Draft.Chapter(
                    V1.Spaces.Id.Draft(V1.Spaces.Id(id = id)),
                    entryId,
                ),
            ).body()

    suspend fun member(
        id: Uuid,
        member: SpaceMember,
    ) {
        client.post(V1.Spaces.Id.Members(V1.Spaces.Id(id = id))) { setBody(member) }
    }

    suspend fun submit(
        id: Uuid,
        token: Uuid,
    ): SpaceRelease = client.post(V1.Spaces.Id.Review(V1.Spaces.Id(id = id))) { setBody(SpaceDraftToken(token)) }.body()

    suspend fun decide(
        id: Uuid,
        release: Uuid,
        approved: Boolean,
    ): SpaceRelease =
        client
            .post(
                V1.Spaces.Id.Review
                    .Decision(V1.Spaces.Id.Review(V1.Spaces.Id(id = id)), release),
            ) {
                setBody(SpaceReviewDecision(approved))
            }.body()

    suspend fun publish(
        id: Uuid,
        release: Uuid,
    ): SpaceRelease = client.post(V1.Spaces.Id.Publish(V1.Spaces.Id(id = id), release)).body()

    suspend fun tags(id: Uuid): ArticleTags = client.get(V1.Articles.Tags(id = id)).body()

    suspend fun tags(
        id: Uuid,
        tags: List<String>,
    ) {
        client.post(V1.Articles.Tags(id = id)) { setBody(ArticleTags(tags)) }
    }

    suspend fun feed(
        cursor: ArticleFeedCursor?,
        tag: String?,
        standalone: Boolean = false,
    ): ArticleFeedPage =
        client
            .get(
                V1.ArticleFeed(
                    beforeTime = cursor?.time?.toString(),
                    beforeId = cursor?.id,
                    tag = tag,
                    standalone = standalone.takeIf { it },
                ),
            ).body()
}
