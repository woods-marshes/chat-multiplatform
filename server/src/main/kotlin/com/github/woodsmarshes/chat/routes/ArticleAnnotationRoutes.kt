package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationCommand
import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.repository.ArticleAnnotationRepository
import com.github.woodsmarshes.chat.utils.extractUserId
import io.ktor.http.HttpHeaders
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.resources.get
import io.ktor.server.resources.post
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import org.koin.ktor.ext.inject

fun Route.articleAnnotationRoutes() {
    val annotations by inject<ArticleAnnotationRepository>()
    authenticate(optional = true) {
        get<V1.Annotations> { params ->
            val actor = call.principal<JWTPrincipal>()?.let { call.extractUserId() }
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(annotations.list(params.toTarget(), actor))
        }
    }
    authenticate {
        post<V1.Annotations> { params ->
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(annotations.apply(params.toTarget(), call.extractUserId(), call.receive<AnnotationCommand>()))
        }
    }
}

private fun V1.Annotations.toTarget() = AnnotationTarget(articleId, revisionId, spaceId, entryId, releaseId, review)
