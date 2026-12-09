package com.github.woodsmarshes.web.pages

import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthResponse
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.datastore.AuthTokenDataSource
import com.github.woodsmarshes.chat.core.model.AuthToken
import com.github.woodsmarshes.chat.core.model.error.AuthError
import com.github.woodsmarshes.chat.core.network.api.rest.AuthApi
import com.github.woodsmarshes.chat.core.network.api.rest.OidcHandoff
import com.github.woodsmarshes.chat.core.network.api.rest.OidcRedeemException
import com.github.woodsmarshes.chat.core.network.api.rest.isOidcCompletionCode
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.web.Router
import com.github.woodsmarshes.web.koinInject
import com.github.woodsmarshes.web.wrapper.tiptap.articleText
import io.ktor.client.call.body
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import react.FC
import react.Props
import react.dom.html.ReactHTML.a
import react.dom.html.ReactHTML.button
import react.dom.html.ReactHTML.div
import react.dom.html.ReactHTML.h1
import react.dom.html.ReactHTML.input
import react.dom.html.ReactHTML.p
import react.useEffectOnce
import react.useRef
import react.useState
import web.cssom.ClassName
import web.html.InputType
import web.html.email
import web.html.password

private fun AuthResponse.toAuthToken() =
    AuthToken(
        jwtToken = accessToken,
        refreshToken = refreshToken,
        expiryTimestamp = null,
    )

private fun parseQueryParams(): Map<String, String> {
    val hash = kotlinx.browser.window.location.hash
    val queryStart = hash.indexOf('?')
    if (queryStart < 0) return emptyMap()
    val query = hash.substring(queryStart + 1)
    return query
        .split('&')
        .mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq < 0) {
                null
            } else {
                part.substring(0, eq) to part.substring(eq + 1)
            }
        }.toMap()
}

/**
 * Turns the typed API error into a readable message. Ktor's own exception text embeds the
 * request URL and the raw response body, which must not be shown to the user.
 */
private suspend fun decodeAuthError(e: Throwable): String? {
    val response = (e as? ResponseException)?.response ?: return null
    val error = runCatching { response.body<AuthError>() }.getOrNull() ?: return null
    return when (error) {
        AuthError.InvalidCredentials -> articleText("Invalid email or password")
        AuthError.UserAlreadyExists -> articleText("This email is already registered")
        AuthError.WeakPassword -> articleText("Password is too weak")
        AuthError.AccountBanned -> articleText("This account has been banned")
        is AuthError.Unknown -> error.message
        else -> null
    }
}

val AuthPage =
    FC<Props> {
        val params = parseQueryParams()
        val returnUrl = params["returnUrl"] ?: "/"

        var isLogin by useState(true)
        var email by useState("")
        var password by useState("")
        var username by useState("")
        var errorMsg by useState<String?>(null)
        var submitting by useState(false)

        val endpoint = koinInject<NetworkConfig>()
        val authApi = koinInject<AuthApi>()
        val tokenStore = koinInject<AuthTokenDataSource>()
        val pageScope = useRef<CoroutineScope>()
        val request = useRef<Job>()
        var providers by useState<List<OidcProviderInfo>>(emptyList())
        var handoff by useState<OidcHandoff?>(null)
        var completion by useState("")
        useEffectOnce {
            pageScope.current = this
            try {
                if (endpoint.useTls) {
                    try {
                        providers = authApi.oidcProviders(endpoint)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        providers = emptyList()
                    }
                }
                awaitCancellation()
            } finally {
                pageScope.current = null
            }
        }

        fun cancelHandoff() {
            request.current?.cancel()
            request.current = null
            completion = ""
            handoff = null
            errorMsg = null
            submitting = false
        }

        fun startRequest(block: suspend () -> Unit) {
            if (request.current?.isActive == true) return
            val scope = pageScope.current ?: return
            errorMsg = null
            submitting = true
            request.current =
                scope.launch {
                    try {
                        block()
                    } finally {
                        if (currentCoroutineContext().isActive) submitting = false
                    }
                }
        }

        suspend fun authenticate(login: suspend () -> AuthResponse) {
            val epoch = tokenStore.beginAuthRequest()
            val response = login()
            currentCoroutineContext().ensureActive()
            val committed =
                tokenStore.withCredentialLock {
                    currentCoroutineContext().ensureActive()
                    withContext(NonCancellable) {
                        tokenStore.commitSessionLocked(epoch, response.user, response.toAuthToken(), endpoint.baseUrl) != null
                    }
                }
            if (committed) Router.navigate(returnUrl)
        }

        val handleSubmit = {
            if (request.current?.isActive != true) {
                cancelHandoff()
                startRequest {
                    try {
                        authenticate {
                            if (isLogin) {
                                authApi.login(email, password, endpoint)
                            } else {
                                authApi.register(username, email, password, endpoint)
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The raw exception can contain credentials from the request or response.
                        errorMsg = decodeAuthError(e) ?: articleText("Authentication failed")
                    }
                }
            }
        }

        div {
            className = ClassName("auth-page")

            div {
                className = ClassName("auth-card")

                h1 {
                    className = ClassName("auth-title")
                    +if (isLogin) articleText("Login") else articleText("Register")
                }

                if (!isLogin) {
                    div {
                        className = ClassName("auth-field")
                        input {
                            className = ClassName("auth-input")
                            placeholder = articleText("Username")
                            value = username
                            onChange = { event -> username = event.target.value.unsafeCast<String>() }
                        }
                    }
                }

                div {
                    className = ClassName("auth-field")
                    input {
                        className = ClassName("auth-input")
                        type = InputType.email
                        placeholder = articleText("Email")
                        value = email
                        onChange = { event -> email = event.target.value.unsafeCast<String>() }
                    }
                }

                div {
                    className = ClassName("auth-field")
                    input {
                        className = ClassName("auth-input")
                        type = InputType.password
                        placeholder = articleText("Password")
                        value = password
                        onChange = { event -> password = event.target.value.unsafeCast<String>() }
                    }
                }

                if (errorMsg != null) {
                    p {
                        className = ClassName("auth-error")
                        +(errorMsg ?: "")
                    }
                }

                if (isLogin) {
                    val active = handoff
                    if (active != null) {
                        p { +articleText("Open your identity provider, then paste the code shown by this chat server.") }
                        a {
                            href = active.browserUrl
                            target = "_blank".unsafeCast<web.window.WindowTarget>()
                            rel = "noopener noreferrer"
                            +articleText("Open identity provider")
                        }
                        input {
                            className = ClassName("auth-input")
                            placeholder = articleText("Sign-in completion code")
                            value = completion
                            onChange = {
                                completion =
                                    it.target.value
                                        .unsafeCast<String>()
                                        .take(64)
                            }
                        }
                        button {
                            disabled = submitting || !isOidcCompletionCode(completion.trim())
                            onClick = {
                                val code = completion.trim()
                                startRequest {
                                    try {
                                        authenticate { authApi.redeemOidc(active, code) }
                                        handoff = null
                                        completion = ""
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: OidcRedeemException) {
                                        if (e.expired) {
                                            handoff = null
                                            completion = ""
                                            errorMsg = articleText("This sign-in attempt has expired. Start again.")
                                        } else {
                                            errorMsg =
                                                articleText("The code was not accepted. Check it came from this attempt, or start again.")
                                        }
                                    } catch (_: Exception) {
                                        errorMsg = articleText("Unable to complete single sign-on. Check your connection and retry.")
                                    }
                                }
                            }
                            +articleText("Finish single sign-on")
                        }
                        button {
                            onClick = { cancelHandoff() }
                            +articleText("Cancel single sign-on")
                        }
                    } else {
                        providers.forEach { provider ->
                            button {
                                disabled = submitting
                                onClick = {
                                    startRequest {
                                        try {
                                            handoff = authApi.startOidc(endpoint, provider.id)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            errorMsg = articleText("Unable to start single sign-on")
                                        }
                                    }
                                }
                                +"${articleText("Continue with")} ${provider.label}"
                            }
                        }
                    }
                }

                button {
                    className = ClassName("btn btn-primary auth-submit")
                    disabled = submitting
                    onClick = { handleSubmit() }
                    +if (submitting) {
                        "..."
                    } else if (isLogin) {
                        articleText("Login")
                    } else {
                        articleText("Register")
                    }
                }

                p {
                    className = ClassName("auth-toggle")
                    +if (isLogin) articleText("Don't have an account? ") else articleText("Already have an account? ")
                    a {
                        href = "#"
                        onClick = { event ->
                            event.preventDefault()
                            cancelHandoff()
                            isLogin = !isLogin
                            errorMsg = null
                        }
                        +if (isLogin) articleText("Register") else articleText("Login")
                    }
                }
            }
        }
    }
