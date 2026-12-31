package com.github.woodsmarshes.chat.service

import com.github.woodsmarshes.chat.repository.ArticleImageReferenceRepository
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

/**
 * Owns the cleanup policy for managed article images under `uploads/article`.
 *
 * Deletion is only ever performed after a global reference scan of all live
 * article state; any failure while reading those references keeps every image
 * (the next sweep retries) rather than risking a false unreferenced result.
 */
class ArticleImageLifecycle(
    private val fileService: FileService,
    private val referenceRepository: ArticleImageReferenceRepository = ArticleImageReferenceRepository(),
) {
    private val logger = LoggerFactory.getLogger(ArticleImageLifecycle::class.java)

    /**
     * Deletes managed article images older than [minAgeMillis] that no live
     * article, revision, draft room, Yjs document, or legacy candidate
     * references. Returns the number of deleted files; failures are logged and
     * leave the files for a later sweep instead of throwing.
     */
    suspend fun sweepOrphanArticleImages(minAgeMillis: Long = DEFAULT_MIN_AGE_MILLIS): Int {
        val referenced = collectReferencesOrNull("sweep") ?: return 0
        return try {
            fileService.sweepOrphanArticleImages(referenced, minAgeMillis).also { deleted ->
                if (deleted > 0) logger.info("Swept {} orphan article image(s)", deleted)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Article image sweep failed; retrying next cycle", e)
            0
        }
    }

    /**
     * Cleans up candidate files after a permanent-delete transaction committed
     * (for example a purged article). Each candidate is rechecked against the
     * global reference set before deletion, and only candidates are touched.
     * A failed delete is left for the next sweep.
     */
    suspend fun cleanupUnreferencedImages(
        candidateFileNames: Collection<String>,
        minAgeMillis: Long = 0,
    ): Int {
        if (candidateFileNames.isEmpty()) return 0
        val referenced = collectReferencesOrNull("cleanup") ?: return 0
        var deleted = 0
        for (fileName in candidateFileNames.distinct()) {
            if (fileName in referenced) continue
            try {
                if (fileService.deleteArticleImage(fileName, minAgeMillis)) deleted++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Article image cleanup will retry for {}", fileName, e)
            }
        }
        if (deleted > 0) logger.info("Cleaned up {} unreferenced article image(s)", deleted)
        return deleted
    }

    private suspend fun collectReferencesOrNull(operation: String): Set<String>? =
        try {
            referenceRepository.collectReferencedFileNames()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Skipping article image {}: references could not be read safely", operation, e)
            null
        }

    companion object {
        /** Grace period for the periodic sweep so in-flight uploads stay safe. */
        const val DEFAULT_MIN_AGE_MILLIS: Long = 24L * 60 * 60 * 1000
    }
}
