package app.siberia.vpn.bg

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import app.siberia.vpn.data.ProfileRepository
import app.siberia.vpn.data.SettingsStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!SettingsStore.load(context).autoConnect) return
        if (VpnService.prepare(context) != null) return
        if (ProfileRepository.load(context).isEmpty()) return
        VpnController.start(context)
    }
}
