package com.github.woodsmarshes.web.pages.admin

import com.github.woodsmarshes.chat.core.contract.dto.admin.AdminUserDetailResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.AdminShell
import com.github.woodsmarshes.web.components.formatAdminTime
import com.github.woodsmarshes.web.components.userRoleLabel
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
import react.dom.html.ReactHTML.option
import react.dom.html.ReactHTML.p
import react.dom.html.ReactHTML.select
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

private fun parseAdminUserId(): Uuid? =
    Router.currentPath().substringAfterLast('/').let { raw ->
        runCatching { Uuid.parse(raw) }.getOrNull()
    }

val AdminUserDetailPage =
    FC<Props> {
        AdminShell {
            val userId = parseAdminUserId()
            // A boxed Uuid is a fresh object each render; key the effect by its string value.
            val userIdKey = userId?.toString()
            var detail by useState<AdminUserDetailResponse?>(null)
            var sessions by useState<AuthSessionListResponse?>(null)
            var sessionsError by useState<String?>(null)
            var loading by useState(true)
            var error by useState<String?>(null)
            var busy by useState(false)
            var actionError by useState<String?>(null)
            var notice by useState<String?>(null)
            var tempPassword by useState<String?>(null)
            var roleSel by useState("")

            val load: suspend (clearActionState: Boolean) -> Unit = { clearActionState ->
                if (userId == null) {
                    loading = false
                    error = articleText("Invalid user ID")
                } else {
                    loading = true
                    error = null
                    if (clearActionState) {
                        tempPassword = null
                        notice = null
                        actionError = null
                        roleSel = ""
                        sessionsError = null
                    }
                    try {
                        detail = AdminRepository.getUser(userId)
                        sessionsError = null
                        sessions =
                            try {
                                AdminRepository.listUserSessions(userId)
                            } catch (e: Exception) {
                                sessionsError = describeAdminError(e)
                                null
                            }
                    } catch (e: Exception) {
                        error = describeAdminError(e)
                        detail = null
                        sessions = null
                        sessionsError = null
                    } finally {
                        loading = false
                    }
                }
            }

            useEffect(userIdKey) { load(true) }

            fun runAction(
                confirmText: String,
                block: suspend () -> String?,
            ) {
                if (busy || userId == null) return
                if (!window.confirm(confirmText)) return
                busy = true
                actionError = null
                notice = null
                tempPassword = null
                koinInject<CoroutineScope>().promise {
                    try {
                        notice = block()
                        load(false)
                    } catch (e: Exception) {
                        actionError = describeAdminError(e)
                    } finally {
                        busy = false
                    }
                }
            }

            div {
                className = ClassName("toolbar")
                h2 { +articleText("User details") }
                div { className = ClassName("toolbar-spacer") }
                a {
                    href = "#/admin/users"
                    className = ClassName("btn btn-sm")
                    onClick = { event ->
                        event.preventDefault()
                        Router.navigate("/admin/users")
                    }
                    +articleText("Back to list")
                }
            }

            if (actionError != null || notice != null) {
                div {
                    className = ClassName(if (actionError != null) "admin-alert admin-alert-error" else "admin-alert admin-alert-success")
                    p { +(actionError ?: notice ?: "") }
                }
            }

            if (tempPassword != null) {
                div {
                    className = ClassName("admin-temp-password")
                    div {
                        className = ClassName("admin-temp-password-label")
                        +articleText("One-time temporary password (shown only once)")
                    }
                    div {
                        className = ClassName("admin-temp-password-value")
                        +(tempPassword ?: "")
                    }
                    p {
                        className = ClassName("admin-hint")
                        +articleText(
                            "Copy this password and give it to the user now; it cannot be viewed again after refreshing or leaving the page.",
                        )
                    }
                }
            }

            when {
                userId == null -> {
                    div {
                        className = ClassName("error-message")
                        p { +articleText("Invalid user ID") }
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
                    val u = d.user
                    val immutable = u.role == UserRole.ADMIN

                    div {
                        className = ClassName("admin-detail-grid")
                        div {
                            className = ClassName("admin-card")
                            h3 { +articleText("Profile") }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Username")
                                }
                                span { +u.username }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Display name")
                                }
                                span {
                                    +(
                                        u.displayName
                                            ?: "—"
                                    )
                                }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Email")
                                }
                                span {
                                    +(
                                        u.email
                                            ?: "—"
                                    )
                                }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Role")
                                }
                                span { +userRoleLabel(u.role) }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Status")
                                }
                                span {
                                    +(
                                        if (u.bannedAt !=
                                            null
                                        ) {
                                            articleText("Banned")
                                        } else {
                                            articleText("Normal")
                                        }
                                    )
                                }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Registered")
                                }
                                span { +formatAdminTime(u.createdAt) }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Last active")
                                }
                                span {
                                    +(
                                        d.lastActiveAt?.let(::formatAdminTime)
                                            ?: "—"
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
                                    +articleText("Active sign-in sessions")
                                }
                                span { +d.activeSessionCount.toString() }
                            }
                            div {
                                className = ClassName("admin-field")
                                span {
                                    className = ClassName("admin-field-label")
                                    +articleText("Conversations")
                                }
                                span { +d.conversationCount.toString() }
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

                    if (!immutable) {
                        div {
                            className = ClassName("admin-card")
                            h3 { +articleText("Actions") }
                            div { className = ClassName("admin-actions") }
                            div {
                                className = ClassName("admin-action-row")
                                button {
                                    className = ClassName("btn btn-sm" + if (u.bannedAt != null) "" else " btn-danger")
                                    disabled = busy
                                    onClick = {
                                        val ban = u.bannedAt == null
                                        runAction(
                                            if (ban) {
                                                articleText(
                                                    "Ban this user? Their sign-in sessions will be revoked immediately and they will not be able to sign in again.",
                                                )
                                            } else {
                                                articleText("Unban this user?")
                                            },
                                        ) {
                                            AdminRepository.setBanned(userId, ban)
                                            if (ban) articleText("User banned") else articleText("User unbanned")
                                        }
                                    }
                                    +if (u.bannedAt != null) articleText("Unban user") else articleText("Ban user")
                                }
                                button {
                                    className = ClassName("btn btn-sm btn-danger")
                                    disabled = busy
                                    onClick = {
                                        runAction(
                                            articleText(
                                                "Reset this user's password? All their sign-in sessions will be revoked and a one-time temporary password will be generated.",
                                            ),
                                        ) {
                                            tempPassword = AdminRepository.resetPassword(userId).temporaryPassword
                                            articleText("Password reset")
                                        }
                                    }
                                    +articleText("Reset password")
                                }
                                button {
                                    className = ClassName("btn btn-sm btn-danger")
                                    disabled = busy
                                    onClick = {
                                        runAction(
                                            articleText(
                                                "Revoke all sign-in sessions for this user? They will need to sign in again.",
                                            ),
                                        ) {
                                            AdminRepository.revokeAllUserSessions(userId)
                                            articleText("All sign-in sessions revoked")
                                        }
                                    }
                                    +articleText("Revoke all sessions")
                                }
                            }
                            div {
                                className = ClassName("admin-action-row")
                                select {
                                    className = ClassName("admin-filter-select")
                                    value = roleSel
                                    onChange = { event -> roleSel = event.target.value.unsafeCast<String>() }
                                    option {
                                        value = ""
                                        +articleText("Choose a new role")
                                    }
                                    UserRole.entries.filter { it != UserRole.ADMIN && it != u.role }.forEach { role ->
                                        option {
                                            value = role.name
                                            +userRoleLabel(role)
                                        }
                                    }
                                }
                                button {
                                    className = ClassName("btn btn-sm")
                                    disabled = busy || roleSel.isBlank()
                                    onClick = {
                                        val newRole = runCatching { UserRole.valueOf(roleSel) }.getOrNull()
                                        if (newRole != null) {
                                            runAction(
                                                articleText("Change this user's role to {role}?")
                                                    .replace("{role}", userRoleLabel(newRole)),
                                            ) {
                                                AdminRepository.changeRole(userId, newRole)
                                                roleSel = ""
                                                articleText("Role updated")
                                            }
                                        }
                                    }
                                    +articleText("Change role")
                                }
                            }
                            p {
                                className = ClassName("admin-hint")
                                +articleText(
                                    "The administrator role cannot be granted here, and administrator accounts cannot be changed here.",
                                )
                            }
                        }
                    } else {
                        div {
                            className = ClassName("admin-card")
                            h3 { +articleText("Administrator account") }
                            p {
                                +articleText(
                                    "Administrator accounts are protected and cannot be banned, changed, reset or signed out here.",
                                )
                            }
                        }
                    }

                    div {
                        className = ClassName("admin-card")
                        h3 { +articleText("Sign-in sessions") }
                        p {
                            className = ClassName("admin-hint")
                            +articleText("Only active sign-in sessions are shown.")
                        }
                        val items = sessions?.items.orEmpty()
                        if (sessionsError != null) {
                            p {
                                className = ClassName("admin-alert admin-alert-error")
                                +(sessionsError ?: "")
                            }
                        } else if (items.isEmpty()) {
                            p {
                                className = ClassName("admin-cell-secondary")
                                +articleText("No active sign-in sessions")
                            }
                        } else {
                            div {
                                className = ClassName("admin-table-wrap")
                                table {
                                    className = ClassName("admin-table")
                                    thead {
                                        tr {
                                            th { +articleText("Device") }
                                            th { +"IP" }
                                            th { +articleText("Created") }
                                            th { +articleText("Last active") }
                                            th { +articleText("Expires") }
                                        }
                                    }
                                    tbody {
                                        items.forEach { s ->
                                            tr {
                                                key = Key(s.id.toString())
                                                td { +(s.deviceName ?: s.userAgent ?: articleText("Unknown device")) }
                                                td { +(s.ipAddress ?: "—") }
                                                td { +formatAdminTime(s.createdAt) }
                                                td { +(s.lastUsedAt?.let(::formatAdminTime) ?: "—") }
                                                td { +formatAdminTime(s.expiresAt) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
