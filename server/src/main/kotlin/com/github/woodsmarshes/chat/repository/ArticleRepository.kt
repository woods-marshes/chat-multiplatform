package com.github.woodsmarshes.chat.repository

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleBranch
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticlePublicationReceipt
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleRevision
import com.github.woodsmarshes.chat.core.contract.dto.article.CreateArticleBranchRequest
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.repository.database.schema.recordPublishedRevision
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.statements.api.ExposedBlob
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Clock
import kotlin.time.Instant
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

    suspend fun createBlank(authorId: Uuid): Article

    suspend fun listBranches(
        articleId: Uuid,
        userId: Uuid,
    ): Result<List<ArticleBranch>, ArticleError>

    suspend fun createBranch(
        articleId: Uuid,
        userId: Uuid,
        request: CreateArticleBranchRequest,
    ): Result<ArticleBranch, ArticleError>

    suspend fun getRevision(
        articleId: Uuid,
        userId: Uuid,
        revisionId: Uuid,
    ): Result<ArticleRevision, ArticleError>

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

    suspend fun publishRevision(
        userId: Uuid,
        articleId: Uuid,
        request: PublishArticleRevisionRequest,
    ): Result<ArticlePublicationReceipt, ArticleError>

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
            val id =
                Articles
                    .insert {
                        it[this.title] = title.orEmpty()
                        it[this.content] = content
                        it[this.authorId] = authorId
                        it[this.status] = status
                        it[this.excerpt] = excerpt
                        it[this.createdAt] = now
                        it[this.updatedAt] = now
                        it[this.coverImage] = coverImage
                        if (status == ArticleStatus.PUBLISHED) it[publishedAt] = now
                    }[Articles.id]
                    .value
            if (status == ArticleStatus.PUBLISHED) {
                recordPublishedRevision(id, authorId, now, PublishedArticle(title.orEmpty(), content, excerpt, coverImage))
            }
            findAuthorArticle(id)
        }

    override suspend fun createBlank(authorId: Uuid): Article =
        dbQuery {
            val now = Clock.System.now()
            val articleId =
                Articles
                    .insert {
                        it[this.authorId] = authorId
                        it[title] = "Untitled"
                        it[content] = JsonObject(emptyMap())
                        it[status] = ArticleStatus.DRAFT
                        it[createdAt] = now
                        it[updatedAt] = now
                    }[Articles.id]
                    .value
            ArticleDraftRooms.insert {
                it[id] = articleId
                it[this.articleId] = articleId
                // An empty Yjs update; the room keeps its identity for the lifetime of the draft.
                it[state] = ExposedBlob(byteArrayOf(0, 0))
                it[updatedAt] = now
            }
            ArticleBranches.insert {
                it[id] = articleId
                it[this.articleId] = articleId
                it[roomId] = articleId
                it[name] = "main"
            }
            checkNotNull(findAuthorArticle(articleId))
        }

    private fun canReadHistory(
        articleId: Uuid,
        userId: Uuid,
        lock: Boolean = false,
    ): Boolean {
        val query =
            Articles.selectAll().where {
                (Articles.id eq articleId) and (Articles.authorId eq userId) and Articles.deletedAt.isNull()
            }
        if (lock) query.forUpdate()
        return query.singleOrNull() != null
    }

    override suspend fun listBranches(
        articleId: Uuid,
        userId: Uuid,
    ): Result<List<ArticleBranch>, ArticleError> =
        dbQuery {
            if (!canReadHistory(articleId, userId)) return@dbQuery Err(ArticleError.NotFound)
            Ok(
                ArticleBranches
                    .selectAll()
                    .where { ArticleBranches.articleId eq articleId }
                    .orderBy(ArticleBranches.name)
                    .map {
                        ArticleBranch(
                            it[ArticleBranches.id],
                            it[ArticleBranches.roomId],
                            it[ArticleBranches.name],
                            it[ArticleBranches.headRevisionId]?.value,
                        )
                    },
            )
        }

    override suspend fun createBranch(
        articleId: Uuid,
        userId: Uuid,
        request: CreateArticleBranchRequest,
    ): Result<ArticleBranch, ArticleError> =
        dbQuery {
            if (!canReadHistory(articleId, userId, lock = true)) return@dbQuery Err(ArticleError.NotFound)
            val name = request.name.trim()
            if (name.isEmpty() || name.length > 80 || name.equals("main", ignoreCase = true)) {
                return@dbQuery Err(ArticleError.InvalidBranchName)
            }
            val base = findRevision(articleId, request.baseRevisionId) ?: return@dbQuery Err(ArticleError.NotFound)
            val state = base[ArticleRevisions.checkpointState] ?: return@dbQuery Err(ArticleError.RevisionConflict)
            val id = Uuid.random()
            ArticleDraftRooms.insert {
                it[ArticleDraftRooms.id] = id
                it[ArticleDraftRooms.articleId] = articleId
                it[ArticleDraftRooms.state] = state
                it[updatedAt] = Clock.System.now()
            }
            ArticleBranches.insert {
                it[ArticleBranches.id] = id
                it[ArticleBranches.articleId] = articleId
                it[roomId] = id
                it[ArticleBranches.name] = name
                it[headRevisionId] = request.baseRevisionId
            }
            Ok(ArticleBranch(id, id, name, request.baseRevisionId))
        }

    private fun findRevision(
        articleId: Uuid,
        revisionId: Uuid,
    ): ResultRow? =
        ArticleRevisions
            .selectAll()
            .where {
                (ArticleRevisions.id eq revisionId) and (ArticleRevisions.articleId eq articleId)
            }.singleOrNull()

    override suspend fun getRevision(
        articleId: Uuid,
        userId: Uuid,
        revisionId: Uuid,
    ): Result<ArticleRevision, ArticleError> =
        dbQuery {
            if (!canReadHistory(articleId, userId)) return@dbQuery Err(ArticleError.NotFound)
            val row = findRevision(articleId, revisionId) ?: return@dbQuery Err(ArticleError.NotFound)
            val snapshot = row[ArticleRevisions.snapshot]
            Ok(
                ArticleRevision(
                    revisionId,
                    row[ArticleRevisions.createdBy].value,
                    row[ArticleRevisions.createdAt],
                    snapshot.title,
                    snapshot.content,
                    row[ArticleRevisions.parentId],
                    row[ArticleRevisions.mergeParentId],
                ),
            )
        }

    private fun findAuthorArticle(id: Uuid): Article? =
        (Articles innerJoin Users)
            .selectAll()
            .where { Articles.id eq id }
            .singleOrNull()
            ?.toArticle()
            ?.let { article ->
                val room =
                    ArticleBranches
                        .selectAll()
                        .where { ArticleBranches.id eq id }
                        .singleOrNull()
                        ?.get(ArticleBranches.roomId)
                article.copy(draftRoomId = room)
            }

    override suspend fun getById(id: Uuid): Article? = dbQuery { findAuthorArticle(id) }

    private fun publishedRows() =
        (Articles innerJoin Users)
            .join(ArticleRevisions, JoinType.INNER, Articles.publishedRevisionId, ArticleRevisions.id) {
                ArticleRevisions.articleId eq Articles.id
            }.selectAll()
            .where { Articles.deletedAt.isNull() }

    override suspend fun getPublishedById(id: Uuid): Article? =
        dbQuery { publishedRows().andWhere { Articles.id eq id }.singleOrNull()?.toPublishedArticle() }

    private fun ResultRow.toPublishedArticle(): Article {
        val snapshot = this[ArticleRevisions.snapshot]
        return toArticle().copy(
            title = snapshot.title,
            content = snapshot.content,
            excerpt = snapshot.excerpt,
            coverImage = snapshot.coverImage,
            status = ArticleStatus.PUBLISHED,
            updatedAt = this[Articles.publishedAt] ?: this[ArticleRevisions.createdAt],
        )
    }

    override suspend fun listAll(
        beforeId: Uuid?,
        limit: Int,
        getMyArticle: Boolean,
        authorId: Uuid?,
    ): List<Article> =
        dbQuery {
            val query = if (getMyArticle) (Articles innerJoin Users).selectAll().where { Articles.deletedAt.isNull() } else publishedRows()
            beforeId?.let { query.andWhere { Articles.id less it } }
            authorId?.let { query.andWhere { Articles.authorId eq it } }
            query
                .orderBy(Articles.id, SortOrder.DESC)
                .limit(limit)
                .map { if (getMyArticle) it.toArticle() else it.toPublishedArticle() }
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
                val migrated =
                    ArticleDraftRooms
                        .selectAll()
                        .where { ArticleDraftRooms.articleId eq id }
                        .limit(1)
                        .any()
                if (migrated) throw AppException(ArticleError.RevisionConflict)
                val current = PublishedArticle(row[Articles.title], row[Articles.content], row[Articles.excerpt], row[Articles.coverImage])
                Articles.update(where = { Articles.id eq id }) {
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
                if (status == ArticleStatus.PUBLISHED) {
                    recordPublishedRevision(
                        id,
                        userId,
                        now,
                        PublishedArticle(
                            title ?: current.title,
                            content ?: current.content,
                            excerpt ?: current.excerpt,
                            coverImage ?: current.coverImage,
                        ),
                    )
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
                    it[this.coverImage] = coverImage
                }
                if (pubAt !=
                    null
                ) {
                    recordPublishedRevision(id, userId, pubAt, PublishedArticle(title.orEmpty(), content, excerpt, coverImage))
                }
            }

            findAuthorArticle(id)
        }

    override suspend fun publishRevision(
        userId: Uuid,
        articleId: Uuid,
        request: PublishArticleRevisionRequest,
    ): Result<ArticlePublicationReceipt, ArticleError> =
        dbQuery {
            val article =
                Articles
                    .selectAll()
                    .where { (Articles.id eq articleId) and (Articles.authorId eq userId) and Articles.deletedAt.isNull() }
                    .forUpdate()
                    .singleOrNull() ?: return@dbQuery Err(ArticleError.NotFound)
            val existing =
                ArticlePublications
                    .selectAll()
                    .where { (ArticlePublications.articleId eq articleId) and (ArticlePublications.requestId eq request.requestId) }
                    .singleOrNull()
            if (existing != null) {
                if (existing[ArticlePublications.revisionId].value != request.revisionId ||
                    existing[ArticlePublications.expectedRevisionId] != request.expectedPublishedRevisionId
                ) {
                    return@dbQuery Err(ArticleError.RevisionConflict)
                }
                return@dbQuery Ok(ArticlePublicationReceipt(request.revisionId, existing[ArticlePublications.publishedAt]))
            }
            if (article[Articles.publishedRevisionId] != request.expectedPublishedRevisionId) {
                return@dbQuery Err(ArticleError.RevisionConflict)
            }
            val revision =
                ArticleRevisions
                    .selectAll()
                    .where {
                        (ArticleRevisions.id eq request.revisionId) and (ArticleRevisions.articleId eq articleId)
                    }.singleOrNull() ?: return@dbQuery Err(ArticleError.NotFound)
            val roomId = revision[ArticleRevisions.draftRoomId] ?: return@dbQuery Err(ArticleError.RevisionConflict)
            val room =
                ArticleDraftRooms
                    .selectAll()
                    .where {
                        (ArticleDraftRooms.id eq roomId) and
                            (ArticleDraftRooms.articleId eq articleId) and
                            ArticleDraftRooms.retiredAt.isNull()
                    }.forUpdate()
                    .singleOrNull()
            if (room == null ||
                !ArticleBranches
                    .selectAll()
                    .where {
                        (ArticleBranches.id eq articleId) and (ArticleBranches.roomId eq roomId)
                    }.any()
            ) {
                return@dbQuery Err(ArticleError.RevisionConflict)
            }

            val now = Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds())
            ArticlePublications.insert {
                it[ArticlePublications.articleId] = articleId
                it[requestId] = request.requestId
                it[revisionId] = request.revisionId
                it[expectedRevisionId] = request.expectedPublishedRevisionId
                it[publishedAt] = now
            }
            check(
                Articles.update({ Articles.id eq articleId }) {
                    it[publishedRevisionId] = request.revisionId
                    it[publishedAt] = now
                    it[status] = ArticleStatus.PUBLISHED
                } == 1,
            )
            Ok(ArticlePublicationReceipt(request.revisionId, now))
        }

    override suspend fun delete(id: Uuid): Boolean =
        dbQuery {
            val existing =
                Articles
                    .selectAll()
                    .where { Articles.id eq id }
                    .forUpdate()
                    .singleOrNull()
                    ?: return@dbQuery false
            // Idempotent legacy entry point: never move the retention deadline forward.
            if (existing[Articles.deletedAt] == null) {
                Articles.update(where = { Articles.id eq id }) {
                    it[this.deletedAt] = Clock.System.now()
                }
            }
            true
        }
}
