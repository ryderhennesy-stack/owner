package app.siberia.vpn.bg

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.net.TrafficStats
import android.os.Process
import androidx.core.content.ContextCompat
import app.siberia.engine.check.TcpPinger
import app.siberia.vpn.data.AstraCoreAdapter
import app.siberia.vpn.data.ProfileRepository
import app.siberia.vpn.data.SettingsStore
import com.vbrowser.vpnclient.vpn.ConnectionLog
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.VpnConfig
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnTunnelService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Мост между Compose-UI (VpnState) и ядром Astra (VpnTunnelService):
 * конвертирует профиль движка в Xray-профиль, пишет VpnConfig и
 * транслирует broadcast-состояния ядра в StateFlow.
 */
object VpnController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var bridgeRegistered = false
    private var samplerJob: Job? = null

    fun start(context: Context) {
        val appContext = context.applicationContext
        val profiles = ProfileRepository.load(appContext)
        if (profiles.isEmpty()) {
            VpnState.setMessage("Нет серверов. Добавьте ссылку или подписку")
            return
        }
        val settings = SettingsStore.load(appContext)
        scope.launch {
            var selectedId = settings.selectedProfileId
            if (settings.autoSelectBest && profiles.size > 1) {
                val results = TcpPinger.pingAll(profiles, timeoutMs = 1500)
                TcpPinger.best(results)?.let { best ->
                    selectedId = best
                    ServerPinger.publish(results)
                }
            }
            val selected = profiles.firstOrNull { it.id == selectedId } ?: profiles.first()
            val conversion = AstraCoreAdapter.convert(selected)
            val xray = conversion.profile
            if (xray == null) {
                VpnState.setStatus(VpnStatus.DISCONNECTED)
                VpnState.setMessage(conversion.unsupportedReason ?: "Профиль не поддерживается")
                return@launch
            }
            VpnConfigStore.save(
                appContext,
                VpnConfig(
                    mode = VpnConfig.MODE_XRAY,
                    profilesJson = ProfileStorage.toJson(listOf(xray)),
                    selectedProfile = 0,
                ),
            )
            ConnectionLog.log(appContext, "Подключение к «${selected.name}» (${selected.protocol.name})")
            VpnState.setStatus(VpnStatus.CONNECTING)
            VpnState.setMessage(null)
            val intent = Intent(appContext, VpnTunnelService::class.java)
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    fun stop(context: Context) {
        val appContext = context.applicationContext
        VpnState.setStatus(VpnStatus.DISCONNECTING)
        appContext.startService(
            Intent(appContext, VpnTunnelService::class.java).setAction(VpnTunnelService.ACTION_STOP),
        )
    }

    fun isPrepared(context: Context): Boolean = VpnService.prepare(context) == null

    /** Слушает состояния ядра и пишет их в VpnState. Вызывать один раз из Activity. */
    fun registerStateBridge(context: Context) {
        if (bridgeRegistered) return
        bridgeRegistered = true
        val appContext = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.getStringExtra(VpnTunnelService.EXTRA_STATE)) {
                    VpnTunnelService.STATE_CONNECTED -> {
                        VpnState.setStatus(VpnStatus.CONNECTED)
                        VpnState.setMessage(null)
                        startSpeedSampler()
                    }
                    VpnTunnelService.STATE_CONNECTING -> VpnState.setStatus(VpnStatus.CONNECTING)
                    VpnTunnelService.STATE_DISCONNECTED -> {
                        VpnState.setStatus(VpnStatus.DISCONNECTED)
                        VpnState.setMessage(intent.getStringExtra(VpnTunnelService.EXTRA_MESSAGE))
                        stopSpeedSampler()
                    }
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(VpnTunnelService.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    private fun startSpeedSampler() {
        if (samplerJob?.isActive == true) return
        samplerJob = scope.launch {
            var lastRx = TrafficStats.getUidRxBytes(Process.myUid())
            var lastTx = TrafficStats.getUidTxBytes(Process.myUid())
            while (isActive) {
                delay(1000)
                val rx = TrafficStats.getUidRxBytes(Process.myUid())
                val tx = TrafficStats.getUidTxBytes(Process.myUid())
                VpnState.setSpeed(
                    TrafficSpeed(
                        downBytesPerSecond = (rx - lastRx).coerceAtLeast(0),
                        upBytesPerSecond = (tx - lastTx).coerceAtLeast(0),
                    ),
                )
                lastRx = rx
                lastTx = tx
            }
        }
    }

    private fun stopSpeedSampler() {
        samplerJob?.cancel()
        samplerJob = null
        VpnState.setSpeed(TrafficSpeed())
    }
}
