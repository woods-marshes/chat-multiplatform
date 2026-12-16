package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import react.FC
import react.PropsWithChildren
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.main
import react.dom.html.ReactHTML.nav
import web.cssom.ClassName

val Layout =
    FC<PropsWithChildren> { props ->
        val path = Router.currentPath()
        val isEditorRoute = Router.isArticleEditorPath(path)
        val isHome = path == "/" || path.isEmpty()
        val isAdmin = path.startsWith("/admin")
        // The nav title is a link home, so it names the area rather than the page:
        // "Reading room" alone read as a page title on the spaces screens.
        val title =
            when {
                isAdmin -> "管理后台"
                path.startsWith("/feed") -> articleText("Article feed")
                path.startsWith("/spaces") -> articleText("Spaces")
                else -> articleText("Reading room")
            }
        val titleTarget = if (isAdmin) "/admin" else "/"

        nav {
            className = ClassName("app-nav")
            div {
                className = ClassName("app-nav-container")
                // 返回按钮：仅在非首页显示，调用浏览器历史回退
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
                // 右侧：当前用户菜单（头像 + 下拉）
                // 与左侧 Back 按钮对称，绝对定位在容器右端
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
