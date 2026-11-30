package com.vbrowser.app.vpn

import android.util.Log
import android.webkit.WebViewFeature
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object BrowserProxyController {

    private val executor = Executors.newSingleThreadExecutor()
    private val enabled = AtomicBoolean(false)

    fun enable(port: Int) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        if (!enabled.compareAndSet(false, true)) return
        try {
            val config = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:$port")
                .build()
            ProxyController.getInstance().setProxyOverride(config, executor) { }
        } catch (e: Exception) {
            enabled.set(false)
            Log.e(TAG, "Failed to set WebView proxy override", e)
        }
    }

    fun disable() {
        if (!enabled.getAndSet(false)) return
        try {
            ProxyController.getInstance().clearProxyOverride(executor) { }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear WebView proxy override", e)
        }
    }

    private const val TAG = "BrowserProxyController"
}
