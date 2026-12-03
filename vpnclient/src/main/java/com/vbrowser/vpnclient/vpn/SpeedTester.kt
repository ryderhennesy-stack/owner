package com.vbrowser.vpnclient.vpn

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Тест скорости в стиле 2ip.io (2ip.ru).
 *
 * Стратегия (максимально живучая):
 * 1. Локальный HTTP-прокси (127.0.0.1:порт) используется только если он реально
 *    отвечает — иначе тест идёт напрямую и не падает при выключенном VPN.
 * 2. Ping: сначала WebSocket-платформы 2ip (точный RTT), если недоступны —
 *    HTTP-пинг до быстрых эндпоинтов (Cloudflare / generate_204), берём минимум.
 * 3. Download: параллельная загрузка с Cloudflare speed-сервера.
 * 4. Upload: отправка бинарных пакетов на Cloudflare __up.
 * Метод никогда не бросает исключение наружу: недоступная метрика = -1.
 */
object SpeedTester {

    data class SpeedResult(
        val pingMs: Int,
        val downloadMbps: Double,
        val uploadMbps: Double
    )

    /** Платформы 2ip (wss-серверы измерений), порядок = приоритет. */
    private val WS_SERVERS = listOf(
        "wss://server-780.2ipcore.com:8002/ws",
        "wss://server-781.2ipcore.com:8002/ws",
        "wss://server-812.2ipcore.com:8002/ws",
        "wss://server-840.2ipcore.com:8002/ws",
        "wss://server-848.2ipcore.com:8002/ws",
        "wss://server-873.2ipcore.com:8002/ws",
        "wss://speedtest-2ip.kovrov.net:8001/ws"
    )

    const val DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=100000000"
    private const val UPLOAD_URL = "https://speed.cloudflare.com/__up"

    /** Быстрые эндпоинты для HTTP-пинга (минимальный ответ). */
    private val PING_URLS = listOf(
        "https://speed.cloudflare.com/__down?bytes=0",
        "https://www.google.com/generate_204",
        "https://www.gstatic.com/generate_204",
        "https://detectportal.firefox.com/success.txt"
    )

    private const val MAX_DURATION_MS = 12_000L
    private const val BUFFER_SIZE = 65536
    private const val THREADS = 6
    private const val UL_PACKET_SIZE = 512_000
    private const val PING_COUNT = 6

    /**
     * Полный тест: ping -> download -> upload.
     * onPing(мс), onDownload(Мбит/с), onUpload(Мбит/с) — живые обновления.
     */
    fun measureFull(
        useProxy: Boolean,
        httpPort: Int,
        onPing: (Int) -> Unit = {},
        onDownload: (Double) -> Unit = {},
        onUpload: (Double) -> Unit = {}
    ): SpeedResult {
        val client = buildClient(resolveProxy(useProxy, httpPort))
        try {
            // 1) Ping: 2ip по WebSocket, фолбэк — HTTP-пинг.
            var wsUrl: String? = null
            var ping = -1
            for (url in WS_SERVERS) {
                val p = pingProbe(client, url)
                if (p != null) {
                    ping = p
                    wsUrl = url
                    break
                }
            }
            if (ping < 0) ping = httpPing(client)
            if (ping >= 0) onPing(ping)

            // 2) Download: 2ip WS, фолбэк — параллельная загрузка с Cloudflare.
            var download = 0.0
            if (wsUrl != null) download = measureDownload(client, wsUrl, onDownload)
            if (download <= 0) download = measureDownloadHttp(client, onDownload)

            // 3) Upload: 2ip WS, фолбэк — POST на Cloudflare __up.
            var upload = 0.0
            if (wsUrl != null) upload = measureUpload(client, wsUrl, onUpload)
            if (upload <= 0) upload = measureUploadHttp(client, onUpload)

            return SpeedResult(ping, download, if (upload > 0) upload else -1.0)
        } catch (_: Exception) {
            return SpeedResult(-1, -1.0, -1.0)
        } finally {
            runCatching { client.dispatcher.executorService.shutdown() }
        }
    }

    /** Прокси используется только если локальный HTTP-inbound реально отвечает. */
    private fun resolveProxy(useProxy: Boolean, httpPort: Int): Proxy? {
        if (!useProxy || httpPort <= 0) return null
        val reachable = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", httpPort), 700)
                true
            }
        }.getOrDefault(false)
        return if (reachable) Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", httpPort)) else null
    }

    private fun buildClient(proxy: Proxy?): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
        if (proxy != null) builder.proxy(proxy)
        return builder.build()
    }

    /** 6 замеров "PING ts" по WebSocket, берём минимальный RTT. null = сервер недоступен. */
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
        val ok = latch.await(4, TimeUnit.SECONDS)
        if (!ok) runCatching { ws.cancel() }
        val result = best.get()
        return if (count.get() > 0 && result >= 0) result.toInt() else null
    }

    /** HTTP-пинг: время до получения заголовков ответа, минимум из 2 удачных замеров на URL. */
    private fun httpPing(client: OkHttpClient): Int {
        var best = -1
        for (url in PING_URLS) {
            var samples = 0
            repeat(2) {
                if (samples >= 2) return@repeat
                try {
                    val request = Request.Builder().url(url).build()
                    val started = System.currentTimeMillis()
                    client.newCall(request).execute().use { response ->
                        response.body?.bytes()
                    }
                    val rtt = (System.currentTimeMillis() - started).toInt()
                    if (best < 0 || rtt < best) best = rtt
                    samples++
                } catch (_: Exception) {
                }
            }
            if (best in 1..40) return best
        }
        return best
    }

    private fun extractTimestamp(text: String): Long {
        return text.trim().split(" ").lastOrNull()?.toLongOrNull()
            ?: text.trim().toLongOrNull()
            ?: System.currentTimeMillis()
    }

    /** Загрузка по 2ip WS: THREADS параллельных сокетов, размер чанков растёт адаптивно. */
    private fun measureDownload(client: OkHttpClient, url: String, onProgress: (Double) -> Unit): Double {
        return runCatching {
            val total = AtomicLong(0)
            val startedAt = AtomicLong(0)
            val finished = CountDownLatch(THREADS)
            val sockets = java.util.Collections.synchronizedList(mutableListOf<WebSocket>())
            val scheduler = Executors.newSingleThreadScheduledExecutor()

            fun elapsed(): Long {
                val start = startedAt.get()
                return if (start == 0L) 0L else System.currentTimeMillis() - start
            }

            val request = Request.Builder().url(url).build()
            var chunkSize = 200_000
            repeat(THREADS) {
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
                            synchronized(sockets) { sockets.forEach { runCatching { it.close(1000, "done") } } }
                            return
                        }
                        chunkSize = (chunkSize * 2).coerceAtMost(2_000_000)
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
                val secs = elapsed() / 1000.0
                if (secs > 0.5) onProgress(total.get() * 8 / secs / 1_000_000.0)
            }, 500, 500, TimeUnit.MILLISECONDS)

            finished.await(MAX_DURATION_MS + 8_000, TimeUnit.MILLISECONDS)
            scheduler.shutdownNow()
            synchronized(sockets) { sockets.forEach { runCatching { it.cancel() } } }
            val secs = elapsed() / 1000.0
            if (secs > 0.5) total.get() * 8 / secs / 1_000_000.0 else 0.0
        }.getOrDefault(0.0)
    }

    /**
     * Резервная загрузка: THREADS параллельных HTTP-потоков с Cloudflare.
     * Работает и через VPN, и напрямую.
     */
    private fun measureDownloadHttp(client: OkHttpClient, onProgress: (Double) -> Unit): Double {
        val total = AtomicLong(0)
        val startedAt = AtomicLong(0)
        val finished = CountDownLatch(THREADS)
        val pool = Executors.newFixedThreadPool(THREADS)
        val scheduler = Executors.newSingleThreadScheduledExecutor()

        repeat(THREADS) {
            pool.execute {
                try {
                    val request = Request.Builder().url(DOWNLOAD_URL).build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@execute
                        synchronized(startedAt) {
                            if (startedAt.get() == 0L) startedAt.set(System.currentTimeMillis())
                        }
                        val stream = response.body?.byteStream() ?: return@execute
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            val e = System.currentTimeMillis() - startedAt.get()
                            if (e >= MAX_DURATION_MS) break
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total.addAndGet(read.toLong())
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    finished.countDown()
                }
            }
        }

        scheduler.scheduleAtFixedRate({
            val start = startedAt.get()
            if (start > 0) {
                val secs = (System.currentTimeMillis() - start) / 1000.0
                if (secs > 0.5) onProgress(total.get() * 8 / secs / 1_000_000.0)
            }
        }, 500, 500, TimeUnit.MILLISECONDS)

        finished.await(MAX_DURATION_MS + 10_000, TimeUnit.MILLISECONDS)
        scheduler.shutdownNow()
        pool.shutdownNow()
        val start = startedAt.get()
        if (start == 0L) return 0.0
        val secs = (System.currentTimeMillis() - start) / 1000.0
        return if (secs > 0.5) total.get() * 8 / secs / 1_000_000.0 else 0.0
    }

    /** Отдача по 2ip WS: THREADS параллельных сокетов, шлём бинарные пакеты. */
    private fun measureUpload(client: OkHttpClient, url: String, onProgress: (Double) -> Unit): Double {
        return runCatching {
            val total = AtomicLong(0)
            val startedAt = AtomicLong(0)
            val finished = CountDownLatch(1)
            val sockets = java.util.Collections.synchronizedList(mutableListOf<WebSocket>())
            val packet = ByteArray(UL_PACKET_SIZE) { (it * 31 + 17).toByte() }
            val payload = packet.toByteString()
            val scheduler = Executors.newSingleThreadScheduledExecutor()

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
                if (startedAt.get() > 0 && secs > 0.5) onProgress(total.get() * 8 / secs / 1_000_000.0)
            }, 300, 500, TimeUnit.MILLISECONDS)
            scheduler.scheduleWithFixedDelay(sendTask, 800, 40, TimeUnit.MILLISECONDS)

            finished.await(MAX_DURATION_MS + 8_000, TimeUnit.MILLISECONDS)
            scheduler.shutdownNow()
            synchronized(sockets) { sockets.forEach { runCatching { it.cancel() } } }
            val start = startedAt.get()
            if (start == 0L) return@runCatching 0.0
            val secs = (System.currentTimeMillis() - start) / 1000.0
            if (secs > 0.5) total.get() * 8 / secs / 1_000_000.0 else 0.0
        }.getOrDefault(0.0)
    }

    /** Резервная отдача: POST-пакеты на Cloudflare __up, считаем успешно отправленные байты. */
    private fun measureUploadHttp(client: OkHttpClient, onProgress: (Double) -> Unit): Double {
        val total = AtomicLong(0)
        val startedAt = AtomicLong(0)
        val packet = ByteArray(UL_PACKET_SIZE) { (it * 31 + 17).toByte() }
        val payload = packet.toByteString()
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val done = CountDownLatch(1)
        val worker = Thread {
            try {
                while (startedAt.get() == 0L ||
                    System.currentTimeMillis() - startedAt.get() < MAX_DURATION_MS
                ) {
                    val body = payload.toRequestBody("application/octet-stream".toMediaType())
                    val request = Request.Builder()
                        .url(UPLOAD_URL)
                        .post(body)
                        .build()
                    val started = System.currentTimeMillis()
                    client.newCall(request).execute().use { response ->
                        response.body?.bytes()
                        if (startedAt.get() == 0L) startedAt.set(started)
                        total.addAndGet(UL_PACKET_SIZE.toLong())
                    }
                }
            } catch (_: Exception) {
            } finally {
                done.countDown()
            }
        }
        scheduler.scheduleAtFixedRate({
            val start = startedAt.get()
            if (start > 0) {
                val secs = (System.currentTimeMillis() - start) / 1000.0
                if (secs > 0.5) onProgress(total.get() * 8 / secs / 1_000_000.0)
            }
        }, 500, 500, TimeUnit.MILLISECONDS)
        worker.start()
        done.await(MAX_DURATION_MS + 10_000, TimeUnit.MILLISECONDS)
        scheduler.shutdownNow()
        val start = startedAt.get()
        if (start == 0L) return 0.0
        val secs = (System.currentTimeMillis() - start) / 1000.0
        return if (secs > 0.5) total.get() * 8 / secs / 1_000_000.0 else 0.0
    }

    /**
     * Резервный замер (одиночный поток): загрузка тестового файла через локальный
     * HTTP-inbound ядра, если VPN активен и включён локальный прокси.
     */
    fun measureMbps(useProxy: Boolean, httpPort: Int, onProgress: ((Double, Long) -> Unit)? = null): Double {
        val proxy = resolveProxy(useProxy, httpPort)
        val url = java.net.URL(DOWNLOAD_URL)
        val connection = if (proxy != null) {
            url.openConnection(proxy)
        } else {
            url.openConnection(Proxy.NO_PROXY)
        }
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "AstraVPN-SpeedTest/3.15")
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
