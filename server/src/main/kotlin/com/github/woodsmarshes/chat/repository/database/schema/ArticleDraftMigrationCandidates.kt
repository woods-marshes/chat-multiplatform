package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.json.jsonb

object ArticleDraftMigrationCandidates : Table("article_draft_migration_candidates") {
    val articleId = reference("article_id", Articles.id)
    val sourceStatus = varchar("source_status", 16)
    val legacyRest = jsonb<PublishedArticle>("legacy_rest", ProjectJson)
    val legacyYjs = blob("legacy_yjs").nullable()

    override val primaryKey = PrimaryKey(articleId)
}
