package com.securetunnel.vpn.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class VpnStatus { DISCONNECTED, CONNECTING, CONNECTED, STOPPING }

data class VpnUiState(
    val status: VpnStatus = VpnStatus.DISCONNECTED,
    val uplink: Long = 0,
    val downlink: Long = 0,
    val lastError: String? = null,
    val connectedSince: Long = 0
)

object VpnStateBus {
    private val _state = MutableStateFlow(VpnUiState())
    val state: StateFlow<VpnUiState> = _state

    fun update(transform: (VpnUiState) -> VpnUiState) {
        _state.value = transform(_state.value)
    }

    fun reset() {
        _state.value = VpnUiState()
    }
}
