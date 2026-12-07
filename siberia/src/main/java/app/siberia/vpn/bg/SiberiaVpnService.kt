package app.siberia.vpn.bg

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import app.siberia.engine.check.TcpPinger
import app.siberia.engine.config.SingboxConfigBuilder
import app.siberia.vpn.MainActivity
import app.siberia.vpn.R
import app.siberia.vpn.data.ProfileRepository
import app.siberia.vpn.data.SettingsStore
import go.Seq
import io.nekohasekai.libbox.BoxService
import io.nekohasekai.libbox.Libbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SiberiaVpnService : VpnService() {

    private var boxService: BoxService? = null
    private var tunFd: Int = -1

    override fun onCreate() {
        super.onCreate()
        Seq.setContext(applicationContext)
        runCatching {
            val setup = io.nekohasekai.libbox.SetupOptions().apply {
                basePath = filesDir.absolutePath
                workingPath = filesDir.absolutePath
                tempPath = cacheDir.absolutePath
            }
            io.nekohasekai.libbox.Libbox.setup(setup)
        }.onFailure { Log.w(TAG, "libbox setup failed", it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopService()
            return START_NOT_STICKY
        }
        startAsForeground(getString(R.string.status_connecting))
        VpnState.setStatus(VpnStatus.CONNECTING)
        MainScope().launch { startBox() }
        return START_STICKY
    }

    private suspend fun startBox() {
        val result = withContext(Dispatchers.IO) { runCatching { startService() } }
        result.onSuccess { connected ->
            if (connected) {
                VpnState.setStatus(VpnStatus.CONNECTED)
                VpnState.setMessage(null)
                updateForegroundNotification(getString(R.string.status_connected))
                TrafficMonitor.start(this@SiberiaVpnService)
            } else {
                stopService()
            }
        }.onFailure { error ->
            Log.e(TAG, "start failed", error)
            VpnState.setMessage(error.message ?: error.javaClass.simpleName)
            stopService()
        }
    }

    private fun startService(): Boolean {
        val profiles = ProfileRepository.load(this)
        if (profiles.isEmpty()) {
            VpnState.setMessage(getString(R.string.error_no_profiles))
            return false
        }
        val settings = SettingsStore.load(this)
        var selectedId = settings.selectedProfileId
        if (settings.autoSelectBest && profiles.size > 1) {
            val results = TcpPinger.pingAll(profiles, timeoutMs = 1500)
            TcpPinger.best(results)?.let { best ->
                selectedId = best
                ServerPinger.publish(results)
            }
        }
        val config = SingboxConfigBuilder.build(
            profiles,
            selectedId,
            settings.toEngineOptions(),
        )
        boxService?.let { runCatching { it.close() } }
        boxService = null
        if (tunFd != -1) {
            runCatching { ParcelFileDescriptor.fromFd(tunFd).close() }
            tunFd = -1
        }
        val service = Libbox.newService(config, BoxPlatformInterface(this))
        service.start()
        boxService = service
        return true
    }

    override fun onRevoke() {
        stopService()
        super.onRevoke()
    }

    private fun stopService() {
        TrafficMonitor.stop()
        VpnState.setStatus(VpnStatus.DISCONNECTING)
        val service = boxService
        boxService = null
        Thread {
            runCatching { service?.close() }
            if (tunFd != -1) {
                runCatching { ParcelFileDescriptor.fromFd(tunFd).close() }
                tunFd = -1
            }
            VpnState.setStatus(VpnStatus.DISCONNECTED)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }.start()
    }

    override fun onDestroy() {
        TrafficMonitor.stop()
        super.onDestroy()
    }

    private fun startAsForeground(text: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW),
            )
        }
        startForeground(NOTIFICATION_ID, buildNotification(text))
    }

    private fun updateForegroundNotification(text: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val TAG = "SiberiaVpn"
        private const val CHANNEL_ID = "siberia_vpn"
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "app.siberia.vpn.action.STOP"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, SiberiaVpnService::class.java))
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, SiberiaVpnService::class.java).setAction(ACTION_STOP),
            )
        }

        fun isPrepared(context: Context): Boolean = VpnService.prepare(context) == null
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!SettingsStore.load(context).autoConnect) return
        if (VpnService.prepare(context) != null) return
        if (ProfileRepository.load(context).isEmpty()) return
        SiberiaVpnService.start(context)
    }
}
