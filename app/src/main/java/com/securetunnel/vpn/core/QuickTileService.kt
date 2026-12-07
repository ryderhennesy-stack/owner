package com.securetunnel.vpn.core

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.securetunnel.vpn.R
import com.securetunnel.vpn.data.ProfileStore

class QuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        when (VpnStateBus.state.value.status) {
            VpnStatus.CONNECTED, VpnStatus.CONNECTING -> VpnTunnelService.stop(this)
            else -> {
                val prepare = VpnService.prepare(this)
                if (prepare == null) {
                    VpnTunnelService.start(this)
                } else {
                    prepare.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startActivityAndCollapse(
                            PendingIntent.getActivity(
                                this, 0, prepare,
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(prepare)
                    }
                }
            }
        }
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val state = VpnStateBus.state.value
        tile.state = if (state.status == VpnStatus.CONNECTED) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (state.status == VpnStatus.CONNECTED) {
            ProfileStore.getSelected()?.displayName ?: getString(R.string.app_name)
        } else {
            getString(R.string.btn_connect)
        }
        tile.updateTile()
    }
}
