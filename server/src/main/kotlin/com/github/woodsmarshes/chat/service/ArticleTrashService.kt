package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.coroutineBinding
import com.github.michaelbull.result.getError
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPurgeResult
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.repository.ARTICLE_TRASH_PURGE_BATCH_SIZE
import com.github.woodsmarshes.chat.repository.ArticleImageReferenceRepository
import com.github.woodsmarshes.chat.repository.ArticleTrashRepository
import com.github.woodsmarshes.chat.utils.MAX_PAGE_SIZE
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ArticleTrashService(
    private val repository: ArticleTrashRepository,
    private val imageReferences: ArticleImageReferenceRepository = ArticleImageReferenceRepository(),
    private val imageLifecycle: ArticleImageLifecycle? = null,
) {
    private val logger = LoggerFactory.getLogger(ArticleTrashService::class.java)

    suspend fun listTrash(
        userId: Uuid,
        beforeDeletedAt: String? = null,
        beforeId: Uuid? = null,
        limit: Int = 50,
        now: Instant = Clock.System.now(),
    ): Result<ArticleTrashPage, ArticleError> {
        if ((beforeDeletedAt == null) != (beforeId == null)) return Err(ArticleError.InvalidSpace)
        val cursor =
            beforeDeletedAt?.let { raw ->
                runCatching { Instant.parse(raw) }.getOrNull() ?: return Err(ArticleError.InvalidSpace)
            }
        return repository.list(userId, cursor, beforeId, limit.coerceIn(1, MAX_PAGE_SIZE), now)
    }

    suspend fun moveToTrash(
        userId: Uuid,
        id: Uuid,
        now: Instant = Clock.System.now(),
    ): Result<Unit, ArticleError> = repository.moveToTrash(userId, id, now)

    suspend fun restore(
        userId: Uuid,
        id: Uuid,
        now: Instant = Clock.System.now(),
    ): Result<Article, ArticleError> = repository.restore(userId, id, now)

    suspend fun permanentlyDelete(
        userId: Uuid,
        id: Uuid,
    ): Result<Unit, ArticleError> {
        if (imageLifecycle == null) return repository.deletePermanently(userId, id)
        var candidates = emptySet<String>()
        // Candidate file names are read inside the transaction, before rows are deleted.
        val result =
            repository.deletePermanently(userId, id) { articleIds ->
                candidates = collectCandidateImages(articleIds)
            }
        if (result.getError() == null) cleanupImages(candidates)
        return result
    }

    suspend fun emptyTrash(userId: Uuid): Result<ArticleTrashPurgeResult, ArticleError> {
        var candidates = emptySet<String>()
        val result =
            if (imageLifecycle == null) {
                repository.emptyTrash(userId)
            } else {
                repository.emptyTrash(userId) { articleIds ->
                    candidates = collectCandidateImages(articleIds)
                }
            }
        // File deletion happens only after the purge transaction has committed.
        if (result.getError() == null) cleanupImages(candidates)
        return coroutineBinding { ArticleTrashPurgeResult(result.bind()) }
    }

    suspend fun purgeExpired(
        now: Instant,
        batchSize: Int = ARTICLE_TRASH_PURGE_BATCH_SIZE,
    ): Int {
        if (imageLifecycle == null) return repository.purgeExpired(now, batchSize)
        var total = 0
        while (true) {
            var candidates = emptySet<String>()
            val purged =
                repository.purgeExpiredBatch(now, batchSize) { articleIds ->
                    candidates = collectCandidateImages(articleIds)
                }
            cleanupImages(candidates)
            total += purged
            if (purged < batchSize) return total
        }
    }

    private suspend fun cleanupImages(candidates: Set<String>) {
        if (candidates.isEmpty() || imageLifecycle == null) return
        try {
            imageLifecycle.cleanupUnreferencedImages(candidates, minAgeMillis = 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: the periodic orphan sweep retries these candidates.
            logger.warn("Article image cleanup after trash purge failed", e)
        }
    }

    private suspend fun collectCandidateImages(articleIds: Collection<Uuid>): Set<String> =
        try {
            imageReferences.collectReferencedFileNames(articleIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A scan failure must not block purging forever; the orphan sweep retries the files.
            logger.warn("Could not collect article image candidates for {} article(s); leaving files to sweep", articleIds.size, e)
            emptySet()
        }
}
