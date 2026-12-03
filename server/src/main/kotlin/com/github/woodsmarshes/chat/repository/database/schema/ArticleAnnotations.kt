package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.datetime.CurrentTimestamp
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb

object ArticleAnnotations : UuidTable("article_annotations", uuidVersion = UuidVersion.V7) {
    val scope = varchar("scope", 160).index()
    val author = reference("author_id", Users)
    val originRelease = uuid("origin_release").nullable()
    val original = jsonb<TextAnchor>("original", ProjectJson)
    val anchors = jsonb<List<TextAnchor>>("anchors", ProjectJson)
    val discussion = bool("discussion")
    val fullArticle = bool("full_article").default(false)
    val hidden = bool("hidden").default(false)
    val resolved = bool("resolved").default(false)
    val removed = bool("removed").default(false)
}

object ArticleAnnotationMessages : UuidTable("article_annotation_messages", uuidVersion = UuidVersion.V7) {
    val thread = reference("thread_id", ArticleAnnotations).index()
    val author = reference("author_id", Users)
    val originRelease = uuid("origin_release").nullable()
    val body = text("body").nullable()
}

object ArticleAnnotationRequests : Table("article_annotation_requests") {
    val actor = reference("actor_id", Users)
    val request = uuid("request_id")
    val target = varchar("target", 200)
    val digest = varchar("digest", 64)
    val createdAt = timestamp("created_at").defaultExpression(CurrentTimestamp)

    init {
        index(false, actor, createdAt)
    }

    override val primaryKey = PrimaryKey(actor, request)
}

object ArticleReactions : Table("article_reactions") {
    val scope = varchar("scope", 160)
    val actor = reference("actor_id", Users).index()
    val kind = varchar("kind", 8)
    override val primaryKey = PrimaryKey(scope, kind, actor)
}

object ArticleAnnotationReports : Table("article_annotation_reports") {
    val thread = reference("thread_id", ArticleAnnotations)
    val actor = reference("actor_id", Users)
    override val primaryKey = PrimaryKey(thread, actor)
}
