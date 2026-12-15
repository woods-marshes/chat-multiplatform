package com.github.woodsmarshes.web.pages.admin

import com.github.woodsmarshes.chat.core.contract.dto.admin.AdminLogListResponse
import com.github.woodsmarshes.web.components.AdminShell
import com.github.woodsmarshes.web.components.formatAdminTime
import com.github.woodsmarshes.web.components.userRoleLabelOrRaw
import com.github.woodsmarshes.web.storage.AdminRepository
import com.github.woodsmarshes.web.storage.describeAdminError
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
        "ERROR" -> "错误"
        "WARN" -> "警告"
        "INFO" -> "信息"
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
        "ban" -> "封禁用户"
        "unban" -> "解除封禁"
        "change-role" -> "修改用户角色"
        "revoke-all-sessions" -> "撤销全部登录会话"
        "reset-password" -> "重置用户密码"
        "archive-conversation" -> "归档聊天会话"
        "revoke-message" -> "撤回消息"
        "bootstrap-admin" -> "创建初始管理员"
        "operator-promote" -> "运维提升管理员"
        else -> action.ifBlank { "未知操作" }
    }

private fun auditDetailLabel(detail: String?): String {
    val raw = detail?.takeIf { it.isNotBlank() } ?: return "—"
    return when {
        raw.startsWith("role=") -> "新角色：${userRoleLabelOrRaw(raw.removePrefix("role="))}"
        raw.startsWith("revoked=") -> "撤销 ${raw.removePrefix("revoked=")} 个登录会话"
        raw == "actor=deployment" -> "执行方：部署引导"
        else -> raw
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
                h2 { +"系统日志" }
                div { className = ClassName("toolbar-spacer") }
                select {
                    className = ClassName("admin-filter-select")
                    value = level
                    onChange = { event -> level = event.target.value.unsafeCast<String>() }
                    option {
                        value = ""
                        +"全部级别"
                    }
                    option {
                        value = "WARN"
                        +"警告 (WARN)"
                    }
                    option {
                        value = "ERROR"
                        +"错误 (ERROR)"
                    }
                }
                button {
                    className = ClassName("btn btn-sm")
                    onClick = { reload++ }
                    +"刷新"
                }
            }
            p {
                className = ClassName("admin-hint")
                +"仅显示当前服务进程最近的警告和错误日志，最多 100 条；服务重启后会清空。完整日志请查看服务端容器日志。"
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
                h2 { +"审计日志" }
                div { className = ClassName("toolbar-spacer") }
                button {
                    className = ClassName("btn btn-sm")
                    onClick = { reload++ }
                    +"刷新"
                }
            }
            p {
                className = ClassName("admin-hint")
                +"记录管理员在后台执行的操作，按时间从新到旧显示。"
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
                        p { +"暂无系统日志" }
                    }
                } else {
                    div {
                        className = ClassName("admin-table-wrap")
                        table {
                            className = ClassName("admin-table")
                            thead {
                                tr {
                                    th { +"时间" }
                                    th { +"级别" }
                                    th { +"来源" }
                                    th { +"消息" }
                                    th { +"错误详情" }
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
                        p { +"暂无审计记录" }
                    }
                } else {
                    div {
                        className = ClassName("admin-table-wrap")
                        table {
                            className = ClassName("admin-table")
                            thead {
                                tr {
                                    th { +"时间" }
                                    th { +"操作" }
                                    th { +"管理员 ID" }
                                    th { +"目标 ID" }
                                    th { +"详情" }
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
