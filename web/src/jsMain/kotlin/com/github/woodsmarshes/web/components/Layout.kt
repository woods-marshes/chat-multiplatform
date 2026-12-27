package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.browser.document
import react.FC
import react.PropsWithChildren
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.main
import react.dom.html.ReactHTML.nav
import react.useEffect
import web.cssom.ClassName

val Layout =
    FC<PropsWithChildren> { props ->
        val path = Router.currentPath()
        val cleanPath = path.substringBefore('?').ifEmpty { "/" }
        val isEditorRoute = Router.isArticleEditorPath(path)
        val isHome = cleanPath == "/"
        val isAdmin = cleanPath.startsWith("/admin")
        // The nav title is a link home, so it names the area rather than the page:
        // "Reading room" alone read as a page title on the spaces screens.
        val title =
            when {
                isAdmin -> articleText("Admin")
                cleanPath.startsWith("/feed") -> articleText("Article feed")
                cleanPath.startsWith("/spaces") -> articleText("Spaces")
                else -> articleText("Reading room")
            }
        val titleTarget = if (isAdmin) "/admin" else "/"

        useEffect(cleanPath) {
            document.title = if (isHome) articleText("Reading room") else title
        }

        nav {
            className = ClassName("app-nav")
            div {
                className = ClassName("app-nav-container")
                // Back button: hidden on the home page, uses browser history back.
                if (!isHome) {
                    a {
                        href = "#"
                        className = ClassName("app-nav-back")
                        onClick = { event ->
                            event.preventDefault()
                            Router.back()
                        }
                        +"← ${articleText("Back")}"
                    }
                }
                a {
                    href = "#$titleTarget"
                    className = ClassName("app-nav-title")
                    onClick = { event ->
                        event.preventDefault()
                        Router.navigate(titleTarget)
                    }
                    +title
                }
                // Right side: current user menu (avatar + dropdown), mirrored from Back.
                div {
                    className = ClassName("app-nav-right")
                    UserMenu.invoke()
                }
            }
        }
        main {
            className = ClassName(if (isEditorRoute) "app-main editor-route" else "app-main")
            +props.children
        }
    }
