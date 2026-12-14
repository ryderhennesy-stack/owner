package com.xrayvpn

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import com.xrayvpn.data.ProfileStore
import com.xrayvpn.service.VpnState
import com.xrayvpn.service.VpnStateBus
import com.xrayvpn.service.XrayVpnService
import go.Seq
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class XrayApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Seq.setContext(this)
        registerWifiAutoConnect()
    }

    private fun registerWifiAutoConnect() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    appScope.launch {
                        maybeAutoConnect()
                    }
                }
            }
            cm.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
        }
    }

    private suspend fun maybeAutoConnect() {
        try {
            val settings = withContext(Dispatchers.IO) {
                ProfileStore.loadSettings(this@XrayApplication)
            }
            if (!settings.autoConnectWifi) return
            if (VpnStateBus.state.value !is VpnState.Idle) return
            if (VpnService.prepare(this@XrayApplication) != null) return
            XrayVpnService.start(this@XrayApplication)
        } catch (_: Exception) {
        }
    }
}
