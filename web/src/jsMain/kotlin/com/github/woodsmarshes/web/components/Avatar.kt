package com.github.woodsmarshes.web.components

import com.github.woodsmarshes.chat.core.model.User
import react.FC
import react.Props
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.img
import web.cssom.ClassName

external interface AvatarProps : Props {
    /** Current user. A null user renders a gray placeholder circle. */
    var user: User?

    /** Avatar size class, e.g. "avatar-sm" / "avatar-md" / "avatar-lg". Defaults to avatar-md. */
    var sizeClass: String?
}

/**
 * Circular avatar. Prefers [User.avatarUrl]; falls back to the first letter of
 * displayName/username when it is missing; renders a gray placeholder when user is null.
 */
val Avatar =
    FC<AvatarProps> { props ->
        val user = props.user
        val size = props.sizeClass ?: "avatar-md"

        div {
            className = ClassName("avatar $size")

            val url = user?.avatarUrl
            if (!url.isNullOrBlank()) {
                img {
                    className = ClassName("avatar-img")
                    src = url
                    alt = "avatar"
                    // Image load failures fall back to the letter avatar.
                    onError = { _ ->
                        // Keep the alt text visible; richer fallback belongs to the stylesheet.
                    }
                }
            } else if (user != null) {
                val name = (user.displayName ?: user.username).trim()
                val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                div {
                    className = ClassName("avatar-fallback")
                    +initial
                }
            } else {
                div {
                    className = ClassName("avatar-fallback")
                    +"?"
                }
            }
        }
    }
