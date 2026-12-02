package com.github.woodsmarshes.web.state

import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.web.koinInject
import react.Context
import react.FC
import react.PropsWithChildren
import react.createContext
import react.use
import react.useEffectOnce
import react.useState

data class Status(
    val user: User?,
    val isLoggedIn: Boolean,
    val jwtToken: String? = null,
    val initialized: Boolean = false,
    val generation: Long = 0,
)

val Context: Context<Status> =
    createContext(
        Status(
            user = null,
            isLoggedIn = false,
            jwtToken = null,
        ),
    )

fun useCurrentContext(): Status = use(Context)

/**
 * 在组件树根部订阅一次 DataStore 的会话快照，
 * 通过 [Context]下发给整棵组件树。
 */
val ContextProvider =
    FC<PropsWithChildren> { props ->
        var status by useState(
            Status(
                user = null,
                isLoggedIn = false,
                jwtToken = null,
            ),
        )

        useEffectOnce {
            koinInject<AuthTokenDataSource>().sessionSnapshot.collect { session ->
                status = Status(session.user, session.isLoggedIn, session.jwtToken, initialized = true, generation = session.generation)
            }
        }

        Context.Provider {
            value = status
            +props.children
        }
    }
