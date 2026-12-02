package com.vbrowser.vpnclient

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.vbrowser.vpnclient.vpn.ProfileStorage
import com.vbrowser.vpnclient.vpn.VpnConfigStore
import com.vbrowser.vpnclient.vpn.VpnSettings
import com.vbrowser.vpnclient.vpn.VpnTunnelService

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!VpnSettings.bootConnect(context)) return
        val config = VpnConfigStore.load(context)
        val hasProfile = ProfileStorage.fromJson(config.profilesJson).isNotEmpty() ||
            config.xrayLink.isNotBlank()
        if (!hasProfile && !VpnSettings.dnsOnlyMode(context)) return
        runCatching {
            val service = Intent(context, VpnTunnelService::class.java)
                .setAction(VpnTunnelService.ACTION_START)
                .putExtra(VpnTunnelService.EXTRA_DNS_ONLY, VpnSettings.dnsOnlyMode(context))
            ContextCompat.startForegroundService(context, service)
        }
    }
}
