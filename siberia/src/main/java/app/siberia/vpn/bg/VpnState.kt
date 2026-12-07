package app.siberia.vpn.bg

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class VpnStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
}

data class TrafficSpeed(
    val upBytesPerSecond: Long = 0,
    val downBytesPerSecond: Long = 0,
)

object VpnState {

    private val _status = MutableStateFlow(VpnStatus.DISCONNECTED)
    val status: StateFlow<VpnStatus> = _status

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _speed = MutableStateFlow(TrafficSpeed())
    val speed: StateFlow<TrafficSpeed> = _speed

    fun setStatus(value: VpnStatus) {
        _status.value = value
    }

    fun setMessage(value: String?) {
        _message.value = value
    }

    fun setSpeed(value: TrafficSpeed) {
        _speed.value = value
    }
}
