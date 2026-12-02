package com.github.woodsmarshes.chat.feature.settings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.woodsmarshes.chat.core.contract.dto.auth.AuthSessionListResponse
import com.github.woodsmarshes.chat.core.data.repository.DeviceSessionsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal sealed interface DeviceRevocation {
    data class One(
        val id: Uuid,
    ) : DeviceRevocation

    data object Others : DeviceRevocation
}

internal enum class DeviceSessionsError { LOAD, REVOKE }

internal data class DeviceSessionsState(
    val generation: Long? = null,
    val sessions: AuthSessionListResponse? = null,
    val busy: Boolean = true,
    val error: DeviceSessionsError? = null,
)

internal class DeviceSessionsViewModel(
    private val repository: DeviceSessionsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DeviceSessionsState())
    val state = _state.asStateFlow()
    private var operation: Job? = null

    init {
        viewModelScope.launch {
            repository.activeGeneration.collect { generation ->
                operation?.cancel()
                _state.value = DeviceSessionsState(generation = generation, busy = generation != null)
                if (generation != null) launchOperation(generation, null)
            }
        }
    }

    fun refresh() {
        val current = _state.value
        if (current.busy) return
        current.generation?.let { launchOperation(it, null) }
    }

    fun confirm(
        generation: Long,
        action: DeviceRevocation,
    ) {
        val current = _state.value
        val list = current.sessions ?: return
        if (current.generation != generation || current.busy || current.error != null || list.currentSessionId == null) return
        val others = list.items.filterNot { it.isCurrent || it.id == list.currentSessionId }
        when (action) {
            is DeviceRevocation.One -> if (others.none { it.id == action.id }) return
            DeviceRevocation.Others -> if (others.isEmpty()) return
        }
        launchOperation(generation, action)
    }

    private fun launchOperation(
        generation: Long,
        action: DeviceRevocation?,
    ) {
        _state.value = _state.value.copy(busy = true, error = null)
        operation =
            viewModelScope.launch {
                if (action != null) {
                    try {
                        when (action) {
                            is DeviceRevocation.One -> repository.revoke(generation, action.id)
                            DeviceRevocation.Others -> repository.revokeOthers(generation)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        finish(generation, DeviceSessionsState(generation, busy = false, error = DeviceSessionsError.REVOKE))
                        return@launch
                    }
                }
                try {
                    val sessions = repository.list(generation)
                    finish(generation, DeviceSessionsState(generation, sessions, busy = false))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    finish(generation, DeviceSessionsState(generation, busy = false, error = DeviceSessionsError.LOAD))
                }
            }
    }

    private fun finish(
        generation: Long,
        result: DeviceSessionsState,
    ) {
        if (_state.value.generation == generation) _state.value = result
    }
}
