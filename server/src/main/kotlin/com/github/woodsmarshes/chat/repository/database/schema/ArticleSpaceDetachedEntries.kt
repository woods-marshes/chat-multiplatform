package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb

/**
 * Chapter entries removed from book drafts and release manifests while their
 * article is in the trash. A row keeps the original entry plus enough
 * positional context to put it back where it was when the article is restored.
 *
 * [spaceId] and [releaseId] are plain ids instead of foreign keys: deleting a
 * book or release is independent from the article lifecycle, must not delete
 * the article, and must not fail because a detach record still references it.
 * Restore skips missing spaces/releases and purges the leftover rows.
 */
object ArticleSpaceDetachedEntries : UuidTable("article_space_detached_entries") {
    val articleId = reference("article_id", Articles)
    val spaceId = uuid("space_id")
    val releaseId = uuid("release_id").nullable()
    val entryId = uuid("entry_id")
    val entry = jsonb<SpaceEntry>("entry_json", ProjectJson)
    val entryIndex = integer("entry_index")
    val previousEntryId = uuid("previous_entry_id").nullable()
    val nextEntryId = uuid("next_entry_id").nullable()
    val parentId = uuid("parent_id").nullable()
    val createdAt = timestamp("created_at")

    init {
        index(false, articleId)
    }
}
