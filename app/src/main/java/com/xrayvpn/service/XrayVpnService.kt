package com.xrayvpn.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.xrayvpn.R
import com.xrayvpn.core.CoreManager
import com.xrayvpn.core.XrayConfigBuilder
import com.xrayvpn.data.AppSettings
import com.xrayvpn.data.ProfileStore
import com.xrayvpn.model.Profile
import com.xrayvpn.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import libv2ray.CoreCallbackHandler
import java.io.File

class XrayVpnService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long {
            VpnStateBus.set(VpnState.Connected(currentProfile?.displayName ?: ""))
            return 0
        }

        override fun shutdown(): Long {
            val settings = try {
                ProfileStore.load(this@XrayVpnService).settings
            } catch (_: Exception) {
                AppSettings()
            }
            if (!suppressKill && settings.killSwitch && tunInterface != null) {
                engageKillSwitch()
            } else if (!suppressKill) {
                VpnStateBus.set(VpnState.Idle)
            }
            return 0
        }

        override fun onEmitStatus(code: Long, message: String?): Long = 0
    }

    @Volatile
    private var currentProfile: Profile? = null

    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var userDisconnected = false

    @Volatile
    private var suppressKill = false

    @Volatile
    private var reconnectAttempts = 0

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                userDisconnected = true
                disconnect()
                return START_NOT_STICKY
            }
            else -> {
                startVpnForeground(getString(R.string.connecting))
                scope.launch { connect() }
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        userDisconnected = true
        disconnect()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun connect() {
        userDisconnected = false
        try {
            val settings = ProfileStore.load(this).settings
            val profile = ProfileStore.selectedProfile(this)
            if (profile == null) {
                VpnStateBus.set(VpnState.Error(getString(R.string.error_no_server)))
                stopSelf()
                return
            }
            VpnStateBus.set(VpnState.Connecting)
            currentProfile = profile

            suppressKill = true
            CoreManager.stop()
            suppressKill = false
            try {
                tunInterface?.close()
            } catch (_: Exception) {
            }
            tunInterface = null

            val fd = establishTun(settings) ?: run {
                VpnStateBus.set(VpnState.Error(getString(R.string.error_vpn_permission)))
                stopSelf()
                return
            }
            tunInterface = fd

            CoreManager.initEnv(this)
            val logDir = File(filesDir, "logs").apply { mkdirs() }
            File(logDir, "access.log").delete()
            File(logDir, "error.log").delete()
            val config = XrayConfigBuilder.build(
                profile,
                tunEnabled = true,
                blockAds = settings.blockAds,
                bypassLan = settings.bypassLan,
                ipv6 = settings.ipv6,
                logDir = logDir.absolutePath,
                customDns = settings.customDns,
            )
            if (!CoreManager.start(config, fd.fd, callback)) {
                handleCoreFailure(settings)
                return
            }
            reconnectAttempts = 0
            startVpnForeground(getString(R.string.notification_connected, profile.displayName))
            VpnStateBus.set(VpnState.Connected(profile.displayName))
        } catch (e: Exception) {
            val settings = try {
                ProfileStore.load(this).settings
            } catch (_: Exception) {
                AppSettings()
            }
            VpnStateBus.set(VpnState.Error(e.message ?: e.javaClass.simpleName))
            if (settings.killSwitch && tunInterface != null) {
                engageKillSwitch()
            } else {
                disconnect()
            }
        }
    }

    private fun handleCoreFailure(settings: AppSettings) {
        val detail = CoreManager.lastError
        VpnStateBus.set(
            VpnState.Error(
                if (detail.isBlank()) getString(R.string.error_core_start)
                else getString(R.string.error_core_start) + ": " + detail,
            ),
        )
        if (settings.killSwitch && tunInterface != null) {
            engageKillSwitch()
        } else {
            disconnect()
        }
    }

    private fun engageKillSwitch() {
        val fd = tunInterface ?: run {
            disconnect()
            return
        }
        try {
            if (!CoreManager.isRunning) {
                suppressKill = true
                CoreManager.start(XrayConfigBuilder.buildKillSwitchConfig(), fd.fd, callback)
                suppressKill = false
            }
        } catch (_: Exception) {
            suppressKill = false
        }
        VpnStateBus.set(VpnState.Error(getString(R.string.kill_switch_active)))
        if (reconnectAttempts < MAX_RECONNECT_ATTEMPTS) {
            reconnectAttempts++
            scope.launch {
                delay(RECONNECT_DELAY_MS)
                connect()
            }
        }
    }

    private fun establishTun(settings: AppSettings): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(8500)
            .addAddress("26.26.26.1", 24)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
        if (settings.ipv6) {
            builder.addAddress("fdfe:dcba:9876::1", 126)
            builder.addRoute("::", 0)
        }
        try {
            when (settings.splitMode) {
                AppSettings.SPLIT_ONLY ->
                    settings.splitApps.forEach { pkg ->
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                AppSettings.SPLIT_EXCEPT -> {
                    settings.splitApps.forEach { pkg ->
                        runCatching { builder.addDisallowedApplication(pkg) }
                    }
                    builder.addDisallowedApplication(packageName)
                }
                else -> builder.addDisallowedApplication(packageName)
            }
        } catch (_: Exception) {
        }
        return builder.establish()
    }

    private fun disconnect() {
        val isError = VpnStateBus.state.value is VpnState.Error
        if (!isError) VpnStateBus.set(VpnState.Disconnecting)
        suppressKill = true
        CoreManager.stop()
        suppressKill = false
        try {
            tunInterface?.close()
        } catch (_: Exception) {
        }
        tunInterface = null
        currentProfile = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (!isError && VpnStateBus.state.value !is VpnState.Error) {
            VpnStateBus.set(VpnState.Idle)
        }
    }

    private fun startVpnForeground(text: String) {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_DISCONNECT = "com.xrayvpn.action.DISCONNECT"
        private const val CHANNEL_ID = "vpn"
        private const val NOTIFICATION_ID = 1
        private const val MAX_RECONNECT_ATTEMPTS = 3
        private const val RECONNECT_DELAY_MS = 3000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, XrayVpnService::class.java),
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, XrayVpnService::class.java).setAction(ACTION_DISCONNECT),
            )
        }
    }
}
