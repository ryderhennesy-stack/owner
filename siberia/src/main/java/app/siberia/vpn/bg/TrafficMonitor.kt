package app.siberia.vpn.bg

import android.content.Context
import app.siberia.vpn.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

object TrafficMonitor {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun start(context: Context) {
        stop()
        val settings = SettingsStore.load(context)
        val url = URL("http://127.0.0.1:${settings.clashApiPort}/traffic")
        job = scope.launch {
            while (isActive) {
                val speed = runCatching { pollTraffic(url) }.getOrNull()
                if (speed != null) {
                    VpnState.setSpeed(speed)
                }
                delay(1000)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        VpnState.setSpeed(TrafficSpeed())
    }

    private fun pollTraffic(url: URL): TrafficSpeed? {
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 2000
        connection.readTimeout = 3000
        connection.requestMethod = "GET"
        return try {
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.bufferedReader().readText()
            val obj = Json.parseToJsonElement(body).jsonObject
            val up = obj["up"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            val down = obj["down"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            TrafficSpeed(upBytesPerSecond = up, downBytesPerSecond = down)
        } finally {
            connection.disconnect()
        }
    }
}
