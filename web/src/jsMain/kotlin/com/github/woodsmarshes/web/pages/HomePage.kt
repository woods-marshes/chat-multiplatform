package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleListResponse
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.ArticleCard
import com.github.woodsmarshes.web.components.Sidebar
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
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.p
import react.useEffect
import react.useRef
import react.useState
import web.cssom.ClassName
import kotlin.uuid.Uuid

val HomePage =
    FC<Props> {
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
                        val result = ArticleRepository.listAll(beforeId = cursor, limit = 20)
                        ensureActive()
                        if (seq == requestSeq.current) {
                            articles = articles + result
                            // beforeId is a keyset cursor on the article id, so the cursor must come from
                            // the raw page. Re-sorting by updatedAt would move it into an unrelated id range
                            // and make the next page duplicate and skip rows.
                            lastId = result.lastOrNull()?.id
                            hasMore = result.size >= 20
                            loadingMore = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        if (seq == requestSeq.current) {
                            console.log("Failed to load more articles: ${error.message}")
                            loadMoreError = true
                            loadingMore = false
                        }
                    }
                }
        }

        useEffect(reloadToken) {
            scope.current = this
            requestSeq.current = (requestSeq.current ?: 0) + 1
            val seq = requestSeq.current ?: 0
            loadMoreJob.current?.cancel()
            loadMoreJob.current = null
            loading = true
            loadError = false
            loadingMore = false
            loadMoreError = false
            articles = emptyList()
            lastId = null
            hasMore = false
            try {
                try {
                    val result = ArticleRepository.listAll(beforeId = null, limit = 20)
                    ensureActive()
                    if (seq == requestSeq.current) {
                        articles = result
                        lastId = result.lastOrNull()?.id
                        hasMore = result.size >= 20
                        loading = false
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                    if (seq == requestSeq.current) {
                        console.log("Failed to load articles: ${error.message}")
                        loadError = true
                        loading = false
                    }
                }
                awaitCancellation()
            } finally {
                if (scope.current === this) scope.current = null
            }
        }

        // Two-column layout: sidebar on the left, main content on the right.
        div {
            className = ClassName("layout-with-sidebar")

            Sidebar.invoke {
                authorId = null
            }

            div {
                className = ClassName("layout-main")

                div {
                    className = ClassName("toolbar")
                    h2 { +articleText("Articles") }
                    a {
                        href = "#/spaces"
                        +articleText("Spaces")
                    }
                    a {
                        href = "#/feed"
                        +articleText("Article feed")
                    }
                    div { className = ClassName("toolbar-spacer") }
                    button {
                        className = ClassName("btn btn-primary")
                        onClick = { Router.navigate("/articles/new") }
                        +articleText("New article")
                    }
                }

                if (loading) {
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
                        h2 { +articleText("No articles yet") }
                        p { +articleText("Start writing your first article.") }
                        button {
                            className = ClassName("btn btn-primary")
                            onClick = { Router.navigate("/articles/new") }
                            +articleText("Create Your First Article")
                        }
                    }
                } else {
                    articles.forEach { article ->
                        ArticleCard.invoke {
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
