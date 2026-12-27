package com.github.woodsmarshes.web.pages.admin

import com.github.woodsmarshes.chat.core.contract.dto.admin.AdminConversationDetailResponse
import com.github.woodsmarshes.chat.core.contract.dto.admin.AdminMessageListResponse
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.JoinGroupContent
import com.github.woodsmarshes.chat.core.model.MediaContent
import com.github.woodsmarshes.chat.core.model.Message
import com.github.woodsmarshes.chat.core.model.MessageCategory
import com.github.woodsmarshes.chat.core.model.MessageContent
import com.github.woodsmarshes.chat.core.model.System
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.AdminShell
import com.github.woodsmarshes.web.components.adminConversationTitle
import com.github.woodsmarshes.web.components.conversationRoleLabel
import com.github.woodsmarshes.web.components.formatAdminTime
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.storage.AdminRepository
import com.github.woodsmarshes.web.storage.describeAdminError
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.promise
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.h3
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.span
import react.dom.html.ReactHTML.table
import react.dom.html.ReactHTML.tbody
import react.dom.html.ReactHTML.td
import react.dom.html.ReactHTML.th
import react.dom.html.ReactHTML.thead
import react.dom.html.ReactHTML.tr
import react.useEffect
import react.useState
import web.cssom.ClassName
import kotlin.uuid.Uuid

private fun parseAdminConversationId(): Uuid? =
    Router.currentPath().substringAfterLast('/').let { raw -> runCatching { Uuid.parse(raw) }.getOrNull() }

private fun messagePreview(message: Message): String =
    when (val c = message.content) {
        is TextContent -> c.text.ifBlank { articleText("[Empty text]") }
        is MediaContent -> "[${c.fileName}]"
        is JoinGroupContent -> articleText("{userName} joined the group").replace("{userName}", c.userName)
        is System -> articleText("[System message]")
    }

private fun senderLabel(message: Message): String = message.sender?.let { it.displayName ?: it.username } ?: articleText("System")

val AdminConversationDetailPage =
    FC<Props> {
        AdminShell {
            val conversationId = parseAdminConversationId()
            // A boxed Uuid is a fresh object each render; key the effect by its string value.
            val conversationIdKey = conversationId?.toString()
            var detail by useState<AdminConversationDetailResponse?>(null)
            var messages by useState<List<Message>>(emptyList())
            var hasMore by useState(false)
            var loading by useState(true)
            var loadingMore by useState(false)
            var error by useState<String?>(null)
            var actionError by useState<String?>(null)
            var notice by useState<String?>(null)
            var busy by useState(false)

            val loadDetail: suspend (clearActionState: Boolean) -> Unit = { clearActionState ->
                if (conversationId == null) {
                    loading = false
                    error = articleText("Invalid conversation ID")
                } else {
                    loading = true
                    error = null
                    if (clearActionState) {
                        detail = null
                        messages = emptyList()
                        hasMore = false
                        actionError = null
                        notice = null
                    }
                    try {
                        detail = AdminRepository.getConversation(conversationId)
                        val page = AdminRepository.listConversationMessages(conversationId, beforeId = null, limit = 50)
                        messages = page.items
                        hasMore = page.hasMore
                    } catch (e: Exception) {
                        error = describeAdminError(e)
                        detail = null
                    } finally {
                        loading = false
                    }
                }
            }

            useEffect(conversationIdKey) { loadDetail(true) }

            fun runAction(
                confirmText: String,
                block: suspend () -> String?,
            ) {
                if (busy || conversationId == null) return
                if (!window.confirm(confirmText)) return
                busy = true
                actionError = null
                notice = null
                koinInject<CoroutineScope>().promise {
                    try {
                        notice = block()
                        loadDetail(false)
                    } catch (e: Exception) {
                        actionError = describeAdminError(e)
                    } finally {
                        busy = false
                    }
                }
            }

            fun loadOlder() {
                val cid = conversationId ?: return
                val before = messages.lastOrNull()?.id ?: return
                if (loadingMore) return
                loadingMore = true
                koinInject<CoroutineScope>().promise {
                    try {
                        val page = AdminRepository.listConversationMessages(cid, beforeId = before, limit = 50)
                        messages = messages + page.items
                        hasMore = page.hasMore
                    } catch (e: Exception) {
                        actionError = describeAdminError(e)
                    } finally {
                        loadingMore = false
                    }
                }
            }

            div {
                className = ClassName("toolbar")
                h2 { +articleText("Conversation details") }
                div { className = ClassName("toolbar-spacer") }
                a {
                    href = "#/admin/conversations"
                    className = ClassName("btn btn-sm")
                    onClick = { event ->
                        event.preventDefault()
                        Router.navigate("/admin/conversations")
                    }
                    +articleText("Back to list")
                }
            }

            when {
                conversationId == null -> {
                    div {
                        className = ClassName("error-message")
                        p { +articleText("Invalid conversation ID") }
                    }
                }

                loading -> {
                    div {
                        className = ClassName("loading-container")
                        div { className = ClassName("loading-spinner") }
                    }
                }

                error != null -> {
                    div {
                        className = ClassName("error-message")
                        p { +(error ?: "") }
                    }
                }

                detail != null -> {
                    val d = detail!!
                    val c = d.conversation
                    val title = adminConversationTitle(d.groupName, c.type)

                    div {
                        className = ClassName("admin-detail-grid")
                        div {
                            className = ClassName("admin-card")
                            h3 { +title }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Type")
                                }
                                span {
                                    +(
                                        if (c.type ==
                                            ConversationType.GROUP
                                        ) {
                                            articleText("Group chat")
                                        } else {
                                            articleText("Private chat")
                                        }
                                    )
                                }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Conversation ID")
                                }
                                span { +c.id.toString() }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Created")
                                }
                                span { +formatAdminTime(c.createdAt) }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Last updated")
                                }
                                span { +formatAdminTime(c.updatedAt) }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Status")
                                }
                                span {
                                    +(
                                        if (c.deletedAt !=
                                            null
                                        ) {
                                            articleText("Deleted")
                                        } else if (c.archivedAt != null) {
                                            articleText("Archived")
                                        } else {
                                            articleText("Normal")
                                        }
                                    )
                                }
                            }
                        }
                        div {
                            className = ClassName("admin-card")
                            h3 { +articleText("Statistics") }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Participants")
                                }
                                span { +d.participantCount.toString() }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Message count")
                                }
                                span { +d.messageCount.toString() }
                            }
                        }
                    }

                    if (actionError != null || notice != null) {
                        div {
                            className =
                                ClassName(if (actionError != null) "admin-alert admin-alert-error" else "admin-alert admin-alert-success")
                            p { +(actionError ?: notice ?: "") }
                        }
                    }

                    if (c.deletedAt == null && c.archivedAt == null) {
                        div {
                            className = ClassName("admin-card")
                            h3 { +articleText("Danger zone") }
                            button {
                                className = ClassName("btn btn-sm btn-danger")
                                disabled = busy
                                onClick = {
                                    runAction(
                                        articleText(
                                            "Archive this conversation? Members can still view history but cannot send new messages.",
                                        ),
                                    ) {
                                        AdminRepository.deleteConversation(conversationId)
                                        articleText("Conversation archived")
                                    }
                                }
                                +articleText("Archive conversation")
                            }
                        }
                    }

                    div {
                        className = ClassName("admin-card")
                        h3 { +articleText("Participants") }
                        if (d.participants.isEmpty()) {
                            p {
                                className = ClassName("admin-cell-secondary")
                                +articleText("No participants")
                            }
                        } else {
                            div {
                                className = ClassName("admin-table-wrap")
                                table {
                                    className = ClassName("admin-table")
                                    thead {
                                        tr {
                                            th { +articleText("User") }
                                            th { +articleText("Conversation role") }
                                            th { +articleText("Joined") }
                                        }
                                    }
                                    tbody {
                                        d.participants.forEach { p ->
                                            tr {
                                                key = Key(p.user.id.toString())
                                                td {
                                                    div {
                                                        className = ClassName("admin-cell-primary")
                                                        +(p.user.displayName ?: p.user.username)
                                                    }
                                                    div {
                                                        className = ClassName("admin-cell-secondary")
                                                        +"@${p.user.username}"
                                                    }
                                                }
                                                td { +conversationRoleLabel(p.role) }
                                                td { +formatAdminTime(p.joinedAt) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    div {
                        className = ClassName("admin-card")
                        h3 { +articleText("Messages (newest first)") }
                        if (hasMore) {
                            button {
                                className = ClassName("btn btn-sm")
                                disabled = loadingMore
                                onClick = { loadOlder() }
                                +if (loadingMore) articleText("Loading…") else articleText("Load older")
                            }
                        }
                        if (messages.isEmpty()) {
                            p {
                                className = ClassName("admin-cell-secondary")
                                +articleText("No messages")
                            }
                        } else {
                            messages.forEach { m ->
                                div {
                                    key = Key(m.id.toString())
                                    className = ClassName("admin-message" + if (m.revokedAt != null) " admin-message-revoked" else "")
                                    div {
                                        className = ClassName("admin-message-head")
                                        span {
                                            className = ClassName("admin-message-sender")
                                            +senderLabel(m)
                                        }
                                        span {
                                            className = ClassName("admin-message-time")
                                            +formatAdminTime(m.createdAt)
                                        }
                                        if (m.revokedAt != null) {
                                            span {
                                                className = ClassName("admin-badge admin-badge-banned")
                                                +articleText("Revoked")
                                            }
                                        }
                                        if (m.category == MessageCategory.NORMAL && m.revokedAt == null) {
                                            button {
                                                className = ClassName("btn btn-sm btn-danger")
                                                disabled = busy
                                                onClick = {
                                                    runAction(
                                                        articleText(
                                                            "Revoke this message? Its content will be permanently cleared and synced to clients.",
                                                        ),
                                                    ) {
                                                        AdminRepository.revokeMessage(m.id)
                                                        articleText("Message revoked")
                                                    }
                                                }
                                                +articleText("Revoke message")
                                            }
                                        }
                                    }
                                    div {
                                        className = ClassName("admin-message-body")
                                        +(if (m.revokedAt != null) articleText("[Revoked]") else messagePreview(m))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
