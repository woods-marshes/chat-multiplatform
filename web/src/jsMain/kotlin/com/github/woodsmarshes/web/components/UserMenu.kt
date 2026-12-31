package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.model.UserRole
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import com.github.woodsmarshes.chat.core.network.ktor.parseServerAddress
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.promise
import react.FC
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.span
import react.useEffect
import react.useRef
import react.useState
import web.aria.AriaHasPopup
import web.aria.AriaRole
import web.aria.menu
import web.aria.menuitem
import web.cssom.ClassName

val UserMenu =
    FC<Props> {
        val user = useCurrentContext().user
        val (open, setOpen) = useState(false)
        val (loggingOut, setLoggingOut) = useState(false)
        val triggerRef = useRef<web.html.HTMLButtonElement>()
        val menuRef = useRef<web.html.HTMLDivElement>()

        // Close the dropdown when clicking outside it, and support Escape/arrow navigation.
        // The effect callback runs in a suspend CoroutineScope that is cancelled on
        // unmount/dependency change, so use awaitCancellation() + try/finally.
        useEffect(open) {
            if (!open) return@useEffect

            fun menuItems(): List<web.html.HTMLElement> {
                val nodes = menuRef.current?.querySelectorAll(".user-menu-item") ?: return emptyList()
                return (0 until nodes.length).mapNotNull { nodes.item(it) as? web.html.HTMLElement }
            }

            val clickHandler: (org.w3c.dom.events.Event) -> Unit = { event ->
                val target = event.target
                if (target is org.w3c.dom.HTMLElement && target.closest(".user-menu") == null) {
                    setOpen(false)
                }
            }
            val keyHandler: (org.w3c.dom.events.Event) -> Unit = keyHandler@{ event ->
                val keyboard = event as? org.w3c.dom.events.KeyboardEvent ?: return@keyHandler
                val items = menuItems()
                when (keyboard.key) {
                    "Escape" -> {
                        keyboard.preventDefault()
                        setOpen(false)
                        triggerRef.current?.focus()
                    }

                    "ArrowDown" -> {
                        if (items.isEmpty()) return@keyHandler
                        keyboard.preventDefault()
                        val currentIndex = items.indexOfFirst { it == document.activeElement }
                        val nextIndex = if (currentIndex < 0) 0 else (currentIndex + 1) % items.size
                        items[nextIndex].focus()
                    }

                    "ArrowUp" -> {
                        if (items.isEmpty()) return@keyHandler
                        keyboard.preventDefault()
                        val currentIndex = items.indexOfFirst { it == document.activeElement }
                        val previousIndex = if (currentIndex <= 0) items.lastIndex else currentIndex - 1
                        items[previousIndex].focus()
                    }

                    "Home" -> {
                        if (items.isEmpty()) return@keyHandler
                        keyboard.preventDefault()
                        items.first().focus()
                    }

                    "End" -> {
                        if (items.isEmpty()) return@keyHandler
                        keyboard.preventDefault()
                        items.last().focus()
                    }
                }
            }
            document.addEventListener("click", clickHandler)
            document.addEventListener("keydown", keyHandler)
            try {
                awaitCancellation()
            } finally {
                document.removeEventListener("click", clickHandler)
                document.removeEventListener("keydown", keyHandler)
            }
        }

        if (user == null) {
            button {
                className = ClassName("btn btn-primary btn-sm user-menu-login")
                onClick = { Router.navigate("/login") }
                +articleText("Login")
            }
            return@FC
        }

        val handleLogout = {
            if (!loggingOut) {
                setLoggingOut(true)
                setOpen(false)
                koinInject<CoroutineScope>().promise {
                    try {
                        val tokens = koinInject<AuthTokenDataSource>()
                        val captured = tokens.withCredentialLock { tokens.invalidateAndClearLocked() }
                        val endpoint = captured.serverBaseUrl?.let { parseServerAddress(it).getOrNull() }
                        val refresh = captured.refreshToken
                        if (endpoint != null && !refresh.isNullOrBlank()) {
                            koinInject<AuthApi>().logout(refresh, endpoint)
                        }
                    } catch (e: Exception) {
                        console.log("Logout could not be confirmed")
                    }
                    // UserProvider observes the Flow and updates to logged-out state.
                    Router.navigate("/login")
                    setLoggingOut(false)
                }
            }
        }

        div {
            className = ClassName("user-menu")

            button {
                ref = triggerRef
                className = ClassName("user-menu-trigger")
                ariaHasPopup = AriaHasPopup.menu
                ariaExpanded = open
                onClick = { event ->
                    event.stopPropagation()
                    setOpen(!open)
                }
                Avatar.invoke {
                    this.user = user
                    this.sizeClass = "avatar-sm"
                }
                span {
                    className = ClassName("user-menu-name")
                    +(user.displayName ?: user.username)
                }
            }

            if (open) {
                div {
                    ref = menuRef
                    className = ClassName("user-menu-dropdown")
                    role = AriaRole.menu

                    a {
                        href = "#/me"
                        role = AriaRole.menuitem
                        className = ClassName("user-menu-item")
                        onClick = { event ->
                            event.preventDefault()
                            setOpen(false)
                            Router.navigate("/me")
                        }
                        +articleText("Profile")
                    }

                    a {
                        href = "#/my/articles"
                        role = AriaRole.menuitem
                        className = ClassName("user-menu-item")
                        onClick = { event ->
                            event.preventDefault()
                            setOpen(false)
                            Router.navigate("/my/articles")
                        }
                        +articleText("My articles")
                    }

                    a {
                        href = "#/settings"
                        role = AriaRole.menuitem
                        className = ClassName("user-menu-item")
                        onClick = { event ->
                            event.preventDefault()
                            setOpen(false)
                            Router.navigate("/settings")
                        }
                        +articleText("Settings")
                    }

                    if (user.role == UserRole.ADMIN) {
                        a {
                            href = "#/admin"
                            role = AriaRole.menuitem
                            className = ClassName("user-menu-item")
                            onClick = { event ->
                                event.preventDefault()
                                setOpen(false)
                                Router.navigate("/admin")
                            }
                            +articleText("Admin")
                        }
                    }

                    div { className = ClassName("user-menu-divider") }

                    a {
                        href = "#"
                        role = AriaRole.menuitem
                        className = ClassName("user-menu-item user-menu-item-danger")
                        onClick = { event ->
                            event.preventDefault()
                            handleLogout()
                        }
                        +if (loggingOut) articleText("Signing out…") else articleText("Sign out of account")
                    }
                }
            }
        }
    }
