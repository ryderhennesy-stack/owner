package com.securetunnel.vpn.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.securetunnel.vpn.R
import com.securetunnel.vpn.data.ProfileStore
import com.securetunnel.vpn.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import libv2ray.CoreCallbackHandler

class VpnTunnelService : VpnService(), LifecycleOwner {

    companion object {
        const val ACTION_START = "com.securetunnel.vpn.START"
        const val ACTION_STOP = "com.securetunnel.vpn.STOP"
        const val CHANNEL_ID = "vpn_status"
        const val NOTIFICATION_ID = 1001
        const val NOTIF_ACTION_STOP = "com.securetunnel.vpn.NOTIF_STOP"

        @Volatile
        var instance: VpnTunnelService? = null
            private set

        fun start(context: android.content.Context) {
            val intent = Intent(context, VpnTunnelService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: android.content.Context) {
            context.startService(Intent(context, VpnTunnelService::class.java).setAction(ACTION_STOP))
        }
    }

    private var tunInterface: ParcelFileDescriptor? = null
    private var statsJob: Job? = null
    private var startedAt = 0L

    private val coreCallback = object : CoreCallbackHandler {
        override fun startup(): Long {
            VpnStateBus.update { it.copy(status = VpnStatus.CONNECTED, lastError = null, connectedSince = SystemClock.elapsedRealtime()) }
            updateNotification()
            startStatsLoop()
            return 0
        }

        override fun shutdown(): Long {
            VpnStateBus.update { it.copy(status = VpnStatus.DISCONNECTED, connectedSince = 0) }
            updateNotification()
            return 0
        }

        override fun onEmitStatus(level: Long, message: String): Long = 0
    }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val serviceScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override fun onCreate() {
        super.onCreate()
        instance = this
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        when (intent?.action) {
            ACTION_START -> {
                makeForeground(getString(R.string.notif_connecting_title))
                if (VpnStateBus.state.value.status == VpnStatus.DISCONNECTED) {
                    startTunnel()
                }
            }
            ACTION_STOP, NOTIF_ACTION_STOP -> stopTunnel()
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    private fun startTunnel() {
        val profile = ProfileStore.getSelected()
        if (profile == null) {
            VpnStateBus.update { it.copy(status = VpnStatus.DISCONNECTED, lastError = getString(R.string.err_no_servers)) }
            stopSelf()
            return
        }
        VpnStateBus.update { it.copy(status = VpnStatus.CONNECTING, uplink = 0, downlink = 0, lastError = null) }
        updateNotification()
        startedAt = SystemClock.elapsedRealtime()

        serviceScope.launch {
            try {
                val ifaceName = withContext(Dispatchers.IO) { underlyingInterfaceName() }
                    ?: error(getString(R.string.err_no_active_network))
                val mtu = ProfileStore.getMtu()
                val config = withContext(Dispatchers.IO) {
                    XrayConfigBuilder.build(profile, mtu, ifaceName, ProfileStore.isRuDirect())
                }
                val tun = withContext(Dispatchers.Main) { establishTun(profile, mtu, config.contains("::")) }
                    ?: error("establish() returned null")
                tunInterface = tun
                XrayManager.createController(coreCallback)
                val result = XrayManager.start(config, tun.fd)
                if (result.isFailure) {
                    throw result.exceptionOrNull() ?: error("start failed")
                }
            } catch (e: Exception) {
                VpnStateBus.update {
                    it.copy(status = VpnStatus.DISCONNECTED, lastError = getString(R.string.err_connect_failed, e.message ?: e.javaClass.simpleName))
                }
                cleanup()
                stopSelf()
            }
        }
    }

    private fun establishTun(profile: com.securetunnel.vpn.data.ServerProfile, mtu: Int, includeV6: Boolean): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("SecureTunnel")
            .setMtu(mtu)
            .addAddress("26.26.26.1", 24)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
            .addRoute("0.0.0.0", 0)
        if (includeV6) {
            runCatching {
                builder.addAddress("fd26:2626::1", 126)
                builder.addRoute("::", 0)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val addr = java.net.InetAddress.getByName(profile.address)
                if (!addr.isLoopbackAddress) {
                    builder.excludeRoute(android.net.IpPrefix(addr, if (addr.address.size == 4) 32 else 128))
                }
            }
        }
        ProfileStore.getExcludedApps().forEach { pkg ->
            runCatching { builder.addDisallowedApplication(pkg) }
        }
        return builder.establish()
    }

    private fun underlyingInterfaceName(): String? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        val network: Network = cm.activeNetwork ?: return null
        val props: LinkProperties? = cm.getLinkProperties(network)
        val name = props?.interfaceName
        return if (name.isNullOrBlank() || name.startsWith("tun") || name.startsWith("ppp")) null else name
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            while (true) {
                delay(2000)
                if (VpnStateBus.state.value.status != VpnStatus.CONNECTED) continue
                val raw = XrayManager.queryTraffic()
                if (raw.isBlank()) continue
                var up = 0L
                var down = 0L
                for (entry in raw.split(";")) {
                    if (entry.isBlank()) continue
                    val parts = entry.split(",")
                    if (parts.size < 3) continue
                    val value = parts[2].toLongOrNull() ?: continue
                    when (parts[1]) {
                        "uplink" -> up += value
                        "downlink" -> down += value
                    }
                }
                if (up > 0 || down > 0) {
                    VpnStateBus.update {
                        it.copy(uplink = it.uplink + up, downlink = it.downlink + down)
                    }
                    updateNotification()
                }
            }
        }
    }

    private fun stopTunnel() {
        if (VpnStateBus.state.value.status == VpnStatus.DISCONNECTED) {
            cleanup()
            stopSelf()
            return
        }
        VpnStateBus.update { it.copy(status = VpnStatus.STOPPING) }
        serviceScope.launch(Dispatchers.IO) {
            statsJob?.cancel()
            XrayManager.stop()
            cleanup()
            withContext(Dispatchers.Main) {
                VpnStateBus.update { it.copy(status = VpnStatus.DISCONNECTED) }
                stopSelf()
            }
        }
    }

    private fun cleanup() {
        runCatching { tunInterface?.close() }
        tunInterface = null
        XrayManager.stop()
        instance = null
    }

    override fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        statsJob?.cancel()
        serviceScope.cancel()
        runCatching { tunInterface?.close() }
        tunInterface = null
        XrayManager.stop()
        instance = null
        super.onDestroy()
    }

    private fun makeForeground(title: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForeground(NOTIFICATION_ID, buildNotification(title))
        } else {
            startForeground(NOTIFICATION_ID, buildNotification(title))
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VpnTunnelService::class.java).setAction(NOTIF_ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val state = VpnStateBus.state.value
        val text = if (state.status == VpnStatus.CONNECTED) {
            "↑ ${formatBytes(state.uplink)}  ↓ ${formatBytes(state.downlink)}"
        } else {
            getString(R.string.status_connecting)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.notif_action_disconnect), stop)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val title = when (VpnStateBus.state.value.status) {
            VpnStatus.CONNECTED -> getString(R.string.notif_connected_title)
            VpnStatus.CONNECTING, VpnStatus.STOPPING -> getString(R.string.notif_connecting_title)
            VpnStatus.DISCONNECTED -> getString(R.string.notif_disconnected_title)
        }
        nm.notify(NOTIFICATION_ID, buildNotification(title))
    }

    private fun formatBytes(bytes: Long): String {
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024 && idx < units.size - 1) {
            value /= 1024
            idx++
        }
        return String.format(java.util.Locale.US, "%.1f %s", value, units[idx])
    }
}
