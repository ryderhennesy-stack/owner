package com.vbrowser.vpnclient.vpn

import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

/**
 * Тест скорости соединения.
 *
 * Пока VPN активен, трафик самого приложения идёт мимо TUN (addDisallowedApplication),
 * поэтому замер выполняется через локальный HTTP-inbound ядра (127.0.0.1:httpPort),
 * если включён локальный прокси. Иначе загрузка идёт напрямую (замер без VPN).
 */
object SpeedTester {

    const val DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=25000000"
    const val MAX_DURATION_MS = 12000L
    private const val BUFFER_SIZE = 65536

    /**
     * Загружает тестовый файл и возвращает скорость в Мбит/с.
     * onProgress(мбит_с, загружено_байт) вызывается примерно раз в секунду.
     */
    fun measureMbps(useProxy: Boolean, httpPort: Int, onProgress: ((Double, Long) -> Unit)? = null): Double {
        val url = URL(DOWNLOAD_URL)
        val connection = if (useProxy) {
            url.openConnection(
                Proxy(
                    Proxy.Type.HTTP,
                    InetSocketAddress("127.0.0.1", httpPort)
                )
            )
        } else {
            url.openConnection(Proxy.NO_PROXY)
        }
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "XrayVPN-SpeedTest/2.5")
        connection.useCaches = false

        val stream: InputStream = connection.getInputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        val startedAt = System.currentTimeMillis()
        var lastReport = startedAt
        try {
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                val now = System.currentTimeMillis()
                if (now - lastReport >= 1000) {
                    lastReport = now
                    val seconds = (now - startedAt) / 1000.0
                    if (seconds > 0.3) {
                        onProgress?.invoke(total * 8 / seconds / 1_000_000.0, total)
                    }
                }
                if (now - startedAt >= MAX_DURATION_MS) break
            }
        } finally {
            try {
                stream.close()
            } catch (_: Exception) {
            }
        }
        val elapsed = System.currentTimeMillis() - startedAt
        if (total == 0L) throw java.io.IOException("Нет данных от тестового сервера")
        val seconds = if (elapsed > 300) elapsed / 1000.0 else 0.3
        return total * 8 / seconds / 1_000_000.0
    }
}
