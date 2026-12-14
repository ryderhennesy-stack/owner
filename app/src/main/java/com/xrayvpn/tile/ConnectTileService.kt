package com.xrayvpn.tile

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.xrayvpn.service.VpnState
import com.xrayvpn.service.VpnStateBus
import com.xrayvpn.service.XrayVpnService
import com.xrayvpn.ui.MainActivity

class ConnectTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val state = VpnStateBus.state.value
        if (state is VpnState.Connected || state is VpnState.Connecting || state is VpnState.Disconnecting) {
            XrayVpnService.stop(applicationContext)
            return
        }
        if (VpnService.prepare(this) == null) {
            XrayVpnService.start(this)
        } else {
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this,
                        0,
                        intent,
                        android.app.PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val state = VpnStateBus.state.value
        val active = state is VpnState.Connected || state is VpnState.Connecting
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = when (state) {
            is VpnState.Connected -> state.remark
            VpnState.Connecting -> getString(com.xrayvpn.R.string.connecting)
            VpnState.Disconnecting -> getString(com.xrayvpn.R.string.disconnecting)
            is VpnState.Error -> getString(com.xrayvpn.R.string.retry)
            else -> getString(com.xrayvpn.R.string.disconnected)
        }
        tile.updateTile()
    }
}
