package com.github.woodsmarshes.chat.feature.auth.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.ArcMode
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.network.api.rest.isOidcCompletionCode
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenu
import com.github.woodsmarshes.chat.core.ui.components.AppDropdownMenuItem
import com.github.woodsmarshes.chat.core.ui.components.AppTabRow
import com.github.woodsmarshes.chat.core.ui.components.AppTextField
import com.github.woodsmarshes.chat.core.ui.components.ButtonSize
import com.github.woodsmarshes.chat.core.ui.components.ButtonStyle
import com.github.woodsmarshes.chat.core.ui.components.ChatAppButton
import com.github.woodsmarshes.chat.core.ui.components.ChatAppCard
import com.github.woodsmarshes.chat.core.ui.components.ScreenEdgeGlow
import com.github.woodsmarshes.chat.core.ui.components.feedback.AppSnackbarHost
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.utils.rememberScreenCornerRadius
import com.github.woodsmarshes.chat.feature.auth.model.AuthMode
import com.github.woodsmarshes.chat.feature.auth.model.AuthScreenState
import com.github.woodsmarshes.chat.feature.auth.model.AuthUiState
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AuthScreen(
    modifier: Modifier = Modifier,
    viewModel: AuthViewModel = koinViewModel(),
    windowSizeClass: WindowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val providers by viewModel.oidcProviders.collectAsStateWithLifecycle()
    val browser by viewModel.oidcBrowser.collectAsStateWithLifecycle()
    val pending by viewModel.oidcPending.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(uiState.serverAddress, uiState.serverUseTls) {
        kotlinx.coroutines.delay(350)
        viewModel.loadOidcProviders()
    }
    val oidcContent: @Composable () -> Unit = {
        browser?.let { url ->
            // Open from a user gesture so the browser does not block a new tab.
            TextButton(
                onClick = {
                    try {
                        uriHandler.openUri(url)
                    } catch (_: Exception) {
                        viewModel.onOidcBrowserOpenFailed()
                    }
                },
                enabled = uiState.screenState != AuthScreenState.Loading,
            ) { Text(LocalStrings.current.oidcOpenBrowser) }
        }
        OidcControls(
            providers,
            pending,
            uiState.screenState == AuthScreenState.Loading,
            viewModel::startOidc,
            viewModel::redeemOidc,
            viewModel::cancelOidc,
        )
    }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.screenState) {
        when (val state = uiState.screenState) {
            // Success intentionally has no side effect here: the persisted
            // token flips the app-level session flow, which swaps this screen
            // out for the authenticated content.
            is AuthScreenState.Error -> {
                snackbarHostState.showSnackbar(state.message)
                viewModel.dismissError(state)
            }

            else -> {}
        }
    }

    SharedTransitionLayout(modifier = modifier) {
        AuthScreenContent(
            uiState = uiState,
            windowSizeClass = windowSizeClass,
            onModeChange = viewModel::setMode,
            onNameChange = viewModel::updateName,
            onEmailChange = viewModel::updateEmail,
            onPasswordChange = viewModel::updatePassword,
            onConfirmPasswordChange = viewModel::updateConfirmPassword,
            onServerAddressChange = viewModel::updateServerAddress,
            onServerProtocolChange = viewModel::updateServerProtocol,
            onSubmit = viewModel::submit,
            oidcContent = oidcContent,
            snackbarHostState = snackbarHostState,
            sharedTransitionScope = this,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AuthScreenContent(
    uiState: AuthUiState,
    windowSizeClass: WindowSizeClass,
    onModeChange: (AuthMode) -> Unit,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onServerAddressChange: (String) -> Unit,
    onServerProtocolChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    oidcContent: @Composable () -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    sharedTransitionScope: SharedTransitionScope,
) {
    // 使用 androidx.window.core.layout.WindowSizeClass 提供的断点判断方法
    // WIDTH_DP_MEDIUM_LOWER_BOUND = 600
    val isDesktopOrTablet =
        windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

    val brandingBoundsTransform =
        BoundsTransform { initialBounds, targetBounds ->
            keyframes {
                durationMillis = 320
                initialBounds at 0 using ArcMode.ArcAbove using FastOutSlowInEasing
                targetBounds at 320
            }
        }

    val formBoundsTransform =
        BoundsTransform { initialBounds, targetBounds ->
            keyframes {
                durationMillis = 320
                initialBounds at 0 using ArcMode.ArcBelow using FastOutSlowInEasing
                targetBounds at 320
            }
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            modifier = Modifier.fillMaxSize().imePadding(),
            targetState = isDesktopOrTablet,
            label = "Auth-LayoutTransition",
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith
                    fadeOut(animationSpec = tween(220))
            },
        ) { targetIsDesktopOrTablet ->

            if (targetIsDesktopOrTablet) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(0.8f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(48.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            with(sharedTransitionScope) {
                                AuthBrandingSection(
                                    modifier =
                                        Modifier
                                            .sharedBounds(
                                                sharedContentState = rememberSharedContentState(key = "branding_section"),
                                                animatedVisibilityScope = this@AnimatedContent,
                                                boundsTransform = brandingBoundsTransform,
                                                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                            ).skipToLookaheadSize(),
                                )
                            }
                        }
                        ChatAppCard(
                            modifier =
                                Modifier
                                    .weight(1.2f)
                                    .then(
                                        with(sharedTransitionScope) {
                                            Modifier
                                                .sharedBounds(
                                                    sharedContentState = rememberSharedContentState(key = "form_container"),
                                                    animatedVisibilityScope = this@AnimatedContent,
                                                    boundsTransform = formBoundsTransform,
                                                    resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                                )
                                        },
                                    ),
                            cornerRadius = 16.dp,
                        ) {
                            with(sharedTransitionScope) {
                                Box(modifier = Modifier.skipToLookaheadSize()) {
                                    AuthFormContent(
                                        uiState = uiState,
                                        onModeChange = onModeChange,
                                        onNameChange = onNameChange,
                                        onEmailChange = onEmailChange,
                                        onPasswordChange = onPasswordChange,
                                        onConfirmPasswordChange = onConfirmPasswordChange,
                                        onServerAddressChange = onServerAddressChange,
                                        onServerProtocolChange = onServerProtocolChange,
                                        onSubmit = onSubmit,
                                        oidcContent = oidcContent,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    with(sharedTransitionScope) {
                        AuthBrandingSection(
                            modifier =
                                Modifier
                                    .sharedBounds(
                                        sharedContentState = rememberSharedContentState(key = "branding_section"),
                                        animatedVisibilityScope = this@AnimatedContent,
                                        boundsTransform = brandingBoundsTransform,
                                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                    ).skipToLookaheadSize(),
                        )
                    }
                    Spacer(modifier = Modifier.height(32.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier =
                            Modifier.then(
                                with(sharedTransitionScope) {
                                    Modifier.sharedBounds(
                                        sharedContentState = rememberSharedContentState(key = "form_container"),
                                        animatedVisibilityScope = this@AnimatedContent,
                                        boundsTransform = formBoundsTransform,
                                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                                    )
                                },
                            ),
                    ) {
                        with(sharedTransitionScope) {
                            Box(modifier = Modifier.skipToLookaheadSize()) {
                                AuthFormContent(
                                    uiState = uiState,
                                    onModeChange = onModeChange,
                                    onNameChange = onNameChange,
                                    onEmailChange = onEmailChange,
                                    onPasswordChange = onPasswordChange,
                                    onConfirmPasswordChange = onConfirmPasswordChange,
                                    onServerAddressChange = onServerAddressChange,
                                    onServerProtocolChange = onServerProtocolChange,
                                    onSubmit = onSubmit,
                                    oidcContent = oidcContent,
                                )
                            }
                        }
                    }
                }
            }
        }
        // Keep the decorative overlay outside the form's IME-resized bounds.
        ScreenEdgeGlow(
            enabled = !isDesktopOrTablet && uiState.screenState == AuthScreenState.Loading,
            cornerRadius = rememberScreenCornerRadius(),
        )
        AppSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).imePadding(),
        )
    }
}

@Composable
private fun AuthBrandingSection(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Chat,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = LocalStrings.current.appName,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = LocalStrings.current.appTagline,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun AuthFormContent(
    uiState: AuthUiState,
    onModeChange: (AuthMode) -> Unit,
    onNameChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onServerAddressChange: (String) -> Unit,
    onServerProtocolChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    oidcContent: @Composable () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val onSubmitWithClearFocus: () -> Unit = {
        focusManager.clearFocus()
        onSubmit()
    }

    Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val strings = LocalStrings.current
        Text(
            text = if (uiState.mode == AuthMode.Login) strings.authWelcomeBack else strings.createAccount,
            style = MaterialTheme.typography.headlineSmall,
        )

        AppTabRow(
            tabs = listOf(strings.login, strings.register),
            selectedTabIndex = if (uiState.mode == AuthMode.Login) 0 else 1,
            onTabSelected = { index ->
                onModeChange(if (index == 0) AuthMode.Login else AuthMode.Register)
            },
            withContour = true,
        )

        val isLoading = uiState.screenState is AuthScreenState.Loading
        var protocolMenuExpanded by remember { mutableStateOf(false) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box {
                TextButton(
                    onClick = { protocolMenuExpanded = true },
                    enabled = !isLoading,
                ) {
                    Text(if (uiState.serverUseTls) "HTTPS" else "HTTP")
                    Icon(Icons.Default.ArrowDropDown, contentDescription = strings.serverProtocolLabel)
                }
                AppDropdownMenu(expanded = protocolMenuExpanded, onDismissRequest = { protocolMenuExpanded = false }) {
                    AppDropdownMenuItem(text = "HTTPS", onClick = {
                        onServerProtocolChange(true)
                        protocolMenuExpanded = false
                    })
                    AppDropdownMenuItem(text = "HTTP", onClick = {
                        onServerProtocolChange(false)
                        protocolMenuExpanded = false
                    })
                }
            }
            AppTextField(
                value = uiState.serverAddress,
                onValueChange = onServerAddressChange,
                label = strings.serverAddressLabel,
                modifier = Modifier.weight(1f),
                enabled = !isLoading,
                isError = uiState.serverError != null,
                errorText = uiState.serverError?.localizedMessage(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            )
        }
        if (uiState.serverAddress.isBlank()) {
            Text(text = strings.serverAddressPlaceholder, style = MaterialTheme.typography.bodySmall)
        } else if (!uiState.serverUseTls) {
            Text(text = strings.serverHttpWarning, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(modifier = Modifier.height(8.dp))

        AnimatedContent(
            targetState = uiState.mode,
            transitionSpec = {
                if (targetState == AuthMode.Register) {
                    (
                        slideInHorizontally { width -> width / 2 } +
                            fadeIn(animationSpec = tween(300))
                    ) togetherWith
                        (
                            slideOutHorizontally { width -> -width / 2 } +
                                fadeOut(animationSpec = tween(300))
                        )
                } else {
                    (
                        slideInHorizontally { width -> -width / 2 } +
                            fadeIn(animationSpec = tween(300))
                    ) togetherWith
                        (
                            slideOutHorizontally { width -> width / 2 } +
                                fadeOut(animationSpec = tween(300))
                        )
                }.using(
                    SizeTransform(clip = true),
                )
            },
            label = "FormFieldsTransition",
        ) { mode ->
            val strings = LocalStrings.current
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                var passwordVisible by rememberSaveable { mutableStateOf(false) }
                var confirmPasswordVisible by rememberSaveable { mutableStateOf(false) }
                if (mode == AuthMode.Login) {
                    AppTextField(
                        value = uiState.email,
                        onValueChange = onEmailChange,
                        label = strings.emailLabel,
                        modifier = Modifier.fillMaxWidth(),
                        isError = uiState.emailError != null,
                        errorText = uiState.emailError?.localizedMessage(),
                        leadingIcon = { Icon(Icons.Default.Email, null) },
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onNext = {
                                    focusManager.moveFocus(FocusDirection.Down)
                                },
                            ),
                    )

                    AppTextField(
                        value = uiState.password,
                        onValueChange = onPasswordChange,
                        label = strings.passwordLabel,
                        modifier = Modifier.fillMaxWidth(),
                        isError = uiState.passwordError != null,
                        errorText = uiState.passwordError?.localizedMessage(),
                        leadingIcon = { Icon(Icons.Default.Lock, null) },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector =
                                        if (passwordVisible) {
                                            Icons.Default.Visibility
                                        } else {
                                            Icons.Default.VisibilityOff
                                        },
                                    contentDescription = if (passwordVisible) strings.hidePasswordCd else strings.showPasswordCd,
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onDone = { if (uiState.canSubmit) onSubmitWithClearFocus() },
                            ),
                    )
                } else {
                    AppTextField(
                        value = uiState.name,
                        onValueChange = onNameChange,
                        label = strings.nameLabel,
                        modifier = Modifier.fillMaxWidth(),
                        isError = uiState.nameError != null,
                        errorText = uiState.nameError?.localizedMessage(),
                        leadingIcon = { Icon(Icons.Default.Person, null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions =
                            KeyboardActions(
                                onNext = {
                                    focusManager.moveFocus(FocusDirection.Down)
                                },
                            ),
                    )

                    AppTextField(
                        value = uiState.email,
                        onValueChange = onEmailChange,
                        label = strings.emailLabel,
                        modifier = Modifier.fillMaxWidth(),
                        isError = uiState.emailError != null,
                        errorText = uiState.emailError?.localizedMessage(),
                        leadingIcon = { Icon(Icons.Default.Email, null) },
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onNext = {
                                    focusManager.moveFocus(FocusDirection.Down)
                                },
                            ),
                    )

                    AppTextField(
                        value = uiState.password,
                        onValueChange = onPasswordChange,
                        label = strings.passwordLabel,
                        modifier = Modifier.fillMaxWidth(),
                        isError = uiState.passwordError != null,
                        errorText = uiState.passwordError?.localizedMessage(),
                        leadingIcon = { Icon(Icons.Default.Lock, null) },
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (passwordVisible) strings.hidePasswordCd else strings.showPasswordCd,
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                    )

                    AppTextField(
                        value = uiState.confirmPassword,
                        onValueChange = onConfirmPasswordChange,
                        label = strings.confirmPasswordLabel,
                        modifier = Modifier.fillMaxWidth(),
                        isError = uiState.confirmPasswordError != null,
                        errorText = uiState.confirmPasswordError?.localizedMessage(),
                        leadingIcon = { Icon(Icons.Default.CheckCircle, null) },
                        trailingIcon = {
                            IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                                Icon(
                                    imageVector = if (confirmPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (confirmPasswordVisible) strings.hidePasswordCd else strings.showPasswordCd,
                                )
                            }
                        },
                        visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions =
                            KeyboardActions(onDone = {
                                if (uiState.canSubmit) onSubmitWithClearFocus()
                            }),
                    )
                }
            }
        }

        if (uiState.mode == AuthMode.Login) oidcContent()

        ChatAppButton(
            onClick = {
                if (uiState.screenState !is AuthScreenState.Loading) {
                    onSubmitWithClearFocus()
                }
            },
            label = if (uiState.mode == AuthMode.Login) strings.login else strings.createAccount,
            style = ButtonStyle.PRIMARY,
            size = ButtonSize.LG,
            enabled = uiState.canSubmit,
            isLoading = uiState.screenState is AuthScreenState.Loading,
            fullWidth = true,
        )
    }
}

@Composable
private fun com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.localizedMessage(): String {
    val strings = LocalStrings.current
    return when (this) {
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.NameEmpty -> strings.authNameEmpty
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.NameShort -> strings.authNameShort
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.NameLong -> strings.authNameLong
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.EmailEmpty -> strings.authEmailEmpty
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.PasswordEmpty -> strings.authPasswordEmpty
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.PasswordShort -> strings.authWeakPassword
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.ConfirmEmpty -> strings.authConfirmEmpty
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.PasswordMismatch -> strings.authPasswordMismatch
        com.github.woodsmarshes.chat.feature.auth.model.AuthValidationError.ServerInvalid -> strings.serverAddressInvalid
    }
}

@Composable
private fun OidcControls(
    providers: List<OidcProviderInfo>,
    pending: Boolean,
    busy: Boolean,
    onStart: (String) -> Unit,
    onRedeem: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val strings = LocalStrings.current
    var code by remember(pending) { mutableStateOf("") }
    if (pending) {
        AppTextField(value = code, onValueChange = { code = it.take(64) }, label = strings.oidcCompletionCode, enabled = !busy)
        TextButton(onClick = { onRedeem(code) }, enabled = !busy && isOidcCompletionCode(code.trim())) { Text(strings.oidcComplete) }
        TextButton(onClick = onCancel) { Text(strings.cancel) }
    } else {
        providers.forEach { provider ->
            TextButton(onClick = { onStart(provider.id) }, enabled = !busy) { Text("${strings.oidcContinueWith} ${provider.label}") }
        }
    }
}
