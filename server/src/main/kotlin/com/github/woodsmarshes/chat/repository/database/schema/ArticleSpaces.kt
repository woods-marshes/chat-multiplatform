package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceManifest
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewState
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceRole
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb

object ArticleSpaces : UuidTable("article_spaces") {
    val ownerId = reference("owner_id", Users)
    val draft = jsonb<SpaceManifest>("draft", ProjectJson)
    val draftToken = uuid("draft_token")
    val reviewId = uuid("review_id").nullable()
    val publishedId = uuid("published_id").nullable()
    val updatedAt = timestamp("updated_at").nullable()
}

object ArticleSpaceMembers : Table("article_space_members") {
    val spaceId = reference("space_id", ArticleSpaces)
    val userId = reference("user_id", Users).index()
    val role = enumerationByName<SpaceRole>("role", 16)
    override val primaryKey = PrimaryKey(spaceId, userId)
}

object ArticleSpaceReleases : UuidTable("article_space_releases") {
    val spaceId = reference("space_id", ArticleSpaces).index()
    val manifest = jsonb<SpaceManifest>("manifest", ProjectJson)
    val draftToken = uuid("draft_token")
    val state = enumerationByName<SpaceReviewState>("state", 24)
    val public = bool("is_public")
}

object ArticleSpaceFeed : Table("article_space_feed") {
    val spaceId = reference("space_id", ArticleSpaces)
    val articleId = reference("article_id", Articles).index()
    val entryId = uuid("entry_id")
    val revisionId = reference("revision_id", ArticleRevisions)
    val label = varchar("label", 200)
    val announcedAt = timestamp("announced_at")
    val tags = jsonb<List<String>>("tags", ProjectJson)
    override val primaryKey = PrimaryKey(spaceId, articleId)
}
