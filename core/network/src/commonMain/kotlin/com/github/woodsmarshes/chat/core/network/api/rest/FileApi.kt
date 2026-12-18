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
import io.ktor.client.plugins.resources.post
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.InputProvider
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import kotlinx.coroutines.CancellationException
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

class FileApi(
    private val client: HttpClient,
    private val tokens: AuthTokenDataSource,
) {
    suspend fun uploadFile(
        source: Source,
        fileName: String,
        fileType: FileType,
        onProgress: suspend (bytesSent: Long, total: Long?) -> Unit,
    ): MediaContent =
        client
            .post(V1.Files.Upload(type = fileType)) {
                // Media files can be large and the server probes/transcodes them
                // before responding; the default 10s request timeout is too short.
                timeout {
                    requestTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                    socketTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                }
                headers.remove(HttpHeaders.ContentType)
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
                                    // 必须设置 filename 字段，否则服务端 part.originalFileName 为 null
                                    append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                                },
                            )
                        },
                    ),
                )

                onUpload { bytesSentTotal, contentLength ->
                    onProgress(bytesSentTotal, contentLength)
                }
            }.body()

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
            val safeName = fileName.replace("\"", "'").replace("\r", "").replace("\n", "")
            val media =
                client
                    .post(V1.Files.ArticleImage()) {
                        timeout {
                            requestTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                            socketTimeoutMillis = MEDIA_UPLOAD_REQUEST_TIMEOUT_MS
                        }
                        headers.remove(HttpHeaders.ContentType)
                        setBody(
                            MultiPartFormDataContent(
                                formData {
                                    append(
                                        "file",
                                        InputProvider { source.buffered() },
                                        Headers.build {
                                            append(HttpHeaders.ContentType, mimeType)
                                            append(HttpHeaders.ContentDisposition, "filename=\"$safeName\"")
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
    ): ByteArray = client.get(path) { parameter("conversationId", conversationId.toString()) }.body<ByteArray>()

    suspend fun playbackTicket(
        path: String,
        conversationId: Uuid,
        generation: Long? = null,
    ): MediaTicketResult {
        val prefix = "/v1/files/content/"
        val key = path.substringBefore('?').removePrefix(prefix)
        val query = path.substringAfter('?', "")
        if (!path.startsWith(prefix) || key.length !in 1..80 || !key.first().isLetterOrDigit() ||
            key.any { !it.isLetterOrDigit() && it !in "-_." } || ".." in key || query !in setOf("", "variant=preview")
        ) {
            return MediaTicketResult.Unavailable
        }

        val session = tokens.currentSnapshot()
        if (session.jwtToken.isNullOrBlank() || session.serverBaseUrl == null ||
            (generation != null && generation != session.generation)
        ) {
            return MediaTicketResult.Unavailable
        }

        val response =
            try {
                client.post("$prefix$key/ticket") {
                    requireCredentialGeneration(session.generation)
                    parameter("conversationId", conversationId.toString())
                    if (query.isNotEmpty()) parameter("variant", "preview")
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
        val url =
            URLBuilder(response.call.request.url)
                .apply {
                    encodedPath = "/v1/files/play/$key"
                    parameters.append("ticket", ticket)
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
                headers.remove(HttpHeaders.ContentType)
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
                                    append(HttpHeaders.ContentDisposition, "filename=\"avatar.jpg\"")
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
