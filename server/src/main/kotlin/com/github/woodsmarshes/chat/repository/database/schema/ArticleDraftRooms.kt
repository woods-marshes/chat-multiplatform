package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object ArticleDraftRooms : Table("article_draft_rooms") {
    val id = uuid("id")
    val articleId = reference("article_id", Articles.id).index()
    val state = blob("state")
    val updatedAt = timestamp("updated_at")
    val retiredAt = timestamp("retired_at").nullable()

    override val primaryKey = PrimaryKey(id)
}
