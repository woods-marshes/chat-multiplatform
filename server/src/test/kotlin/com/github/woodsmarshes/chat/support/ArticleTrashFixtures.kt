package com.github.woodsmarshes.chat.support

import com.github.michaelbull.result.get
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.service.ArticleService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.uuid.Uuid

internal val sampleDoc: JsonElement =
    Json.parseToJsonElement(
        """{"type":"doc","content":[{"type":"paragraph","attrs":{"blockId":"intro"},"content":[{"type":"text","text":"hello"}]}]}""",
    )

internal fun uniqueTitle(prefix: String): String = "$prefix-${Uuid.random()}"

internal suspend fun ArticleService.createPublished(
    author: Uuid,
    title: String = uniqueTitle("article"),
): Article = createArticle(author, title, sampleDoc, "excerpt-$title", ArticleStatus.PUBLISHED).get()!!

internal data class BookSetup(
    val id: Uuid,
    val token: Uuid,
)

internal suspend fun ArticleSpaceRepository.createBook(
    owner: Uuid,
    title: String,
    entries: List<SpaceEntry>,
): BookSetup {
    val space = create(owner, title)
    val initial = workspace(space.id, owner).draftToken!!
    val token =
        saveDraft(
            space.id,
            owner,
            SaveSpaceDraft(initial, SpaceManifest(title, entries = entries)),
        )
    return BookSetup(space.id, token)
}
