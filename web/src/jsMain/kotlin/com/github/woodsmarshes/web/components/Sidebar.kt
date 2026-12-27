package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.storage.ArticleRepository
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h3
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.span
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import kotlin.uuid.Uuid

external interface SidebarProps : Props {
    /** null -> shows current user's own articles; non-null -> shows this author's articles. */
    var authorId: Uuid?

    /** Do not list this article, e.g. the article already open in the main column. */
    var excludeId: Uuid?

    /** Hide the sidebar until there is something to list. */
    var hideWhenEmpty: Boolean?

    /** Render only the user card, for pages that already list the user's articles. */
    var showArticles: Boolean?
}

/**
 * Left sidebar:
 * - If [authorId] is set -> list articles by that author.
 * - Otherwise, when logged in -> list the current user's own articles.
 * - Not logged in and no authorId -> show login prompt.
 */
val Sidebar =
    FC<SidebarProps> { props ->
        val session = useCurrentContext()
        val user = session.user
        val loggedIn = session.isLoggedIn
        val authorId = props.authorId
        val excludeId = props.excludeId
        val hideWhenEmpty = props.hideWhenEmpty == true
        val showList = props.showArticles != false

        var articles by useState<List<ArticleListResponse>>(emptyList())
        var loading by useState(true)
        var loadError by useState(false)
        var loadingMore by useState(false)
        var loadMoreError by useState(false)
        var lastId by useState<Uuid?>(null)
        var hasMore by useState(false)
        var retryToken by useState(0)
        val scope = useRef<CoroutineScope>()
        val requestSeq = useRef(0)
        val loadMoreJob = useRef<Job>()

        fun loadMore() {
            if (loading || loadingMore || !hasMore) return
            val cursor = lastId ?: return
            val activeScope = scope.current ?: return
            val seq = requestSeq.current ?: 0
            loadingMore = true
            loadMoreError = false
            loadMoreJob.current?.cancel()
            loadMoreJob.current =
                activeScope.launch {
                    try {
                        val result =
                            if (authorId != null) {
                                ArticleRepository.listByAuthor(
                                    authorId = authorId,
                                    beforeId = cursor,
                                    limit = 10,
                                )
                            } else {
                                ArticleRepository.listMy(
                                    beforeId = cursor,
                                    limit = 10,
                                )
                            }
                        ensureActive()
                        if (seq == requestSeq.current) {
                            articles = articles + result.filter { it.id != excludeId }
                            lastId = result.lastOrNull()?.id
                            hasMore = result.size >= 10
                            loadingMore = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        if (seq == requestSeq.current) {
                            console.log("Failed to load more sidebar articles: ${error.message}")
                            loadMoreError = true
                            loadingMore = false
                        }
                    }
                }
        }

        // Keyed on the inputs, not run-once: on an article page the author id only arrives after
        // the article request resolves, and a run-once effect would leave the "other articles of
        // this author" list showing the signed-in user's own articles.
        useEffect(authorId, excludeId, hideWhenEmpty, showList, loggedIn, session.generation, retryToken) {
            scope.current = this
            requestSeq.current = (requestSeq.current ?: 0) + 1
            val seq = requestSeq.current ?: 0
            loadMoreJob.current?.cancel()
            loadMoreJob.current = null
            articles = emptyList()
            lastId = null
            hasMore = false
            loadingMore = false
            loadMoreError = false
            loadError = false
            try {
                when {
                    !showList || (authorId == null && !loggedIn) -> {
                        loading = false
                    }

                    hideWhenEmpty && authorId == null -> {
                        loading = false
                    }

                    else -> {
                        loading = true
                        try {
                            val result =
                                if (authorId != null) {
                                    ArticleRepository.listByAuthor(
                                        authorId = authorId,
                                        beforeId = null,
                                        limit = 10,
                                    )
                                } else {
                                    ArticleRepository.listMy(
                                        beforeId = null,
                                        limit = 10,
                                    )
                                }
                            ensureActive()
                            if (seq == requestSeq.current) {
                                articles = result.filter { it.id != excludeId }
                                lastId = result.lastOrNull()?.id
                                hasMore = result.size >= 10
                                loading = false
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (error: Exception) {
                            if (seq == requestSeq.current) {
                                console.log("Failed to load sidebar articles: ${error.message}")
                                loadError = true
                                loading = false
                            }
                        }
                    }
                }
                awaitCancellation()
            } finally {
                if (scope.current === this) scope.current = null
            }
        }

        val sidebarTitle =
            if (authorId != null) articleText("Other articles by this author") else articleText("My articles")
        if (hideWhenEmpty && (authorId == null || (!loading && articles.isEmpty() && !loadError))) {
            return@FC
        }

        div {
            className = ClassName("sidebar")

            if (user == null && authorId == null) {
                // Not logged in and no specific author: login card.
                div {
                    className = ClassName("sidebar-not-logged-in")
                    p { +articleText("Not signed in") }
                    p {
                        className = ClassName("sidebar-not-logged-in-hint")
                        +articleText("Sign in to view your articles, profile and settings.")
                    }
                    button {
                        className = ClassName("btn btn-primary btn-sm")
                        onClick = { Router.navigate("/login") }
                        +articleText("Go to sign in")
                    }
                }
            } else {
                // User card (only when logged in and no specific author is shown).
                if (authorId == null && user != null) {
                    div {
                        className = ClassName("sidebar-user-card")
                        Avatar.invoke {
                            this.user = user
                            this.sizeClass = "avatar-lg"
                        }
                        div {
                            className = ClassName("sidebar-user-info")
                            div {
                                className = ClassName("sidebar-user-name")
                                +(user.displayName ?: user.username)
                            }
                            div {
                                className = ClassName("sidebar-user-username")
                                +("@${user.username}")
                            }
                            if (!user.bio.isNullOrBlank()) {
                                div {
                                    className = ClassName("sidebar-user-bio")
                                    +user.bio!!
                                }
                            }
                        }
                    }
                }

                if (showList) {
                    // Article list.
                    div {
                        className = ClassName("sidebar-my-articles")
                        h3 { +sidebarTitle }
                        if (loading && articles.isEmpty()) {
                            div {
                                className = ClassName("sidebar-loading")
                                +articleText("Loading…")
                            }
                        } else if (loadError && articles.isEmpty()) {
                            div {
                                className = ClassName("sidebar-error")
                                p { +articleText("Could not load articles.") }
                                button {
                                    className = ClassName("btn btn-sm")
                                    onClick = { retryToken++ }
                                    +articleText("Retry")
                                }
                            }
                        } else if (articles.isEmpty()) {
                            p {
                                className = ClassName("sidebar-empty")
                                +(if (authorId != null) articleText("No other articles") else articleText("No articles"))
                            }
                        } else {
                            articles.forEach { article ->
                                val path =
                                    "/articles/${article.id}" +
                                        if (authorId == null && article.status == ArticleStatus.DRAFT) "/preview" else ""
                                a {
                                    key = Key(article.id.toString())
                                    href = "#$path"
                                    className = ClassName("sidebar-article-item")
                                    onClick = { event ->
                                        event.preventDefault()
                                        Router.navigate(path)
                                    }
                                    div {
                                        className = ClassName("sidebar-article-title")
                                        +article.title
                                    }
                                    div {
                                        className = ClassName("sidebar-article-meta")
                                        span {
                                            className =
                                                when (article.status) {
                                                    ArticleStatus.DRAFT -> ClassName("badge badge-draft")
                                                    ArticleStatus.PUBLISHED -> ClassName("badge badge-published")
                                                }
                                            +articleText(if (article.status == ArticleStatus.DRAFT) "Draft" else "Published")
                                        }
                                        span { +formatSidebarTimestamp(article.updatedAt) }
                                    }
                                }
                            }

                            if (loadMoreError) {
                                div {
                                    className = ClassName("sidebar-error")
                                    p { +articleText("Could not load more articles.") }
                                    button {
                                        className = ClassName("btn btn-sm")
                                        onClick = { loadMore() }
                                        +articleText("Retry")
                                    }
                                }
                            } else if (hasMore) {
                                button {
                                    className = ClassName("sidebar-load-more")
                                    disabled = loadingMore
                                    onClick = { loadMore() }
                                    +if (loadingMore) articleText("Loading…") else articleText("More")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

private fun formatSidebarTimestamp(instant: kotlin.time.Instant): String =
    try {
        val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
        "${dt.year}-${dt.month.number.toString().padStart(2, '0')}-${dt.day.toString().padStart(2, '0')}"
    } catch (e: Exception) {
        ""
    }
