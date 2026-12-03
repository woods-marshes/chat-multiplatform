package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.json.jsonb
import kotlin.time.Instant
import kotlin.uuid.Uuid

object ArticleRevisions : UuidTable(name = "article_revisions", uuidVersion = UuidVersion.V7) {
    val articleId = reference("article_id", Articles.id)
    val createdBy = reference("created_by", Users.id)
    val createdAt = timestamp("created_at")
    val snapshot = jsonb<PublishedArticle>("snapshot", ProjectJson)

    // Parent links are set only when the immutable version is inserted.
    val parentId = uuid("parent_id").nullable()
    val mergeParentId = uuid("merge_parent_id").nullable()
    val draftRoomId = reference("draft_room_id", ArticleDraftRooms.id).nullable()
    val checkpointRequestId = uuid("checkpoint_request_id").nullable()
    val checkpointState = blob("checkpoint_state").nullable()

    init {
        index(false, articleId, createdAt)
        uniqueIndex("idx_article_revision_checkpoint", draftRoomId, checkpointRequestId)
    }
}

internal fun recordPublishedRevision(
    article: Uuid,
    author: Uuid,
    publishedAt: Instant,
    content: PublishedArticle,
): Uuid {
    val revisionId =
        ArticleRevisions
            .insert {
                it[articleId] = article
                it[createdBy] = author
                it[createdAt] = publishedAt
                it[snapshot] = content
            }[ArticleRevisions.id]
            .value
    check(Articles.update({ Articles.id eq article }) { it[publishedRevisionId] = revisionId } == 1)
    return revisionId
}
