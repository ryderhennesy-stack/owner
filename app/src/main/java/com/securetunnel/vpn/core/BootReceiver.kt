package com.securetunnel.vpn.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.securetunnel.vpn.data.ProfileStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!ProfileStore.isAutoConnect()) return
        if (ProfileStore.getSelected() == null) return
        if (VpnStateBus.state.value.status != VpnStatus.DISCONNECTED) return
        runCatching {
            val prepare = android.net.VpnService.prepare(context)
            if (prepare == null) {
                VpnTunnelService.start(context)
            }
        }
    }
}
