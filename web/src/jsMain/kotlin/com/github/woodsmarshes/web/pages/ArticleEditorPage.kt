package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.PublishArticleRevisionRequest
import com.github.woodsmarshes.chat.core.datastore.ArticleRecoveryIndex
import com.github.woodsmarshes.chat.core.model.Article
import com.github.woodsmarshes.chat.core.model.AuthSessionSnapshot
import com.github.woodsmarshes.chat.core.network.api.rest.ArticleApi
import com.github.woodsmarshes.chat.core.network.api.rest.isRetryableArticleRead
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.i18n.trashText
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.storage.ArticleRepository
import com.github.woodsmarshes.web.wrapper.tiptap.TiptapEditorBridge
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.details
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.summary
import react.useEffect
import react.useMemo
import react.useRef
import react.useState
import web.aria.AriaLive
import web.aria.AriaRole
import web.aria.polite
import web.aria.status
import web.cssom.ClassName
import kotlin.uuid.Uuid

val ArticleEditorPage =
    FC<Props> {
        val path = Router.currentPath().substringBefore('?')
        val rawId = path.takeIf { it.endsWith("/edit") }?.removePrefix("/articles/")?.removeSuffix("/edit")
        val prefix = path.substringAfter("/articles/").substringBefore('/')
        val invitation = prefix.takeIf { it == "review" || it == "proposal" }
        val review = invitation?.let { Uuid.parseOrNull(path.substringAfterLast('/')) }
        val session = useCurrentContext()
        val api = koinInject<ArticleApi>()
        val network = koinInject<NetworkConfig>()
        val recoveryIndex = koinInject<ArticleRecoveryIndex>()
        val actor = AuthSessionSnapshot(user = session.user, serverBaseUrl = network.baseUrl)
        val (offlineRoom, setOfflineRoom) = useState<String?>(null)
        val scope = useRef<CoroutineScope>()
        val inFlight = useRef<Boolean>()
        val (article, setArticle) = useState<Article?>(null)
        val (error, setError) = useState<String?>(null)
        val (loading, setLoading) = useState(true)
        val (busy, setBusy) = useState(false)
        val (needsRefresh, setNeedsRefresh) = useState(false)
        val (movedToTrashTitle, setMovedToTrashTitle) = useState<String?>(null)
        val (pending, setPending) = useState<PublishArticleRevisionRequest?>(null)
        val (save, setSave) = useState<((String, Boolean, (String?) -> Unit) -> Unit)?>(null)
        val onSaveReady =
            useMemo(rawId, session.generation) {
                { handler: ((String, Boolean, (String?) -> Unit) -> Unit)? -> setSave { handler } }
            }

        useEffect(path, session.generation, session.isLoggedIn) {
            if (!session.isLoggedIn) return@useEffect
            scope.current = this
            setArticle(null)
            setOfflineRoom(null)
            setError(null)
            setLoading(true)
            setBusy(false)
            setPending(null)
            setNeedsRefresh(false)
            setMovedToTrashTitle(null)
            inFlight.current = false
            try {
                if (review != null) {
                    setLoading(false)
                } else if (invitation != null) {
                    setLoading(false)
                    setError(articleText("Invalid review code."))
                } else if (rawId == null) {
                    val blank = ArticleRepository.createBlank()
                    Router.replace("/articles/${blank.id}/edit")
                } else {
                    val started =
                        kotlin.time.TimeSource.Monotonic
                            .markNow()
                    val id = Uuid.parseOrNull(rawId)
                    var recovered: String? = null
                    val own =
                        try {
                            id?.let { api.getMyArticle(it) }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            if (error !is ResponseException || isRetryableArticleRead(error.response.status.value)) {
                                recovered = id?.let { recoveryIndex.room(actor, it) }?.let { "draft:$it" }
                            }
                            setOfflineRoom(recovered)
                            null
                        }
                    kotlinx.browser.window.performance
                        .asDynamic()
                        .mark("article-editor:rest-ready")
                    console.log("article-editor rest_ms=${started.elapsedNow().inWholeMilliseconds}")
                    if (own?.author?.id == session.user?.id && own != null) {
                        try {
                            recoveryIndex.remember(actor, own.id, own.draftRoomId ?: own.id)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Throwable) {
                            // Recovery storage is optional when online.
                        }
                        setArticle(own)
                    } else if (recovered == null) {
                        setError(articleText("Article not available"))
                    }
                    setLoading(false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                setLoading(false)
                setError(articleText("Could not open the editor."))
            }
            awaitCancellation()
        }

        fun submit(publish: Boolean) {
            val own = article ?: return
            val editor = save ?: return
            val page = scope.current ?: return
            if (inFlight.current == true) return
            inFlight.current = true
            setBusy(true)
            setError(null)

            suspend fun refreshPublication() {
                setPending(null)
                setNeedsRefresh(true)
                try {
                    setArticle(api.getMyArticle(own.id))
                    setNeedsRefresh(false)
                    setError(articleText("The published version changed. Review the latest version before publishing again."))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    setError(articleText("The published version changed. Retry to refresh its status."))
                }
            }

            fun finish(request: PublishArticleRevisionRequest?) {
                if (scope.current !== page) return
                page.launch {
                    try {
                        if (publish && needsRefresh) {
                            refreshPublication()
                            return@launch
                        }
                        if (publish) {
                            if (request != null) {
                                api.publish(own.id, request)
                                Router.replace("/articles/${own.id}")
                            }
                        } else {
                            // A version was saved without publishing: refresh so the
                            // version list and the article status follow the new revision.
                            setArticle(api.getMyArticle(own.id))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: ResponseException) {
                        if (error.response.status.value == 409) {
                            refreshPublication()
                        } else {
                            setError(articleText("Could not publish the saved version. Try again."))
                        }
                    } catch (_: Exception) {
                        setError(articleText("Could not publish the saved version. Try again."))
                    } finally {
                        inFlight.current = false
                        setBusy(false)
                    }
                }
            }

            if (publish && (needsRefresh || pending != null)) {
                finish(pending)
            } else {
                val requestId = Uuid.random()
                // The bridge flag means "commit a version", not "publish": a draft-only
                // checkpoint answers with revisionId null, which is what the old
                // "Save version" button silently produced.
                editor(requestId.toString(), true) { result ->
                    if (scope.current === page) {
                        val revision = result?.let(Uuid::parseOrNull)
                        if (revision == null) {
                            setError(articleText("Could not save the article. Try again."))
                            inFlight.current = false
                            setBusy(false)
                        } else {
                            val request = PublishArticleRevisionRequest(revision, requestId, own.publishedRevisionId)
                            if (publish) setPending(request)
                            finish(request)
                        }
                    }
                }
            }
        }

        if (!session.isLoggedIn) {
            div {
                className = ClassName("auth-page")
                a {
                    href = "#/login"
                    +articleText("Log in to edit articles")
                }
            }
        } else if (loading) {
            div { className = ClassName("loading-spinner") }
        } else if (movedToTrashTitle != null) {
            div {
                className = ClassName("editor-page")
                div {
                    className = ClassName("trash-result-card")
                    role = AriaRole.status
                    ariaLive = AriaLive.polite
                    h2 { +trashText("Article moved to Trash") }
                    p {
                        +(
                            "“$movedToTrashTitle” — " +
                                trashText(
                                    "It will be permanently deleted automatically after 30 days. You can restore it from Trash before then.",
                                )
                        )
                    }
                    p {
                        +trashText(
                            "Public links stop working immediately, and collaboration proposals are unavailable until the article is restored.",
                        )
                    }
                    div {
                        className = ClassName("trash-result-actions")
                        button {
                            className = ClassName("btn btn-primary")
                            onClick = { Router.replace("/my/articles/trash") }
                            +trashText("View Trash")
                        }
                        button {
                            className = ClassName("btn")
                            onClick = { Router.replace("/my/articles") }
                            +trashText("Back to My articles")
                        }
                    }
                }
            }
        } else {
            div {
                className = ClassName("editor-page")
                error?.let { message -> p { +message } }
                val token = session.jwtToken
                val imageUploadUrl = "${network.baseUrl.trimEnd('/')}/v1/files/article-image"
                if (token == null && article != null) p { +articleText("Waiting for an authenticated connection…") }
                if (review != null && token != null) {
                    TiptapEditorBridge {
                        key = Key("${session.generation}:${network.baseUrl}:$invitation:$review")
                        collabUrl = resolveCollabUrl(network)
                        roomId = if (invitation == "proposal") "draft:$review" else "review:$review"
                        this.token = token
                        this.imageUploadUrl = imageUploadUrl
                        recoveryActor = session.user?.id?.toString()
                        recoveryInstance = network.baseUrl
                    }
                }
                val own = article?.takeIf { rawId == it.id.toString() && it.author.id == session.user?.id }
                if (offlineRoom != null) p { +articleText("Local recovery. Reopen online to publish.") }
                if ((own != null || offlineRoom != null) && token != null) {
                    TiptapEditorBridge {
                        key = Key("${session.generation}:${network.baseUrl}:$rawId")
                        offlineEntry = own == null
                        if (own != null) {
                            this.onSaveReady = onSaveReady
                            onMainRoomChanged = { room ->
                                val next = room.takeIf { it.startsWith("draft:") }?.removePrefix("draft:")?.let(Uuid::parseOrNull)
                                if (next != null) {
                                    scope.current?.launch {
                                        try {
                                            recoveryIndex.remember(actor, own.id, next)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            setError(articleText("Could not update the offline recovery room."))
                                        }
                                    }
                                }
                            }
                        }
                        collabUrl = resolveCollabUrl(network)
                        roomId = own?.let { "draft:${it.draftRoomId ?: it.id}" } ?: offlineRoom
                        this.token = token
                        this.imageUploadUrl = imageUploadUrl
                        recoveryActor = session.user?.id?.toString()
                        recoveryInstance = network.baseUrl
                        val info = js("{}")
                        info.name = session.user?.displayName ?: session.user?.username ?: articleText("Anonymous")
                        info.color = getHashColor(session.user?.id.toString())
                        userInfo = info
                    }
                }
                div {
                    className = ClassName("editor-actions")
                    button {
                        className = ClassName("btn")
                        disabled = busy
                        onClick = { Router.back() }
                        +articleText("Back")
                    }
                    if (article != null) {
                        details {
                            className = ClassName("editor-overflow")
                            summary { +articleText("More actions") }
                            button {
                                className = ClassName("btn btn-danger")
                                disabled = busy
                                onClick = {
                                    val displayTitle = article.title.ifBlank { articleText("Untitled") }
                                    val confirmMessage =
                                        trashText("Move this article to Trash?") + " “$displayTitle”\n\n" +
                                            trashText(
                                                "Public links stop working immediately, and collaboration proposals are unavailable until the article is restored.",
                                            ) +
                                            " " +
                                            trashText("The article will be permanently deleted automatically after 30 days.")
                                    if (kotlinx.browser.window.confirm(confirmMessage)) {
                                        setBusy(true)
                                        setError(null)
                                        val activeScope = scope.current
                                        if (activeScope == null) {
                                            setBusy(false)
                                        } else {
                                            activeScope.launch {
                                                try {
                                                    ArticleRepository.delete(article.id)
                                                    setMovedToTrashTitle(displayTitle)
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (_: Exception) {
                                                    setError(
                                                        trashText("Could not move the article to Trash. Try again."),
                                                    )
                                                } finally {
                                                    setBusy(false)
                                                }
                                            }
                                        }
                                    }
                                }
                                +trashText("Move to Trash")
                            }
                        }
                    }
                    button {
                        className = ClassName("btn")
                        disabled = save == null || busy
                        onClick = { submit(false) }
                        +articleText("Save version")
                    }
                    button {
                        className = ClassName("btn btn-primary")
                        disabled = save == null || busy
                        onClick = { submit(true) }
                        +articleText("Publish")
                    }
                }
            }
        }
    }

private fun resolveCollabUrl(networkConfig: NetworkConfig): String {
    val host = networkConfig.host
    val isLocal = host == "localhost" || host == "127.0.0.1"
    val wsProtocol = if (networkConfig.useTls) "wss" else "ws"

    return if (isLocal) {
        "ws://127.0.0.1:1234"
    } else {
        val portStr = if (networkConfig.port == 80 || networkConfig.port == 443) "" else ":${networkConfig.port}"
        "$wsProtocol://$host$portStr/collab"
    }
}

private fun getHashColor(seed: String): String {
    val colors =
        listOf(
            "#f87171",
            "#fb923c",
            "#fbbf24",
            "#34d399",
            "#60a5fa",
            "#818cf8",
            "#a78bfa",
            "#f472b6",
        )
    val hash = seed.hashCode()
    val index = kotlin.math.abs(hash) % colors.size
    return colors[index]
}
