package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.ArticleCard
import com.github.woodsmarshes.web.components.Sidebar
import com.github.woodsmarshes.web.i18n.trashText
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.storage.ArticleRepository
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import react.FC
import react.Props
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.p
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import kotlin.uuid.Uuid

/**
 * My articles page (/my/articles).
 * The main column lists only the signed-in user's own articles (from listMyArticles).
 * The left column reuses [Sidebar].
 */
val MyArticlesPage =
    FC<Props> {
        val session = useCurrentContext()
        val user = session.user
        var articles by useState<List<ArticleListResponse>>(emptyList())
        var loading by useState(true)
        var loadError by useState(false)
        var loadingMore by useState(false)
        var loadMoreError by useState(false)
        var lastId by useState<Uuid?>(null)
        var hasMore by useState(false)
        var reloadToken by useState(0)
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
                        val result = ArticleRepository.listMy(beforeId = cursor, limit = 20)
                        ensureActive()
                        if (seq == requestSeq.current) {
                            articles = articles + result
                            lastId = result.lastOrNull()?.id
                            hasMore = result.size >= 20
                            loadingMore = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        if (seq == requestSeq.current) {
                            console.log("Failed to load more of my articles: ${error.message}")
                            loadMoreError = true
                            loadingMore = false
                        }
                    }
                }
        }

        useEffect(user?.id, session.generation, session.isLoggedIn, reloadToken) {
            scope.current = this
            requestSeq.current = (requestSeq.current ?: 0) + 1
            val seq = requestSeq.current ?: 0
            loadMoreJob.current?.cancel()
            loadMoreJob.current = null
            loadingMore = false
            loadMoreError = false
            loadError = false
            articles = emptyList()
            lastId = null
            hasMore = false
            try {
                if (user == null || !session.isLoggedIn) {
                    loading = false
                } else {
                    loading = true
                    try {
                        val result = ArticleRepository.listMy(beforeId = null, limit = 20)
                        ensureActive()
                        if (seq == requestSeq.current) {
                            articles = result
                            // beforeId is a keyset cursor on the article id, so the cursor must come from
                            // the raw page. Re-sorting by updatedAt would move it into an unrelated id range
                            // and make the next page duplicate and skip rows.
                            lastId = result.lastOrNull()?.id
                            hasMore = result.size >= 20
                            loading = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        if (seq == requestSeq.current) {
                            console.log("Failed to load my articles: ${error.message}")
                            loadError = true
                            loading = false
                        }
                    }
                }
                awaitCancellation()
            } finally {
                if (scope.current === this) scope.current = null
            }
        }

        div {
            className = ClassName("layout-with-sidebar")

            Sidebar.invoke {
                authorId = null
                showArticles = false
            }

            div {
                className = ClassName("layout-main")

                div {
                    className = ClassName("toolbar")
                    h2 { +articleText("My articles") }
                    div { className = ClassName("toolbar-spacer") }
                    button {
                        className = ClassName("btn")
                        onClick = { Router.navigate("/my/articles/trash") }
                        +trashText("Trash")
                    }
                    button {
                        className = ClassName("btn btn-primary")
                        onClick = { Router.navigate("/articles/new") }
                        +articleText("New article")
                    }
                }

                if (user == null) {
                    div {
                        className = ClassName("empty-state")
                        h2 { +articleText("Please sign in") }
                        p { +articleText("Sign in to view and manage your own articles.") }
                        button {
                            className = ClassName("btn btn-primary")
                            onClick = { Router.navigate("/login") }
                            +articleText("Go to sign in")
                        }
                    }
                } else if (loading) {
                    div {
                        className = ClassName("loading-container")
                        div { className = ClassName("loading-spinner") }
                    }
                } else if (loadError) {
                    div {
                        className = ClassName("empty-state")
                        h2 { +articleText("Could not load articles.") }
                        button {
                            className = ClassName("btn btn-primary")
                            onClick = { reloadToken++ }
                            +articleText("Retry")
                        }
                    }
                } else if (articles.isEmpty()) {
                    div {
                        className = ClassName("empty-state")
                        h2 { +articleText("No articles") }
                        p { +articleText("Start writing your first article.") }
                        button {
                            className = ClassName("btn btn-primary")
                            onClick = { Router.navigate("/articles/new") }
                            +articleText("Write one")
                        }
                    }
                } else {
                    articles.forEach { article ->
                        ArticleCard.invoke {
                            authorPreview = true
                            this.article = article
                        }
                    }
                    if (loadMoreError) {
                        div {
                            className = ClassName("list-error")
                            p { +articleText("Could not load more articles.") }
                            button {
                                className = ClassName("btn btn-sm")
                                onClick = { loadMore() }
                                +articleText("Retry")
                            }
                        }
                    } else if (hasMore) {
                        button {
                            className = ClassName("btn load-more")
                            disabled = loadingMore
                            onClick = { loadMore() }
                            +if (loadingMore) articleText("Loading…") else articleText("More")
                        }
                    }
                }
            }
        }
    }
