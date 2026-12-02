package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.serialization.json.JsonElement
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.uuid.Uuid

interface ArticleRepository {
    suspend fun create(
        authorId: Uuid,
        title: String? = "",
        content: JsonElement,
        status: ArticleStatus,
        excerpt: String?,
        coverImage: String? = null,
    ): Article?

    suspend fun getById(id: Uuid): Article?

    suspend fun getPublishedById(id: Uuid): Article?

    suspend fun listAll(
        beforeId: Uuid? = null,
        limit: Int,
        getMyArticle: Boolean,
        authorId: Uuid? = null,
    ): List<Article>

    suspend fun update(
        id: Uuid,
        title: String?,
        content: JsonElement?,
        status: ArticleStatus?,
        excerpt: String?,
        coverImage: String? = null,
    ): Boolean

    suspend fun save(
        existing: Article?,
        id: Uuid,
        userId: Uuid,
        title: String?,
        content: JsonElement?,
        status: ArticleStatus,
        excerpt: String?,
        coverImage: String? = null,
    ): Article?

    suspend fun delete(id: Uuid): Boolean
}

class ArticleDataSourceImpl : ArticleRepository {
    override suspend fun create(
        authorId: Uuid,
        title: String?,
        content: JsonElement,
        status: ArticleStatus,
        excerpt: String?,
        coverImage: String?,
    ): Article? =
        dbQuery {
            val now = Clock.System.now()
            Articles
                .insert {
                    it[this.title] = title ?: ""
                    it[this.content] = content
                    it[this.authorId] = authorId
                    it[this.status] = status
                    it[this.excerpt] = excerpt
                    it[this.createdAt] = now
                    it[this.updatedAt] = now
                    it[this.coverImage] = coverImage
                    if (status == ArticleStatus.PUBLISHED) {
                        it[publishedSnapshot] = PublishedArticle(title.orEmpty(), content, excerpt, coverImage)
                        it[publishedAt] = now
                    }
                }.resultedValues
                ?.singleOrNull()
                ?.toArticle(
                    Users
                        .selectAll()
                        .where { Users.id eq authorId }
                        .map { it.toSimpleUser() }
                        .singleOrNull(),
                )
        }

    override suspend fun getById(id: Uuid): Article? =
        dbQuery {
            (Articles innerJoin Users)
                .selectAll()
                .where {
                    Articles.id eq id
                }.map { it.toArticle() }
                .singleOrNull()
        }

    override suspend fun getPublishedById(id: Uuid): Article? =
        dbQuery {
            (Articles innerJoin Users)
                .selectAll()
                .where {
                    (Articles.id eq id) and Articles.deletedAt.isNull() and
                        ((Articles.status eq ArticleStatus.PUBLISHED) or Articles.publishedSnapshot.isNotNull())
                }.singleOrNull()
                ?.let { it.toArticle().asPublished(it[Articles.publishedSnapshot]) }
        }

    private fun Article.asPublished(snapshot: PublishedArticle?): Article =
        if (snapshot == null) {
            this
        } else {
            copy(
                title = snapshot.title,
                content = snapshot.content,
                excerpt = snapshot.excerpt,
                coverImage = snapshot.coverImage,
                status = ArticleStatus.PUBLISHED,
                updatedAt = publishedAt ?: updatedAt,
            )
        }

    override suspend fun listAll(
        beforeId: Uuid?,
        limit: Int,
        getMyArticle: Boolean,
        authorId: Uuid?,
    ): List<Article> =
        dbQuery {
            val query =
                (Articles innerJoin Users)
                    .selectAll()
                    .where {
                        Articles.deletedAt.isNull()
                    }
            if (!getMyArticle) {
                query.andWhere { (Articles.status eq ArticleStatus.PUBLISHED) or Articles.publishedSnapshot.isNotNull() }
            }
            beforeId?.let { query.andWhere { Articles.id less it } }
            authorId?.let { query.andWhere { Articles.authorId eq it } }
            query
                .orderBy(Articles.id, SortOrder.DESC)
                .limit(limit)
                .map { if (getMyArticle) it.toArticle() else it.toArticle().asPublished(it[Articles.publishedSnapshot]) }
        }

    override suspend fun update(
        id: Uuid,
        title: String?,
        content: JsonElement?,
        status: ArticleStatus?,
        excerpt: String?,
        coverImage: String?,
    ): Boolean =
        dbQuery {
            val existing = getById(id) ?: return@dbQuery false
            save(existing, id, existing.author.id, title, content, status ?: ArticleStatus.DRAFT, excerpt, coverImage) != null
        }

    override suspend fun save(
        existing: Article?,
        id: Uuid,
        userId: Uuid,
        title: String?,
        content: JsonElement?,
        status: ArticleStatus,
        excerpt: String?,
        coverImage: String?,
    ): Article? =
        dbQuery {
            val now = Clock.System.now()

            if (existing != null) {
                val row =
                    Articles
                        .selectAll()
                        .where { (Articles.id eq id) and (Articles.authorId eq userId) and Articles.deletedAt.isNull() }
                        .forUpdate()
                        .singleOrNull() ?: return@dbQuery null
                val current = PublishedArticle(row[Articles.title], row[Articles.content], row[Articles.excerpt], row[Articles.coverImage])
                Articles.update(where = { Articles.id eq id }) {
                    if (status == ArticleStatus.PUBLISHED) {
                        it[publishedSnapshot] =
                            PublishedArticle(
                                title ?: current.title,
                                content ?: current.content,
                                excerpt ?: current.excerpt,
                                coverImage ?: current.coverImage,
                            )
                    } else if (row[Articles.status] == ArticleStatus.PUBLISHED && row[Articles.publishedSnapshot] == null) {
                        it[publishedSnapshot] = current
                    }
                    it[this.status] = status
                    it[this.updatedAt] = now
                    if (content != null) it[this.content] = content
                    if (title != null) it[this.title] = title
                    if (excerpt != null) it[this.excerpt] = excerpt
                    if (coverImage != null) it[this.coverImage] = coverImage
                    if (status == ArticleStatus.PUBLISHED) {
                        it[Articles.publishedAt] = now
                    }
                }
            } else {
                if (content == null) return@dbQuery null
                val pubAt = if (status == ArticleStatus.PUBLISHED) now else null
                Articles.insert {
                    it[this.id] = id
                    it[this.title] = title ?: ""
                    it[this.content] = content
                    it[this.authorId] = userId
                    it[this.status] = status
                    it[this.excerpt] = excerpt
                    it[this.createdAt] = now
                    it[this.updatedAt] = now
                    it[this.publishedAt] = pubAt
                    if (pubAt != null) it[publishedSnapshot] = PublishedArticle(title.orEmpty(), content, excerpt, coverImage)
                    it[this.coverImage] = coverImage
                }
            }

            (Articles innerJoin Users)
                .selectAll()
                .where { Articles.id eq id }
                .map { it.toArticle() }
                .singleOrNull()
        }

    override suspend fun delete(id: Uuid): Boolean =
        dbQuery {
            Articles.update(where = { Articles.id eq id }) {
                it[this.deletedAt] = Clock.System.now()
            } > 0
        }
}
