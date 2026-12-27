package com.github.woodsmarshes.chat.feature.auth.ui

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.michaelbull.result.onErr
import com.github.michaelbull.result.onOk
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.data.repository.AuthRepository
import com.github.woodsmarshes.chat.core.model.error.AuthError
import com.github.woodsmarshes.chat.core.network.api.rest.OidcHandoff
import com.github.woodsmarshes.chat.core.network.api.rest.isOidcCompletionCode
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.ServerEndpointProvider
import com.github.woodsmarshes.chat.core.network.ktor.parseServerAddress
import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import com.github.woodsmarshes.chat.feature.auth.model.AuthMode
import com.github.woodsmarshes.chat.feature.auth.model.AuthScreenState
import com.github.woodsmarshes.chat.feature.auth.model.AuthUiState
import com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Stable
class AuthViewModel(
    private val authRepository: AuthRepository,
    private val serverEndpointProvider: ServerEndpointProvider,
) : ViewModel() {
    private val log = KotlinLogging.logger {}

    private val _uiState = MutableStateFlow(initialState())

    init {
        viewModelScope.launch {
            serverEndpointProvider.hasSavedSelection.collect { saved ->
                if (!saved) return@collect
                val endpoint = serverEndpointProvider.current
                _uiState.update { state ->
                    if (state.serverAddress.isNotEmpty()) {
                        state
                    } else {
                        state.copy(
                            serverAddress = "${endpoint.hostForUrl}:${endpoint.port}",
                            serverUseTls = endpoint.useTls,
                            serverError = null,
                        )
                    }
                }
            }
        }
    }

    private fun initialState(): AuthUiState {
        if (!serverEndpointProvider.hasSavedSelection.value) return AuthUiState()
        val endpoint = serverEndpointProvider.current
        return AuthUiState(serverAddress = "${endpoint.hostForUrl}:${endpoint.port}", serverUseTls = endpoint.useTls)
    }

    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    // Register-only validation results must follow the active mode: the name and
    // confirm-password fields are not rendered in Login mode, so an error produced in
    // Register mode could never be cleared again and would keep canSubmit false for the
    // rest of the session.
    fun setMode(mode: AuthMode) {
        if (mode != _uiState.value.mode) cancelOidc()
        _uiState.update {
            it.copy(
                mode = mode,
                nameError = if (mode == AuthMode.Register) AuthUiState.validateName(it.name) else null,
                confirmPasswordError =
                    if (mode == AuthMode.Register) {
                        AuthUiState.validateConfirmPassword(it.confirmPassword, it.password)
                    } else {
                        null
                    },
            )
        }
    }

    fun updateName(name: String) =
        _uiState.update {
            it.copy(name = name, nameError = AuthUiState.validateName(name))
        }

    fun updateEmail(email: String) =
        _uiState.update {
            it.copy(email = email, emailError = AuthUiState.validateEmail(email))
        }

    fun updatePassword(password: String) =
        _uiState.update {
            val newState = it.copy(password = password, passwordError = AuthUiState.validatePassword(password))
            if (it.mode == AuthMode.Register) {
                newState.copy(confirmPasswordError = AuthUiState.validateConfirmPassword(it.confirmPassword, password))
            } else {
                newState
            }
        }

    fun updateConfirmPassword(confirm: String) =
        _uiState.update {
            it.copy(confirmPassword = confirm, confirmPasswordError = AuthUiState.validateConfirmPassword(confirm, it.password))
        }

    fun updateServerAddress(address: String) {
        cancelOidc()
        discoverOidcJob?.cancel()
        _oidcProviders.value = emptyList()
        _uiState.update { state ->
            val input = address.trim()
            val scheme = input.substringBefore("://", "").lowercase()
            val updated =
                when (scheme) {
                    "http", "https" -> state.copy(serverAddress = input.substringAfter("://"), serverUseTls = scheme == "https")
                    else -> state.copy(serverAddress = address)
                }
            updated.copy(
                serverError =
                    if ((scheme == "http" || scheme == "https") && updated.serverAddress.isBlank()) {
                        AuthValidationError.ServerInvalid
                    } else {
                        updated.serverValidationError()
                    },
            )
        }
    }

    fun updateServerProtocol(useTls: Boolean) {
        cancelOidc()
        discoverOidcJob?.cancel()
        _oidcProviders.value = emptyList()
        _uiState.update {
            val updated = it.copy(serverUseTls = useTls)
            updated.copy(serverError = updated.serverValidationError())
        }
    }

    private fun AuthUiState.resolveEndpoint(): NetworkConfig? =
        if (serverAddress.isBlank()) {
            serverEndpointProvider.current
        } else {
            val scheme = if (serverUseTls) "https" else "http"
            parseServerAddress("$scheme://${serverAddress.trim()}").getOrNull()
        }

    private fun AuthUiState.serverValidationError(): AuthValidationError? =
        if (resolveEndpoint() == null) AuthValidationError.ServerInvalid else null

    private var discoverOidcJob: Job? = null
    private var oidcJob: Job? = null
    private var oidcEndpoint: NetworkConfig? = null
    private var oidcHandoff: OidcHandoff? = null
    private val _oidcProviders = MutableStateFlow<List<OidcProviderInfo>>(emptyList())
    val oidcProviders = _oidcProviders.asStateFlow()
    private val _oidcBrowser = MutableStateFlow<String?>(null)
    val oidcBrowser = _oidcBrowser.asStateFlow()
    private val _oidcPending = MutableStateFlow(false)
    val oidcPending = _oidcPending.asStateFlow()

    fun loadOidcProviders() {
        discoverOidcJob?.cancel()
        val endpoint = _uiState.value.resolveEndpoint()?.takeIf { it.useTls }
        oidcEndpoint = endpoint
        _oidcProviders.value = emptyList()
        if (endpoint == null) return
        discoverOidcJob =
            viewModelScope.launch {
                try {
                    val providers = authRepository.oidcProviders(endpoint)
                    currentCoroutineContext().ensureActive()
                    if (endpoint == _uiState.value.resolveEndpoint()) _oidcProviders.value = providers
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _oidcProviders.value = emptyList()
                }
            }
    }

    fun startOidc(provider: String) {
        val endpoint = oidcEndpoint ?: return
        if (endpoint != _uiState.value.resolveEndpoint() || _uiState.value.mode != AuthMode.Login ||
            _uiState.value.screenState == AuthScreenState.Loading || _oidcProviders.value.none { it.id == provider }
        ) {
            return
        }
        cancelOidc()
        _uiState.update { it.copy(screenState = AuthScreenState.Loading) }
        oidcJob =
            viewModelScope.launch {
                try {
                    val handoff = authRepository.startOidc(endpoint, provider)
                    currentCoroutineContext().ensureActive()
                    if (endpoint != _uiState.value.resolveEndpoint()) {
                        clearOidcHandoff()
                        resetScreenState()
                        return@launch
                    }
                    oidcHandoff = handoff
                    _oidcPending.value = true
                    _oidcBrowser.value = handoff.browserUrl
                    _uiState.update { it.copy(screenState = AuthScreenState.Idle) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.update { it.copy(screenState = AuthScreenState.Error(getLocaleStrings().oidcStartFailed)) }
                }
            }
    }

    fun onOidcBrowserOpenFailed() {
        if (oidcHandoff == null || _uiState.value.screenState == AuthScreenState.Loading) return
        _uiState.update { it.copy(screenState = AuthScreenState.Error(getLocaleStrings().oidcBrowserFailed)) }
    }

    fun cancelOidc() {
        val wasRunning = oidcJob?.isActive == true
        oidcJob?.cancel()
        oidcJob = null
        clearOidcHandoff()
        if (wasRunning && _uiState.value.screenState == AuthScreenState.Loading) resetScreenState()
    }

    private fun clearOidcHandoff() {
        oidcHandoff = null
        _oidcBrowser.value = null
        _oidcPending.value = false
    }

    fun redeemOidc(rawCode: String) {
        val handoff = oidcHandoff ?: return
        val code = rawCode.trim()
        if (handoff.endpoint != _uiState.value.resolveEndpoint() || _uiState.value.mode != AuthMode.Login ||
            _uiState.value.screenState == AuthScreenState.Loading || !isOidcCompletionCode(code)
        ) {
            return
        }
        if (handoff.isExpired()) {
            clearOidcHandoff()
            _uiState.update { it.copy(screenState = AuthScreenState.Error(getLocaleStrings().oidcExpired)) }
            return
        }
        _uiState.update { it.copy(screenState = AuthScreenState.Loading) }
        oidcJob =
            viewModelScope.launch {
                val result = authRepository.redeemOidc(handoff, code)
                currentCoroutineContext().ensureActive()
                result
                    .onOk { user ->
                        clearOidcHandoff()
                        _uiState.update { it.copy(screenState = AuthScreenState.Success(user)) }
                    }.onErr { error ->
                        if (error == AuthError.OidcExpired) clearOidcHandoff()
                        _uiState.update { it.copy(screenState = AuthScreenState.Error(error.toMessage())) }
                    }
            }
    }

    fun resetScreenState() = _uiState.update { it.copy(screenState = AuthScreenState.Idle) }

    fun dismissError(error: AuthScreenState.Error) =
        _uiState.update {
            if (it.screenState == error) it.copy(screenState = AuthScreenState.Idle) else it
        }

    fun submit() {
        // The submit button reads the screen state captured at composition time, so two taps
        // inside one frame would both pass the UI guard. Reject the duplicate here.
        if (_uiState.value.screenState is AuthScreenState.Loading) return
        log.info { "[AuthViewModel]: submit()" }
        if (!validateAll()) return
        cancelOidc()

        val s = _uiState.value
        log.info { "[AuthViewModel]: submitting mode=${s.mode}" }

        // Fail fast on an unparseable address before entering Loading, so the
        // double-submit guard and the UI spinner stay synchronous.
        val endpoint = s.resolveEndpoint()
        if (endpoint == null) {
            _uiState.update {
                it.copy(
                    serverError = AuthValidationError.ServerInvalid,
                    screenState = AuthScreenState.Idle,
                )
            }
            return
        }
        _uiState.update { it.copy(screenState = AuthScreenState.Loading) }

        viewModelScope.launch {
            val result =
                when (s.mode) {
                    AuthMode.Login -> authRepository.login(s.email, s.password, endpoint)
                    AuthMode.Register -> authRepository.register(s.name, s.email, s.password, endpoint)
                }

            result
                .onOk { user ->
                    _uiState.update { it.copy(screenState = AuthScreenState.Success(user)) }
                }.onErr { error ->
                    log.info { "[AuthViewModel]: error -> $error" }
                    _uiState.update { it.copy(screenState = AuthScreenState.Error(error.toMessage())) }
                }
        }
    }

    private fun validateAll(): Boolean {
        _uiState.update { s ->
            s.copy(
                nameError = if (s.mode == AuthMode.Register) AuthUiState.validateName(s.name) else null,
                emailError = AuthUiState.validateEmail(s.email),
                passwordError = AuthUiState.validatePassword(s.password),
                confirmPasswordError =
                    if (s.mode == AuthMode.Register) {
                        AuthUiState.validateConfirmPassword(s.confirmPassword, s.password)
                    } else {
                        null
                    },
            )
        }
        return _uiState.value.canSubmit
    }

    private fun AuthError.toMessage(): String {
        val strings = getLocaleStrings()
        return when (this) {
            AuthError.InvalidCredentials -> strings.authInvalidCredentials
            AuthError.UserAlreadyExists -> strings.authUserExists
            AuthError.WeakPassword -> strings.authWeakPassword
            AuthError.AccountBanned -> strings.authAccountBanned
            AuthError.OidcExpired -> strings.oidcExpired
            AuthError.OidcRejected -> strings.oidcRejected
            else -> strings.authOperationFailed
        }
    }
}
