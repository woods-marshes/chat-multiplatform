package com.github.woodsmarshes.chat.routes

import com.github.woodsmarshes.chat.core.contract.api.V1
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleAuthorDto
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.contract.dto.article.CreateArticleBranchRequest
import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.exceptions.getOrThrow
import com.github.woodsmarshes.chat.service.ArticleService
import com.github.woodsmarshes.chat.service.ArticleTrashService
import com.github.woodsmarshes.chat.utils.MAX_PAGE_SIZE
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

fun Route.articleRoutes() {
    val articleService by inject<ArticleService>()
    val articleTrashService by inject<ArticleTrashService>()

    // Public: list and view articles
    get<V1.Articles> { params ->
        val articles =
            articleService
                .listArticles(
                    beforeId = params.beforeId,
                    limit = params.limit.coerceIn(1, MAX_PAGE_SIZE),
                    authorId = params.authorId,
                ).getOrThrow()
        call.respond(articles.map { it.toListResponse() })
    }

    get<V1.Articles.Id> { params ->
        val article = articleService.getArticle(params.id).getOrThrow()
        call.respond(article)
    }

    // Protected: create, update, delete
    authenticate {
        get<V1.Articles.My> { params ->
            val userId = call.extractUserId()
            val articles =
                articleService
                    .listMyArticles(
                        userId = userId,
                        beforeId = params.parent.beforeId,
                        limit = params.parent.limit.coerceIn(1, MAX_PAGE_SIZE),
                    ).getOrThrow()
            call.respond(articles.map { it.toListResponse() })
        }

        get<V1.Articles.My.Id> { params ->
            val userId = call.extractUserId()
            val article = articleService.getMyArticle(params.id, userId).getOrThrow()
            call.respond(article)
        }
        post<V1.Articles.CreateBlank> {
            call.respond(articleService.createBlank(call.extractUserId()))
        }

        get<V1.Articles.Trash> { params ->
            call.respond(
                articleTrashService
                    .listTrash(
                        userId = call.extractUserId(),
                        beforeDeletedAt = params.beforeDeletedAt,
                        beforeId = params.beforeId,
                        limit = params.limit.coerceIn(1, MAX_PAGE_SIZE),
                    ).getOrThrow(),
            )
        }

        delete<V1.Articles.Trash> {
            call.respond(articleTrashService.emptyTrash(call.extractUserId()).getOrThrow())
        }

        delete<V1.Articles.Trash.Id> { params ->
            articleTrashService.permanentlyDelete(call.extractUserId(), params.id).getOrThrow()
            call.respond(HttpStatusCode.NoContent)
        }

        post<V1.Articles.Trash.Id.Restore> { params ->
            call.respond(articleTrashService.restore(call.extractUserId(), params.parent.id).getOrThrow())
        }

        get<V1.Articles.Branches> { params ->
            call.respond(articleService.listBranches(params.id, call.extractUserId()).getOrThrow())
        }
        post<V1.Articles.Branches> { params ->
            val request = call.receive<CreateArticleBranchRequest>()
            call.respond(articleService.createBranch(params.id, call.extractUserId(), request).getOrThrow())
        }
        get<V1.Articles.Revision> { params ->
            call.respond(articleService.getRevision(params.id, call.extractUserId(), params.revisionId).getOrThrow())
        }

        post<V1.Articles.Publish> { params ->
            val receipt =
                articleService
                    .publishRevision(
                        call.extractUserId(),
                        params.id,
                        call.receive<PublishArticleRevisionRequest>(),
                    ).getOrThrow()
            call.respond(receipt)
        }

        delete<V1.Articles.Id> { params ->
            val userId = call.extractUserId()
            articleTrashService.moveToTrash(userId = userId, id = params.id).getOrThrow()
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

/**
 * List endpoints speak [ArticleListResponse], not the domain model.
 *
 * The two are not wire-compatible: the domain model numbers `deletedAt` as 11
 * while the DTO reads 11 as `slug`, so encoding an [Article] directly made the
 * client decode the deletion timestamp as the slug. Mapping here also keeps
 * the document body out of list responses, which is what the DTO documents.
 */
private fun Article.toListResponse(): ArticleListResponse =
    ArticleListResponse(
        id = id,
        title = title,
        content = null,
        author =
            ArticleAuthorDto(
                id = author.id,
                username = author.username,
                displayName = author.displayName,
                avatarUrl = author.avatarUrl,
                createdAt = author.createdAt,
                updatedAt = author.updatedAt,
                deletedAt = author.deletedAt,
            ),
        status = status,
        excerpt = excerpt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        publishedAt = publishedAt,
        coverImage = coverImage,
        slug = slug,
    )
