package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.components.Avatar
import com.github.woodsmarshes.web.components.userRoleLabel
import com.github.woodsmarshes.web.state.useCurrentContext
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import react.FC
import react.Props
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.p
import web.cssom.ClassName

/**
 * Profile page (/me). Read-only view of the signed-in user's information.
 */
val ProfilePage =
    FC<Props> {
        val user = useCurrentContext().user

        div {
            className = ClassName("profile-page")

            if (user == null) {
                div {
                    className = ClassName("empty-state")
                    h1 { +articleText("Please sign in") }
                    p { +articleText("Sign in to view your profile.") }
                    button {
                        className = ClassName("btn btn-primary")
                        onClick = { Router.navigate("/login") }
                        +articleText("Go to sign in")
                    }
                }
            } else {
                div {
                    className = ClassName("profile-card")

                    Avatar.invoke {
                        this.user = user
                        this.sizeClass = "avatar-xl"
                    }

                    h1 {
                        className = ClassName("profile-name")
                        +(user.displayName ?: user.username)
                    }

                    div {
                        className = ClassName("profile-username")
                        +("@${user.username}")
                    }

                    div {
                        className = ClassName("profile-field")
                        div {
                            className = ClassName("profile-field-label")
                            +articleText("Email")
                        }
                        div {
                            className = ClassName("profile-field-value")
                            +(user.email ?: "—")
                        }
                    }

                    div {
                        className = ClassName("profile-field")
                        div {
                            className = ClassName("profile-field-label")
                            +articleText("Bio")
                        }
                        div {
                            className = ClassName("profile-field-value")
                            +(if (user.bio.isNullOrBlank()) "—" else user.bio!!)
                        }
                    }

                    div {
                        className = ClassName("profile-field")
                        div {
                            className = ClassName("profile-field-label")
                            +articleText("Joined")
                        }
                        div {
                            className = ClassName("profile-field-value")
                            +formatProfileTimestamp(user.createdAt)
                        }
                    }

                    div {
                        className = ClassName("profile-field")
                        div {
                            className = ClassName("profile-field-label")
                            +articleText("Role")
                        }
                        div {
                            className = ClassName("profile-field-value")
                            +userRoleLabel(user.role)
                        }
                    }
                }
            }
        }
    }

private fun formatProfileTimestamp(instant: kotlin.time.Instant): String =
    try {
        val dt = instant.toLocalDateTime(TimeZone.currentSystemDefault())
        "${dt.year}-${dt.month.number.toString().padStart(2, '0')}-${dt.day.toString().padStart(2, '0')}"
    } catch (e: Exception) {
        "—"
    }
