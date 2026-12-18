package com.github.woodsmarshes.chat.routes

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.get
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.mapBoth
import com.github.woodsmarshes.chat.base.ServerConfig
import com.github.woodsmarshes.chat.base.UserAccessCache
import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.conversation.UpdateConversationSettingsRequest
import com.github.woodsmarshes.chat.core.contract.dto.user.UpdateProfileRequest
import com.github.woodsmarshes.chat.core.model.FileContent
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.model.ImageContent
import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.publicOriginHost
import com.github.woodsmarshes.chat.core.model.error.FileError
import com.github.woodsmarshes.chat.exceptions.getOrThrow
import com.github.woodsmarshes.chat.repository.AuthSessionRepository
import com.github.woodsmarshes.chat.service.ConversationSettingsService
import com.github.woodsmarshes.chat.service.FileService
import com.github.woodsmarshes.chat.service.UserService
import com.github.woodsmarshes.chat.utils.FileUploadConfig
import com.github.woodsmarshes.chat.utils.extractSessionId
import com.github.woodsmarshes.chat.utils.extractUserId
import com.github.woodsmarshes.chat.utils.toHttpStatusCode
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receiveMultipart
import io.ktor.server.resources.post
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.util.logging.Logger
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import org.koin.ktor.ext.inject
import org.slf4j.LoggerFactory
import java.io.File
import java.time.Instant
import kotlin.uuid.Uuid
import io.ktor.server.routing.get as routingGet
import io.ktor.server.routing.post as routingPost

private val logger = LoggerFactory.getLogger("FileRoutes")

/** Per-type cap from [FileUploadConfig]; falls back to 100MB for unknown types. */
private fun maxBytesFor(type: FileType): Long = FileUploadConfig.maxFileSize[type.name.lowercase()] ?: 100L * 1024 * 1024

private const val UPLOAD_CHUNK_BYTES = 64L * 1024

/**
 * Streams the part body into [file] without ever buffering it whole, up to
 * [cap] bytes. Returns the written byte count, or null when the cap was
 * exceeded (the partial file must then be removed by the caller).
 */
private suspend fun ByteReadChannel.copyToFileWithCap(
    file: File,
    cap: Long,
): Long? {
    var total = 0L
    file.outputStream().use { out ->
        while (true) {
            val packet = readRemaining(UPLOAD_CHUNK_BYTES)
            if (packet.exhausted()) return total
            val chunk = packet.readByteArray()
            total += chunk.size
            if (total > cap) return null
            out.write(chunk)
        }
    }
    return total
}

fun Route.fileRoutes() {
    val fileService by inject<FileService>()
    val settingsService by inject<ConversationSettingsService>()
    val userService by inject<UserService>()

    rateLimit(RateLimitName("uploads")) {
        post<V1.Files.Upload> { params ->
            val userId = call.extractUserId()
            val type = params.type
            if (type == FileType.AVATAR) {
                call.respond(HttpStatusCode.BadRequest, FileError.UnsupportedFormat)
                return@post
            }
            val maxBytes = maxBytesFor(type)
            val multipartData = call.receiveMultipart()
            var result: MediaContent? = null
            var error: FileError? = null
            var staged: FileService.StagedUpload? = null

            multipartData.forEachPart { part ->
                try {
                    if (error != null) return@forEachPart
                    when (part) {
                        is PartData.FileItem -> {
                            // Exactly one file part per request: extra parts
                            // used to be fully processed and silently dropped
                            // (last one won), multiplying disk and media work
                            // behind a single rate-limited request.
                            if (staged != null) {
                                error = FileError.MultipleFiles
                                return@forEachPart
                            }
                            val stagedResult = fileService.stageUpload(type, part.originalFileName ?: "unknown")
                            val s = stagedResult.get()
                            if (s == null) {
                                error = stagedResult.getError()
                                return@forEachPart
                            }

                            // Ownership: the route holds the staged bytes from
                            // the moment streaming starts until finalizeUpload
                            // reports success. EVERY other exit from this block
                            // — size cap exceeded, stream failure, cancellation
                            // — goes through the finally, so no branch can
                            // forget to remove a half-written file.
                            var finalizeSucceeded = false
                            try {
                                // Stream one byte past the cap: an oversized
                                // upload is rejected without ever buffering
                                // the whole body.
                                val written = part.provider().copyToFileWithCap(s.file, maxBytes)
                                if (written == null) {
                                    logger.warn("Upload rejected for {}: exceeds cap of {} bytes", type, maxBytes)
                                    error = FileError.FileTooLarge
                                    return@forEachPart
                                }
                                staged = s
                                val media =
                                    fileService.finalizeUpload(
                                        staged = s,
                                        mimeType = part.contentType?.toString() ?: "application/octet-stream",
                                        byteSize = written,
                                        uploaderId = userId,
                                    )
                                if (media.isOk) finalizeSucceeded = true
                                result = media.getOrThrow()
                            } finally {
                                if (!finalizeSucceeded) s.file.delete()
                            }
                        }

                        is PartData.FormItem -> { /* reserved */ }

                        else -> {}
                    }
                } finally {
                    part.dispose()
                }
            }

            val failure = error
            val success = result
            val outcome: Result<MediaContent, FileError> =
                when {
                    failure != null -> Err(failure)
                    success != null -> Ok(success)
                    else -> Err(FileError.NoFileProvided)
                }
            outcome.mapBoth(
                success = { call.respond(it) },
                failure = { call.respond(it.toHttpStatusCode(), it) },
            )
        }

        post<V1.Files.Avatar> { params ->
            val userId = call.extractUserId()
            val targetId = params.targetId
            val maxBytes = maxBytesFor(FileType.AVATAR)

            // Group avatars need owner rights — checked BEFORE any bytes are
            // written; a late permission failure used to leave the file behind.
            if (params.isGroup) {
                if (targetId == null) {
                    return@post call.respond(HttpStatusCode.BadRequest, "targetId is required for GROUP")
                }
                settingsService.checkGroupAvatarPermission(targetId, userId).mapBoth(
                    success = { },
                    failure = { err -> return@post call.respond(err.toHttpStatusCode(), err) },
                )
            }

            val multipartData = call.receiveMultipart()
            var uploadedUrl: String? = null
            var error: FileError? = null

            // Ownership handover: the request owns the avatar file until the
            // reference update has been dispatched — any unwinding before that
            // (multipart failure, cancellation) deletes it in the finally below.
            // Once dispatched the outcome, not this request, owns the file:
            // - a returned Err means definitely not written → deleted below;
            // - any exception means the commit outcome is UNKNOWN — group
            //   settings commit the profile row before publishing events, and
            //   a commit-phase connection error is equally indeterminate —
            //   so the file is kept (a reclaimable orphan beats a dangling
            //   database reference).
            var referenceDispatched = false

            try {
                multipartData.forEachPart { part ->
                    try {
                        if (error != null) return@forEachPart
                        if (part is PartData.FileItem) {
                            if (uploadedUrl != null) {
                                error = FileError.MultipleFiles
                                return@forEachPart
                            }
                            val fileBytes = part.provider().readRemaining(maxBytes + 1).readByteArray()
                            if (fileBytes.size > maxBytes) {
                                error = FileError.FileTooLarge
                                return@forEachPart
                            }

                            val media =
                                fileService
                                    .uploadFile(
                                        fileType = FileType.AVATAR,
                                        fileName = "avatar.jpg",
                                        fileData = fileBytes,
                                        mimeType = part.contentType?.toString() ?: "image/jpeg",
                                    ).getOrThrow()
                            uploadedUrl = media.url
                        }
                    } finally {
                        part.dispose()
                    }
                }

                error?.let { failure ->
                    return@post call.respond(failure.toHttpStatusCode(), failure)
                }
                val url = uploadedUrl
                if (url == null) {
                    return@post call.respond(HttpStatusCode.BadRequest, FileError.NoFileProvided)
                }

                referenceDispatched = true
                val updateResult =
                    try {
                        if (params.isGroup) {
                            settingsService.updateGroupSettings(
                                conversationId = targetId!!,
                                userId = userId,
                                req = UpdateConversationSettingsRequest(avatarUrl = url),
                            )
                        } else {
                            userService.updateProfile(
                                userId = userId,
                                req = UpdateProfileRequest(avatarUrl = url),
                            )
                        }
                    } catch (e: CancellationException) {
                        // Commit outcome unknown — the file is kept. Log the URL so a
                        // future reconciliation pass can find the kept orphan.
                        logger.warn("Avatar reference update cancelled; keeping {} for reconciliation", url)
                        throw e
                    } catch (e: Exception) {
                        logger.error("Avatar reference update threw; keeping {} for reconciliation", url, e)
                        throw e
                    }

                updateResult.mapBoth(
                    success = { call.respond(mapOf("url" to url)) },
                    failure = { err ->
                        fileService.deletePublicUpload(url)
                        logger.error("Failed to update avatar reference: {}", err)
                        call.respond(
                            HttpStatusCode.InternalServerError,
                            mapOf("error" to "Avatar upload succeeded but profile update failed"),
                        )
                    },
                )
            } finally {
                if (!referenceDispatched) {
                    uploadedUrl?.let { fileService.deletePublicUpload(it) }
                }
            }
        }
    }

    val config by inject<ServerConfig>()
    rateLimit(RateLimitName("files")) {
        routingGet("/v1/files/content/{fileName}") {
            val scope = call.mediaScope() ?: return@routingGet call.respond(HttpStatusCode.NotFound)
            val userId = call.extractUserId()
            call.sendPrivateMedia(fileService, scope, userId)
        }
        routingPost("/v1/files/content/{fileName}/ticket") {
            val scope = call.mediaScope() ?: return@routingPost call.respond(HttpStatusCode.NotFound)
            val userId = call.extractUserId()
            val sessionId = call.extractSessionId() ?: return@routingPost call.respond(HttpStatusCode.Unauthorized)
            if (!fileService.canReadMedia(scope.key, userId, scope.conversation, scope.variant)) {
                return@routingPost call.respond(HttpStatusCode.NotFound)
            }
            val jwt = config.tokenConfig
            val ticket =
                JWT
                    .create()
                    .withIssuer(jwt.issuer)
                    .withAudience("${jwt.audience}:chat-media")
                    .withSubject(userId.toString())
                    .withClaim("sid", sessionId.toString())
                    .withClaim("scope", scope.subject)
                    .withExpiresAt(Instant.now().plusSeconds(900))
                    .sign(Algorithm.HMAC256(jwt.secret))
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(ticket, ContentType.Text.Plain)
        }
    }
}

fun Route.articleImageUploadRoutes() {
    val fileService by inject<FileService>()
    route("/v1/files/article-image") {
        // Native WebViews load the editor from file/data origins, so this
        // bearer-authenticated upload endpoint allows cross-origin browser
        // requests. No cookies are used; the token must be sent explicitly.
        install(CORS) {
            anyHost()
            allowHeader(HttpHeaders.Authorization)
            allowHeader(HttpHeaders.ContentType)
            allowMethod(HttpMethod.Post)
            allowMethod(HttpMethod.Options)
        }
        authenticate {
            rateLimit(RateLimitName("uploads")) {
                routingPost {
                    val maxBytes = maxBytesFor(FileType.IMAGE)
                    val multipartData = call.receiveMultipart()
                    var result: ImageContent? = null
                    var error: FileError? = null
                    var staged: FileService.StagedArticleImage? = null

                    multipartData.forEachPart { part ->
                        try {
                            if (error != null) return@forEachPart
                            if (part is PartData.FileItem) {
                                if (staged != null) {
                                    error = FileError.MultipleFiles
                                    return@forEachPart
                                }
                                val stagedResult =
                                    fileService.stageArticleImage(
                                        rawFileName = part.originalFileName ?: "image.jpg",
                                        mimeType = part.contentType?.toString(),
                                    )
                                val s = stagedResult.get()
                                if (s == null) {
                                    error = stagedResult.getError()
                                    return@forEachPart
                                }
                                var finalizeSucceeded = false
                                try {
                                    val written = part.provider().copyToFileWithCap(s.file, maxBytes)
                                    if (written == null) {
                                        logger.warn("Article image upload rejected: exceeds cap of {} bytes", maxBytes)
                                        error = FileError.FileTooLarge
                                        return@forEachPart
                                    }
                                    staged = s
                                    val media =
                                        fileService.finalizeArticleImage(
                                            staged = s,
                                            mimeType = articleImageMimeType(part.contentType?.toString(), s.uniqueName),
                                            byteSize = written,
                                        )
                                    if (media.isOk) finalizeSucceeded = true
                                    result = media.getOrThrow()
                                } finally {
                                    if (!finalizeSucceeded) s.file.delete()
                                }
                            }
                        } finally {
                            part.dispose()
                        }
                    }

                    val failure = error
                    val success = result
                    val outcome: Result<ImageContent, FileError> =
                        when {
                            failure != null -> Err(failure)
                            success != null -> Ok(success)
                            else -> Err(FileError.NoFileProvided)
                        }
                    outcome.mapBoth(
                        success = { media ->
                            call.respond(media.copy(url = call.resolveArticleImageUrl(media.url)))
                        },
                        failure = { call.respond(it.toHttpStatusCode(), it) },
                    )
                }
            }
        }
    }
}

private fun articleImageMimeType(
    contentType: String?,
    uniqueName: String,
): String =
    contentType?.substringBefore(';')?.trim()?.takeIf { it.startsWith("image/", ignoreCase = true) }
        ?: when (uniqueName.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "avif" -> "image/avif"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            else -> "image/jpeg"
        }

private fun ApplicationCall.resolveArticleImageUrl(path: String): String {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    val configured =
        application.environment.config
            .propertyOrNull("article.publicOrigin")
            ?.getString()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    if (configured != null && publicOriginHost(configured) != null) return configured.trimEnd('/') + path
    val origin = request.origin
    if (origin.serverHost in setOf("localhost", "127.0.0.1", "::1", "[::1]")) {
        val host = if (origin.serverHost == "::1") "[::1]" else origin.serverHost
        return "${origin.scheme}://$host:${origin.serverPort}$path"
    }
    return path
}

fun Route.mediaPlaybackRoutes() {
    val fileService by inject<FileService>()
    val config by inject<ServerConfig>()
    val sessions by inject<AuthSessionRepository>()
    val access by inject<UserAccessCache>()
    rateLimit(RateLimitName("files")) {
        routingGet("/v1/files/play/{fileName}") {
            val scope = call.mediaScope() ?: return@routingGet call.respond(HttpStatusCode.NotFound)
            val token = call.request.queryParameters["ticket"] ?: return@routingGet call.respond(HttpStatusCode.NotFound)
            val jwt = config.tokenConfig
            val verified =
                try {
                    JWT
                        .require(Algorithm.HMAC256(jwt.secret))
                        .withIssuer(jwt.issuer)
                        .withAudience("${jwt.audience}:chat-media")
                        .withClaim("scope", scope.subject)
                        .build()
                        .verify(token)
                } catch (_: com.auth0.jwt.exceptions.JWTVerificationException) {
                    return@routingGet call.respond(HttpStatusCode.NotFound)
                }
            val userId = verified.subject?.let(Uuid::parseOrNull) ?: return@routingGet call.respond(HttpStatusCode.NotFound)
            val sessionId =
                verified.getClaim("sid").asString()?.let(Uuid::parseOrNull)
                    ?: return@routingGet call.respond(HttpStatusCode.NotFound)
            if (access.isBanned(userId) || !sessions.isActive(sessionId, userId)) {
                return@routingGet call.respond(HttpStatusCode.NotFound)
            }
            call.sendPrivateMedia(fileService, scope, userId)
        }
    }
}

private data class MediaScope(
    val key: String,
    val conversation: Uuid,
    val variant: String?,
) {
    val subject = "$key:$conversation:${variant ?: ""}"
}

private fun ApplicationCall.mediaScope(): MediaScope? {
    val key = parameters["fileName"] ?: return null
    val rawConversation = request.queryParameters["conversationId"]
    val conversation = rawConversation?.let(Uuid::parseOrNull) ?: return null
    return MediaScope(key, conversation, request.queryParameters["variant"])
}

private suspend fun ApplicationCall.sendPrivateMedia(
    service: FileService,
    scope: MediaScope,
    userId: Uuid,
) {
    val (body, content) =
        service.openMedia(scope.key, userId, scope.conversation, scope.variant, this)
            ?: return respond(HttpStatusCode.NotFound)
    response.header(HttpHeaders.CacheControl, "private, no-store")
    response.header("X-Content-Type-Options", "nosniff")
    response.header("Referrer-Policy", "no-referrer")
    if (content is FileContent) {
        response.header(HttpHeaders.ContentDisposition, "attachment")
        response.header(HttpHeaders.ContentType, ContentType.Application.OctetStream.toString())
    }
    respond(body)
}
