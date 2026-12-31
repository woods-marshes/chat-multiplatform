package com.github.woodsmarshes.chat.repository.database.schema

import com.github.woodsmarshes.chat.core.contract.serialization.ProjectJson
import com.github.woodsmarshes.chat.core.model.ArticleStats
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import org.jetbrains.exposed.v1.core.dao.id.UuidTable
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.jsonb
import kotlin.time.Clock

object Articles : UuidTable(name = "articles", uuidVersion = UuidVersion.V7) {
    val title = varchar("title", length = 512)
    val content = jsonb<JsonElement>("content", ProjectJson)
    val publishedRevisionId = uuid("published_revision_id").nullable()
    val publishedSnapshot = jsonb<PublishedArticle>("published_snapshot", ProjectJson).nullable()
    val authorId = reference("author_id", Users)
    val status = enumerationByName("status", 32, ArticleStatus::class)
    val excerpt = text("excerpt").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at").clientDefault { Clock.System.now() }
    val publishedAt = timestamp("published_at").nullable()

    val coverImage = varchar("cover_image", length = 1024).nullable()
    val deletedAt = timestamp("deleted_at").nullable()
    val slug = varchar("slug", length = 512).nullable()

    val tags = jsonb<List<String>>("tags", ProjectJson).default(emptyList())

    val stats = jsonb<ArticleStats>("stats", ProjectJson).default(ArticleStats())

    init {
        index(false, authorId)
        index(false, status, createdAt)
        uniqueIndex(slug)
        index("idx_articles_author_deleted_at", false, authorId, deletedAt)
    }
}

@Serializable
data class PublishedArticle(
    val title: String,
    val content: JsonElement,
    val excerpt: String?,
    val coverImage: String?,
)
