package com.github.woodsmarshes.web.pages.admin

import com.github.woodsmarshes.chat.core.contract.dto.admin.AdminLogListResponse
import com.github.woodsmarshes.web.components.AdminShell
import com.github.woodsmarshes.web.components.formatAdminTime
import com.github.woodsmarshes.web.components.userRoleLabelOrRaw
import com.github.woodsmarshes.web.storage.AdminRepository
import com.github.woodsmarshes.web.storage.describeAdminError
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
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

private fun logLevelClass(level: String): String =
    when (level.uppercase()) {
        "ERROR" -> "admin-badge admin-badge-banned"
        "WARN" -> "admin-badge admin-badge-guest"
        else -> "admin-badge admin-badge-normal"
    }

private fun logLevelLabel(level: String): String =
    when (level.uppercase()) {
        "ERROR" -> articleText("Error")
        "WARN" -> articleText("Warning")
        "INFO" -> articleText("Info")
        else -> level
    }

private data class AuditFields(
    val action: String,
    val adminId: String?,
    val targetId: String?,
)

private fun parseAuditMessage(message: String): AuditFields {
    val parts = message.split(' ').filter { it.isNotBlank() }
    return AuditFields(
        action = parts.firstOrNull().orEmpty(),
        adminId = parts.firstOrNull { it.startsWith("admin=") }?.substringAfter("admin="),
        targetId = parts.firstOrNull { it.startsWith("target=") }?.substringAfter("target="),
    )
}

private fun auditActionLabel(action: String): String =
    when (action) {
        "ban" -> articleText("Ban user")
        "unban" -> articleText("Unban user")
        "change-role" -> articleText("Change user role")
        "revoke-all-sessions" -> articleText("Revoke all sign-in sessions")
        "reset-password" -> articleText("Reset user password")
        "archive-conversation" -> articleText("Archive conversation")
        "revoke-message" -> articleText("Revoke message")
        "bootstrap-admin" -> articleText("Create initial administrator")
        "operator-promote" -> articleText("Promote administrator by operator")
        else -> action.ifBlank { articleText("Unknown action") }
    }

private fun auditDetailLabel(detail: String?): String {
    val raw = detail?.takeIf { it.isNotBlank() } ?: return "—"
    return when {
        raw.startsWith("role=") -> {
            articleText("New role: {role}")
                .replace("{role}", userRoleLabelOrRaw(raw.removePrefix("role=")))
        }

        raw.startsWith("revoked=") -> {
            articleText("Revoked {count} sign-in sessions")
                .replace("{count}", raw.removePrefix("revoked="))
        }

        raw == "actor=deployment" -> {
            articleText("Actor: deployment bootstrap")
        }

        else -> {
            raw
        }
    }
}

val AdminLogsPage =
    FC<Props> {
        AdminShell {
            var level by useState("")
            var reload by useState(0)
            var result by useState<AdminLogListResponse?>(null)
            var loading by useState(true)
            var error by useState<String?>(null)

            useEffect(level, reload) {
                loading = true
                error = null
                try {
                    result = AdminRepository.listLogs(level = level.ifBlank { null }, limit = 100)
                } catch (e: Exception) {
                    error = describeAdminError(e)
                    result = null
                } finally {
                    loading = false
                }
            }

            div {
                className = ClassName("toolbar")
                h2 { +articleText("System logs") }
                div { className = ClassName("toolbar-spacer") }
                select {
                    className = ClassName("admin-filter-select")
                    value = level
                    onChange = { event -> level = event.target.value.unsafeCast<String>() }
                    option {
                        value = ""
                        +articleText("All levels")
                    }
                    option {
                        value = "WARN"
                        +articleText("Warning (WARN)")
                    }
                    option {
                        value = "ERROR"
                        +articleText("Error (ERROR)")
                    }
                }
                button {
                    className = ClassName("btn btn-sm")
                    onClick = { reload++ }
                    +articleText("Refresh")
                }
            }
            p {
                className = ClassName("admin-hint")
                +articleText(
                    "Only the most recent warnings and errors from this server process are shown, up to 100 entries; they are cleared when the service restarts. Check the server container logs for full logs.",
                )
            }
            AdminSystemLogContent.invoke {
                logResult = result
                isLoading = loading
                errorMessage = error
            }
        }
    }

val AdminAuditLogsPage =
    FC<Props> {
        AdminShell {
            var reload by useState(0)
            var result by useState<AdminLogListResponse?>(null)
            var loading by useState(true)
            var error by useState<String?>(null)

            useEffect(reload) {
                loading = true
                error = null
                try {
                    result = AdminRepository.listAuditLogs(limit = 100)
                } catch (e: Exception) {
                    error = describeAdminError(e)
                    result = null
                } finally {
                    loading = false
                }
            }

            div {
                className = ClassName("toolbar")
                h2 { +articleText("Audit logs") }
                div { className = ClassName("toolbar-spacer") }
                button {
                    className = ClassName("btn btn-sm")
                    onClick = { reload++ }
                    +articleText("Refresh")
                }
            }
            p {
                className = ClassName("admin-hint")
                +articleText("Administrator actions in the admin console, newest first.")
            }
            AdminAuditLogContent.invoke {
                logResult = result
                isLoading = loading
                errorMessage = error
            }
        }
    }

private external interface AdminSystemLogContentProps : Props {
    var logResult: AdminLogListResponse?
    var isLoading: Boolean
    var errorMessage: String?
}

private val AdminSystemLogContent =
    FC<AdminSystemLogContentProps> { props ->
        when {
            props.isLoading -> {
                div {
                    className = ClassName("loading-container")
                    div { className = ClassName("loading-spinner") }
                }
            }

            props.errorMessage != null -> {
                div {
                    className = ClassName("error-message")
                    p { +(props.errorMessage ?: "") }
                }
            }

            props.logResult != null -> {
                val items = props.logResult!!.items
                if (items.isEmpty()) {
                    div {
                        className = ClassName("empty-state")
                        p { +articleText("No system logs yet") }
                    }
                } else {
                    div {
                        className = ClassName("admin-table-wrap")
                        table {
                            className = ClassName("admin-table")
                            thead {
                                tr {
                                    th { +articleText("Time") }
                                    th { +articleText("Level") }
                                    th { +articleText("Source") }
                                    th { +articleText("Message") }
                                    th { +articleText("Error details") }
                                }
                            }
                            tbody {
                                items.forEachIndexed { index, item ->
                                    tr {
                                        key = Key(index.toString())
                                        td { +formatAdminTime(item.timestamp) }
                                        td {
                                            span {
                                                className = ClassName(logLevelClass(item.level))
                                                +logLevelLabel(item.level)
                                            }
                                        }
                                        td { +item.logger }
                                        td { +item.message }
                                        td {
                                            className = ClassName("admin-cell-secondary")
                                            +(item.detail ?: "—")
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

private external interface AdminAuditLogContentProps : Props {
    var logResult: AdminLogListResponse?
    var isLoading: Boolean
    var errorMessage: String?
}

private val AdminAuditLogContent =
    FC<AdminAuditLogContentProps> { props ->
        when {
            props.isLoading -> {
                div {
                    className = ClassName("loading-container")
                    div { className = ClassName("loading-spinner") }
                }
            }

            props.errorMessage != null -> {
                div {
                    className = ClassName("error-message")
                    p { +(props.errorMessage ?: "") }
                }
            }

            props.logResult != null -> {
                val items = props.logResult!!.items
                if (items.isEmpty()) {
                    div {
                        className = ClassName("empty-state")
                        p { +articleText("No audit entries yet") }
                    }
                } else {
                    div {
                        className = ClassName("admin-table-wrap")
                        table {
                            className = ClassName("admin-table")
                            thead {
                                tr {
                                    th { +articleText("Time") }
                                    th { +articleText("Action") }
                                    th { +articleText("Administrator ID") }
                                    th { +articleText("Target ID") }
                                    th { +articleText("Details") }
                                }
                            }
                            tbody {
                                items.forEachIndexed { index, item ->
                                    val fields = parseAuditMessage(item.message)
                                    tr {
                                        key = Key(index.toString())
                                        td { +formatAdminTime(item.timestamp) }
                                        td { +auditActionLabel(fields.action) }
                                        td {
                                            className = ClassName("admin-cell-secondary")
                                            +(fields.adminId ?: "—")
                                        }
                                        td {
                                            className = ClassName("admin-cell-secondary")
                                            +(fields.targetId ?: "—")
                                        }
                                        td {
                                            className = ClassName("admin-cell-secondary")
                                            +auditDetailLabel(item.detail)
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
