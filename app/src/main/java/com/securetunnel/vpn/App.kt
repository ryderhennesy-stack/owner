package com.securetunnel.vpn

import android.app.Application
import com.securetunnel.vpn.core.XrayManager
import com.securetunnel.vpn.data.ProfileStore

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ProfileStore.init(this)
        XrayManager.initCoreEnv(filesDir.absolutePath)
    }
}
