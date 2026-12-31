package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashItem
import com.github.woodsmarshes.chat.core.contract.dto.article.ArticleTrashPage
import com.github.woodsmarshes.chat.core.model.ArticleStatus
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.Sidebar
import com.github.woodsmarshes.web.i18n.trashText
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.storage.ArticleRepository
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import kotlinx.browser.document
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
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.h3
import react.dom.html.ReactHTML.img
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.section
import react.dom.html.ReactHTML.span
import react.useEffect
import react.useRef
import react.useState
import web.aria.AriaLive
import web.aria.AriaRole
import web.aria.alert
import web.aria.alertdialog
import web.aria.assertive
import web.aria.list
import web.aria.listitem
import web.aria.polite
import web.aria.status
import web.cssom.ClassName
import web.dom.ElementId
import kotlin.time.Instant
import kotlin.uuid.Uuid

private sealed interface TrashNotice {
    val message: String

    data class Success(
        override val message: String,
    ) : TrashNotice

    data class Error(
        override val message: String,
    ) : TrashNotice
}

private sealed interface TrashDialog {
    data class DeleteForever(
        val item: ArticleTrashItem,
    ) : TrashDialog

    data object EmptyTrash : TrashDialog
}

private enum class TrashErrorKind { EXPIRED, NOT_FOUND, OTHER }

private fun trashErrorKind(error: Exception): TrashErrorKind =
    when ((error as? ResponseException)?.response?.status) {
        HttpStatusCode.Gone -> TrashErrorKind.EXPIRED
        HttpStatusCode.NotFound -> TrashErrorKind.NOT_FOUND
        else -> TrashErrorKind.OTHER
    }

/** Formats a server Instant for display only; remaining days always come from the server DTO. */
private fun formatTrashTimestamp(instant: Instant): String =
    try {
        val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
        "${dt.year}-${dt.month.number.toString().padStart(2, '0')}-${dt.day.toString().padStart(2, '0')} " +
            "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
    } catch (_: Exception) {
        "—"
    }

private fun ArticleTrashItem.displayTitle(): String = title.ifBlank { trashText("Untitled article") }

/** Both cursor parts are required; a page without them is the end of the list. */
private fun trashCursor(page: ArticleTrashPage): Pair<String, Uuid>? =
    page.nextBeforeId?.let { id -> page.nextBeforeDeletedAt?.let { at -> Pair(at.toString(), id) } }

private external interface TrashConfirmProps : Props {
    var title: String
    var message: String
    var confirmLabel: String
    var busy: Boolean
    var errorText: String?
    var onConfirm: () -> Unit
    var onDismiss: () -> Unit
}

private val TrashConfirmDialog =
    FC<TrashConfirmProps> { props ->
        val dialogRef = useRef<web.html.HTMLDivElement>()
        val cancelRef = useRef<web.html.HTMLButtonElement>()

        useEffect(props.busy) {
            fun focusableElements(): List<web.html.HTMLElement> {
                val nodes =
                    dialogRef.current?.querySelectorAll(
                        "button:not(:disabled), [href], [tabindex]:not([tabindex='-1'])",
                    ) ?: return emptyList()
                return (0 until nodes.length).mapNotNull { index -> nodes.item(index) as? web.html.HTMLElement }
            }

            val keyHandler: (org.w3c.dom.events.Event) -> Unit =
                keyHandler@{ event ->
                    val keyboard = event as? org.w3c.dom.events.KeyboardEvent ?: return@keyHandler
                    when (keyboard.key) {
                        "Escape" -> {
                            keyboard.preventDefault()
                            if (!props.busy) props.onDismiss()
                        }

                        "Tab" -> {
                            val elements = focusableElements()
                            if (elements.isEmpty()) {
                                keyboard.preventDefault()
                                dialogRef.current?.focus()
                                return@keyHandler
                            }
                            val first = elements.first()
                            val last = elements.last()
                            val activeIndex = elements.indexOfFirst { it == document.activeElement }
                            if (keyboard.shiftKey) {
                                if (activeIndex <= 0) {
                                    keyboard.preventDefault()
                                    last.focus()
                                }
                            } else if (activeIndex == -1 || activeIndex == elements.lastIndex) {
                                keyboard.preventDefault()
                                first.focus()
                            }
                        }
                    }
                }
            document.addEventListener("keydown", keyHandler)
            if (props.busy) {
                dialogRef.current?.focus()
            } else {
                cancelRef.current?.focus()
            }
            try {
                awaitCancellation()
            } finally {
                document.removeEventListener("keydown", keyHandler)
            }
        }

        div {
            className = ClassName("space-modal-backdrop")
            onClick = { if (!props.busy) props.onDismiss() }
            div {
                ref = dialogRef
                className = ClassName("space-modal trash-confirm")
                role = AriaRole.alertdialog
                ariaModal = true
                ariaLabelledBy = ElementId("trash-confirm-title")
                ariaDescribedBy = ElementId("trash-confirm-message")
                ariaBusy = props.busy
                tabIndex = -1
                onClick = { event -> event.stopPropagation() }
                h2 {
                    id = ElementId("trash-confirm-title")
                    +props.title
                }
                p {
                    id = ElementId("trash-confirm-message")
                    className = ClassName("space-modal-message")
                    +props.message
                }
                if (!props.errorText.isNullOrBlank()) {
                    p {
                        className = ClassName("space-form-error")
                        role = AriaRole.alert
                        +props.errorText.orEmpty()
                    }
                }
                div {
                    className = ClassName("space-modal-actions")
                    button {
                        ref = cancelRef
                        className = ClassName("btn")
                        disabled = props.busy
                        autoFocus = true
                        onClick = { props.onDismiss() }
                        +articleText("Cancel")
                    }
                    button {
                        className = ClassName("btn btn-danger")
                        disabled = props.busy
                        onClick = { props.onConfirm() }
                        +props.confirmLabel
                    }
                }
            }
        }
    }

/**
 * Article trash page (/my/articles/trash). Lists the signed-in user's trashed articles,
 * supports restore, permanent delete and emptying the trash, and keeps server cursors for paging.
 */
val TrashPage =
    FC<Props> {
        val session = useCurrentContext()
        val user = session.user
        var items by useState<List<ArticleTrashItem>>(emptyList())
        var loading by useState(true)
        var loadError by useState(false)
        var loadingMore by useState(false)
        var loadMoreError by useState(false)
        var nextCursor by useState<Pair<String, Uuid>?>(null)
        var reloadToken by useState(0)
        var busy by useState(false)
        var busyItemId by useState<Uuid?>(null)
        var notice by useState<TrashNotice?>(null)
        var dialog by useState<TrashDialog?>(null)
        var dialogError by useState<String?>(null)
        val scope = useRef<CoroutineScope>()
        val requestSeq = useRef(0)
        val loadMoreJob = useRef<Job>()
        val headingRef = useRef<web.html.HTMLHeadingElement>()
        val dialogTrigger = useRef<org.w3c.dom.HTMLElement>()

        fun cancelLoadMore() {
            loadMoreJob.current?.cancel()
            loadMoreJob.current = null
            loadingMore = false
            loadMoreError = false
        }

        fun loadMore() {
            if (loading || loadingMore || busy || nextCursor == null) return
            val cursor = nextCursor ?: return
            val activeScope = scope.current ?: return
            val seq = requestSeq.current ?: 0
            loadingMore = true
            loadMoreError = false
            loadMoreJob.current?.cancel()
            loadMoreJob.current =
                activeScope.launch {
                    try {
                        val page =
                            ArticleRepository.listTrash(
                                beforeDeletedAt = cursor.first,
                                beforeId = cursor.second,
                                limit = 20,
                            )
                        ensureActive()
                        if (seq == requestSeq.current) {
                            items = items + page.items
                            nextCursor = trashCursor(page)
                            loadingMore = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        if (seq == requestSeq.current) {
                            console.log("Failed to load more trash: ${error.message}")
                            loadMoreError = true
                            loadingMore = false
                        }
                    }
                }
        }

        fun openDialog(action: TrashDialog) {
            if (busy || loading) return
            dialogError = null
            dialogTrigger.current = document.activeElement as? org.w3c.dom.HTMLElement
            dialog = action
        }

        fun closeDialog() {
            if (busy) return
            val trigger = dialogTrigger.current
            dialog = null
            dialogError = null
            dialogTrigger.current = null
            if (trigger == null) headingRef.current?.focus() else trigger.focus()
        }

        fun closeDialogToHeading() {
            dialog = null
            dialogError = null
            dialogTrigger.current = null
            headingRef.current?.focus()
        }

        fun removeRow(
            item: ArticleTrashItem,
            resultNotice: TrashNotice,
        ) {
            val remaining = items.filterNot { it.id == item.id }
            items = remaining
            notice = resultNotice
            // Refill the page when the last visible row is gone and more pages remain.
            if (remaining.isEmpty() && nextCursor != null) reloadToken++
        }

        fun restore(item: ArticleTrashItem) {
            if (busy || loading) return
            val activeScope = scope.current ?: return
            val seq = requestSeq.current ?: 0
            busy = true
            busyItemId = item.id
            notice = null
            cancelLoadMore()
            activeScope.launch {
                try {
                    ArticleRepository.restore(item.id)
                    if (seq != requestSeq.current) return@launch
                    removeRow(
                        item,
                        TrashNotice.Success(
                            trashText("Restored “{title}” to My articles.")
                                .replace("{title}", item.displayTitle()),
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                    if (seq != requestSeq.current) return@launch
                    when (trashErrorKind(error)) {
                        TrashErrorKind.EXPIRED -> {
                            removeRow(
                                item,
                                TrashNotice.Error(
                                    trashText("“{title}” has expired and can no longer be restored. It has been removed from the list.")
                                        .replace("{title}", item.displayTitle()),
                                ),
                            )
                        }

                        TrashErrorKind.NOT_FOUND -> {
                            removeRow(
                                item,
                                TrashNotice.Error(
                                    trashText("“{title}” is no longer in Trash. It has been removed from the list.")
                                        .replace("{title}", item.displayTitle()),
                                ),
                            )
                        }

                        TrashErrorKind.OTHER -> {
                            notice = TrashNotice.Error(trashText("Could not restore the article. Try again."))
                        }
                    }
                } finally {
                    if (seq == requestSeq.current) {
                        busy = false
                        busyItemId = null
                    }
                }
            }
        }

        fun confirmDialog(action: TrashDialog) {
            if (busy) return
            val activeScope = scope.current ?: return
            val seq = requestSeq.current ?: 0
            busy = true
            dialogError = null
            notice = null
            cancelLoadMore()
            activeScope.launch {
                try {
                    when (action) {
                        is TrashDialog.DeleteForever -> {
                            val item = action.item
                            ArticleRepository.permanentlyDelete(item.id)
                            if (seq != requestSeq.current) return@launch
                            closeDialogToHeading()
                            removeRow(
                                item,
                                TrashNotice.Success(
                                    trashText("“{title}” permanently deleted.")
                                        .replace("{title}", item.displayTitle()),
                                ),
                            )
                        }

                        TrashDialog.EmptyTrash -> {
                            val result = ArticleRepository.emptyTrash()
                            if (seq != requestSeq.current) return@launch
                            items = emptyList()
                            nextCursor = null
                            notice =
                                TrashNotice.Success(
                                    when {
                                        result.purgedCount == 1 -> {
                                            trashText("Trash emptied. 1 article permanently deleted.")
                                        }

                                        result.purgedCount > 1 -> {
                                            trashText("Trash emptied. {count} articles permanently deleted.")
                                                .replace("{count}", result.purgedCount.toString())
                                        }

                                        else -> {
                                            trashText("Trash is already empty.")
                                        }
                                    },
                                )
                            closeDialogToHeading()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                    if (seq != requestSeq.current) return@launch
                    when (action) {
                        is TrashDialog.DeleteForever -> {
                            when (trashErrorKind(error)) {
                                TrashErrorKind.OTHER -> {
                                    dialogError =
                                        trashText("Could not permanently delete the article. Try again.")
                                }

                                TrashErrorKind.EXPIRED, TrashErrorKind.NOT_FOUND -> {
                                    closeDialogToHeading()
                                    removeRow(
                                        action.item,
                                        TrashNotice.Error(
                                            trashText("“{title}” is no longer in Trash. It has been removed from the list.")
                                                .replace("{title}", action.item.displayTitle()),
                                        ),
                                    )
                                }
                            }
                        }

                        TrashDialog.EmptyTrash -> {
                            dialogError = trashText("Could not empty Trash. Try again.")
                        }
                    }
                } finally {
                    if (seq == requestSeq.current) busy = false
                }
            }
        }

        useEffect(user?.id, session.generation, session.isLoggedIn) {
            notice = null
        }

        useEffect(user?.id, session.generation, session.isLoggedIn, reloadToken) {
            scope.current = this
            requestSeq.current = (requestSeq.current ?: 0) + 1
            val seq = requestSeq.current ?: 0
            cancelLoadMore()
            loadError = false
            dialog = null
            dialogError = null
            busy = false
            busyItemId = null
            items = emptyList()
            nextCursor = null
            try {
                if (user == null || !session.isLoggedIn) {
                    loading = false
                } else {
                    loading = true
                    try {
                        val page = ArticleRepository.listTrash(beforeDeletedAt = null, beforeId = null, limit = 20)
                        ensureActive()
                        if (seq == requestSeq.current) {
                            items = page.items
                            nextCursor = trashCursor(page)
                            loading = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Exception) {
                        if (seq == requestSeq.current) {
                            console.log("Failed to load trash: ${error.message}")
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
                className = ClassName("layout-main trash-page")
                section {
                    ariaLabelledBy = ElementId("trash-heading")
                    ariaBusy = loading

                    div {
                        className = ClassName("toolbar")
                        h2 {
                            ref = headingRef
                            id = ElementId("trash-heading")
                            tabIndex = -1
                            +trashText("Trash")
                        }
                        div { className = ClassName("toolbar-spacer") }
                        button {
                            className = ClassName("btn")
                            onClick = { Router.navigate("/my/articles") }
                            +trashText("Back to My articles")
                        }
                        button {
                            className = ClassName("btn")
                            disabled = loading || busy || user == null
                            onClick = {
                                notice = null
                                reloadToken++
                            }
                            +articleText("Refresh")
                        }
                        button {
                            className = ClassName("btn btn-danger")
                            disabled = loading || busy || user == null || items.isEmpty()
                            onClick = { openDialog(TrashDialog.EmptyTrash) }
                            +trashText("Empty trash")
                        }
                    }

                    val trashHint =
                        trashText("Articles in Trash are kept for 30 days, then permanently deleted automatically.") +
                            " " +
                            trashText(
                                "Public links stop working immediately, and collaboration proposals are unavailable until the article is restored.",
                            )
                    p {
                        className = ClassName("trash-hint")
                        +trashHint
                    }

                    notice?.let { current ->
                        val isError = current is TrashNotice.Error
                        div {
                            className = ClassName(if (isError) "trash-notice is-error" else "trash-notice is-success")
                            role = if (isError) AriaRole.alert else AriaRole.status
                            ariaLive = if (isError) AriaLive.assertive else AriaLive.polite
                            +current.message
                        }
                    }

                    when {
                        !session.initialized -> {
                            div {
                                className = ClassName("loading-container")
                                div {
                                    className = ClassName("loading-spinner")
                                    ariaHidden = true
                                }
                                span {
                                    className = ClassName("trash-loading-text")
                                    +trashText("Loading Trash…")
                                }
                            }
                        }

                        user == null -> {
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
                        }

                        loading -> {
                            div {
                                className = ClassName("loading-container")
                                div {
                                    className = ClassName("loading-spinner")
                                    ariaHidden = true
                                }
                                span {
                                    className = ClassName("trash-loading-text")
                                    +trashText("Loading Trash…")
                                }
                            }
                        }

                        loadError -> {
                            div {
                                className = ClassName("empty-state")
                                h2 { +trashText("Could not load Trash. Try again.") }
                                button {
                                    className = ClassName("btn btn-primary")
                                    onClick = { reloadToken++ }
                                    +articleText("Retry")
                                }
                            }
                        }

                        items.isEmpty() -> {
                            div {
                                className = ClassName("empty-state")
                                h2 { +trashText("Trash is empty") }
                                p {
                                    +trashText(
                                        "Articles you move to Trash appear here and are permanently deleted automatically after 30 days.",
                                    )
                                }
                                button {
                                    className = ClassName("btn btn-primary")
                                    onClick = { Router.navigate("/my/articles") }
                                    +trashText("Back to My articles")
                                }
                            }
                        }

                        else -> {
                            div {
                                className = ClassName("trash-list")
                                role = AriaRole.list
                                items.forEach { item ->
                                    val actionBusy = loading || busy
                                    val title = item.displayTitle()
                                    val expiringSoon = item.remainingDays <= 1
                                    val remainingLabel =
                                        when {
                                            item.remainingDays <= 0 -> {
                                                trashText("Expires today")
                                            }

                                            item.remainingDays == 1 -> {
                                                trashText("Less than 1 day left")
                                            }

                                            else -> {
                                                trashText("{days} days left")
                                                    .replace("{days}", item.remainingDays.toString())
                                            }
                                        }
                                    val datesLabel =
                                        trashText("Deleted {time}")
                                            .replace("{time}", formatTrashTimestamp(item.deletedAt)) +
                                            " · " +
                                            trashText("Expires {time}")
                                                .replace("{time}", formatTrashTimestamp(item.expiresAt))
                                    div {
                                        key = Key(item.id.toString())
                                        className = ClassName("trash-card")
                                        role = AriaRole.listitem
                                        val cover = item.coverImage
                                        if (!cover.isNullOrBlank()) {
                                            img {
                                                className = ClassName("trash-card-cover")
                                                src = cover
                                                alt = ""
                                                ariaHidden = true
                                            }
                                        }
                                        div {
                                            className = ClassName("trash-card-body")
                                            div {
                                                className = ClassName("trash-card-head")
                                                h3 {
                                                    className = ClassName("trash-card-title")
                                                    +title
                                                }
                                                span {
                                                    className =
                                                        when (item.status) {
                                                            ArticleStatus.DRAFT -> ClassName("badge badge-draft")
                                                            ArticleStatus.PUBLISHED -> ClassName("badge badge-published")
                                                        }
                                                    +articleText(
                                                        if (item.status == ArticleStatus.DRAFT) "Draft" else "Published",
                                                    )
                                                }
                                            }
                                            item.excerpt?.takeIf(String::isNotBlank)?.let { excerpt ->
                                                p {
                                                    className = ClassName("trash-card-excerpt")
                                                    +excerpt
                                                }
                                            }
                                            div {
                                                className = ClassName("trash-card-meta")
                                                span {
                                                    className = ClassName(if (expiringSoon) "trash-tag is-urgent" else "trash-tag")
                                                    +remainingLabel
                                                }
                                                if (expiringSoon) {
                                                    span {
                                                        className = ClassName("trash-tag is-urgent")
                                                        +trashText("Expiring soon")
                                                    }
                                                }
                                            }
                                            div {
                                                className = ClassName("trash-card-dates")
                                                +datesLabel
                                            }
                                        }
                                        div {
                                            className = ClassName("trash-card-actions")
                                            button {
                                                className = ClassName("btn btn-primary")
                                                disabled = actionBusy
                                                onClick = { restore(item) }
                                                +if (busyItemId == item.id) {
                                                    trashText("Restoring…")
                                                } else {
                                                    trashText("Restore")
                                                }
                                            }
                                            button {
                                                className = ClassName("btn btn-danger")
                                                disabled = actionBusy
                                                onClick = { openDialog(TrashDialog.DeleteForever(item)) }
                                                +trashText("Delete forever")
                                            }
                                        }
                                    }
                                }
                            }

                            if (loadMoreError) {
                                div {
                                    className = ClassName("list-error")
                                    p { +trashText("Could not load more Trash items. Try again.") }
                                    button {
                                        className = ClassName("btn btn-sm")
                                        onClick = { loadMore() }
                                        +articleText("Retry")
                                    }
                                }
                            } else if (nextCursor != null) {
                                button {
                                    className = ClassName("btn trash-load-more")
                                    disabled = loadingMore || busy
                                    onClick = { loadMore() }
                                    +if (loadingMore) articleText("Loading…") else articleText("More")
                                }
                            }
                        }
                    }
                }
            }

            dialog?.let { active ->
                val deleteItem = (active as? TrashDialog.DeleteForever)?.item
                val title = if (deleteItem != null) trashText("Delete this article permanently?") else trashText("Empty Trash?")
                val message =
                    if (deleteItem != null) {
                        trashText(
                            "“{title}” will be permanently deleted and cannot be recovered. Its version history, collaboration proposals, comments and images will also be removed.",
                        ).replace("{title}", deleteItem.displayTitle())
                    } else {
                        trashText(
                            "Permanently delete all articles in Trash? This cannot be undone; their version history, collaboration proposals, comments and images will also be removed.",
                        )
                    }
                val confirmLabel =
                    when {
                        busy && deleteItem != null -> trashText("Deleting…")
                        busy -> trashText("Emptying…")
                        deleteItem != null -> trashText("Delete forever")
                        else -> trashText("Empty trash")
                    }
                TrashConfirmDialog.invoke {
                    this.title = title
                    this.message = message
                    this.confirmLabel = confirmLabel
                    this.busy = busy
                    this.errorText = dialogError
                    this.onConfirm = { confirmDialog(active) }
                    this.onDismiss = { closeDialog() }
                }
            }
        }
    }
