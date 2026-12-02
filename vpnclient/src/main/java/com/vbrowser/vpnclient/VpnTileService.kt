package com.vbrowser.vpnclient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnTunnelService
import com.vbrowser.vpnclient.vpn.XrayCoreManager

/**
 * Плитка в шторке уведомлений (Quick Settings): включение/выключение VPN одним касанием.
 */
class VpnTileService : TileService() {

    private var receiver: BroadcastReceiver? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
        val filter = IntentFilter(VpnTunnelService.ACTION_STATE_CHANGED)
        val observer = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                updateTile()
            }
        }
        receiver = observer
        runCatching { registerReceiver(observer, filter) }
    }

    override fun onStopListening() {
        receiver?.let { runCatching { unregisterReceiver(it) } }
        receiver = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val running = try {
            XrayCoreManager.isRunning()
        } catch (_: Exception) {
            false
        }
        if (running) {
            val intent = Intent(this, VpnTunnelService::class.java)
                .setAction(VpnTunnelService.ACTION_STOP)
            startService(intent)
            updateTileState(Tile.STATE_OFF)
        } else {
            val profiles = ProfileStorage.fromJson(VpnConfigStore.load(applicationContext).profilesJson)
            if (profiles.isEmpty()) {
                openMainActivity()
                return
            }
            val intent = Intent(this, VpnTunnelService::class.java)
                .setAction(VpnTunnelService.ACTION_START)
            runCatching {
                ContextCompat.startForegroundService(this, intent)
            }.onFailure { e ->
                Log.w(TAG, "Failed to start VPN from tile", e)
                openMainActivity()
                return
            }
            updateTileState(Tile.STATE_ON)
        }
    }

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityAndCollapseCompat(intent)
    }

    private fun startActivityAndCollapseCompat(intent: Intent) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = android.app.PendingIntent.getActivity(
                this,
                0,
                intent,
                android.app.PendingIntent.FLAG_IMMUTABLE
            )
            qsTile?.startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            qsTile?.startActivityAndCollapse(intent)
        }
    }

    private fun updateTile() {
        val running = try {
            XrayCoreManager.isRunning()
        } catch (_: Exception) {
            false
        }
        updateTileState(if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE)
    }

    private fun updateTileState(state: Int) {
        val tile = qsTile ?: return
        tile.state = state
        tile.updateTile()
    }

    companion object {
        private const val TAG = "VpnTileService"
    }
}
