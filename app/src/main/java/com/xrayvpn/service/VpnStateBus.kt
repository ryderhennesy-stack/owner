package com.xrayvpn.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class VpnState {
    data object Idle : VpnState()
    data object Connecting : VpnState()
    data class Connected(
        val remark: String,
        val connectedAt: Long = System.currentTimeMillis(),
    ) : VpnState()
    data class Error(val message: String) : VpnState()
    data object Disconnecting : VpnState()
}

object VpnStateBus {
    private val mutable = MutableStateFlow<VpnState>(VpnState.Idle)
    val state: StateFlow<VpnState> = mutable.asStateFlow()

    fun set(state: VpnState) {
        mutable.value = state
    }
}
