package com.xrayvpn

import android.app.Application
import go.Seq

class XrayApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Seq.setContext(this)
    }
}
