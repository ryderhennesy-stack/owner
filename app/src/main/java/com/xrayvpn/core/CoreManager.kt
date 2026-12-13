package com.xrayvpn.core

import android.content.Context
import android.provider.Settings
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.util.concurrent.atomic.AtomicBoolean

object CoreManager {
    const val DELAY_FAILED = -1L

    private val envInitialized = AtomicBoolean(false)

    @Volatile
    private var controller: CoreController? = null

    fun initEnv(context: Context) {
        if (!envInitialized.compareAndSet(false, true)) return
        try {
            Seq.setContext(context.applicationContext)
            val assetPath = context.filesDir.apply { mkdirs() }.absolutePath
            val deviceId = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ANDROID_ID,
            ) ?: "xrayvpn"
            Libv2ray.initCoreEnv(assetPath, deviceId)
        } catch (e: Exception) {
            envInitialized.set(false)
            throw e
        }
    }

    fun coreVersion(): String = try {
        Libv2ray.checkVersionX()
    } catch (_: Exception) {
        "unknown"
    }

    fun measureOutboundDelay(config: String, testUrl: String): Long = try {
        Libv2ray.measureOutboundDelay(config, testUrl)
    } catch (_: Exception) {
        DELAY_FAILED
    }

    fun start(configJson: String, tunFd: Int, callback: CoreCallbackHandler): Boolean {
        synchronized(this) {
            if (controller != null) return true
            val c = Libv2ray.newCoreController(callback)
            c.startLoop(configJson, tunFd)
            if (!c.isRunning) {
                try {
                    c.stopLoop()
                } catch (_: Exception) {
                }
                return false
            }
            controller = c
            return true
        }
    }

    fun stop() {
        synchronized(this) {
            try {
                controller?.stopLoop()
            } catch (_: Exception) {
            }
            controller = null
        }
    }

    val isRunning: Boolean
        get() = synchronized(this) { controller?.isRunning == true }
}
