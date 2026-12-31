package com.github.woodsmarshes.chat.core.network.api.rest

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.core.model.error.FileError
import com.github.woodsmarshes.chat.core.network.ktor.requireCredentialGeneration
import com.github.woodsmarshes.chat.core.network.ktor.toDomainError
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.onUpload
import io.ktor.client.plugins.resources.get
import io.ktor.client.plugins.resources.post
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.InputProvider
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import io.ktor.http.quote
import io.ktor.resources.href
import io.ktor.resources.serialization.ResourcesFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val MEDIA_UPLOAD_REQUEST_TIMEOUT_MS = 10 * 60 * 1000L

private const val MAX_UPLOAD_FILE_NAME_LENGTH = 200

internal fun sanitizeUploadFileName(fileName: String): String {
    val cleaned =
        buildString(fileName.length) {
            for (ch in fileName) {
                when {
                    ch == '"' -> append('\'')
                    ch == '\\' || ch == '/' -> append('_')
                    ch == '\r' || ch == '\n' || ch == '\t' || ch.isISOControl() -> Unit
                    else -> append(ch)
                }
            }
        }.trim().ifBlank { "upload" }
    if (cleaned.length <= MAX_UPLOAD_FILE_NAME_LENGTH) return cleaned
    val extension =
        cleaned
            .substringAfterLast('.', "")
            .takeIf { it.isNotEmpty() && it.length <= 24 && it.all(Char::isLetterOrDigit) }
            ?.let { ".$it" }
            .orEmpty()
    val base = cleaned.take((MAX_UPLOAD_FILE_NAME_LENGTH - extension.length).coerceAtLeast(1))
    return base + extension
}

/** Builds a standard quoted-string Content-Disposition filename parameter fragment. */
internal fun contentDispositionFileName(fileName: String): String =
    "${ContentDisposition.Parameters.FileName}=${sanitizeUploadFileName(fileName).quote()}"

/** Must stay aligned with the path of [V1.Files.Content]. */
private const val PRIVATE_CONTENT_PATH_PREFIX = "/v1/files/content/"

private val resourcesFormat = ResourcesFormat()

private data class PrivateMediaPath(
    val fileName: String,
    val variant: String? = null,
)

private fun parsePrivateMediaPath(path: String): PrivateMediaPath? {
    val rawPath = path.substringBefore('?')
    val query = path.substringAfter('?', "")
    if (!rawPath.startsWith(PRIVATE_CONTENT_PATH_PREFIX)) return null
    val fileName = rawPath.removePrefix(PRIVATE_CONTENT_PATH_PREFIX)
    if (fileName.length !in 1..80 || !fileName.first().isLetterOrDigit() ||
        fileName.any { !it.isLetterOrDigit() && it !in "-_." } || ".." in fileName
    ) {
        return null
    }
    val variant =
        when (query) {
            "" -> null
            "variant=preview" -> "preview"
            else -> return null
        }
    return PrivateMediaPath(fileName = fileName, variant = variant)
}

class FileApi(
    private val client: HttpClient,
    private val tokens: AuthTokenDataSource,
) {
    suspend fun uploadFile(
        bytes: ByteArray,
        fileName: String,
        fileType: FileType,
        onProgress: suspend (bytesSent: Long, total: Long?) -> Unit,
    ): MediaContent {
        // Building the multipart source copies the whole file; keep that off the
        // caller's main thread before entering the HTTP pipeline.
        val source: Source = withContext(Dispatchers.Default) { Buffer().apply { write(bytes) } }
        return client
            .post(V1.Files.Upload(type = fileType)) {
                // Media files can be large and the server probes/transcodes them
                // before responding; the default 10s request timeout is too short.
                timeout {
                    requestTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                    socketTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                }
                // 设置多部分表单内容
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            append(
                                "file",
                                InputProvider {
                                    source.buffered()
                                },
                                Headers.build {
                                    append(HttpHeaders.ContentType, fileType.toContentType().toString())
                                    append(HttpHeaders.ContentDisposition, contentDispositionFileName(fileName))
                                },
                            )
                        },
                    ),
                )

                onUpload { bytesSentTotal, contentLength ->
                    onProgress(bytesSentTotal, contentLength)
                }
            }.body()
    }

    /**
     * Uploads a public article image to the Ktor server's shared image upload
     * endpoint, which enforces the server's image byte and pixel limits.
     */
    suspend fun uploadArticleImage(
        fileName: String,
        mimeType: String,
        fileData: ByteArray,
        onProgress: suspend (bytesSent: Long, total: Long?) -> Unit,
    ): Result<ImageContent, FileError> =
        try {
            val source: Source = Buffer().apply { write(fileData) }
            val media =
                client
                    .post(V1.Files.ArticleImage()) {
                        timeout {
                            requestTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                            socketTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                        }
                        setBody(
                            MultiPartFormDataContent(
                                formData {
                                    append(
                                        "file",
                                        InputProvider { source.buffered() },
                                        Headers.build {
                                            append(HttpHeaders.ContentType, mimeType)
                                            append(HttpHeaders.ContentDisposition, contentDispositionFileName(fileName))
                                        },
                                    )
                                },
                            ),
                        )
                        onUpload { bytesSent, contentLength ->
                            onProgress(bytesSent, contentLength)
                        }
                    }.body<ImageContent>()
            Ok(media)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.toDomainError { FileError.Unknown(it) }
        }

    /**
     * Downloads a private chat attachment. [path] must be the server-issued
     * content path (e.g. `/v1/files/content/{fileName}`); the shared client's
     * bearer auth attaches the JWT and handles 401 refresh automatically.
     */
    suspend fun downloadFileContent(
        path: String,
        conversationId: Uuid,
    ): ByteArray {
        val media = requireNotNull(parsePrivateMediaPath(path)) { "Invalid private media path" }
        return client
            .get(V1.Files.Content(fileName = media.fileName)) {
                parameter("conversationId", conversationId.toString())
                media.variant?.let { parameter("variant", it) }
            }.body<ByteArray>()
    }

    suspend fun playbackTicket(
        path: String,
        conversationId: Uuid,
        generation: Long? = null,
    ): MediaTicketResult {
        val media = parsePrivateMediaPath(path) ?: return MediaTicketResult.Unavailable

        val session = tokens.currentSnapshot()
        if (session.jwtToken.isNullOrBlank() || session.serverBaseUrl == null ||
            (generation != null && generation != session.generation)
        ) {
            return MediaTicketResult.Unavailable
        }

        val response =
            try {
                client.post(
                    V1.Files.Content.Ticket(
                        parent = V1.Files.Content(fileName = media.fileName),
                        conversationId = conversationId,
                        variant = media.variant,
                    ),
                ) {
                    requireCredentialGeneration(session.generation)
                }
            } catch (e: ClientRequestException) {
                return when (e.response.status) {
                    HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden, HttpStatusCode.NotFound -> MediaTicketResult.Unavailable
                    else -> MediaTicketResult.Failed
                }
            }
        val ticket = response.bodyAsText()
        if (tokens.currentSnapshot().generation != session.generation) return MediaTicketResult.Unavailable
        val expiresAt = mediaTicketExpiry(ticket) ?: return MediaTicketResult.Failed
        val play =
            V1.Files.Play(
                fileName = media.fileName,
                conversationId = conversationId,
                variant = media.variant,
                ticket = ticket,
            )
        val url =
            URLBuilder(response.call.request.url)
                .apply {
                    parameters.clear()
                    href(resourcesFormat, play, this)
                }.buildString()
        return MediaTicketResult.Ready(MediaPlaybackSource(url, expiresAt, session.generation))
    }

    suspend fun uploadAvatar(
        source: Source,
        isGroup: Boolean,
        targetId: Uuid? = null,
        onProgress: suspend (bytesSent: Long, total: Long?) -> Unit,
    ): String {
        val response =
            client.post(V1.Files.Avatar(isGroup = isGroup, targetId = targetId)) {
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            append(
                                "file",
                                InputProvider {
                                    source.buffered()
                                },
                                Headers.build {
                                    append(HttpHeaders.ContentType, "image/jpeg")
                                    append(HttpHeaders.ContentDisposition, contentDispositionFileName("avatar.jpg"))
                                },
                            )
                        },
                    ),
                )
                onUpload { bytesSent, total ->
                    onProgress(bytesSent, total)
                }
            }
        return response.body<Map<String, String>>()["url"] ?: ""
    }
}

// The JWT expiry is a scheduling hint; access is always decided by the server.
internal fun mediaTicketExpiry(ticket: String): Instant? =
    runCatching {
        val parts = ticket.split('.')
        require(parts.size == 3)
        val payload =
            Base64.UrlSafe
                .withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
                .decode(parts[1])
                .decodeToString()
        Instant.fromEpochSeconds(
            Json
                .parseToJsonElement(payload)
                .jsonObject
                .getValue("exp")
                .jsonPrimitive.long,
        )
    }.getOrNull()

class MediaPlaybackSource(
    val url: String,
    private val expiresAt: Instant? = null,
    val generation: Long? = null,
) {
    fun needsRenewal(now: Instant = Clock.System.now()): Boolean = expiresAt != null && now + 10.seconds >= expiresAt
}

sealed interface MediaTicketResult {
    data class Ready(
        val source: MediaPlaybackSource,
    ) : MediaTicketResult

    data object Unavailable : MediaTicketResult

    data object Failed : MediaTicketResult
}

internal fun FileType.toContentType(): ContentType =
    when (this) {
        FileType.IMAGE -> ContentType.Image.JPEG
        FileType.AVATAR -> ContentType.Image.JPEG
        FileType.AUDIO -> ContentType.Audio.MPEG
        FileType.VIDEO -> ContentType.Video.MP4
        FileType.FILE -> ContentType.Application.OctetStream
    }
