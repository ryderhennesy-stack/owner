package com.vbrowser.vpnclient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnSettings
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
            setTileState(Tile.STATE_INACTIVE)
        } else {
            val profiles = ProfileStorage.fromJson(VpnConfigStore.load(applicationContext).profilesJson)
            if (profiles.isEmpty() && !VpnSettings.dnsOnlyMode(this)) {
                Toast.makeText(this, getString(R.string.toast_no_servers), Toast.LENGTH_SHORT).show()
                return
            }
            val intent = Intent(this, VpnTunnelService::class.java)
                .setAction(VpnTunnelService.ACTION_START)
                .putExtra(VpnTunnelService.EXTRA_DNS_ONLY, VpnSettings.dnsOnlyMode(this))
            runCatching {
                ContextCompat.startForegroundService(this, intent)
            }.onFailure { e ->
                Log.w(TAG, "Failed to start VPN from tile", e)
                Toast.makeText(this, getString(R.string.toast_start_failed), Toast.LENGTH_SHORT).show()
                return
            }
            setTileState(Tile.STATE_ACTIVE)
        }
    }

    private fun updateTile() {
        val running = try {
            XrayCoreManager.isRunning()
        } catch (_: Exception) {
            false
        }
        setTileState(if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE)
    }

    private fun setTileState(state: Int) {
        val tile = qsTile ?: return
        tile.state = state
        tile.updateTile()
    }

    companion object {
        private const val TAG = "VpnTileService"
    }
}
