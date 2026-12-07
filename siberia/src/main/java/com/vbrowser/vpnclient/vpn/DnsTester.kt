package com.vbrowser.vpnclient.vpn

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Проверяет DNS-серверы: отвечает ли он вообще и открываются ли по возвращённым
 * им адресам ИИ-сервисы (TCP 443). Серверы, рассчитанные на РФ (Comss.one и т.п.),
 * возвращают "проксируемые" адреса, которые принимают соединение — обычные
 * резолверы возвращают реальные (заблокированные) адреса, где connect висит/отказан.
 */
object DnsTester {

    data class Result(
        val label: String,
        val reachable: Boolean,
        val latencyMs: Int,
        val aiOk: Int,
        val aiTotal: Int
    ) {
        val hasAiAccess: Boolean get() = aiTotal > 0 && aiOk == aiTotal
    }

    private val AI_DOMAINS = listOf("chatgpt.com", "gemini.google.com", "claude.ai")
    private const val DNS_PORT = 53
    private const val DNS_TIMEOUT_MS = 2500
    private const val TCP_TIMEOUT_MS = 2500

    fun testAll(presets: List<Pair<String, String>>): List<Result> {
        if (presets.isEmpty()) return emptyList()
        val pool = Executors.newFixedThreadPool(minOf(presets.size, 6))
        return try {
            val futures = presets.map { (label, server) -> pool.submit<Result> { test(server, label) } }
            futures.map { it.get(60, TimeUnit.SECONDS) }
        } catch (e: Exception) {
            emptyList()
        } finally {
            pool.shutdownNow()
        }
    }

    fun test(server: String, label: String): Result {
        var latency = -1
        var ok = 0
        for (domain in AI_DOMAINS) {
            val start = System.currentTimeMillis()
            val ip = resolve(server, domain)
            if (ip == null) continue
            if (latency < 0) latency = (System.currentTimeMillis() - start).toInt()
            if (hasAiAccess(ip)) ok++
        }
        return Result(label, latency >= 0, latency, ok, AI_DOMAINS.size)
    }

    /** Возвращает первый A-адрес домена через указанный DNS-сервер (UDP 53) или null. */
    private fun resolve(server: String, domain: String): String? {
        return try {
            val query = buildQuery(domain)
            val addr = InetAddress.getByName(server)
            DatagramSocket().use { sock ->
                sock.soTimeout = DNS_TIMEOUT_MS
                val out = DatagramPacket(query, query.size, addr, DNS_PORT)
                sock.send(out)
                val buf = ByteArray(1024)
                val inc = DatagramPacket(buf, buf.size)
                sock.receive(inc)
                val records = parseARecords(buf, inc.length)
                records.firstOrNull()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** TCP connect на 443: если адрес принимает соединение — сервис через этот DNS доступен. */
    private fun hasAiAccess(ip: String): Boolean {
        return try {
            Socket().use { s ->
                s.connect(java.net.InetSocketAddress(InetAddress.getByName(ip), 443), TCP_TIMEOUT_MS)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun buildQuery(domain: String): ByteArray {
        val id = Random.nextInt(0, 65536)
        val parts = domain.split(".")
        var size = 12 + 1 + 4
        for (p in parts) size += p.length + 1
        val buf = ByteArray(size)
        buf[0] = ((id shr 8) and 0xFF).toByte()
        buf[1] = (id and 0xFF).toByte()
        buf[2] = 0x01 // RD
        buf[3] = 0x00
        buf[4] = 0x00; buf[5] = 0x01 // QDCOUNT
        buf[6] = 0x00; buf[7] = 0x00
        buf[8] = 0x00; buf[9] = 0x00
        buf[10] = 0x00; buf[11] = 0x00
        var off = 12
        for (p in parts) {
            buf[off] = p.length.toByte(); off++
            for (ch in p.toByteArray(Charsets.US_ASCII)) { buf[off] = ch; off++ }
        }
        buf[off] = 0; off++
        buf[off] = 0; buf[off + 1] = 1 // type A
        buf[off + 2] = 0; buf[off + 3] = 1 // class IN
        return buf
    }

    private fun parseARecords(data: ByteArray, length: Int): List<String> {
        val result = mutableListOf<String>()
        try {
            val qd = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
            val an = ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)
            var off = 12
            for (i in 0 until qd) off = skipName(data, off) + 4
            for (i in 0 until an) {
                off = skipName(data, off)
                if (off + 10 > length) break
                val type = ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)
                val rdLength = ((data[off + 8].toInt() and 0xFF) shl 8) or (data[off + 9].toInt() and 0xFF)
                val rdStart = off + 10
                if (type == 1 && rdLength == 4 && rdStart + 4 <= length) {
                    result.add(
                        "${data[rdStart].toInt() and 0xFF}.${data[rdStart + 1].toInt() and 0xFF}." +
                        "${data[rdStart + 2].toInt() and 0xFF}.${data[rdStart + 3].toInt() and 0xFF}"
                    )
                }
                off = rdStart + rdLength
            }
        } catch (e: Exception) {
            // ignore — возвращаем что успели
        }
        return result
    }

    /** Пропускает имя (с учётом сжатия 0xC0-указателей), возвращает смещение после имени. */
    private fun skipName(data: ByteArray, start: Int): Int {
        var off = start
        while (off < data.size) {
            val len = data[off].toInt() and 0xFF
            if (len == 0) return off + 1
            if (len and 0xC0 == 0xC0) return off + 2
            off += 1 + len
        }
        return off
    }
}
