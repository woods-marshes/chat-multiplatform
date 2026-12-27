package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTags
import com.github.woodsmarshes.chat.core.contract.dto.article.SaveSpaceDraft
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceDraftToken
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceMember
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceReviewDecision
import com.github.woodsmarshes.chat.core.contract.dto.article.SpaceTitle
import com.github.woodsmarshes.chat.repository.ArticleSpaceRepository
import com.github.woodsmarshes.chat.utils.extractUserId
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.resources.delete
import io.ktor.server.resources.get
import io.ktor.server.resources.post
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import org.koin.ktor.ext.inject

fun Route.articleSpaceRoutes() {
    val spaces by inject<ArticleSpaceRepository>()
    get<V1.Spaces> { call.respond(spaces.list(null)) }
    get<V1.Spaces.Id> { call.respond(spaces.read(it.id, null)) }
    get<V1.Spaces.Id.Release> { call.respond(spaces.read(it.parent.id, null, it.releaseId)) }
    get<V1.Spaces.Id.Chapter> { call.respond(spaces.chapter(it.parent.id, it.entryId, it.releaseId, null)) }
    get<V1.ArticleFeed> { call.respond(spaces.feed(it.beforeTime, it.beforeId, it.tag, it.standalone == true)) }
    authenticate {
        get<V1.Spaces.Mine> { call.respond(spaces.list(call.extractUserId())) }
        post<V1.Spaces> { call.respond(spaces.create(call.extractUserId(), call.receive<SpaceTitle>().title)) }
        get<V1.Spaces.Id.Workspace> { call.respond(spaces.workspace(it.parent.id, call.extractUserId())) }
        delete<V1.Spaces.Id> {
            spaces.delete(it.id, call.extractUserId())
            call.respond(HttpStatusCode.NoContent)
        }
        get<V1.Spaces.Id.Restricted> { call.respond(spaces.read(it.parent.id, call.extractUserId())) }
        get<V1.Spaces.Id.Restricted.Release> { call.respond(spaces.read(it.parent.parent.id, call.extractUserId(), it.releaseId)) }
        get<V1.Spaces.Id.Restricted.Chapter> {
            call.respond(spaces.chapter(it.parent.parent.id, it.entryId, it.releaseId, call.extractUserId()))
        }
        post<V1.Spaces.Id.Draft> {
            call.respond(SpaceDraftToken(spaces.saveDraft(it.parent.id, call.extractUserId(), call.receive<SaveSpaceDraft>())))
        }
        get<V1.Spaces.Id.Draft.Chapter> {
            call.respond(spaces.draftChapter(it.parent.parent.id, it.entryId, call.extractUserId()))
        }
        post<V1.Spaces.Id.Members> {
            spaces.updateMember(it.parent.id, call.extractUserId(), call.receive<SpaceMember>())
            call.respond(HttpStatusCode.NoContent)
        }
        get<V1.Spaces.Id.Choices> { call.respond(spaces.choices(it.parent.id, call.extractUserId())) }
        post<V1.Spaces.Id.Review> { call.respond(spaces.submit(it.parent.id, call.extractUserId(), call.receive<SpaceDraftToken>().token)) }
        post<V1.Spaces.Id.Review.Decision> {
            call.respond(
                spaces.decide(it.parent.parent.id, it.releaseId, call.extractUserId(), call.receive<SpaceReviewDecision>().approved),
            )
        }
        post<V1.Spaces.Id.Publish> { call.respond(spaces.publish(it.parent.id, it.releaseId, call.extractUserId())) }
        get<V1.Articles.Tags> { call.respond(spaces.tags(it.id, call.extractUserId())) }
        post<V1.Articles.Tags> {
            spaces.tags(it.id, call.extractUserId(), call.receive<ArticleTags>())
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
