package com.github.woodsmarshes.chat.feature.settings.ui

import androidx.lifecycle.viewModelScope
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionInfo
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.data.repository.DeviceSessionsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceSessionsViewModelTest {
    @Test
    fun cannotRevokeCurrentDeviceAndReloadsAfterRevokingOthers() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repo = FakeRepository()
            val vm = DeviceSessionsViewModel(repo)
            try {
                runCurrent()
                vm.confirm(1, DeviceRevocation.One(repo.current))
                vm.confirm(0, DeviceRevocation.Others)
                runCurrent()
                assertTrue(repo.revocations.isEmpty())

                vm.confirm(1, DeviceRevocation.One(repo.other))
                vm.confirm(1, DeviceRevocation.Others)
                runCurrent()
                assertEquals(listOf<DeviceRevocation>(DeviceRevocation.One(repo.other)), repo.revocations)
                assertEquals(
                    listOf(repo.current),
                    vm.state.value.sessions
                        ?.items
                        ?.map(AuthSessionInfo::id),
                )

                repo.hasOther = true
                vm.refresh()
                runCurrent()
                vm.confirm(1, DeviceRevocation.Others)
                runCurrent()
                assertEquals(DeviceRevocation.Others, repo.revocations.last())
                assertEquals(
                    listOf(repo.current),
                    vm.state.value.sessions
                        ?.items
                        ?.map(AuthSessionInfo::id),
                )
            } finally {
                vm.viewModelScope.cancel()
                Dispatchers.resetMain()
            }
        }

    @Test
    fun accountChangeClearsOldDevicesAndRejectsOldConfirmation() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repo = FakeRepository()
            val vm = DeviceSessionsViewModel(repo)
            try {
                runCurrent()
                repo.listGate = CompletableDeferred()
                vm.refresh()
                runCurrent()
                repo.activeGeneration.value = 2
                runCurrent()
                assertNull(vm.state.value.sessions)
                vm.confirm(1, DeviceRevocation.One(repo.other))
                repo.listGate?.complete(Unit)
                runCurrent()
                assertEquals(2L, vm.state.value.generation)
                assertTrue(repo.revocations.isEmpty())
            } finally {
                vm.viewModelScope.cancel()
                Dispatchers.resetMain()
            }
        }

    @Test
    fun refreshKeepsExistingSessionsWhileBusyAndPreservesThemOnFailure() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repo = FakeRepository()
            val vm = DeviceSessionsViewModel(repo)
            try {
                runCurrent()
                val loaded = assertNotNull(vm.state.value.sessions)
                repo.listGate = CompletableDeferred()
                vm.refresh()
                runCurrent()
                assertTrue(vm.state.value.busy)
                assertEquals(loaded, vm.state.value.sessions)

                repo.listError = IllegalStateException("refresh failed")
                repo.listGate?.complete(Unit)
                runCurrent()
                assertFalse(vm.state.value.busy)
                assertEquals(DeviceSessionsError.LOAD, vm.state.value.error)
                assertEquals(loaded, vm.state.value.sessions)
            } finally {
                vm.viewModelScope.cancel()
                Dispatchers.resetMain()
            }
        }

    @Test
    fun revokeFailurePreservesExistingSessions() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repo = FakeRepository()
            val vm = DeviceSessionsViewModel(repo)
            try {
                runCurrent()
                val loaded = assertNotNull(vm.state.value.sessions)
                repo.revokeError = IllegalStateException("revoke failed")
                vm.confirm(1, DeviceRevocation.One(repo.other))
                runCurrent()
                assertFalse(vm.state.value.busy)
                assertEquals(DeviceSessionsError.REVOKE, vm.state.value.error)
                assertEquals(loaded, vm.state.value.sessions)
            } finally {
                vm.viewModelScope.cancel()
                Dispatchers.resetMain()
            }
        }

    private class FakeRepository : DeviceSessionsRepository {
        override val activeGeneration = MutableStateFlow<Long?>(1)
        val current = Uuid.random()
        val other = Uuid.random()
        var hasOther = true
        var listGate: CompletableDeferred<Unit>? = null
        var listError: Exception? = null
        var revokeError: Exception? = null
        val revocations = mutableListOf<DeviceRevocation>()

        override suspend fun list(generation: Long): AuthSessionListResponse {
            listGate?.await()
            listError?.let { throw it }
            val items =
                buildList {
                    add(session(current, isCurrent = false))
                    if (hasOther) add(session(other, isCurrent = false))
                }
            return AuthSessionListResponse(items, current)
        }

        override suspend fun revoke(
            generation: Long,
            sessionId: Uuid,
        ) {
            revokeError?.let { throw it }
            revocations += DeviceRevocation.One(sessionId)
            hasOther = false
        }

        override suspend fun revokeOthers(generation: Long) {
            revokeError?.let { throw it }
            revocations += DeviceRevocation.Others
            hasOther = false
        }

        private fun session(
            id: Uuid,
            isCurrent: Boolean,
        ): AuthSessionInfo {
            val now = Instant.fromEpochSeconds(0)
            return AuthSessionInfo(id, null, null, null, now, now, now, null, isCurrent)
        }
    }
}
