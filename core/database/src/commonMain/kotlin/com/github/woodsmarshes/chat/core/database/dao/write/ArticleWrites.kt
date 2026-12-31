package com.github.woodsmarshes.chat.core.database.dao.write

import io.github.woodsmarshes.chat.db.Article
import io.github.woodsmarshes.chat.db.ArticleQueries
import kotlin.time.Instant
import kotlin.uuid.Uuid

private data class ArticleKey(
    val isAuthorCopy: Long,
    val id: Uuid,
)

private fun Article.key(): ArticleKey = ArticleKey(is_author_copy, id)

/**
 * Matches `upsertArticle`'s conflict update semantics, including its
 * `WHERE Article.deleted_at IS NULL AND excluded.updated_at >= updated_at`
 * guard. `created_at`, `deleted_at` and the primary key are not updated on
 * conflict.
 */
internal fun Article.mergedForUpsert(existing: Article): Article {
    val storedUpdatedAt = updated_at.storedInstant()
    if (existing.deleted_at != null || storedUpdatedAt < existing.updated_at) {
        return existing
    }
    return existing.copy(
        title = title,
        content = content ?: existing.content,
        author_id = author_id,
        status = status,
        excerpt = excerpt,
        updated_at = storedUpdatedAt,
        published_at = published_at?.storedInstant(),
        cover_image = cover_image,
        slug = slug,
        stats = stats ?: existing.stats,
    )
}

internal fun Article.wouldChangeOnUpsert(existing: Article): Boolean = mergedForUpsert(existing) != existing

private suspend fun ArticleQueries.loadExistingArticles(articles: Collection<Article>): Map<ArticleKey, Article> {
    val uniqueIds = LinkedHashSet<Uuid>(articles.size)
    articles.forEach { uniqueIds.add(it.id) }
    val result = HashMap<ArticleKey, Article>(articles.size)
    for (chunk in uniqueIds.chunked(WRITE_LOOKUP_CHUNK_SIZE)) {
        getArticlesByIds(chunk)
            .executeAsList()
            .forEach { result[it.key()] = it }
    }
    return result
}

internal suspend fun ArticleQueries.upsertArticleIfChanged(article: Article) {
    if (inDaoTransaction()) {
        upsertArticle(article)
        return
    }
    val existing = getArticleForWrite(article.id, article.is_author_copy).executeAsOneOrNull()
    if (existing == null || article.wouldChangeOnUpsert(existing)) {
        upsertArticle(article)
    }
}

internal suspend fun ArticleQueries.upsertArticlesIfChanged(articles: List<Article>) {
    if (articles.isEmpty()) return
    if (inDaoTransaction()) {
        articles.forEach { upsertArticle(it) }
        return
    }
    val uniqueArticles = articles.associateByLast { it.key() }
    val existingByKey = loadExistingArticles(uniqueArticles.values)
    val changed =
        uniqueArticles.values.filter { article ->
            val existing = existingByKey[article.key()]
            existing == null || article.wouldChangeOnUpsert(existing)
        }
    if (changed.isEmpty()) return
    transactionWithResult {
        changed.forEach { upsertArticle(it) }
    }
}

internal suspend fun ArticleQueries.softDeleteArticleIfChanged(
    id: Uuid,
    deletedAt: Instant,
) {
    if (inDaoTransaction()) {
        softDeleteArticle(deleted_at = deletedAt, id = id)
        return
    }
    val existing = getArticlesByIds(listOf(id)).executeAsList()
    if (existing.isEmpty() || existing.all { it.deleted_at == deletedAt.storedInstant() }) {
        return
    }
    softDeleteArticle(deleted_at = deletedAt.storedInstant(), id = id)
}

internal suspend fun ArticleQueries.restoreArticleIfChanged(id: Uuid) {
    if (inDaoTransaction()) {
        restoreArticle(id)
        return
    }
    val existing = getArticlesByIds(listOf(id)).executeAsList()
    if (existing.isEmpty() || existing.none { it.deleted_at != null }) {
        return
    }
    restoreArticle(id)
}

internal suspend fun ArticleQueries.deleteArticlesByIdIfChanged(id: Uuid) {
    if (inDaoTransaction()) {
        deleteArticleById(id)
        return
    }
    if (getArticlesByIds(listOf(id)).executeAsList().isEmpty()) {
        return
    }
    deleteArticleById(id)
}

internal suspend fun ArticleQueries.deleteSoftDeletedArticlesIfChanged() {
    if (inDaoTransaction()) {
        deleteSoftDeletedArticles()
        return
    }
    if (countSoftDeletedArticles().executeAsOne() == 0L) {
        return
    }
    deleteSoftDeletedArticles()
}
