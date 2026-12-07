package app.siberia.vpn.bg

import android.content.Context
import com.vbrowser.vpnclient.vpn.VpnSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

data class SpeedTestState(
    val running: Boolean = false,
    val mbps: Double? = null,
    val progressBytes: Long = 0,
    val error: String? = null,
)

object SpeedTester {

    private const val TEST_URL = "https://speed.cloudflare.com/__down?bytes=26214400"
    private const val MAX_DURATION_MS = 10_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(SpeedTestState())
    val state: StateFlow<SpeedTestState> = _state

    fun run(context: Context) {
        if (_state.value.running) return
        _state.value = SpeedTestState(running = true)
        val port = VpnSettings.effectiveSocksPort(context.applicationContext)
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { download(port) } }
            result.onSuccess { mbps ->
                _state.value = SpeedTestState(running = false, mbps = mbps)
            }.onFailure { error ->
                _state.value = SpeedTestState(
                    running = false,
                    mbps = _state.value.mbps,
                    error = error.message ?: "Ошибка теста скорости",
                )
            }
        }
    }

    private fun download(mixedPort: Int): Double {
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", mixedPort))
        val connection = URL(TEST_URL).openConnection(proxy) as java.net.HttpURLConnection
        connection.connectTimeout = 5000
        connection.readTimeout = 12_000
        connection.setRequestProperty("User-Agent", "SiberiaVPN/1.0")
        try {
            if (connection.responseCode !in 200..299) {
                error("HTTP ${connection.responseCode}")
            }
            val start = System.nanoTime()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            connection.inputStream.use { input ->
                while (true) {
                    if (System.nanoTime() - start > MAX_DURATION_MS * 1_000_000L) break
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    _state.value = _state.value.copy(progressBytes = total)
                }
            }
            val seconds = (System.nanoTime() - start) / 1_000_000_000.0
            if (total == 0L) error("Нет данных")
            return total * 8 / seconds / 1_000_000.0
        } finally {
            connection.disconnect()
        }
    }
}
