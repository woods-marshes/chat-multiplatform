package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.dto.article.TextAnchor
import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.json.jsonb

object ArticleAnnotations : UuidTable("article_annotations", uuidVersion = UuidVersion.V7) {
    val scope = varchar("scope", 160).index()
    val author = reference("author_id", Users)
    val originRelease = uuid("origin_release").nullable()
    val original = jsonb<TextAnchor>("original", ProjectJson)
    val anchors = jsonb<List<TextAnchor>>("anchors", ProjectJson)
    val discussion = bool("discussion")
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
    override val primaryKey = PrimaryKey(actor, request)
}
