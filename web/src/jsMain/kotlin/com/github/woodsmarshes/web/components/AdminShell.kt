package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.state.Status
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import react.ChildrenBuilder
import react.FC
import react.PropsWithChildren
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h2
import react.dom.html.ReactHTML.h3
import react.dom.html.ReactHTML.p
import web.cssom.ClassName

private enum class AdminAccess { ALLOWED, SIGN_IN, FORBIDDEN }

private fun adminAccess(status: Status): AdminAccess =
    when {
        !status.isLoggedIn || status.user == null -> AdminAccess.SIGN_IN
        status.user.role != UserRole.ADMIN -> AdminAccess.FORBIDDEN
        else -> AdminAccess.ALLOWED
    }

private fun ChildrenBuilder.adminAccessDenied(access: AdminAccess) {
    when (access) {
        AdminAccess.SIGN_IN -> {
            div {
                className = ClassName("empty-state")
                h2 { +articleText("Please sign in") }
                p { +articleText("This page is only available to administrators. Sign in with an administrator account.") }
                button {
                    className = ClassName("btn btn-primary")
                    onClick = { Router.navigate("/login") }
                    +articleText("Go to sign in")
                }
            }
        }

        AdminAccess.FORBIDDEN -> {
            div {
                className = ClassName("empty-state")
                h2 { +articleText("No permission") }
                p { +articleText("This page is only available to administrators.") }
            }
        }

        AdminAccess.ALLOWED -> {
            Unit
        }
    }
}

/**
 * Admin area shell: sidebar layout plus a cosmetic role check.
 *
 * The children lambda is evaluated inside each page component, so this guard
 * alone cannot prevent page effects from running; [AdminArea] is the real
 * mount gate that keeps admin pages (and their requests) unmounted for
 * non-admin users. The server re-checks ADMIN on every call regardless.
 */
val AdminShell =
    FC<PropsWithChildren> { props ->
        val status = useCurrentContext()
        val path = Router.currentPath().substringBefore('?').ifEmpty { "/" }
        val access = adminAccess(status)
        if (access != AdminAccess.ALLOWED) {
            adminAccessDenied(access)
            return@FC
        }

        div {
            className = ClassName("layout-with-sidebar")

            AdminSidebar.invoke { currentPath = path }

            div {
                className = ClassName("layout-main")
                +props.children
            }
        }
    }

private external interface AdminSidebarProps : react.Props {
    var currentPath: String
}

private val AdminSidebar =
    FC<AdminSidebarProps> { props ->
        div {
            className = ClassName("sidebar admin-sidebar")
            div {
                className = ClassName("sidebar-my-articles")
                h3 { +articleText("Admin") }
                div {
                    className = ClassName("admin-nav")
                    AdminNavLink.invoke {
                        linkPath = "/admin"
                        label = "Overview"
                        active = props.currentPath == "/admin"
                        exact = true
                    }
                    AdminNavLink.invoke {
                        linkPath = "/admin/users"
                        label = "Users"
                        active = props.currentPath.startsWith("/admin/users")
                    }
                    AdminNavLink.invoke {
                        linkPath = "/admin/conversations"
                        label = "Conversations"
                        active =
                            props.currentPath.startsWith("/admin/conversations")
                    }
                    AdminNavLink.invoke {
                        linkPath = "/admin/logs"
                        label = "System logs"
                        active = props.currentPath == "/admin/logs"
                    }
                    AdminNavLink.invoke {
                        linkPath = "/admin/audit-logs"
                        label = "Audit logs"
                        active = props.currentPath == "/admin/audit-logs"
                    }
                    a {
                        href = "#/"
                        className = ClassName("admin-nav-link admin-nav-back")
                        onClick = { event ->
                            event.preventDefault()
                            Router.navigate("/")
                        }
                        +"← ${articleText("Back to app")}"
                    }
                }
            }
        }
    }

private external interface AdminNavLinkProps : react.Props {
    var linkPath: String
    var label: String
    var active: Boolean
    var exact: Boolean
}

private val AdminNavLink =
    FC<AdminNavLinkProps> { props ->
        a {
            href = "#${props.linkPath}"
            className = ClassName("admin-nav-link" + if (props.active) " active" else "")
            onClick = { event ->
                event.preventDefault()
                Router.navigate(props.linkPath)
            }
            +articleText(props.label)
        }
    }

/** Route-level admin guard: children are only mounted for ADMIN users. */
val AdminArea =
    FC<PropsWithChildren> { props ->
        val status = useCurrentContext()
        val access = adminAccess(status)
        if (access != AdminAccess.ALLOWED) {
            adminAccessDenied(access)
            return@FC
        }

        +props.children
    }
