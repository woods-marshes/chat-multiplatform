package com.github.woodsmarshes.chat.repository

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceEntry
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationMessages
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationReports
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotationRequests
import com.github.woodsmarshes.chat.repository.database.schema.ArticleAnnotations
import com.github.woodsmarshes.chat.repository.database.schema.ArticleBranches
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftMigrationCandidates
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticlePublications
import com.github.woodsmarshes.chat.repository.database.schema.ArticleReactions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceDetachedEntries
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceFeed
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaceReleases
import com.github.woodsmarshes.chat.repository.database.schema.ArticleSpaces
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.Users
import com.github.woodsmarshes.chat.repository.database.schema.YjsDocuments
import com.github.woodsmarshes.chat.utils.dbQuery
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal const val ARTICLE_TRASH_RETENTION_DAYS = 30
internal val ARTICLE_TRASH_RETENTION: Duration = ARTICLE_TRASH_RETENTION_DAYS.days
internal const val ARTICLE_TRASH_PURGE_BATCH_SIZE = 100
private const val DAY_MILLIS = 24L * 60 * 60 * 1000

/**
 * Trash lifecycle persistence: move to trash + chapter detach, restore +
 * chapter reattach, permanent deletion and expired-article cleanup. Every
 * public mutation runs inside one [dbQuery] transaction so the article state
 * and every dependent row change commit or roll back together.
 */
class ArticleTrashRepository {
    suspend fun list(
        authorId: Uuid,
        beforeDeletedAt: Instant?,
        beforeId: Uuid?,
        limit: Int,
        now: Instant,
    ): Result<ArticleTrashPage, ArticleError> =
        dbQuery {
            val cutoff = now - ARTICLE_TRASH_RETENTION
            val query =
                Articles.selectAll().where {
                    (Articles.authorId eq authorId) and Articles.deletedAt.isNotNull() and (Articles.deletedAt greater cutoff)
                }
            if (beforeDeletedAt != null && beforeId != null) {
                query.andWhere {
                    (Articles.deletedAt less beforeDeletedAt) or
                        ((Articles.deletedAt eq beforeDeletedAt) and (Articles.id less beforeId))
                }
            }
            val rows =
                query
                    .orderBy(Articles.deletedAt, SortOrder.DESC)
                    .orderBy(Articles.id, SortOrder.DESC)
                    .limit(limit + 1)
                    .toList()
            val hasMore = rows.size > limit
            val pageRows = rows.take(limit)
            val items =
                pageRows.map { row ->
                    val deletedAt = checkNotNull(row[Articles.deletedAt])
                    val expiresAt = deletedAt + ARTICLE_TRASH_RETENTION
                    ArticleTrashItem(
                        id = row[Articles.id].value,
                        title = row[Articles.title],
                        excerpt = row[Articles.excerpt],
                        coverImage = row[Articles.coverImage],
                        status = row[Articles.status],
                        deletedAt = deletedAt,
                        expiresAt = expiresAt,
                        remainingDays = articleTrashRemainingDays(expiresAt, now),
                    )
                }
            val next = pageRows.lastOrNull()?.takeIf { hasMore }
            Ok(
                ArticleTrashPage(
                    items = items,
                    nextBeforeDeletedAt = next?.get(Articles.deletedAt),
                    nextBeforeId = next?.get(Articles.id)?.value,
                ),
            )
        }

    suspend fun moveToTrash(
        userId: Uuid,
        id: Uuid,
        now: Instant,
    ): Result<Unit, ArticleError> =
        dbQuery {
            val initial =
                Articles.selectAll().where { Articles.id eq id }.singleOrNull()
                    ?: return@dbQuery Err(ArticleError.NotFound)
            if (initial[Articles.authorId].value != userId) return@dbQuery Err(ArticleError.NotFound)
            if (initial[Articles.deletedAt] != null) return@dbQuery Ok(Unit)

            // Lock every existing space first, then the article. Space save/submit
            // paths lock their space before validating/locking chapter articles,
            // so taking the same order keeps trash and stale saves deadlock-free.
            ArticleSpaces
                .select(ArticleSpaces.id)
                .orderBy(ArticleSpaces.id)
                .forUpdate()
                .toList()
            val article =
                Articles
                    .selectAll()
                    .where { Articles.id eq id }
                    .forUpdate()
                    .singleOrNull()
            if (article == null || article[Articles.authorId].value != userId) return@dbQuery Err(ArticleError.NotFound)
            if (article[Articles.deletedAt] != null) return@dbQuery Ok(Unit)
            Articles.update({ Articles.id eq id }) { it[deletedAt] = now }
            detachFromSpaces(id, now)
            Ok(Unit)
        }

    suspend fun restore(
        userId: Uuid,
        id: Uuid,
        now: Instant,
    ): Result<Article, ArticleError> =
        dbQuery {
            val initial =
                Articles.selectAll().where { Articles.id eq id }.singleOrNull()
                    ?: return@dbQuery Err(ArticleError.NotFound)
            if (initial[Articles.authorId].value != userId) return@dbQuery Err(ArticleError.NotFound)
            val initialDeletedAt = initial[Articles.deletedAt] ?: return@dbQuery Err(ArticleError.NotFound)
            if (isArticleTrashExpired(initialDeletedAt, now)) return@dbQuery Err(ArticleError.TrashExpired)

            val records =
                ArticleSpaceDetachedEntries
                    .selectAll()
                    .where { ArticleSpaceDetachedEntries.articleId eq id }
                    .toList()
            val spaceIds = records.map { it[ArticleSpaceDetachedEntries.spaceId] }.distinct().sortedBy { it.toString() }
            if (spaceIds.isNotEmpty()) {
                ArticleSpaces
                    .select(
                        ArticleSpaces.id,
                    ).where { ArticleSpaces.id inList spaceIds }
                    .orderBy(ArticleSpaces.id)
                    .forUpdate()
                    .toList()
            }
            val article =
                Articles
                    .selectAll()
                    .where { Articles.id eq id }
                    .forUpdate()
                    .singleOrNull()
            if (article == null || article[Articles.authorId].value != userId) return@dbQuery Err(ArticleError.NotFound)
            val deletedAt = article[Articles.deletedAt] ?: return@dbQuery Err(ArticleError.NotFound)
            if (isArticleTrashExpired(deletedAt, now)) return@dbQuery Err(ArticleError.TrashExpired)

            reattach(id, records, now)
            Articles.update({ Articles.id eq id }) { it[Articles.deletedAt] = null }
            val restored =
                (Articles innerJoin Users)
                    .selectAll()
                    .where { Articles.id eq id }
                    .singleOrNull() ?: return@dbQuery Err(ArticleError.OperationFailed)
            val draftRoomId =
                ArticleBranches
                    .selectAll()
                    .where { ArticleBranches.id eq id }
                    .singleOrNull()
                    ?.get(ArticleBranches.roomId)
            Ok(restored.toArticle().copy(draftRoomId = draftRoomId))
        }

    suspend fun deletePermanently(
        userId: Uuid,
        id: Uuid,
        beforePurge: suspend (Collection<Uuid>) -> Unit = {},
    ): Result<Unit, ArticleError> =
        dbQuery {
            val article =
                Articles
                    .selectAll()
                    .where { Articles.id eq id }
                    .forUpdate()
                    .singleOrNull()
                    ?: return@dbQuery Err(ArticleError.NotFound)
            if (article[Articles.authorId].value != userId || article[Articles.deletedAt] == null) {
                return@dbQuery Err(ArticleError.NotFound)
            }
            beforePurge(listOf(id))
            purgeArticle(id)
            Ok(Unit)
        }

    suspend fun emptyTrash(
        userId: Uuid,
        beforePurge: suspend (Collection<Uuid>) -> Unit = {},
    ): Result<Int, ArticleError> =
        dbQuery {
            val ids =
                Articles
                    .select(Articles.id)
                    .where { (Articles.authorId eq userId) and Articles.deletedAt.isNotNull() }
                    .orderBy(Articles.id)
                    .forUpdate()
                    .map { it[Articles.id].value }
            if (ids.isNotEmpty()) beforePurge(ids)
            ids.forEach { purgeArticle(it) }
            Ok(ids.size)
        }

    /** Purges every article whose retention window elapsed, one batch per transaction. */
    suspend fun purgeExpired(
        now: Instant,
        batchSize: Int = ARTICLE_TRASH_PURGE_BATCH_SIZE,
    ): Int {
        require(batchSize > 0) { "batchSize must be positive" }
        var total = 0
        while (true) {
            val purged = purgeExpiredBatch(now, batchSize)
            total += purged
            if (purged < batchSize) return total
        }
    }

    /** Purges one batch in its own transaction so callers can run post-commit work per batch. */
    suspend fun purgeExpiredBatch(
        now: Instant,
        batchSize: Int = ARTICLE_TRASH_PURGE_BATCH_SIZE,
        beforePurge: suspend (Collection<Uuid>) -> Unit = {},
    ): Int {
        require(batchSize > 0) { "batchSize must be positive" }
        val cutoff = now - ARTICLE_TRASH_RETENTION
        return dbQuery {
            val ids =
                Articles
                    .select(Articles.id)
                    .where { Articles.deletedAt.isNotNull() and (Articles.deletedAt lessEq cutoff) }
                    .orderBy(Articles.deletedAt, SortOrder.ASC)
                    .orderBy(Articles.id, SortOrder.ASC)
                    .limit(batchSize)
                    .forUpdate()
                    .map { it[Articles.id].value }
            if (ids.isNotEmpty()) beforePurge(ids)
            ids.forEach { purgeArticle(it) }
            ids.size
        }
    }

    private fun detachFromSpaces(
        articleId: Uuid,
        now: Instant,
    ) {
        val spaces = ArticleSpaces.selectAll().orderBy(ArticleSpaces.id).toList()
        for (space in spaces) {
            val spaceId = space[ArticleSpaces.id].value
            val draftManifest = space[ArticleSpaces.draft]
            val draftRemoved = removeArticleEntries(draftManifest.entries, articleId)
            var changed = false
            if (draftRemoved.removed.isNotEmpty()) {
                val updated =
                    ArticleSpaces.update({ ArticleSpaces.id eq spaceId }) {
                        it[ArticleSpaces.draft] = draftManifest.copy(entries = draftRemoved.remaining)
                        it[draftToken] = Uuid.random()
                        it[updatedAt] = now
                    }
                if (updated > 0) {
                    insertDetached(articleId, spaceId, null, draftRemoved.removed, now)
                    changed = true
                }
            }
            val releases =
                ArticleSpaceReleases
                    .selectAll()
                    .where { ArticleSpaceReleases.spaceId eq spaceId }
                    .orderBy(ArticleSpaceReleases.id)
                    .toList()
            for (release in releases) {
                val releaseId = release[ArticleSpaceReleases.id].value
                val manifest = release[ArticleSpaceReleases.manifest]
                val removed = removeArticleEntries(manifest.entries, articleId)
                if (removed.removed.isEmpty()) continue
                val updated =
                    ArticleSpaceReleases.update({
                        (ArticleSpaceReleases.id eq releaseId) and (ArticleSpaceReleases.spaceId eq spaceId)
                    }) {
                        it[ArticleSpaceReleases.manifest] = manifest.copy(entries = removed.remaining)
                    }
                if (updated > 0) {
                    insertDetached(articleId, spaceId, releaseId, removed.removed, now)
                    changed = true
                }
            }
            if (changed && draftRemoved.removed.isEmpty()) {
                ArticleSpaces.update({ ArticleSpaces.id eq spaceId }) { it[updatedAt] = now }
            }
        }
    }

    private fun reattach(
        articleId: Uuid,
        records: List<ResultRow>,
        now: Instant,
    ) {
        val groups =
            records.groupBy {
                it[ArticleSpaceDetachedEntries.spaceId] to it[ArticleSpaceDetachedEntries.releaseId]
            }
        val ordered =
            groups.entries.sortedWith(
                compareBy({ it.key.first.toString() }, {
                    it.key.second
                        ?.toString()
                        .orEmpty()
                }),
            )
        for ((key, group) in ordered) {
            val (spaceId, releaseId) = key
            val sorted = group.sortedBy { it[ArticleSpaceDetachedEntries.entryIndex] }
            if (releaseId == null) {
                val space =
                    ArticleSpaces.selectAll().where { ArticleSpaces.id eq spaceId }.singleOrNull()
                        ?: continue
                val manifest = space[ArticleSpaces.draft]
                val entries = insertDetachedEntries(manifest.entries, sorted)
                if (entries != manifest.entries) {
                    ArticleSpaces.update({ ArticleSpaces.id eq spaceId }) {
                        it[draft] = manifest.copy(entries = entries)
                        it[draftToken] = Uuid.random()
                        it[updatedAt] = now
                    }
                }
            } else {
                val release =
                    ArticleSpaceReleases
                        .selectAll()
                        .where {
                            (ArticleSpaceReleases.spaceId eq spaceId) and (ArticleSpaceReleases.id eq releaseId)
                        }.singleOrNull() ?: continue
                val manifest = release[ArticleSpaceReleases.manifest]
                val entries = insertDetachedEntries(manifest.entries, sorted)
                if (entries != manifest.entries) {
                    ArticleSpaceReleases.update({ ArticleSpaceReleases.id eq releaseId }) {
                        it[ArticleSpaceReleases.manifest] = manifest.copy(entries = entries)
                    }
                    ArticleSpaces.update({ ArticleSpaces.id eq spaceId }) { it[updatedAt] = now }
                }
            }
        }
        ArticleSpaceDetachedEntries.deleteWhere { ArticleSpaceDetachedEntries.articleId eq articleId }
    }

    private fun removeArticleEntries(
        entries: List<SpaceEntry>,
        articleId: Uuid,
    ): RemovedEntries {
        val removed = mutableListOf<RemovedEntry>()
        val remaining =
            entries.mapIndexedNotNull { index, entry ->
                if (entry.articleId != articleId) {
                    entry
                } else {
                    removed +=
                        RemovedEntry(
                            entry = entry,
                            index = index,
                            previousEntryId = entries.getOrNull(index - 1)?.id,
                            nextEntryId = entries.getOrNull(index + 1)?.id,
                        )
                    null
                }
            }
        return RemovedEntries(remaining, removed)
    }

    private fun insertDetached(
        articleId: Uuid,
        spaceId: Uuid,
        releaseId: Uuid?,
        removed: List<RemovedEntry>,
        now: Instant,
    ) {
        for (item in removed) {
            ArticleSpaceDetachedEntries.insert {
                it[ArticleSpaceDetachedEntries.articleId] = articleId
                it[ArticleSpaceDetachedEntries.spaceId] = spaceId
                it[ArticleSpaceDetachedEntries.releaseId] = releaseId
                it[entryId] = item.entry.id
                it[entry] = item.entry
                it[entryIndex] = item.index
                it[previousEntryId] = item.previousEntryId
                it[nextEntryId] = item.nextEntryId
                it[parentId] = item.entry.parentId
                it[createdAt] = now
            }
        }
    }

    private fun insertDetachedEntries(
        existing: List<SpaceEntry>,
        records: List<ResultRow>,
    ): List<SpaceEntry> {
        val entries = existing.toMutableList()
        for (row in records) {
            val entry = row[ArticleSpaceDetachedEntries.entry]
            if (entries.any { it.id == entry.id }) continue
            val parentId =
                entry.parentId?.takeIf { parent -> entries.any { it.id == parent && it.articleId == null } }
            val restored = if (parentId == entry.parentId) entry else entry.copy(parentId = parentId)
            entries.add(insertionIndex(entries, row), restored)
        }
        return entries
    }

    private fun insertionIndex(
        entries: List<SpaceEntry>,
        row: ResultRow,
    ): Int {
        val previous = row[ArticleSpaceDetachedEntries.previousEntryId]
        val next = row[ArticleSpaceDetachedEntries.nextEntryId]
        val previousIndex = previous?.let { id -> entries.indexOfFirst { it.id == id } } ?: -1
        val nextIndex = next?.let { id -> entries.indexOfFirst { it.id == id } } ?: -1
        if (previousIndex >= 0 && (nextIndex < 0 || previousIndex < nextIndex)) return previousIndex + 1
        if (nextIndex >= 0) return nextIndex
        return row[ArticleSpaceDetachedEntries.entryIndex].coerceIn(0, entries.size)
    }

    private fun purgeArticle(articleId: Uuid) {
        // Delete children before parents: feed/branches/publications reference
        // revisions; branches and revisions reference draft rooms; all of them
        // reference the article (yjs_documents also declares ON DELETE CASCADE,
        // but explicit ordering keeps H2 and PostgreSQL on the same path).
        ArticleSpaceFeed.deleteWhere { ArticleSpaceFeed.articleId eq articleId }
        ArticleBranches.deleteWhere { ArticleBranches.articleId eq articleId }
        ArticlePublications.deleteWhere { ArticlePublications.articleId eq articleId }
        ArticleRevisions.deleteWhere { ArticleRevisions.articleId eq articleId }
        ArticleDraftRooms.deleteWhere { ArticleDraftRooms.articleId eq articleId }
        ArticleDraftMigrationCandidates.deleteWhere { ArticleDraftMigrationCandidates.articleId eq articleId }
        YjsDocuments.deleteWhere { YjsDocuments.articleId eq articleId }
        purgeAnnotations(articleId)
        ArticleSpaceDetachedEntries.deleteWhere { ArticleSpaceDetachedEntries.articleId eq articleId }
        Articles.deleteWhere { Articles.id eq articleId }
    }

    private fun purgeAnnotations(articleId: Uuid) {
        val articleScope = "article:$articleId"
        val chapterPattern = "chapter:%:$articleId"
        // Review threads are keyed by space/entry/release and do not carry the
        // article id; the detach rows recorded at trash time identify every
        // release entry that pointed at this article.
        val reviewScopes =
            ArticleSpaceDetachedEntries
                .select(
                    ArticleSpaceDetachedEntries.spaceId,
                    ArticleSpaceDetachedEntries.entryId,
                    ArticleSpaceDetachedEntries.releaseId,
                ).where {
                    (ArticleSpaceDetachedEntries.articleId eq articleId) and
                        ArticleSpaceDetachedEntries.releaseId.isNotNull()
                }.map { row ->
                    "review:${row[ArticleSpaceDetachedEntries.spaceId]}:${row[ArticleSpaceDetachedEntries.entryId]}:" +
                        "${row[ArticleSpaceDetachedEntries.releaseId]}"
                }.distinct()
        val threadIds = mutableSetOf<Uuid>()
        ArticleAnnotations
            .select(ArticleAnnotations.id)
            .where {
                (ArticleAnnotations.scope eq articleScope) or
                    (ArticleAnnotations.scope like chapterPattern)
            }.forEach { threadIds += it[ArticleAnnotations.id].value }
        if (reviewScopes.isNotEmpty()) {
            ArticleAnnotations
                .select(ArticleAnnotations.id)
                .where { ArticleAnnotations.scope inList reviewScopes }
                .forEach { threadIds += it[ArticleAnnotations.id].value }
        }
        if (threadIds.isNotEmpty()) {
            val ids = threadIds.toList()
            ArticleAnnotationReports.deleteWhere { ArticleAnnotationReports.thread inList ids }
            ArticleAnnotationMessages.deleteWhere { ArticleAnnotationMessages.thread inList ids }
            ArticleAnnotations.deleteWhere { ArticleAnnotations.id inList ids }
        }
        ArticleReactions.deleteWhere {
            (ArticleReactions.scope eq articleScope) or (ArticleReactions.scope like chapterPattern)
        }
        if (reviewScopes.isNotEmpty()) {
            ArticleReactions.deleteWhere { ArticleReactions.scope inList reviewScopes }
        }
        val requestPatterns =
            buildList {
                add("article:$articleId:%")
                add("forward:article:$articleId:%")
                add("chapter:%:$articleId:%")
                add("forward:chapter:%:$articleId:%")
                reviewScopes.forEach { scope ->
                    add("$scope:%")
                    add("forward:$scope:%")
                }
            }
        requestPatterns.forEach { pattern ->
            ArticleAnnotationRequests.deleteWhere { ArticleAnnotationRequests.target like pattern }
        }
    }

    private data class RemovedEntry(
        val entry: SpaceEntry,
        val index: Int,
        val previousEntryId: Uuid?,
        val nextEntryId: Uuid?,
    )

    private data class RemovedEntries(
        val remaining: List<SpaceEntry>,
        val removed: List<RemovedEntry>,
    )
}

internal fun isArticleTrashExpired(
    deletedAt: Instant,
    now: Instant,
): Boolean = deletedAt <= now - ARTICLE_TRASH_RETENTION

/** Ceiling of the remaining retention window; valid trash rows are always at least one day left. */
internal fun articleTrashRemainingDays(
    expiresAt: Instant,
    now: Instant,
): Int {
    val remainingMillis = (expiresAt - now).inWholeMilliseconds
    if (remainingMillis <= 0) return 0
    return ((remainingMillis + DAY_MILLIS - 1) / DAY_MILLIS).coerceIn(1L, ARTICLE_TRASH_RETENTION_DAYS.toLong()).toInt()
}
