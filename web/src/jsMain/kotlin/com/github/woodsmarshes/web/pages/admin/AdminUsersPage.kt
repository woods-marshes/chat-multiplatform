package com.github.woodsmarshes.web.pages.admin

import com.github.woodsmarshes.chat.core.contract.dto.admin.AdminUserListResponse
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.AdminPagination
import com.github.woodsmarshes.web.components.AdminShell
import com.github.woodsmarshes.web.components.formatAdminTime
import com.github.woodsmarshes.web.components.userRoleLabel
import com.github.woodsmarshes.web.storage.AdminRepository
import com.github.woodsmarshes.web.storage.describeAdminError
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import react.FC
import react.Key
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.input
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

private data class AdminUserQuery(
    val keyword: String = "",
    val role: UserRole? = null,
    val banned: Boolean? = null,
    val page: Int = 1,
)

private fun String.toUserRoleOrNull(): UserRole? =
    when (this) {
        "ADMIN" -> UserRole.ADMIN
        "MEMBER" -> UserRole.MEMBER
        "GUEST" -> UserRole.GUEST
        "BOT" -> UserRole.BOT
        else -> null
    }

private fun String.toBannedOrNull(): Boolean? =
    when (this) {
        "true" -> true
        "false" -> false
        else -> null
    }

private fun roleBadgeClass(role: UserRole): String =
    when (role) {
        UserRole.ADMIN -> "admin-badge admin-badge-admin"
        UserRole.BOT -> "admin-badge admin-badge-bot"
        UserRole.GUEST -> "admin-badge admin-badge-guest"
        UserRole.MEMBER -> "admin-badge admin-badge-member"
    }

val AdminUsersPage =
    FC<Props> {
        AdminShell {
            var keyword by useState("")
            var roleSel by useState("")
            var bannedSel by useState("")
            var query by useState(AdminUserQuery())
            var result by useState<AdminUserListResponse?>(null)
            var loading by useState(true)
            var error by useState<String?>(null)

            useEffect(query) {
                loading = true
                error = null
                try {
                    result =
                        AdminRepository.listUsers(
                            keyword = query.keyword.ifBlank { null },
                            role = query.role,
                            banned = query.banned,
                            page = query.page,
                        )
                } catch (e: Exception) {
                    error = describeAdminError(e)
                    result = null
                } finally {
                    loading = false
                }
            }

            div {
                className = ClassName("toolbar")
                h2 { +articleText("Users") }
            }

            div {
                className = ClassName("admin-filter-bar")
                input {
                    className = ClassName("auth-input admin-filter-input")
                    placeholder = articleText("Keyword (username/email)")
                    value = keyword
                    onChange = { event -> keyword = event.target.value.unsafeCast<String>() }
                }
                select {
                    className = ClassName("admin-filter-select")
                    value = roleSel
                    onChange = { event -> roleSel = event.target.value.unsafeCast<String>() }
                    option {
                        value = ""
                        +articleText("All roles")
                    }
                    option {
                        value = "ADMIN"
                        +userRoleLabel(UserRole.ADMIN)
                    }
                    option {
                        value = "MEMBER"
                        +userRoleLabel(UserRole.MEMBER)
                    }
                    option {
                        value = "GUEST"
                        +userRoleLabel(UserRole.GUEST)
                    }
                    option {
                        value = "BOT"
                        +userRoleLabel(UserRole.BOT)
                    }
                }
                select {
                    className = ClassName("admin-filter-select")
                    value = bannedSel
                    onChange = { event -> bannedSel = event.target.value.unsafeCast<String>() }
                    option {
                        value = ""
                        +articleText("All statuses")
                    }
                    option {
                        value = "false"
                        +articleText("Normal")
                    }
                    option {
                        value = "true"
                        +articleText("Banned")
                    }
                }
                button {
                    className = ClassName("btn btn-primary btn-sm")
                    onClick = {
                        query =
                            AdminUserQuery(
                                keyword = keyword.trim(),
                                role = roleSel.toUserRoleOrNull(),
                                banned = bannedSel.toBannedOrNull(),
                                page = 1,
                            )
                    }
                    +articleText("Search")
                }
            }

            when {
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

                result != null -> {
                    val items = result!!.items
                    if (items.isEmpty()) {
                        div {
                            className = ClassName("empty-state")
                            p { +articleText("No matching users") }
                        }
                    } else {
                        div {
                            className = ClassName("admin-table-wrap")
                            table {
                                className = ClassName("admin-table")
                                thead {
                                    tr {
                                        th { +articleText("User") }
                                        th { +articleText("Role") }
                                        th { +articleText("Status") }
                                        th { +articleText("Active sign-in sessions") }
                                        th { +articleText("Registered") }
                                        th { +articleText("Actions") }
                                    }
                                }
                                tbody {
                                    items.forEach { item ->
                                        val u = item.user
                                        tr {
                                            key = Key(u.id.toString())
                                            td {
                                                div {
                                                    className = ClassName("admin-cell-primary")
                                                    +(u.displayName ?: u.username)
                                                }
                                                div {
                                                    className = ClassName("admin-cell-secondary")
                                                    +"@${u.username}"
                                                }
                                                if (!u.email.isNullOrBlank()) {
                                                    div {
                                                        className = ClassName("admin-cell-secondary")
                                                        +u.email
                                                    }
                                                }
                                            }
                                            td {
                                                span {
                                                    className = ClassName(roleBadgeClass(u.role))
                                                    +userRoleLabel(u.role)
                                                }
                                            }
                                            td {
                                                if (u.bannedAt != null) {
                                                    span {
                                                        className = ClassName("admin-badge admin-badge-banned")
                                                        +articleText("Banned")
                                                    }
                                                } else {
                                                    span {
                                                        className = ClassName("admin-badge admin-badge-normal")
                                                        +articleText("Normal")
                                                    }
                                                }
                                            }
                                            td { +item.activeSessionCount.toString() }
                                            td { +formatAdminTime(u.createdAt) }
                                            td {
                                                a {
                                                    href = "#/admin/users/${u.id}"
                                                    className = ClassName("admin-link")
                                                    onClick = { event ->
                                                        event.preventDefault()
                                                        Router.navigate("/admin/users/${u.id}")
                                                    }
                                                    +articleText("Details")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        AdminPagination.invoke {
                            page = query.page
                            total = result!!.total
                            limit = result!!.limit
                            onPage = { p -> query = query.copy(page = p) }
                        }
                    }
                }
            }
        }
    }
