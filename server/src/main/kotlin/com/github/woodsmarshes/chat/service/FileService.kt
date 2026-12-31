package com.github.woodsmarshes.chat.service

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.coroutines.coroutineBinding
import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.mapBoth
import com.github.woodsmarshes.chat.core.contract.api.FileUploadLimits
import com.github.woodsmarshes.chat.core.model.AudioContent
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.model.FileType.AUDIO
import com.github.woodsmarshes.chat.core.model.FileType.AVATAR
import com.github.woodsmarshes.chat.core.model.FileType.FILE
import com.github.woodsmarshes.chat.core.model.FileType.IMAGE
import com.github.woodsmarshes.chat.core.model.FileType.VIDEO
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.core.model.VideoContent
import com.github.woodsmarshes.chat.core.model.error.FileError
import com.github.woodsmarshes.chat.repository.ARTICLE_IMAGE_DIRECTORY
import com.github.woodsmarshes.chat.repository.MANAGED_ARTICLE_IMAGE_EXTENSIONS
import com.github.woodsmarshes.chat.repository.PrivateFileRepository
import com.github.woodsmarshes.chat.repository.isManagedArticleImageFileName
import com.github.woodsmarshes.chat.storage.AttachmentStorage
import com.github.woodsmarshes.chat.storage.LocalAttachmentStorage
import com.github.woodsmarshes.chat.utils.BlurHashEncoder
import com.github.woodsmarshes.chat.utils.FfmpegExecutableResolver
import com.github.woodsmarshes.chat.utils.FfmpegImageDecoder
import com.github.woodsmarshes.chat.utils.MediaProbe
import com.github.woodsmarshes.chat.utils.PRIVATE_FILE_URL_PREFIX
import com.github.woodsmarshes.chat.utils.PUBLIC_UPLOAD_URL_PREFIX
import com.github.woodsmarshes.chat.utils.WaveformGenerator
import com.github.woodsmarshes.chat.utils.isPrivateAttachmentKey
import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.http.defaultForFileExtension
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import net.coobird.thumbnailator.Thumbnails
import net.coobird.thumbnailator.geometry.Positions
import org.slf4j.LoggerFactory
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** Upper bound for one media processing unit (decode, thumbnail, ffmpeg frame). */
private val MEDIA_PROCESSING_TIMEOUT: Duration = 60.seconds

/** How long an upload may wait for a free media processing slot before rejection. */
private val MEDIA_QUEUE_TIMEOUT: Duration = 30.seconds

private const val MEDIA_PROCESSING_CONCURRENCY = 2

/** Hard wall-clock limit for one ffmpeg cover extraction before the process is killed. */
private const val FFMPEG_COVER_TIMEOUT_MS = 10_000L

/** Per-stage caps for the managed ffmpeg image fallback (probe then decode). */
private const val FFMPEG_IMAGE_PROBE_TIMEOUT_MS = 10_000L
private const val FFMPEG_IMAGE_DECODE_TIMEOUT_MS = 30_000L

/**
 * Upper bound on DECODED image pixels. A small compressed file can still
 * decode into a huge in-memory buffer, so the upload byte caps alone do not
 * bound media processing cost.
 */
private const val MAX_IMAGE_PIXELS: Long = 20_000_000L

/** Per-stage cap for the managed metadata probe. */
private const val PROBE_STAGE_CAP_MS = 10_000L

/** Per-stage cap for waveform generation (the watchdog kill, not the input duration cap). */
private const val WAVEFORM_STAGE_CAP_MS = 60_000L

/**
 * Stage budget under the overall media processing deadline: the smaller of
 * the stage's own cap and the remaining overall time. Null when the budget
 * is exhausted — the caller fails or skips the stage instead of starting a
 * subprocess that could outlive the request deadline.
 */
private fun stageTimeoutMs(
    deadlineNanos: Long,
    stageCapMs: Long,
): Long? {
    val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000
    if (remainingMs <= 0) return null
    return minOf(stageCapMs, remainingMs)
}

class FileService(
    private val privateFileRepository: PrivateFileRepository,
    private val maxImagePixels: Long = MAX_IMAGE_PIXELS,
    // Injectable so tests can isolate the filesystem instead of touching the
    // process working directory.
    private val uploadDir: String = "uploads",
    private val privateUploadDir: String = "private-uploads",
    private val storage: AttachmentStorage = LocalAttachmentStorage(File(privateUploadDir, "file")),
) {
    private val logger = LoggerFactory.getLogger(FileService::class.java)

    // Media decoding and ffmpeg work are memory- and CPU-heavy; cap how many
    // run concurrently so a burst of uploads cannot exhaust the heap or CPUs.
    private val mediaProcessingSlots = Semaphore(MEDIA_PROCESSING_CONCURRENCY)

    // Extensions that must never be served back from /uploads
    // (stored-XSS and malware vectors); such uploads are rejected.
    private val blockedUploadExtensions =
        setOf(
            "html",
            "htm",
            "xhtml",
            "xht",
            "svg",
            "js",
            "mjs",
            "css",
            "php",
            "phtml",
            "jsp",
            "asp",
            "aspx",
            "exe",
            "dll",
            "bat",
            "cmd",
            "com",
            "scr",
            "ps1",
            "vbs",
            "wsf",
            "sh",
        )

    fun sanitizeFileName(fileName: String): String? {
        // Reject path traversal attempts
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            return null
        }
        // Remove null bytes and trim
        val cleaned = fileName.replace("\u0000", "").trim()
        if (cleaned.isEmpty() || cleaned == ".") return null
        return cleaned
    }

    /**
     * Creates the upload directory tree. Called once at boot by the
     * composition layer — deliberately not a constructor side effect, so
     * constructing the service (e.g. in tests) never touches the filesystem.
     */
    fun ensureUploadDirectories() {
        val dirs = FileType.entries.map { it.name.lowercase() }.toMutableList()
        dirs.add("thumbnails")
        dirs.add("covers")
        dirs.add(ARTICLE_IMAGE_DIRECTORY)

        dirs.forEach {
            val dir = File("$uploadDir/$it")
            if (!dir.exists()) dir.mkdirs()
        }
        val privateDir = File("$privateUploadDir/file")
        if (!privateDir.exists()) privateDir.mkdirs()
    }

    /**
     * Deletes public files nothing points at anymore:
     *  - thumbnails/covers whose original image/video no longer exists —
     *    leftovers of uploads abandoned mid-processing (e.g. a timeout that
     *    raced the still-writing thumbnail task, which cleanup then deleted
     *    before the write finished re-creating the file);
     *  - avatar files the database never references (uploads deliberately
     *    kept after an error because the transaction outcome was unknown).
     *
     * The age guard keeps artifacts of in-flight uploads out of the blast
     * radius: an original registers to the temp store only on success, and an
     * avatar's DB row lands only after the upload route returns.
     *
     * @param referencedAvatarFileNames avatar file names the DB references.
     * @return number of files deleted.
     */
    fun sweepOrphanFiles(
        referencedAvatarFileNames: Set<String>,
        minAgeMillis: Long,
    ): Int {
        val now = System.currentTimeMillis()

        fun isStale(file: File): Boolean = file.isFile && now - file.lastModified() > minAgeMillis

        var deleted = 0
        val imageDir = File("$uploadDir/image")
        val videoStems =
            File("$uploadDir/video")
                .listFiles()
                ?.map { it.nameWithoutExtension }
                ?.toSet()
                .orEmpty()

        File("$uploadDir/thumbnails").listFiles()?.forEach { thumb ->
            val original = File(imageDir, thumb.name.removePrefix("thumb_"))
            if (isStale(thumb) && !original.exists() && thumb.delete()) {
                deleted++
                logger.debug("Swept orphan thumbnail {}", thumb.name)
            }
        }
        File("$uploadDir/covers").listFiles()?.forEach { cover ->
            // cover_<uuid>.jpg — the video original may carry an extension.
            val stem = cover.name.removePrefix("cover_").substringBeforeLast('.')
            if (isStale(cover) && stem !in videoStems && cover.delete()) {
                deleted++
                logger.debug("Swept orphan cover {}", cover.name)
            }
        }
        File("$uploadDir/avatar").listFiles()?.forEach { avatar ->
            if (isStale(avatar) && avatar.name !in referencedAvatarFileNames && avatar.delete()) {
                deleted++
                logger.debug("Swept orphan avatar {}", avatar.name)
            }
        }
        return deleted
    }

    /**
     * Lists managed article images (`article/{uuid}.{ext}`) as canonical
     * regular files. Symlinks, directories, and non-conforming names are never
     * returned, so callers cannot be tricked into acting on files outside the
     * article directory.
     */
    fun listArticleImages(): List<File> {
        val directory = articleImageDirectory() ?: return emptyList()
        val entries =
            try {
                directory.listFiles()
            } catch (e: SecurityException) {
                logger.warn("Cannot list article images in {}", directory, e)
                null
            } ?: return emptyList()
        return entries
            .filter { isManagedArticleImageFileName(it.name) }
            .mapNotNull { resolveArticleImage(it.name) }
            .sortedBy { it.name }
    }

    /**
     * Deletes one managed article image after validating its strict name and
     * canonical location. Returns false when the name is not a managed article
     * image, the file is absent, it is younger than [minAgeMillis], or deletion
     * failed (a later sweep retries).
     */
    fun deleteArticleImage(
        fileName: String,
        minAgeMillis: Long = 0,
    ): Boolean {
        val file = resolveArticleImage(fileName) ?: return false
        if (minAgeMillis > 0 && System.currentTimeMillis() - file.lastModified() <= minAgeMillis) return false
        // shortcut: validation and delete are not one atomic operation; use
        // SecureDirectoryStream if untrusted local writers can swap directories.
        return try {
            if (Files.deleteIfExists(file.toPath())) {
                logger.debug("Deleted unreferenced article image {}", file.name)
                true
            } else {
                false
            }
        } catch (e: java.io.IOException) {
            logger.warn("Failed to delete unreferenced article image {}; a later sweep will retry", file.name, e)
            false
        } catch (e: SecurityException) {
            logger.warn("Refused to delete article image {}: {}", file.name, e.message)
            false
        }
    }

    /**
     * Deletes stale managed article images that [referencedFileNames] does not
     * mention. Only files strictly inside the article directory with a managed
     * name are considered; the age guard keeps uploads whose referencing
     * transaction has not committed yet. One failed delete never aborts the
     * sweep.
     */
    fun sweepOrphanArticleImages(
        referencedFileNames: Set<String>,
        minAgeMillis: Long,
    ): Int {
        val minAge = minAgeMillis.coerceAtLeast(0)
        val now = System.currentTimeMillis()
        var deleted = 0
        for (image in listArticleImages()) {
            if (image.name in referencedFileNames) continue
            if (minAge > 0 && now - image.lastModified() <= minAge) continue
            if (deleteArticleImage(image.name, minAge)) deleted++
        }
        return deleted
    }

    /** Resolves the canonical article directory, refusing a symlinked directory. */
    private fun articleImageDirectory(): File? {
        val configured = File(uploadDir, ARTICLE_IMAGE_DIRECTORY)
        if (!configured.isDirectory || Files.isSymbolicLink(configured.toPath())) return null
        return try {
            val canonicalRoot = File(uploadDir).canonicalFile
            val canonicalDirectory = configured.canonicalFile
            canonicalDirectory.takeIf {
                it.parentFile == canonicalRoot && it.name == ARTICLE_IMAGE_DIRECTORY
            }
        } catch (e: java.io.IOException) {
            logger.warn("Cannot resolve article image directory {}", configured, e)
            null
        }
    }

    /**
     * Resolves one managed article image by strict name and verifies the result
     * is a regular, non-symlink file whose canonical parent is the article
     * directory.
     */
    private fun resolveArticleImage(fileName: String): File? {
        if (!isManagedArticleImageFileName(fileName)) return null
        val directory = articleImageDirectory() ?: return null
        val candidate = File(directory, fileName)
        val attributes =
            try {
                Files.readAttributes(candidate.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            } catch (_: java.io.IOException) {
                return null
            } catch (_: SecurityException) {
                return null
            }
        if (!attributes.isRegularFile || attributes.isSymbolicLink) return null
        return try {
            candidate.canonicalFile.takeIf { it.parentFile == directory }
        } catch (_: java.io.IOException) {
            null
        }
    }

    suspend fun privateFileExists(fileName: String): Boolean = isPrivateAttachmentKey(fileName) && storage.exists(fileName)

    private fun resolvePrivateFile(fileName: String): File? {
        if (!isPrivateAttachmentKey(fileName)) return null
        val file = File("$privateUploadDir/file", fileName)
        return if (file.isFile) file else null
    }

    suspend fun resolveAuthorizedPrivateFile(
        fileName: String,
        requesterId: Uuid,
        conversationId: Uuid? = null,
    ): File? = resolveAuthorizedMedia(fileName, requesterId, conversationId, null)?.first?.let(::resolvePrivateFile)

    suspend fun canReadMedia(
        fileName: String,
        requester: Uuid,
        conversation: Uuid,
        variant: String?,
    ): Boolean {
        val key = resolveAuthorizedMedia(fileName, requester, conversation, variant)?.first ?: return false
        return storage.exists(key)
    }

    suspend fun openMedia(
        fileName: String,
        requester: Uuid,
        conversation: Uuid,
        variant: String?,
        scope: CoroutineScope,
    ): Pair<OutgoingContent.ReadChannelContent, MediaContent>? {
        val (key, media) = resolveAuthorizedMedia(fileName, requester, conversation, variant) ?: return null
        val type =
            if (media is FileContent) {
                ContentType.Application.OctetStream
            } else {
                ContentType.defaultForFileExtension(key.substringAfterLast('.', ""))
            }
        return storage.content(key, type, scope)?.let { it to media }
    }

    private suspend fun resolveAuthorizedMedia(
        fileName: String,
        requesterId: Uuid,
        conversationId: Uuid?,
        variant: String?,
    ): Pair<String, MediaContent>? {
        if (!isPrivateAttachmentKey(fileName)) return null
        val content = privateFileRepository.findReadableMedia(fileName, requesterId, conversationId) ?: return null
        val physicalName =
            when (variant) {
                null, "original" -> {
                    fileName
                }

                "preview" -> {
                    when (content) {
                        is ImageContent -> content.thumbnailUrl?.let { "thumb_$fileName" }
                        is VideoContent -> content.coverUrl?.let { "cover_${fileName.substringBeforeLast('.')}.jpg" }
                        else -> null
                    } ?: return null
                }

                else -> {
                    return null
                }
            }
        return physicalName to content
    }

    suspend fun deletePrivateFile(fileName: String) {
        if (!isPrivateAttachmentKey(fileName)) return
        val files = listOf(fileName, "thumb_$fileName", "cover_${fileName.substringBeforeLast('.')}.jpg")
        for (name in files) {
            storage.delete(name)
            if (storage !is LocalAttachmentStorage) {
                java.nio.file.Files
                    .deleteIfExists(File("$privateUploadDir/file", name).toPath())
            }
        }
        privateFileRepository.deleteUpload(fileName)
    }

    fun stalePrivateOriginals(olderThanMillis: Long): List<String> =
        File("$privateUploadDir/file").listFiles().orEmpty().mapNotNull { file ->
            file.name.takeIf {
                file.isFile && file.lastModified() <= olderThanMillis && !it.startsWith("thumb_") && !it.startsWith("cover_") &&
                    Uuid.parseOrNull(it.substringBefore('.')) != null
            }
        }

    /**
     * Removes an unreferenced public upload — e.g. an avatar whose profile or
     * group update failed after the bytes were written. Avatars are
     * deliberately not registered in the temp store, so this is their only
     * cleanup path.
     */
    fun deletePublicUpload(url: String) {
        if (!url.startsWith(PUBLIC_UPLOAD_URL_PREFIX)) return
        val relative = url.removePrefix("/").replace('/', File.separatorChar)
        if (relative.contains("..")) return
        File(relative).delete()
    }

    private fun isSafeFileName(fileName: String): Boolean {
        // Reject path traversal attempts
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            return false
        }
        // Remove null bytes and trim
        val cleaned = fileName.replace("\u0000", "").trim()
        return cleaned.isNotEmpty() && cleaned != "."
    }

    /** A public article image validated and staged on disk at its final path. */
    data class StagedArticleImage(
        val file: File,
        val fileName: String,
        val uniqueName: String,
    )

    /** A validated upload staged on disk at its final path. */
    data class StagedUpload(
        val file: File,
        val fileType: FileType,
        /** Sanitized display name as it should appear in message metadata. */
        val fileName: String,
        val uniqueName: String,
    )

    /**
     * Validates article image metadata and reserves a public file under
     * `uploads/article`. The route streams bytes into [StagedArticleImage.file]
     * under the shared image byte limit, then [finalizeArticleImage] validates
     * the decoded image before it becomes publicly readable.
     */
    fun stageArticleImage(
        rawFileName: String,
        mimeType: String?,
    ): Result<StagedArticleImage, FileError> {
        val sanitized =
            sanitizeFileName(rawFileName)
                ?: return Err(FileError.NoFileProvided)
        val extension = articleImageExtension(sanitized, mimeType) ?: return Err(FileError.UnsupportedFormat)
        val uniqueName = "${Uuid.random()}.$extension"
        return Ok(
            StagedArticleImage(
                file = File("$uploadDir/$ARTICLE_IMAGE_DIRECTORY", uniqueName),
                fileName = sanitized,
                uniqueName = uniqueName,
            ),
        )
    }

    /**
     * Validates and publishes a staged article image. The original bytes are
     * kept without re-encoding so quality and animation survive; decoding still
     * enforces the shared pixel budget and format support before the file is
     * exposed at `/uploads/article/{name}`.
     */
    suspend fun finalizeArticleImage(
        staged: StagedArticleImage,
        mimeType: String,
        byteSize: Long,
    ): Result<ImageContent, FileError> =
        withContext(Dispatchers.IO) {
            val result =
                try {
                    validateArticleImage(staged, mimeType, byteSize)
                } catch (e: CancellationException) {
                    staged.file.delete()
                    throw e
                } catch (e: Exception) {
                    logger.warn("Failed to process article image {}", staged.fileName, e)
                    Err(FileError.ProcessingFailed)
                }
            if (result.getError() != null) staged.file.delete()
            result
        }

    private suspend fun validateArticleImage(
        staged: StagedArticleImage,
        mimeType: String,
        byteSize: Long,
    ): Result<ImageContent, FileError> {
        try {
            withTimeout(MEDIA_QUEUE_TIMEOUT) { mediaProcessingSlots.acquire() }
        } catch (_: TimeoutCancellationException) {
            logger.warn("Media processing queue saturated; rejecting article image {}", staged.fileName)
            return Err(FileError.ProcessingFailed)
        }
        return try {
            withTimeout(MEDIA_PROCESSING_TIMEOUT) {
                val deadlineNanos = System.nanoTime() + MEDIA_PROCESSING_TIMEOUT.inWholeNanoseconds
                val decoded = decodeImage(staged.file, staged.fileName, deadlineNanos)
                val image =
                    decoded.get()
                        ?: return@withTimeout Err(decoded.getError() ?: FileError.UnsupportedFormat)
                Ok(
                    ImageContent(
                        url = "${PUBLIC_UPLOAD_URL_PREFIX}article/${staged.uniqueName}",
                        fileName = staged.fileName,
                        width = image.width,
                        height = image.height,
                        size = byteSize,
                        mimeType = mimeType,
                    ),
                )
            }
        } catch (_: TimeoutCancellationException) {
            Err(FileError.ProcessingFailed)
        } finally {
            mediaProcessingSlots.release()
        }
    }

    private fun articleImageExtension(
        fileName: String,
        mimeType: String?,
    ): String? {
        val fromName = fileName.substringAfterLast('.', "").lowercase()
        if (fromName in MANAGED_ARTICLE_IMAGE_EXTENSIONS) return fromName
        return when (mimeType?.substringBefore(';')?.trim()?.lowercase()) {
            "image/png" -> "png"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            "image/avif" -> "avif"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            else -> null
        }
    }

    /**
     * Validates the upload metadata and reserves the final on-disk path, so
     * the caller can stream bytes into place without buffering the whole body.
     */
    fun stageUpload(
        fileType: FileType,
        rawFileName: String,
    ): Result<StagedUpload, FileError> {
        val sanitized =
            sanitizeFileName(rawFileName)
                ?: return Err(FileError.NoFileProvided)
        val extension = sanitized.substringAfterLast(".", "").lowercase()
        if (extension in blockedUploadExtensions || extension.length > 24 || extension.any { !it.isLetterOrDigit() }) {
            return Err(FileError.UnsupportedFormat)
        }
        val fileUuid = Uuid.random().toString()
        val uniqueName = if (extension.isNotEmpty()) "$fileUuid.$extension" else fileUuid
        check(isPrivateAttachmentKey(uniqueName)) { "Generated an invalid attachment key" }
        val isPrivate = fileType != AVATAR
        val targetDir = if (isPrivate) "$privateUploadDir/file" else "$uploadDir/${fileType.name.lowercase()}"
        return Ok(
            StagedUpload(
                file = File(targetDir, uniqueName),
                fileType = fileType,
                fileName = sanitized,
                uniqueName = uniqueName,
            ),
        )
    }

    /**
     * Processes a staged file: builds the URL, derives thumbnail/blurhash/
     * waveform, registers the artifact for expiry cleanup. Media processing
     * is slot-limited (bounded queue, time-boxed work); on any failure —
     * including cancellation — the staged bytes and any half-written derived
     * artifacts are removed, so nothing is left behind.
     */
    suspend fun finalizeUpload(
        staged: StagedUpload,
        mimeType: String,
        byteSize: Long,
        uploaderId: Uuid? = null,
    ): Result<MediaContent, FileError> =
        withContext(Dispatchers.IO) {
            try {
                val result =
                    coroutineBinding {
                        try {
                            val url =
                                if (staged.fileType != AVATAR) {
                                    "/v1/files/content/${staged.uniqueName}"
                                } else {
                                    "/$uploadDir/${staged.fileType.name.lowercase()}/${staged.uniqueName}"
                                }

                            val media: MediaContent =
                                when (staged.fileType) {
                                    FILE -> {
                                        FileContent(url, staged.fileName, mimeType, byteSize)
                                    }

                                    else -> {
                                        // Queue for a slot with a deadline: acquire()
                                        // suspends (no thread is pinned while waiting) and
                                        // a saturated media pipeline rejects the request
                                        // instead of letting it wait forever.
                                        try {
                                            withTimeout(MEDIA_QUEUE_TIMEOUT) { mediaProcessingSlots.acquire() }
                                        } catch (e: TimeoutCancellationException) {
                                            logger.warn("Media processing queue saturated; rejecting upload of {}", staged.fileName)
                                            Err(FileError.ProcessingFailed).bind()
                                        }
                                        try {
                                            withTimeout(MEDIA_PROCESSING_TIMEOUT) {
                                                // One monotonic deadline governs every
                                                // subprocess stage of this upload; each
                                                // stage below runs under min(its own cap,
                                                // the remaining budget), so stage limits
                                                // cannot stack past the total.
                                                val deadlineNanos = System.nanoTime() + MEDIA_PROCESSING_TIMEOUT.inWholeNanoseconds
                                                when (staged.fileType) {
                                                    IMAGE -> {
                                                        processImage(
                                                            staged.file,
                                                            staged.fileName,
                                                            staged.uniqueName,
                                                            byteSize,
                                                            mimeType,
                                                            deadlineNanos,
                                                        ).bind()
                                                    }

                                                    VIDEO -> {
                                                        processVideo(
                                                            staged.file,
                                                            staged.fileName,
                                                            staged.uniqueName.substringBeforeLast("."),
                                                            byteSize,
                                                            mimeType,
                                                            deadlineNanos,
                                                        ).bind()
                                                    }

                                                    AUDIO -> {
                                                        processAudio(staged.file, staged.fileName, byteSize, mimeType, deadlineNanos).bind()
                                                    }

                                                    AVATAR -> {
                                                        processAvatar(staged.file, staged.fileName, deadlineNanos).bind()
                                                        ImageContent(
                                                            url = url,
                                                            fileName = staged.fileName,
                                                            width = 400,
                                                            height = 400,
                                                            size = staged.file.length(),
                                                            mimeType = "image/jpeg",
                                                        )
                                                    }

                                                    FILE -> {
                                                        error("unreachable")
                                                    }
                                                }
                                            }
                                        } catch (e: TimeoutCancellationException) {
                                            Err(FileError.ProcessingFailed).bind()
                                        } finally {
                                            mediaProcessingSlots.release()
                                        }
                                    }
                                }

                            if (staged.fileType != FileType.AVATAR) {
                                val owner = requireNotNull(uploaderId)
                                if (storage is LocalAttachmentStorage) {
                                    privateFileRepository.registerUpload(staged.uniqueName, owner, media)
                                } else {
                                    // Record the incomplete upload before writing remote bytes so cleanup can retry after a crash.
                                    privateFileRepository.registerIncompleteUpload(staged.uniqueName, owner, media)
                                    (listOf(staged.file) + derivedArtifactFiles(staged).filter(File::isFile)).forEach { file ->
                                        storage.put(file.name, file)
                                    }
                                    privateFileRepository.markReady(staged.uniqueName)
                                    cleanupStagedUpload(staged)
                                }
                            }

                            media
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logger.warn("Failed to finalize upload", e)
                            Err(FileError.Unknown("Upload could not be finalized")).bind()
                        }
                    }
                result.mapBoth(
                    success = { },
                    failure = { cleanupStagedUpload(staged) },
                )
                result
            } catch (e: CancellationException) {
                // Cancellation unwinds the binding before the failure cleanup
                // above can run — the staged bytes would otherwise be orphaned.
                cleanupStagedUpload(staged)
                throw e
            }
        }

    /** Removes the staged bytes plus any derived thumbnail/cover artifacts. */
    private fun cleanupStagedUpload(staged: StagedUpload) {
        staged.file.delete()
        derivedArtifactFiles(staged).forEach { artifact -> artifact.delete() }
    }

    /**
     * Deterministic names of the artifacts a successful/failed media pass may
     * have produced; files that were never created are a no-op to delete.
     */
    private fun derivedArtifactFiles(staged: StagedUpload): List<File> =
        when (staged.fileType) {
            FileType.IMAGE -> listOf(File("$privateUploadDir/file", "thumb_${staged.uniqueName}"))
            FileType.VIDEO -> listOf(File("$privateUploadDir/file", "cover_${staged.uniqueName.substringBeforeLast(".")}.jpg"))
            else -> emptyList()
        }

    suspend fun uploadFile(
        fileType: FileType,
        fileName: String,
        fileData: ByteArray,
        mimeType: String,
        uploaderId: Uuid? = null,
    ): Result<MediaContent, FileError> {
        val stagedResult = stageUpload(fileType, fileName)
        stagedResult.getError()?.let { return Err(it) }
        val staged = stagedResult.get()!!

        try {
            staged.file.writeBytes(fileData)
        } catch (e: IOException) {
            staged.file.delete()
            return Err(FileError.IoError)
        }
        return finalizeUpload(staged, mimeType, fileData.size.toLong(), uploaderId)
    }

    private suspend fun processAvatar(
        file: File,
        fileName: String,
        deadlineNanos: Long,
    ): Result<Unit, FileError> =
        withContext(Dispatchers.IO) {
            // Avatars feed the same image decoder as photos: the 400x400 output
            // size does not bound the decode, so the pixel budget applies here too.
            val decoded = decodeImage(file, fileName, deadlineNanos)
            val image =
                decoded.get()
                    ?: return@withContext Err(decoded.getError() ?: FileError.ProcessingFailed)
            try {
                // Write the JPEG through a stream so an avatar with a non-.jpg
                // extension is replaced in place instead of getting a second
                // "<name>.jpg" file while the original stays unprocessed.
                file.outputStream().use { output ->
                    Thumbnails
                        .of(image)
                        .size(400, 400)
                        .crop(Positions.CENTER)
                        .outputFormat("jpg")
                        .outputQuality(1.0)
                        .toOutputStream(output)
                }
                Ok(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error("Failed to process avatar", e)
                Err(FileError.ProcessingFailed)
            }
        }

    /**
     * Pixel-budget check shared by every image path (photos and avatars, both
     * ImageIO and ffmpeg fallback). A small compressed file can still decode
     * into a huge pixel buffer, so the byte cap alone does not bound cost.
     */
    private fun validateImageDimensions(
        width: Int,
        height: Int,
        fileName: String,
    ): FileError? {
        if (width <= 0 || height <= 0) return FileError.UnsupportedFormat
        if (width.toLong() * height > maxImagePixels) {
            logger.warn(
                "Image rejected for {}: {}x{} exceeds the {} pixel cap",
                fileName,
                width,
                height,
                maxImagePixels,
            )
            return FileError.FileTooLarge
        }
        return null
    }

    /**
     * Decodes [file] into a BufferedImage. Keeps the ImageIO fast path when it
     * can read the header and pixels; otherwise falls back to the managed
     * ffmpeg decoder so HEIC/HEIF, AVIF and WebP work even with a wrong
     * extension such as `.png`.
     */
    private suspend fun decodeImage(
        file: File,
        fileName: String,
        deadlineNanos: Long,
    ): Result<BufferedImage, FileError> =
        withContext(Dispatchers.IO) {
            val headerDimensions = readImageDimensions(file)
            if (headerDimensions != null && headerDimensions.first > 0 && headerDimensions.second > 0) {
                validateImageDimensions(headerDimensions.first, headerDimensions.second, fileName)?.let {
                    return@withContext Err(it)
                }
                val decoded =
                    try {
                        ImageIO.read(file)
                    } catch (e: Exception) {
                        logger.debug("ImageIO decode failed for {}; trying ffmpeg fallback", fileName, e)
                        null
                    }
                if (decoded != null) return@withContext Ok(decoded)
            }
            decodeWithFfmpeg(file, fileName, deadlineNanos)
        }

    private fun decodeWithFfmpeg(
        file: File,
        fileName: String,
        deadlineNanos: Long,
    ): Result<BufferedImage, FileError> {
        val probeTimeoutMs = stageTimeoutMs(deadlineNanos, FFMPEG_IMAGE_PROBE_TIMEOUT_MS)
        if (probeTimeoutMs == null) {
            logger.warn("Failing image upload for {}: media budget exhausted before ffmpeg probe", fileName)
            return Err(FileError.ProcessingFailed)
        }
        val dimensions =
            when (val probe = FfmpegImageDecoder.probe(file, probeTimeoutMs)) {
                is FfmpegImageDecoder.ProbeResult.Dimensions -> {
                    probe.width to probe.height
                }

                is FfmpegImageDecoder.ProbeResult.Failure -> {
                    logger.warn("FFmpeg image probe failed for {}: {}", fileName, probe.reason)
                    return Err(
                        if (probe.reason == FfmpegImageDecoder.FailureReason.UNSUPPORTED) {
                            FileError.UnsupportedFormat
                        } else {
                            FileError.ProcessingFailed
                        },
                    )
                }
            }
        validateImageDimensions(dimensions.first, dimensions.second, fileName)?.let { return Err(it) }

        val decodeTimeoutMs = stageTimeoutMs(deadlineNanos, FFMPEG_IMAGE_DECODE_TIMEOUT_MS)
        if (decodeTimeoutMs == null) {
            logger.warn("Failing image upload for {}: media budget exhausted before ffmpeg decode", fileName)
            return Err(FileError.ProcessingFailed)
        }
        val tempFile =
            try {
                Files.createTempFile("chat-image-decode-", ".jpg").toFile()
            } catch (e: Exception) {
                logger.warn("Failed to create temporary image file for {}", fileName, e)
                return Err(FileError.ProcessingFailed)
            }
        return try {
            if (!FfmpegImageDecoder.decode(file, tempFile, decodeTimeoutMs)) {
                logger.warn("FFmpeg image decode failed for {}", fileName)
                Err(FileError.ProcessingFailed)
            } else {
                val image =
                    try {
                        ImageIO.read(tempFile)
                    } catch (e: Exception) {
                        logger.warn("Failed to read ffmpeg-decoded image for {}", fileName, e)
                        null
                    }
                if (image == null) {
                    logger.warn("FFmpeg produced no readable image for {}", fileName)
                    Err(FileError.ProcessingFailed)
                } else {
                    val dimensionError = validateImageDimensions(image.width, image.height, fileName)
                    if (dimensionError != null) Err(dimensionError) else Ok(image)
                }
            }
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Reads the image dimensions from the file header WITHOUT decoding pixel
     * data, so oversized images are rejected before claiming their decoded-
     * size memory. Null when the file is not a readable image.
     */
    private fun readImageDimensions(file: File): Pair<Int, Int>? =
        try {
            ImageIO.createImageInputStream(file)?.use { stream ->
                val readers = ImageIO.getImageReaders(stream)
                if (!readers.hasNext()) return null
                val reader = readers.next()
                try {
                    reader.input = stream
                    reader.getWidth(0) to reader.getHeight(0)
                } finally {
                    reader.dispose()
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }

    private suspend fun processImage(
        file: File,
        fileName: String,
        uniqueName: String,
        size: Long,
        mimeType: String,
        deadlineNanos: Long,
    ): Result<ImageContent, FileError> =
        coroutineScope {
            val decoded = decodeImage(file, fileName, deadlineNanos)
            val img =
                decoded.get()
                    ?: return@coroutineScope Err(decoded.getError() ?: FileError.UnsupportedFormat)

            val width = img.width
            val height = img.height
            val ratio = width.toDouble() / height
            val url = "$PRIVATE_FILE_URL_PREFIX$uniqueName"

            // Decode once: the blurhash source is scaled down eagerly and the
            // thumbnail reuses the decoded image instead of re-reading and
            // re-decoding the file from disk.
            val blurSource =
                try {
                    Thumbnails.of(img).size(32, 32).asBufferedImage()
                } catch (e: Exception) {
                    logger.error("Failed to scale BlurHash source for $fileName", e)
                    null
                }

            val thumbTask =
                async<String?>(Dispatchers.Default) {
                    val thumbName = "thumb_$uniqueName"
                    val thumbFile = File("$privateUploadDir/file", thumbName)
                    try {
                        when {
                            ratio < 0.4 -> {
                                Thumbnails
                                    .of(img)
                                    .size(800, 2000)
                                    .crop(Positions.TOP_CENTER)
                                    .size(800, 1200)
                                    .toFile(thumbFile)
                            }

                            ratio > 2.5 -> {
                                Thumbnails
                                    .of(img)
                                    .size(2000, 800)
                                    .crop(Positions.CENTER)
                                    .size(1200, 800)
                                    .toFile(thumbFile)
                            }

                            else -> {
                                Thumbnails
                                    .of(img)
                                    .size(800, 800)
                                    .keepAspectRatio(true)
                                    .toFile(thumbFile)
                            }
                        }
                        "$url?variant=preview"
                    } catch (e: Exception) {
                        logger.error("Failed to generate thumbnail for $fileName", e)
                        null
                    }
                }

            val blurHashTask =
                async<String?>(Dispatchers.Default) {
                    try {
                        blurSource?.let { BlurHashEncoder.encode(it, 4, 3) }
                    } catch (e: Exception) {
                        logger.error("Failed to encode BlurHash for $fileName", e)
                        null
                    }
                }

            Ok(
                ImageContent(
                    url = url,
                    fileName = fileName,
                    width = width,
                    height = height,
                    size = size,
                    blurHash = blurHashTask.await(),
                    thumbnailUrl = thumbTask.await(),
                    mimeType = mimeType,
                ),
            )
        }

    /**
     * Extracts the first video frame into [output] as a JPEG under a hard
     * wall-clock limit: a hung ffmpeg is destroyed forcibly instead of
     * holding the request or a processing slot. False when no cover was
     * produced.
     */
    private fun extractVideoCover(
        videoFile: File,
        output: File,
        timeoutMs: Long,
    ): Boolean {
        val ffmpegPath =
            try {
                FfmpegExecutableResolver.resolve()
            } catch (e: Exception) {
                logger.warn("Failed to resolve ffmpeg executable for video cover extraction of {}", videoFile.name, e)
                return false
            }
        val process =
            try {
                ProcessBuilder(
                    ffmpegPath,
                    "-y",
                    "-i",
                    videoFile.absolutePath,
                    "-vframes",
                    "1",
                    "-an",
                    "-q:v",
                    "2",
                    output.absolutePath,
                ).redirectErrorStream(true)
                    // ffmpeg logs to stderr; discarding the merged stream removes the
                    // pipe-full deadlock without a drain thread.
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
            } catch (e: Exception) {
                logger.warn("Failed to start ffmpeg for video cover extraction of {}", videoFile.name, e)
                return false
            }
        return try {
            if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                process.waitFor(5, TimeUnit.SECONDS)
                logger.warn("Video cover extraction timed out for {}", videoFile.name)
                false
            } else {
                process.exitValue() == 0 && output.isFile
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            process.destroyForcibly()
            process.waitFor(5, TimeUnit.SECONDS)
            false
        } finally {
            process.destroy()
        }
    }

    private suspend fun processVideo(
        file: File,
        fileName: String,
        fileUuid: String,
        size: Long,
        mimeType: String,
        deadlineNanos: Long,
    ): Result<VideoContent, FileError> =
        coroutineBinding {
            try {
                val probeTimeoutMs =
                    stageTimeoutMs(deadlineNanos, PROBE_STAGE_CAP_MS)
                        ?: Err(FileError.ProcessingFailed).bind()
                val probe = withContext(Dispatchers.IO) { MediaProbe.probe(file, probeTimeoutMs) }
                val info =
                    when (probe) {
                        is MediaProbe.Outcome.Success -> {
                            probe.result
                        }

                        else -> {
                            logger.warn("Media probe failed for {}: {}", fileName, probe)
                            Err(FileError.ProcessingFailed).bind()
                        }
                    }

                val coverFile = File("$privateUploadDir/file", "cover_$fileUuid.jpg")

                val coverTimeoutMs = stageTimeoutMs(deadlineNanos, FFMPEG_COVER_TIMEOUT_MS)
                if (coverTimeoutMs == null) {
                    logger.warn("Skipping cover extraction for {}: media budget exhausted", fileName)
                } else {
                    withContext(Dispatchers.IO) {
                        if (!extractVideoCover(file, coverFile, coverTimeoutMs)) {
                            logger.warn("No cover extracted for {}", fileName)
                        }
                    }
                }

                VideoContent(
                    url = "$PRIVATE_FILE_URL_PREFIX${file.name}",
                    fileName = fileName,
                    coverUrl = if (coverFile.exists()) "$PRIVATE_FILE_URL_PREFIX${file.name}?variant=preview" else null,
                    width = info.width ?: 0,
                    height = info.height ?: 0,
                    duration = info.durationMs,
                    size = size,
                    mimeType = mimeType,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Err(FileError.ProcessingFailed).bind()
            }
        }

    private suspend fun processAudio(
        file: File,
        fileName: String,
        size: Long,
        mimeType: String,
        deadlineNanos: Long,
    ): Result<AudioContent, FileError> =
        coroutineBinding {
            try {
                val probeTimeoutMs =
                    stageTimeoutMs(deadlineNanos, PROBE_STAGE_CAP_MS)
                        ?: Err(FileError.ProcessingFailed).bind()
                val probe = withContext(Dispatchers.IO) { MediaProbe.probe(file, probeTimeoutMs) }
                val info =
                    when (probe) {
                        is MediaProbe.Outcome.Success -> {
                            probe.result
                        }

                        else -> {
                            logger.warn("Media probe failed for {}: {}", fileName, probe)
                            Err(FileError.ProcessingFailed).bind()
                        }
                    }

                val waveformTimeoutMs =
                    stageTimeoutMs(deadlineNanos, WAVEFORM_STAGE_CAP_MS)
                        ?: run {
                            logger.warn("Failing audio upload for {}: media budget exhausted before waveform generation", fileName)
                            Err(FileError.ProcessingFailed).bind()
                        }
                val waveformData =
                    withContext(Dispatchers.IO) {
                        try {
                            WaveformGenerator.generate(file, info.durationMs, 80, waveformTimeoutMs)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            logger.error("Failed to generate waveform for $fileName", e)
                            emptyList()
                        }
                    }

                AudioContent(
                    url = "$PRIVATE_FILE_URL_PREFIX${file.name}",
                    fileName = fileName,
                    duration = info.durationMs,
                    waveform = waveformData,
                    size = size,
                    mimeType = mimeType,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Err(FileError.ProcessingFailed).bind()
            }
        }
}
