package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationAction
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationView
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleShareConversation
import com.github.woodsmarshes.chat.core.contract.dto.conversation.GroupInfo
import com.github.woodsmarshes.chat.core.contract.dto.conversation.UserInfo
import com.github.woodsmarshes.chat.core.model.FormattingEntity
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.error.ArticleError
import com.github.woodsmarshes.chat.exceptions.AppException
import com.github.woodsmarshes.chat.exceptions.getOrThrow
import com.github.woodsmarshes.chat.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.service.ConversationLifecycleService
import com.github.woodsmarshes.chat.service.MessageService
import com.github.woodsmarshes.chat.utils.extractUserId
import io.ktor.http.HttpHeaders
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.resources.get
import io.ktor.server.resources.post
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import org.koin.ktor.ext.inject
import java.net.URI

fun Route.articleAnnotationRoutes() {
    val annotations by inject<ArticleAnnotationRepository>()
    val conversations by inject<ConversationLifecycleService>()
    val messages by inject<MessageService>()
    authenticate(optional = true) {
        get<V1.Annotations.Replies> { params ->
            val actor = call.principal<JWTPrincipal>()?.let { call.extractUserId() }
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(annotations.replies(params.parent.toTarget(), actor, params.threadId, params.beforeMessage))
        }
        get<V1.Annotations> { params ->
            val actor = call.principal<JWTPrincipal>()?.let { call.extractUserId() }
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(annotations.list(params.toTarget(), actor, params.before).withShareOrigin(call))
        }
    }
    authenticate {
        get<V1.ArticleBookmarks> {
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(annotations.bookmarks(call.extractUserId()))
        }
        get<V1.ArticleShareConversations> {
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            val items = conversations.getUserConversations(call.extractUserId()).getOrThrow()
            call.respond(
                items.filter { it.archivedAt == null }.map { item ->
                    val title =
                        when (val info = item.conversationInfo) {
                            is GroupInfo -> info.name
                            is UserInfo -> info.displayName ?: info.username
                        }
                    ArticleShareConversation(item.conversationId, title)
                },
            )
        }
        post<V1.Annotations> { params ->
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            val target = params.toTarget()
            val actor = call.extractUserId()
            val command = call.receive<AnnotationCommand>()
            if (command.action == AnnotationAction.FORWARD) {
                val path = annotations.authorizeForward(target, actor, command)
                val url = call.shareOrigin()?.plus(path) ?: throw AppException(ArticleError.InvalidAnnotation)
                val id = command.conversationId ?: throw AppException(ArticleError.InvalidAnnotation)
                val label = "Shared article"
                val content = TextContent("$label\n$url", listOf(FormattingEntity.Url(label.length + 1, url.length, url)))
                messages.sendMessage(actor, id, content, requestId = command.requestId.toString()).getOrThrow()
                call.respond(annotations.list(target, actor).withShareOrigin(call))
            } else {
                call.respond(annotations.apply(target, actor, command).withShareOrigin(call))
            }
        }
    }
}

private fun V1.Annotations.toTarget() = AnnotationTarget(articleId, revisionId, spaceId, entryId, releaseId, review)

private fun AnnotationView.withShareOrigin(call: ApplicationCall): AnnotationView =
    copy(shareUrl = shareUrl?.let { path -> call.shareOrigin()?.plus(path) })

private fun ApplicationCall.shareOrigin(): String? {
    val configured =
        application.environment.config
            .propertyOrNull("article.publicOrigin")
            ?.getString()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    if (configured != null) {
        val parsed = runCatching { URI(configured) }.getOrNull() ?: return null
        return configured.trimEnd('/').takeIf {
            parsed.scheme in setOf("http", "https") && parsed.host != null && parsed.userInfo == null &&
                parsed.path.orEmpty() in setOf("", "/") && parsed.query == null && parsed.fragment == null
        }
    }
    val origin = request.origin
    // Development is loopback-only; deployment config prevents untrusted Host values from entering chat history.
    if (origin.serverHost !in setOf("localhost", "127.0.0.1", "::1", "[::1]")) return null
    val host = if (origin.serverHost == "::1") "[::1]" else origin.serverHost
    return "${origin.scheme}://$host:${origin.serverPort}"
}
