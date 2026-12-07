package app.siberia.vpn.bg

import app.siberia.engine.check.TcpPinger
import app.siberia.engine.model.ServerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ServerCheckState(
    val checking: Boolean = false,
    val delays: Map<String, Int?> = emptyMap(),
)

object ServerPinger {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(ServerCheckState())
    val state: StateFlow<ServerCheckState> = _state

    fun checkAll(profiles: List<ServerProfile>) {
        if (_state.value.checking) return
        _state.value = _state.value.copy(checking = true)
        scope.launch {
            val results = withContext(Dispatchers.IO) { TcpPinger.pingAll(profiles, timeoutMs = 2500) }
            _state.value = ServerCheckState(checking = false, delays = results)
        }
    }

    fun publish(results: Map<String, Int?>) {
        _state.value = ServerCheckState(checking = false, delays = results)
    }

    fun bestId(): String? = TcpPinger.best(_state.value.delays)

    fun delayFor(id: String): Int? = _state.value.delays[id]
}
