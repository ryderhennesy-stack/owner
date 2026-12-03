package com.vbrowser.vpnclient.vpn

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Тест скорости в стиле 2ip.io (2ip.ru).
 *
 * Используется официальный протокол измерений 2ip: WebSocket-серверы 2ipcore,
 * команды "PING <ts>" (12 замеров, берём минимум), "DOWNLOAD <размер>" — сервер
 * отвечает бинарными чанками (размер адаптивно растёт), upload — бинарные пакеты.
 * Если ни один 2ip-сервер недоступен — фолбэк на загрузку тестового файла
 * через Cloudflare (только download).
 */
object SpeedTester {

    data class SpeedResult(
        val pingMs: Int,
        val downloadMbps: Double,
        val uploadMbps: Double
    )

    /** Платформы 2ip (wss-серверы измерений), порядок = приоритет. */
    private val SERVERS = listOf(
        "wss://server-780.2ipcore.com:8002/ws",
        "wss://server-781.2ipcore.com:8002/ws",
        "wss://server-812.2ipcore.com:8002/ws",
        "wss://server-840.2ipcore.com:8002/ws",
        "wss://server-848.2ipcore.com:8002/ws",
        "wss://server-873.2ipcore.com:8002/ws",
        "wss://speedtest-2ip.kovrov.net:8001/ws"
    )

    const val DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=25000000"
    private const val MAX_DURATION_MS = 12_000L
    private const val BUFFER_SIZE = 65536
    private const val THREADS = 6
    private const val DL_CHUNK_START = 200_000
    private const val DL_CHUNK_MAX = 2_000_000
    private const val UL_PACKET_SIZE = 200_000
    private const val PING_COUNT = 12

    /**
     * Полный тест по протоколу 2ip: ping -> download -> upload.
     * onPing(мс), onDownload(Мбит/с), onUpload(Мбит/с) — живые обновления.
     */
    fun measureFull(
        useProxy: Boolean,
        httpPort: Int,
        onPing: (Int) -> Unit = {},
        onDownload: (Double) -> Unit = {},
        onUpload: (Double) -> Unit = {}
    ): SpeedResult {
        val client = buildClient(useProxy, httpPort)
        try {
            val server = pickServer(client)
            if (server != null) {
                onPing(server.second)
                val dl = measureDownload(client, server.first, onDownload)
                val ul = measureUpload(client, server.first, onUpload)
                if (dl > 0) return SpeedResult(server.second, dl, ul)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { client.dispatcher.executorService.shutdown() }
        }
        // Фолбэк: только download через Cloudflare.
        val fallback = measureMbps(useProxy, httpPort)
        return SpeedResult(-1, fallback, -1.0)
    }

    private fun buildClient(useProxy: Boolean, httpPort: Int): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
        if (useProxy && httpPort > 0) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", httpPort)))
        }
        return builder.build()
    }

    /** Перебирает платформы 2ip, возвращает первый ответивший сервер и его пинг. */
    private fun pickServer(client: OkHttpClient): Pair<String, Int>? {
        for (url in SERVERS) {
            val ping = pingProbe(client, url)
            if (ping != null && ping >= 0) return url to ping
        }
        return null
    }

    /** 12 замеров "PING ts", берём минимальный RTT. null = сервер недоступен. */
    private fun pingProbe(client: OkHttpClient, url: String): Int? {
        val latch = CountDownLatch(1)
        val best = AtomicLong(-1)
        val count = java.util.concurrent.atomic.AtomicInteger(0)
        val request = Request.Builder().url(url).build()
        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("PING " + System.currentTimeMillis())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val rtt = System.currentTimeMillis() - extractTimestamp(text)
                val prev = best.get()
                if (prev < 0 || rtt < prev) best.set(rtt)
                if (count.incrementAndGet() >= PING_COUNT) {
                    webSocket.close(1000, "done")
                    latch.countDown()
                } else {
                    webSocket.send("PING " + System.currentTimeMillis())
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                latch.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                latch.countDown()
            }
        })
        val ok = latch.await(6, TimeUnit.SECONDS)
        if (!ok) runCatching { ws.cancel() }
        val result = best.get()
        return if (count.get() > 0 && result >= 0) result.toInt() else null
    }

    private fun extractTimestamp(text: String): Long {
        return text.trim().split(" ").lastOrNull()?.toLongOrNull()
            ?: text.trim().toLongOrNull()
            ?: System.currentTimeMillis()
    }

    /** Загрузка: THREADS параллельных WS, сервер шлёт чанки по запросу. */
    private fun measureDownload(client: OkHttpClient, url: String, onProgress: (Double) -> Unit): Double {
        val total = AtomicLong(0)
        val startedAt = AtomicLong(0)
        val finished = CountDownLatch(THREADS)
        val sockets = java.util.Collections.synchronizedList(mutableListOf<WebSocket>())
        val scheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()

        fun elapsed(): Long {
            val start = startedAt.get()
            return if (start == 0L) 0L else System.currentTimeMillis() - start
        }

        fun liveMbps(): Double {
            val secs = elapsed() / 1000.0
            return if (secs > 0.3) total.get() * 8 / secs / 1_000_000.0 else 0.0
        }

        fun stopAll() {
            synchronized(sockets) {
                sockets.forEach { runCatching { it.close(1000, "done") } }
            }
            finished.countDown()
        }

        val request = Request.Builder().url(url).build()
        repeat(THREADS) {
            var chunkSize = DL_CHUNK_START
            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    sockets.add(webSocket)
                    webSocket.send("DOWNLOAD $chunkSize")
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (startedAt.get() == 0L) startedAt.set(System.currentTimeMillis())
                    total.addAndGet(bytes.size.toLong())
                    val e = elapsed()
                    if (e >= MAX_DURATION_MS) {
                        stopAll()
                        return
                    }
                    // Адаптивный размер чанка, как в оригинале 2ip.
                    if (e > 0 && total.get() > 0) chunkSize = (chunkSize * 2).coerceAtMost(DL_CHUNK_MAX)
                    webSocket.send("DOWNLOAD $chunkSize")
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    finished.countDown()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    finished.countDown()
                }
            })
            sockets.add(ws)
        }

        scheduler.scheduleAtFixedRate({
            if (elapsed() >= MAX_DURATION_MS) {
                stopAll()
            } else if (elapsed() > 300) {
                onProgress(liveMbps())
            }
        }, 300, 500, TimeUnit.MILLISECONDS)

        finished.await(MAX_DURATION_MS + 8_000, TimeUnit.MILLISECONDS)
        scheduler.shutdownNow()
        synchronized(sockets) { sockets.forEach { runCatching { it.cancel() } } }
        val secs = elapsed() / 1000.0
        return if (secs > 0.3) total.get() * 8 / secs / 1_000_000.0 else 0.0
    }

    /** Отдача: THREADS параллельных WS, шлём бинарные пакеты, считаем отправленное. */
    private fun measureUpload(client: OkHttpClient, url: String, onProgress: (Double) -> Unit): Double {
        val total = AtomicLong(0)
        val startedAt = AtomicLong(0)
        val finished = CountDownLatch(1)
        val sockets = java.util.Collections.synchronizedList(mutableListOf<WebSocket>())
        val packet = ByteArray(UL_PACKET_SIZE) { (it * 31 + 17).toByte() }
        val payload = packet.toByteString()
        val scheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()

        val request = Request.Builder().url(url).build()
        repeat(THREADS) {
            val ws = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    sockets.add(webSocket)
                    if (startedAt.get() == 0L) startedAt.set(System.currentTimeMillis())
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {}
            })
            sockets.add(ws)
        }

        val sendTask = object : Runnable {
            override fun run() {
                val e = System.currentTimeMillis() - startedAt.get()
                if (startedAt.get() == 0L || e >= MAX_DURATION_MS) {
                    synchronized(sockets) { sockets.forEach { runCatching { it.close(1000, "done") } } }
                    finished.countDown()
                    return
                }
                synchronized(sockets) {
                    sockets.forEach { ws ->
                        if (ws.send(payload)) total.addAndGet(UL_PACKET_SIZE.toLong())
                    }
                }
            }
        }
        scheduler.scheduleAtFixedRate({
            val e = System.currentTimeMillis() - startedAt.get()
            val secs = e / 1000.0
            if (secs > 0.3) onProgress(total.get() * 8 / secs / 1_000_000.0)
        }, 300, 500, TimeUnit.MILLISECONDS)
        // Начинаем слать после открытия соединений, пакеты каждые 60 мс.
        scheduler.scheduleWithFixedDelay(sendTask, 800, 60, TimeUnit.MILLISECONDS)

        finished.await(MAX_DURATION_MS + 8_000, TimeUnit.MILLISECONDS)
        scheduler.shutdownNow()
        synchronized(sockets) { sockets.forEach { runCatching { it.cancel() } } }
        val secs = (System.currentTimeMillis() - startedAt.get()) / 1000.0
        return if (secs > 0.3) total.get() * 8 / secs / 1_000_000.0 else 0.0
    }

    /**
     * Резервный замер: загрузка тестового файла (Cloudflare) через локальный
     * HTTP-inbound ядра, если VPN активен и включён локальный прокси.
     */
    fun measureMbps(useProxy: Boolean, httpPort: Int, onProgress: ((Double, Long) -> Unit)? = null): Double {
        val url = java.net.URL(DOWNLOAD_URL)
        val connection = if (useProxy && httpPort > 0) {
            url.openConnection(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", httpPort)))
        } else {
            url.openConnection(Proxy.NO_PROXY)
        }
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "XrayVPN-SpeedTest/3.0")
        connection.useCaches = false

        val stream: java.io.InputStream = connection.getInputStream()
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
