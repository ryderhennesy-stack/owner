package com.vbrowser.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.vbrowser.app.MainActivity
import com.vbrowser.app.R
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

class VpnTunnelService : VpnService() {

    private var tunnelInterface: ParcelFileDescriptor? = null
    private var tcpStack: TcpStack? = null
    private var udpRelay: UdpRelay? = null
    private val running = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            return START_NOT_STICKY
        }
        startTunnel(VpnConfigStore.load(this))
        return START_STICKY
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    private fun startTunnel(config: VpnConfig) {
        if (running.get()) stopTunnel()
        if (!running.compareAndSet(false, true)) return
        startAsForeground()
        updateState(STATE_CONNECTING)
        if (config.mode == VpnConfig.MODE_SOCKS5 && config.serverHost.isBlank()) {
            Log.e(TAG, "VPN server is not configured")
            stopTunnel()
            return
        }
        val vpnInterface = establishTunnel()
        if (vpnInterface == null) {
            stopTunnel()
            return
        }
        tunnelInterface = vpnInterface
        Thread {
            runTunnel(vpnInterface, config)
        }.apply {
            name = "vbrowser-tunnel"
            start()
        }
    }

    private fun establishTunnel(): ParcelFileDescriptor? = try {
        Builder()
            .setSession(getString(R.string.vpn_session_name))
            .setMtu(TUN_MTU)
            .addAddress("10.111.0.2", 32)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
            .addRoute("0.0.0.0", 0)
            .addDisallowedApplication(packageName)
            .setBlocking(true)
            .establish()
    } catch (e: Exception) {
        Log.e(TAG, "Failed to establish VPN interface", e)
        null
    }

    private fun runTunnel(vpnInterface: ParcelFileDescriptor, config: VpnConfig) {
        if (config.mode == VpnConfig.MODE_XRAY) {
            runCoreTunnel(vpnInterface, config)
            return
        }
        val output = FileOutputStream(vpnInterface.fileDescriptor)
        val input = FileInputStream(vpnInterface.fileDescriptor)
        val tunWriter = TunWriter { packet ->
            synchronized(output) {
                output.write(packet, 0, packet.size)
                output.flush()
            }
        }
        val tcp = TcpStack(this, config, tunWriter)
        val udp = UdpRelay(this, config, tunWriter)
        tcpStack = tcp
        udpRelay = udp
        updateState(STATE_CONNECTED)
        try {
            val buffer = ByteArray(MAX_PACKET_SIZE)
            while (running.get()) {
                val length = input.read(buffer)
                if (length < 0) break
                if (length < 20) continue
                dispatchPacket(buffer, length, tcp, udp)
            }
        } catch (e: IOException) {
            if (running.get()) Log.e(TAG, "Tunnel read failed", e)
        } finally {
            tcp.shutdown()
            udp.shutdown()
            stopTunnel()
        }
    }

    private fun runCoreTunnel(vpnInterface: ParcelFileDescriptor, config: VpnConfig) {
        val profile = resolveProfile(config)
        if (profile == null) {
            stopTunnel()
            return
        }
        var coreMessage: String? = null
        val configJson = ShareLinkParser.buildConfig(profile, XRAY_SOCKS_PORT, XRAY_HTTP_PORT, TUN_MTU)
        val started = XrayCoreManager.start(
            applicationContext,
            configJson,
            vpnInterface.fd
        ) { _, message ->
            coreMessage = message
            updateState(STATE_CONNECTING, message)
        }
        if (!started) {
            val reason = coreMessage ?: XrayCoreManager.lastStatusMessage
            val text = getString(R.string.vpn_error_core_start)
            updateState(STATE_DISCONNECTED, if (reason.isNullOrBlank()) text else text + "\n" + reason)
            stopTunnel()
            return
        }
        BrowserProxyController.enable(XRAY_HTTP_PORT)
        updateState(STATE_CONNECTED)
        try {
            while (running.get()) {
                Thread.sleep(1000)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            BrowserProxyController.disable()
            stopTunnel()
        }
    }

    private fun resolveProfile(config: VpnConfig): XrayProfile? {
        val stored = ProfileStorage.fromJson(config.profilesJson)
        if (stored.isNotEmpty()) {
            return stored.getOrNull(config.selectedProfile) ?: stored.first()
        }
        val link = config.xrayLink.trim()
        if (link.isEmpty()) {
            updateState(STATE_DISCONNECTED, getString(R.string.vpn_error_empty_link))
            return null
        }
        val profiles = if (link.startsWith("http://", true) || link.startsWith("https://", true)) {
            SubscriptionFetcher.fetch(link)
        } else {
            ShareLinkParser.parseAuto(link)
        }
        if (profiles.isEmpty()) {
            updateState(STATE_DISCONNECTED, getString(R.string.vpn_error_invalid_link))
        }
        return profiles.firstOrNull()
    }

    private fun dispatchPacket(buffer: ByteArray, length: Int, tcp: TcpStack, udp: UdpRelay) {
        if ((buffer[0].toInt() ushr 4) and 0x0F != 4) return
        val packet = Ip4Packet(buffer, length)
        when (packet.protocol) {
            PROTOCOL_TCP -> tcp.handleClientPacket(packet, TcpSegment(buffer, packet.transportOffset, packet.transportLength))
            PROTOCOL_UDP -> udp.handleClientPacket(packet, UdpSegment(buffer, packet.transportOffset, packet.transportLength))
        }
    }

    private fun stopTunnel() {
        val wasRunning = running.getAndSet(false)
        tcpStack?.shutdown()
        udpRelay?.shutdown()
        XrayCoreManager.stop()
        val vpnInterface = tunnelInterface
        tunnelInterface = null
        try {
            vpnInterface?.close()
        } catch (_: IOException) {
        }
        if (wasRunning) updateState(STATE_DISCONNECTED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vpn)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateState(state: String, message: String? = null) {
        val intent = Intent(ACTION_STATE_CHANGED)
            .setPackage(packageName)
            .putExtra(EXTRA_STATE, state)
            .putExtra(EXTRA_MESSAGE, message)
        sendBroadcast(intent)
    }

    companion object {
        private const val TAG = "VpnTunnelService"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "vbrowser_vpn"
        private const val MAX_PACKET_SIZE = 65535

        const val ACTION_START = "com.vbrowser.app.vpn.action.START"
        const val ACTION_STOP = "com.vbrowser.app.vpn.action.STOP"
        const val ACTION_STATE_CHANGED = "com.vbrowser.app.vpn.action.STATE_CHANGED"
        const val EXTRA_STATE = "state"
        const val EXTRA_MESSAGE = "message"

        private const val XRAY_SOCKS_PORT = 10808
        private const val XRAY_HTTP_PORT = 10809
        private const val TUN_MTU = 1500
        const val STATE_CONNECTING = "connecting"
        const val STATE_CONNECTED = "connected"
        const val STATE_DISCONNECTED = "disconnected"
    }
}
