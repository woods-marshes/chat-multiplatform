package com.github.woodsmarshes.chat.repository.database.schema

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object ArticlePublications : Table("article_publications") {
    val articleId = reference("article_id", Articles.id)
    val requestId = uuid("request_id")
    val revisionId = reference("revision_id", ArticleRevisions.id)
    val expectedRevisionId = uuid("expected_revision_id").nullable()
    val publishedAt = timestamp("published_at")

    override val primaryKey = PrimaryKey(articleId, requestId)
}
