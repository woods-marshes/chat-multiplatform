package com.github.woodsmarshes.chat.repository

import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftMigrationCandidates
import com.github.woodsmarshes.chat.repository.database.schema.ArticleDraftRooms
import com.github.woodsmarshes.chat.repository.database.schema.ArticleRevisions
import com.github.woodsmarshes.chat.repository.database.schema.Articles
import com.github.woodsmarshes.chat.repository.database.schema.PublishedArticle
import com.github.woodsmarshes.chat.repository.database.schema.YjsDocuments
import com.github.woodsmarshes.chat.utils.dbQuery
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.select
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream
import kotlin.uuid.Uuid

internal const val ARTICLE_IMAGE_DIRECTORY = "article"

internal val MANAGED_ARTICLE_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "heic", "heif")

private const val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private const val ARTICLE_IMAGE_EXTENSION_PATTERN = "(?:png|jpg|jpeg|gif|webp|avif|heic|heif)"

/** Strict on-disk name contract for managed article images. */
internal val MANAGED_ARTICLE_IMAGE_FILE_NAME = Regex("^$UUID_PATTERN\\.$ARTICLE_IMAGE_EXTENSION_PATTERN$")

internal fun isManagedArticleImageFileName(fileName: String): Boolean = MANAGED_ARTICLE_IMAGE_FILE_NAME.matches(fileName)

// The lookbehind accepts both root-relative (/uploads/article/...) and bare
// relative paths while rejecting names such as notuploads/article/...; the
// leading slash before a path, host, query, and fragment are all ignored.
private val ARTICLE_IMAGE_REFERENCE_PATTERN =
    Regex("(?<![0-9A-Za-z._-])uploads/article/($UUID_PATTERN\\.$ARTICLE_IMAGE_EXTENSION_PATTERN)")

// Legacy/Yjs values may store only the file name. Rejecting a preceding slash
// keeps names inside avatar or private-attachment paths out of the set.
private val BARE_ARTICLE_IMAGE_REFERENCE_PATTERN =
    Regex("(?<![0-9A-Za-z._/])($UUID_PATTERN\\.$ARTICLE_IMAGE_EXTENSION_PATTERN)")

private const val MAX_INFLATED_BLOB_BYTES = 64 * 1024 * 1024

/** Signals that a compressed byte column could not be scanned; callers must keep images. */
class ArticleImageReferenceScanException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * Reads every live article-state row that may still render a managed article
 * image and returns the `/uploads/article/{file}` names it references.
 *
 * Soft-deleted articles, retired draft rooms, and legacy migration candidates
 * are included: they remain recoverable and would otherwise lose images.
 * JSON columns are decoded before extraction; Yjs and other byte columns are
 * scanned as raw bytes so binary framing never hides a plaintext URL, and
 * gzip/zlib-wrapped state is inflated for the same scan. A value that looks
 * compressed but cannot be decompressed raises [ArticleImageReferenceScanException]
 * instead of looking unreferenced.
 *
 * Read-only: callers decide what to delete.
 *
 * shortcut: only gzip/zlib views are inflated and Yjs strings split across
 * CRDT items are not reassembled; a stream that advertises gzip/zlib but cannot
 * be inflated aborts the scan instead of dropping references.
 */
class ArticleImageReferenceRepository {
    /** Collects references from every row that could still render an image. */
    suspend fun collectReferencedFileNames(): Set<String> = collectReferences(null)

    /**
     * Collects references scoped to [articleIds], e.g. candidate names for
     * cleanup after those articles are permanently deleted. Call it before
     * deleting the rows (inside the same dbQuery transaction is fine).
     */
    suspend fun collectReferencedFileNames(articleIds: Collection<Uuid>): Set<String> =
        if (articleIds.isEmpty()) emptySet() else collectReferences(articleIds)

    private suspend fun collectReferences(articleIds: Collection<Uuid>?): Set<String> =
        dbQuery {
            val references = mutableSetOf<String>()
            val articles = Articles.select(Articles.content, Articles.coverImage, Articles.publishedSnapshot)
            if (articleIds != null) articles.andWhere { Articles.id inList articleIds }
            articles.forEach { row ->
                extractFromJson(row[Articles.content], references)
                row[Articles.coverImage]?.let { extractFromText(it, references) }
                row[Articles.publishedSnapshot]?.let { extractFromSnapshot(it, references) }
            }
            val revisions = ArticleRevisions.select(ArticleRevisions.snapshot, ArticleRevisions.checkpointState)
            if (articleIds != null) revisions.andWhere { ArticleRevisions.articleId inList articleIds }
            revisions.forEach { row ->
                extractFromSnapshot(row[ArticleRevisions.snapshot], references)
                row[ArticleRevisions.checkpointState]?.bytes?.let { extractFromBlob(it, references) }
            }
            val draftRooms = ArticleDraftRooms.select(ArticleDraftRooms.state)
            if (articleIds != null) draftRooms.andWhere { ArticleDraftRooms.articleId inList articleIds }
            draftRooms.forEach { row ->
                extractFromBlob(row[ArticleDraftRooms.state].bytes, references)
            }
            val yjsDocuments = YjsDocuments.select(YjsDocuments.state)
            if (articleIds != null) yjsDocuments.andWhere { YjsDocuments.articleId inList articleIds }
            yjsDocuments.forEach { row ->
                extractFromBlob(row[YjsDocuments.state].bytes, references)
            }
            val legacyCandidates =
                ArticleDraftMigrationCandidates.select(
                    ArticleDraftMigrationCandidates.legacyRest,
                    ArticleDraftMigrationCandidates.legacyYjs,
                )
            if (articleIds != null) {
                legacyCandidates.andWhere { ArticleDraftMigrationCandidates.articleId inList articleIds }
            }
            legacyCandidates.forEach { row ->
                extractFromSnapshot(row[ArticleDraftMigrationCandidates.legacyRest], references)
                row[ArticleDraftMigrationCandidates.legacyYjs]?.bytes?.let { extractFromBlob(it, references) }
            }
            references
        }

    private fun extractFromSnapshot(
        snapshot: PublishedArticle,
        into: MutableSet<String>,
    ) {
        extractFromJson(snapshot.content, into)
        snapshot.coverImage?.let { extractFromText(it, into) }
    }

    private fun extractFromJson(
        element: JsonElement,
        into: MutableSet<String>,
    ) {
        when (element) {
            is JsonObject -> element.values.forEach { extractFromJson(it, into) }
            is JsonArray -> element.forEach { extractFromJson(it, into) }
            is JsonPrimitive -> if (element.isString) extractFromText(element.content, into)
        }
    }

    private fun extractFromText(
        text: String,
        into: MutableSet<String>,
    ) {
        for (match in ARTICLE_IMAGE_REFERENCE_PATTERN.findAll(text)) {
            into.add(match.groupValues[1])
        }
        for (match in BARE_ARTICLE_IMAGE_REFERENCE_PATTERN.findAll(text)) {
            into.add(match.groupValues[1])
        }
    }

    private fun extractFromBlob(
        bytes: ByteArray,
        into: MutableSet<String>,
    ) {
        // ISO-8859-1 maps each byte 1:1, so ASCII URLs inside a Yjs update stay
        // contiguous without needing to understand the binary document format.
        scanBlob(bytes, into)
        val inflated = inflateCompressedBlobIfAny(bytes)
        if (inflated != null) {
            scanBlob(inflated, into)
        }
    }

    private fun scanBlob(
        bytes: ByteArray,
        into: MutableSet<String>,
    ) {
        // JSON text embedded in a binary state may escape its slashes.
        extractFromText(String(bytes, Charsets.ISO_8859_1).replace("\\/", "/"), into)
    }

    private fun inflateCompressedBlobIfAny(bytes: ByteArray): ByteArray? {
        val gzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        val zlib = looksLikeZlib(bytes)
        if (!gzip && !zlib) return null
        return try {
            val stream =
                if (gzip) {
                    GZIPInputStream(ByteArrayInputStream(bytes))
                } else {
                    InflaterInputStream(ByteArrayInputStream(bytes))
                }
            stream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_INFLATED_BLOB_BYTES) {
                        throw ArticleImageReferenceScanException(
                            "Compressed article state exceeds $MAX_INFLATED_BLOB_BYTES bytes; keeping article images",
                        )
                    }
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
        } catch (e: ArticleImageReferenceScanException) {
            throw e
        } catch (e: Exception) {
            throw ArticleImageReferenceScanException("Compressed article state could not be decoded; keeping article images", e)
        }
    }

    private fun looksLikeZlib(bytes: ByteArray): Boolean {
        if (bytes.size < 2) return false
        val cmf = bytes[0].toInt() and 0xff
        val flg = bytes[1].toInt() and 0xff
        if ((cmf and 0x0f) != 8 || (cmf ushr 4) > 7) return false
        return ((cmf shl 8) or flg) % 31 == 0
    }
}
