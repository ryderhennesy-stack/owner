package com.xrayvpn.core

import android.content.Context
import android.provider.Settings
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

object CoreManager {
    const val DELAY_FAILED = -1L
    const val SPEED_FAILED = -1L
    const val DEFAULT_SPEED_MILLIS = 10_000L

    @Volatile
    var lastError: String = ""
        private set

    private val envInitialized = AtomicBoolean(false)

    @Volatile
    private var controller: CoreController? = null

    private val silentCallback = object : CoreCallbackHandler {
        override fun startup(): Long = 0
        override fun shutdown(): Long = 0
        override fun onEmitStatus(code: Long, message: String?): Long = 0
    }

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
            lastError = ""
            return try {
                val c = Libv2ray.newCoreController(callback)
                c.startLoop(configJson, tunFd)
                if (!c.isRunning) {
                    lastError = "core did not enter running state"
                    try {
                        c.stopLoop()
                    } catch (_: Exception) {
                    }
                    false
                } else {
                    controller = c
                    true
                }
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                false
            }
        }
    }

    fun measureSpeed(
        configJson: String,
        socksPort: Int,
        downloadUrl: String,
        maxMillis: Long = DEFAULT_SPEED_MILLIS,
    ): Long {
        val c = Libv2ray.newCoreController(silentCallback)
        return try {
            c.startLoop(configJson, 0)
            if (!c.isRunning) {
                SPEED_FAILED
            } else {
                downloadThroughSocks(socksPort, downloadUrl, maxMillis)
            }
        } catch (_: Exception) {
            SPEED_FAILED
        } finally {
            try {
                c.stopLoop()
            } catch (_: Exception) {
            }
        }
    }

    private fun downloadThroughSocks(port: Int, downloadUrl: String, maxMillis: Long): Long {
        val conn = URL(downloadUrl).openConnection(
            Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port)),
        ) as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = (maxMillis + 10_000).toInt()
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "XrayVPN/0.3.0")
            val started = System.nanoTime()
            var bytes = 0L
            conn.inputStream.use { input ->
                val buffer = ByteArray(65_536)
                while ((System.nanoTime() - started) / 1_000_000 < maxMillis) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    bytes += n
                }
            }
            val elapsedNanos = System.nanoTime() - started
            if (bytes <= 0L || elapsedNanos <= 0L) return SPEED_FAILED
            return bytes * 1_000_000_000L / elapsedNanos
        } finally {
            conn.disconnect()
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
