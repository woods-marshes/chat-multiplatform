package com.github.woodsmarshes.chat.feature.auth.ui

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.woodsmarshes.chat.core.contract.dto.auth.OidcProviderInfo
import com.github.woodsmarshes.chat.core.data.repository.AuthRepository
import com.github.woodsmarshes.chat.core.model.User
import com.github.woodsmarshes.chat.core.model.error.AuthError
import com.github.woodsmarshes.chat.core.network.api.rest.OidcHandoff
import com.github.woodsmarshes.chat.core.network.ktor.NetworkConfig
import com.github.woodsmarshes.chat.core.network.ktor.ServerEndpointProvider
import com.github.woodsmarshes.chat.feature.auth.model.AuthMode
import com.github.woodsmarshes.chat.feature.auth.model.AuthScreenState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * The name and confirm-password fields are not rendered in Login mode, so a validation
     * error produced in Register mode can never be cleared again once the user switches back.
     * canSubmit treats any remaining error as a hard block, which used to disable the login
     * button for the rest of the session.
     */
    @Test
    fun switchingBackToLoginDropsRegisterOnlyValidationErrors() {
        val vm = AuthViewModel(FakeAuthRepository(), testEndpointProvider())

        vm.setMode(AuthMode.Register)
        vm.updateName("a")
        assertNotNull(vm.uiState.value.nameError, "a one character name must be rejected in Register mode")

        vm.updateEmail("user@example.com")
        vm.updatePassword("secret1")
        vm.updateConfirmPassword("secret1")

        vm.setMode(AuthMode.Login)

        assertNull(vm.uiState.value.nameError)
        assertNull(vm.uiState.value.confirmPasswordError)
        assertTrue(vm.uiState.value.canSubmit, "login must be submittable after switching back from Register")
    }

    @Test
    fun switchingBackToRegisterKeepsRegisterValidationErrors() {
        val vm = AuthViewModel(FakeAuthRepository(), testEndpointProvider())

        vm.setMode(AuthMode.Register)
        vm.updateName("a")
        vm.setMode(AuthMode.Login)
        vm.setMode(AuthMode.Register)

        assertNotNull(vm.uiState.value.nameError, "the name is still invalid, the error must be reported again")
        assertFalse(vm.uiState.value.canSubmit)
    }

    /**
     * The submit button reads the screen state captured at composition time, so two taps
     * inside one frame both reach [AuthViewModel.submit] while the first request is still in
     * flight. A standard dispatcher keeps that window open, which is what happens in the app
     * while the login call is waiting on the network.
     */
    @Test
    fun submittingTwiceOnlyAuthenticatesOnce() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = FakeAuthRepository()
            val vm = AuthViewModel(repository, testEndpointProvider())

            vm.updateEmail("user@example.com")
            vm.updatePassword("secret1")

            vm.submit()
            assertEquals(AuthScreenState.Loading, vm.uiState.value.screenState)
            vm.submit()

            advanceUntilIdle()

            assertEquals(1, repository.loginCalls.size, "a second tap must not start a second login request")
            assertEquals(AuthScreenState.Success(repository.user), vm.uiState.value.screenState)
        }

    @Test
    fun failedLoginUsesTheSelectedEndpointWithoutChangingTheCurrentServer() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val provider = testEndpointProvider()
            val repository = FakeAuthRepository().apply { loginResult = Err(AuthError.InvalidCredentials) }
            val vm = AuthViewModel(repository, provider)

            vm.updateServerAddress("other.example.com:8443")
            vm.updateEmail("user@example.com")
            vm.updatePassword("secret1")
            vm.submit()
            advanceUntilIdle()

            assertEquals(listOf(NetworkConfig("other.example.com", 8443, useTls = true)), repository.endpoints)
            assertEquals(NetworkConfig.forDevelopment(), provider.current)
            assertIs<AuthScreenState.Error>(vm.uiState.value.screenState)
        }

    @Test
    fun explicitlySelectingHttpDoesNotChangeTheHostOrPort() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = FakeAuthRepository()
            val vm = AuthViewModel(repository, testEndpointProvider())

            vm.updateServerAddress("[::1]:9051")
            vm.updateServerProtocol(false)
            vm.updateEmail("user@example.com")
            vm.updatePassword("secret1")
            vm.submit()
            advanceUntilIdle()

            assertEquals(listOf(NetworkConfig("::1", 9051, useTls = false)), repository.endpoints)
            assertIs<AuthScreenState.Success>(vm.uiState.value.screenState)
        }

    @Test
    fun authUiStateToStringRedactsPasswordFields() {
        val vm = AuthViewModel(FakeAuthRepository(), testEndpointProvider())
        val rawPassword = "MySuperSecretPassword!123"
        val rawConfirm = "MySuperSecretConfirm!456"

        vm.updateEmail("user@example.com")
        vm.updatePassword(rawPassword)
        vm.updateConfirmPassword(rawConfirm)

        val stateText = vm.uiState.value.toString()
        assertFalse(stateText.contains(rawPassword), "toString() must never leak password")
        assertFalse(stateText.contains(rawConfirm), "toString() must never leak confirmPassword")
        assertTrue(stateText.contains("<redacted>"))
    }

    @Test
    fun switchingServersCancelsTheOldOidcStartWithoutLeavingTheFormBusy() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = FakeAuthRepository()
            val vm = AuthViewModel(repository, testEndpointProvider())
            vm.updateServerAddress("first.example.test")
            vm.loadOidcProviders()
            runCurrent()
            vm.startOidc("test")
            vm.startOidc("test")
            runCurrent()
            assertEquals(1, repository.oidcStarts.size)
            assertEquals(AuthScreenState.Loading, vm.uiState.value.screenState)

            vm.updateServerAddress("second.example.test")
            vm.redeemOidc("a".repeat(43))
            vm.loadOidcProviders()
            runCurrent()
            assertTrue(repository.oidcStartCancelled)
            assertEquals(AuthScreenState.Idle, vm.uiState.value.screenState)
            assertNull(vm.oidcBrowser.value)
            assertFalse(vm.oidcPending.value)
            assertEquals(emptyList(), repository.oidcRedeems)
            vm.startOidc("test")
            runCurrent()
            assertEquals(listOf("first.example.test", "second.example.test"), repository.oidcStarts.map { it.host })
            vm.cancelOidc()
            runCurrent()
        }

    @Test
    fun savedEndpointLoadsIntoUiStateWhenProviderUpdatesAfterCreation() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val provider = testEndpointProvider()
            val vm = AuthViewModel(FakeAuthRepository(), provider)
            assertTrue(
                vm.uiState.value.serverAddress
                    .isEmpty(),
            )

            provider.applyCommitted(NetworkConfig("saved.example.test", 8443, useTls = true))
            runCurrent()

            assertEquals("saved.example.test:8443", vm.uiState.value.serverAddress)
            assertTrue(vm.uiState.value.serverUseTls)
            assertNull(vm.uiState.value.serverError)
        }

    private fun testEndpointProvider() = ServerEndpointProvider(NetworkConfig.forDevelopment()) { null }

    private class FakeAuthRepository : AuthRepository {
        val user =
            User(
                id = Uuid.parse("00000000-0000-0000-0000-000000000001"),
                username = "tester",
                email = "user@example.com",
                displayName = "Tester",
                avatarUrl = null,
                bio = null,
                createdAt = Instant.fromEpochMilliseconds(0),
                updatedAt = Instant.fromEpochMilliseconds(0),
                deletedAt = null,
            )

        val endpoints = mutableListOf<NetworkConfig>()
        val loginCalls = mutableListOf<Pair<String, String>>()

        var loginResult: Result<User, AuthError> = Ok(user)

        override val jwtToken: Flow<String?> = MutableStateFlow(null)

        override fun observeIsLoggedIn(): Flow<Boolean> = MutableStateFlow(false)

        override suspend fun login(
            email: String,
            password: String,
            endpoint: NetworkConfig,
        ): Result<User, AuthError> {
            endpoints += endpoint
            loginCalls += email to password
            return loginResult
        }

        override suspend fun register(
            username: String,
            email: String,
            password: String,
            endpoint: NetworkConfig,
        ): Result<User, AuthError> = Ok(user)

        val oidcStarts = mutableListOf<NetworkConfig>()
        val oidcRedeems = mutableListOf<OidcHandoff>()
        var oidcStartCancelled = false

        override suspend fun oidcProviders(endpoint: NetworkConfig) = listOf(OidcProviderInfo("test", "Test"))

        override suspend fun startOidc(
            endpoint: NetworkConfig,
            providerId: String,
        ): OidcHandoff {
            oidcStarts += endpoint
            try {
                awaitCancellation()
            } finally {
                oidcStartCancelled = true
            }
        }

        override suspend fun redeemOidc(
            handoff: OidcHandoff,
            completion: String,
        ): Result<User, AuthError> {
            oidcRedeems += handoff
            return Ok(user)
        }

        override suspend fun logout() = Unit

        override suspend fun tryAutoLogin(): Result<User, AuthError> = Ok(user)
    }
}
