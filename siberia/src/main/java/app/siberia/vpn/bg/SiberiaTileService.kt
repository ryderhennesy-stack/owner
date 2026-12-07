package app.siberia.vpn.bg

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class SiberiaTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        when (VpnState.status.value) {
            VpnStatus.CONNECTED, VpnStatus.CONNECTING -> VpnController.stop(this)
            else -> {
                if (VpnController.isPrepared(this)) {
                    VpnController.start(this)
                }
            }
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val connected = VpnState.status.value == VpnStatus.CONNECTED
        tile.state = if (connected) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
