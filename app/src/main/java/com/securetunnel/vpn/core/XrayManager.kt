package com.securetunnel.vpn.core

import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

object XrayManager {

    @Volatile
    private var controller: CoreController? = null

    fun initCoreEnv(assetDir: String) {
        runCatching { Libv2ray.initCoreEnv(assetDir, "") }
    }

    fun version(): String = runCatching { Libv2ray.checkVersionX() }.getOrDefault("unknown")

    fun createController(callback: CoreCallbackHandler): CoreController {
        stop()
        val c = Libv2ray.newCoreController(callback)
        controller = c
        return c
    }

    fun current(): CoreController? = controller

    fun isRunning(): Boolean = runCatching { controller?.isRunning ?: false }.getOrDefault(false)

    fun start(config: String, tunFd: Int): Result<Unit> {
        val c = controller ?: return Result.failure(IllegalStateException("controller not created"))
        return runCatching { c.startLoop(config, tunFd) }
    }

    fun stop() {
        runCatching { controller?.stopLoop() }
    }

    fun queryTraffic(): String = runCatching { controller?.queryAllOutboundTrafficStats().orEmpty() }.getOrDefault("")

    fun measureCurrentDelay(url: String): Long? =
        runCatching { controller?.measureDelay(url) }.getOrNull()?.takeIf { it > 0 }

    fun measureConfigDelay(config: String, url: String): Long? =
        runCatching { Libv2ray.measureOutboundDelay(config, url).takeIf { it > 0 } }.getOrNull()
}
