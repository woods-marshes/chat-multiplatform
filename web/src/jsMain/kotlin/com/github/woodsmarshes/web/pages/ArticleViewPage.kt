package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.AnnotationTarget
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.ArticleContentRenderer
import com.github.woodsmarshes.web.components.Sidebar
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.storage.ArticleRepository
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import react.FC
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.span
import react.useEffect
import react.useState
import web.cssom.ClassName
import kotlin.time.Instant
import kotlin.uuid.Uuid

val ArticleViewPage =
    FC<Props> {
        val path = Router.currentPath().substringBefore('?')
        val authorPreview = path.endsWith("/preview")
        val idPart = path.removePrefix("/articles/").removeSuffix("/preview")
        val articleId = idPart.ifBlank { null }

        val session = useCurrentContext()

        var article: Article? by useState(null)
        var loading: Boolean by useState(true)
        var loadFailed: Boolean by useState(false)
        var retryToken: Int by useState(0)
        var loadedFor by useState<Pair<String, Long>?>(null)
        val requestKey = path to session.generation
        val visibleArticle = article.takeIf { loadedFor == requestKey && (!authorPreview || it?.author?.id == session.user?.id) }

        useEffect(articleId, authorPreview, session.generation, session.initialized, retryToken) {
            if (!session.initialized) return@useEffect
            loading = true
            loadFailed = false
            article = null
            val id = articleId?.let(Uuid::parseOrNull)
            try {
                val result =
                    when {
                        id == null -> null
                        !authorPreview -> ArticleRepository.getById(id)
                        session.isLoggedIn -> ArticleRepository.getMy(id)
                        else -> null
                    }
                ensureActive()
                article = result
                loadedFor = requestKey
                loading = false
            } catch (e: CancellationException) {
                throw e
            } catch (error: Exception) {
                console.log("Failed to load article: ${error.message}")
                article = null
                loadedFor = requestKey
                loadFailed = true
                loading = false
            }
        }

        // Two-column layout: author's other articles on the left, article body on the right.
        div {
            className = ClassName("layout-with-sidebar")

            Sidebar.invoke {
                authorId = visibleArticle?.author?.id
                excludeId = visibleArticle?.id
                hideWhenEmpty = true
            }

            div {
                className = ClassName("layout-main article-view")

                if (loading || loadedFor != requestKey) {
                    div {
                        className = ClassName("loading-container")
                        div { className = ClassName("loading-spinner") }
                    }
                } else if (loadFailed) {
                    div {
                        className = ClassName("error-message")
                        h1 { +articleText("Could not load the article.") }
                        p {
                            className = ClassName("auth-text")
                            +articleText("Check your connection and try again.")
                        }
                        button {
                            className = ClassName("btn")
                            onClick = {
                                loading = true
                                loadFailed = false
                                retryToken++
                            }
                            +articleText("Retry")
                        }
                    }
                } else if (visibleArticle == null) {
                    div {
                        className = ClassName("error-message")
                        h1 { +articleText("Article Not Found") }
                        p {
                            className = ClassName("auth-text")
                            +articleText("The article you're looking for doesn't exist or has been deleted.")
                        }
                        a {
                            href = "#/"
                            className = ClassName("btn")
                            onClick = { event: dynamic ->
                                event.preventDefault()
                                Router.navigate("/")
                            }
                            +articleText("Back to Articles")
                        }
                    }
                } else {
                    val a = visibleArticle

                    if (authorPreview) p { +articleText("Author preview") }
                    h1 { +a.title }

                    div {
                        className = ClassName("article-meta")
                        span {
                            className =
                                when (a.status) {
                                    ArticleStatus.DRAFT -> ClassName("badge badge-draft")
                                    ArticleStatus.PUBLISHED -> ClassName("badge badge-published")
                                }
                            +(if (a.status == ArticleStatus.DRAFT) articleText("Draft") else articleText("Published"))
                        }
                        span { +(a.author.displayName ?: a.author.username) }
                        span { +formatTimestamp(a.updatedAt) }
                        if (session.user?.id == a.author.id) {
                            a {
                                href = "#/articles/${a.id}/edit"
                                className = ClassName("article-edit-link")
                                onClick = { event ->
                                    event.preventDefault()
                                    Router.navigate("/articles/${a.id}/edit")
                                }
                                +articleText("Edit")
                            }
                        }
                    }

                    ArticleContentRenderer.invoke {
                        content = a.content
                        annotationTarget = a.publishedRevisionId?.takeUnless { authorPreview }?.let { AnnotationTarget(a.id, it) }
                    }
                }
            }
        }
    }

private fun formatTimestamp(instant: Instant): String =
    try {
        val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
        "${dt.year}-${dt.month.number.toString().padStart(2, '0')}-${dt.day.toString().padStart(2, '0')}"
    } catch (e: Exception) {
        ""
    }
