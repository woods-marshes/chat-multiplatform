package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.model.ConversationType
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import react.FC
import react.Props
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import web.cssom.ClassName
import kotlin.time.Instant

internal fun formatAdminTime(instant: Instant): String =
    try {
        val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
        "${dt.year}-${dt.month.number.toString().padStart(2, '0')}-${dt.day.toString().padStart(2, '0')} " +
            "${dt.hour.toString().padStart(2, '0')}:${dt.minute.toString().padStart(2, '0')}"
    } catch (e: Exception) {
        "—"
    }

internal fun userRoleLabel(role: UserRole): String =
    when (role) {
        UserRole.ADMIN -> articleText("Administrator")
        UserRole.MEMBER -> articleText("Member")
        UserRole.GUEST -> articleText("Guest")
        UserRole.BOT -> articleText("Bot")
    }

internal fun userRoleLabelOrRaw(value: String?): String =
    value
        ?.let { raw -> UserRole.entries.firstOrNull { it.name == raw }?.let(::userRoleLabel) ?: raw }
        ?: "—"

internal fun conversationRoleLabel(role: ConversationRole): String =
    when (role) {
        ConversationRole.OWNER -> articleText("Owner")
        ConversationRole.ADMIN -> articleText("Conversation admin")
        ConversationRole.MEMBER -> articleText("Member")
        ConversationRole.PARTICIPANT -> articleText("Participant")
        ConversationRole.UNKNOWN -> articleText("Unknown")
    }

internal fun adminConversationTitle(
    groupName: String?,
    type: ConversationType,
): String =
    groupName?.takeIf { it.isNotBlank() }
        ?: if (type == ConversationType.GROUP) {
            articleText("Untitled group chat")
        } else {
            articleText("Untitled private chat")
        }

internal external interface AdminPaginationProps : Props {
    var page: Int
    var total: Long
    var limit: Int
    var onPage: (Int) -> Unit
}

internal val AdminPagination =
    FC<AdminPaginationProps> { props ->
        val totalPages = maxOf(1, ((props.total + props.limit - 1) / props.limit).toInt())
        val summary =
            articleText("Page {page} / {pages} · {total} items")
                .replace("{page}", props.page.toString())
                .replace("{pages}", totalPages.toString())
                .replace("{total}", props.total.toString())

        div {
            className = ClassName("admin-pagination")
            button {
                className = ClassName("btn btn-sm")
                disabled = props.page <= 1
                onClick = { props.onPage(props.page - 1) }
                +articleText("Previous page")
            }
            span {
                className = ClassName("admin-pagination-info")
                +summary
            }
            button {
                className = ClassName("btn btn-sm")
                disabled = props.page >= totalPages
                onClick = { props.onPage(props.page + 1) }
                +articleText("Next page")
            }
        }
    }

internal external interface AdminStatCardProps : Props {
    var label: String
    var value: String
}

internal val AdminStatCard =
    FC<AdminStatCardProps> { props ->
        div {
            className = ClassName("admin-stat-card")
            div {
                className = ClassName("admin-stat-value")
                +props.value
            }
            div {
                className = ClassName("admin-stat-label")
                +props.label
            }
        }
    }
