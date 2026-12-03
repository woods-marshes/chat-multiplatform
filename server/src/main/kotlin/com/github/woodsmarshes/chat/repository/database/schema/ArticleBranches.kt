package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.Table

object ArticleBranches : Table("article_branches") {
    val id = uuid("id")
    val articleId = reference("article_id", Articles.id).index()
    val roomId = reference("room_id", ArticleDraftRooms.id).uniqueIndex()
    val name = varchar("name", 80)
    val headRevisionId = reference("head_revision_id", ArticleRevisions.id).nullable()

    val editorId = reference("editor_id", Users.id).nullable()
    val reviewerId = reference("reviewer_id", Users.id).nullable()
    val reviewRevisionId = reference("review_revision_id", ArticleRevisions.id).nullable()
    val reviewStatus = varchar("review_status", 24).nullable()

    override val primaryKey = PrimaryKey(id)
}
