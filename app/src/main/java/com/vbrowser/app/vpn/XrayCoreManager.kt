package com.vbrowser.app.vpn

import android.content.Context
import android.util.Log
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object XrayCoreManager {

    private val initialized = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    private var controller: CoreController? = null

    @Volatile
    var lastStatusMessage: String? = null
        private set

    @Synchronized
    fun start(context: Context, configJson: String, onStatus: (Int, String) -> Unit): Boolean {
        lastStatusMessage = null
        return try {
            if (initialized.compareAndSet(false, true)) {
                Seq.setContext(context.applicationContext)
                Libv2ray.initCoreEnv(context.filesDir.absolutePath, UUID.randomUUID().toString())
            }
            stop()
            val handler = object : CoreCallbackHandler {
                override fun startup(): Long = 0

                override fun shutdown(): Long = 0

                override fun onEmitStatus(level: Long, message: String?): Long {
                    val text = message ?: return 0
                    Log.i(TAG, text)
                    if (level.toInt() > 0 || !text.startsWith("Started")) {
                        lastStatusMessage = text
                    }
                    onStatus(level.toInt(), text)
                    return 0
                }
            }
            val newController = Libv2ray.newCoreController(handler)
            controller = newController
            running.set(true)
            newController.startLoop(configJson, 0)
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Xray core failed to start", e)
            val reason = e.message?.takeIf { it.isNotBlank() }
                ?: (e.javaClass.simpleName + if (e.cause?.message != null) ": " + e.cause?.message else "")
            lastStatusMessage = reason
            onStatus(1, reason)
            running.set(false)
            false
        }
    }

    @Synchronized
    fun stop() {
        val wasRunning = running.getAndSet(false)
        val current = controller
        controller = null
        if (!wasRunning || current == null) return
        try {
            current.stopLoop()
        } catch (e: Exception) {
            Log.e(TAG, "Xray core failed to stop cleanly", e)
        }
    }

    fun isRunning(): Boolean = running.get()

    private const val TAG = "XrayCoreManager"
}
