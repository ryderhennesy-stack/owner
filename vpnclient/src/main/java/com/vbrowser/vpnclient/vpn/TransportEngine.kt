package com.vbrowser.vpnclient.vpn

import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Адаптивный движок транспорта (4.8.0): зондирование профилей и выбор живого
 * транспорта под активный DPI/ТСПУ. Приоритет: VLESS+Reality → VLESS/Trojan+TLS →
 * Shadowsocks → остальное. Для TLS-транспортов зондом является полный handshake —
 * он отличает «порт открыт» от «обфускация реально проходит».
 */
object TransportEngine {

    const val PROBE_TIMEOUT_MS = 3000

    data class ProbeResult(val ok: Boolean, val latencyMs: Int, val obfuscated: Boolean)

    /** Приоритет транспорта: меньше = лучше. */
    fun priority(p: XrayProfile): Int = when {
        p.tlsMode == ShareLinkParser.SECURITY_REALITY -> 0
        p.protocol == ShareLinkParser.PROTOCOL_VLESS &&
            p.tlsMode == ShareLinkParser.SECURITY_TLS -> 1
        p.protocol == ShareLinkParser.PROTOCOL_SHADOWSOCKS -> 2
        p.tlsMode == ShareLinkParser.SECURITY_TLS -> 3
        else -> 4
    }

    private fun isTlsLike(p: XrayProfile): Boolean =
        p.tlsMode == ShareLinkParser.SECURITY_REALITY ||
            p.tlsMode == ShareLinkParser.SECURITY_TLS

    /**
     * Зонд профиля: TCP-подключение; для TLS-транспортов — полный TLS-handshake
     * (успех = обфускация проходит, провал = порт открыт, но DPI режет).
     */
    fun probe(p: XrayProfile): ProbeResult {
        val tlsLike = isTlsLike(p)
        var socket: Socket? = null
        return try {
            val t0 = System.currentTimeMillis()
            socket = if (tlsLike) {
                SSLSocketFactory.getDefault().createSocket() as SSLSocket
            } else {
                Socket()
            }
            socket.tcpNoDelay = true
            socket.soTimeout = PROBE_TIMEOUT_MS
            socket.connect(InetSocketAddress(p.address, p.port), PROBE_TIMEOUT_MS)
            val ms = (System.currentTimeMillis() - t0).toInt()
            val obfs = if (socket is SSLSocket) {
                try {
                    socket.startHandshake()
                    true
                } catch (_: Throwable) {
                    false
                }
            } else {
                true
            }
            ProbeResult(ok = true, latencyMs = ms, obfuscated = obfs)
        } catch (_: Throwable) {
            ProbeResult(false, -1, false)
        } finally {
            runCatching { socket?.close() }
        }
    }

    /**
     * Лучший живой профиль, отличающийся от текущего; null — если живее текущего нет.
     * Сортировка: приоритет транспорта, затем латентность.
     */
    fun bestAlternative(profiles: List<XrayProfile>, current: XrayProfile?): XrayProfile? =
        bestAlternativeTestable(profiles, current) { probe(it) }

    /** Тестируемый вариант: probe подаётся снаружи (в юнит-тестах без сети). */
    fun bestAlternativeTestable(
        profiles: List<XrayProfile>,
        current: XrayProfile?,
        probeFn: (XrayProfile) -> ProbeResult
    ): XrayProfile? =
        profiles
            .map { it to probeFn(it) }
            .sortedWith(compareBy({ priority(it.first) }, { it.second.latencyMs }))
            .asSequence()
            .filter { (p, r) -> r.ok && !sameEndpoint(p, current) }
            .map { it.first }
            .firstOrNull()

    /** Ранжированный список живости всех профилей (для диагностики). */
    fun rank(profiles: List<XrayProfile>): List<Pair<XrayProfile, ProbeResult>> =
        profiles
            .map { it to probe(it) }
            .sortedWith(compareBy({ priority(it.first) }, { it.second.latencyMs }))

    private fun sameEndpoint(a: XrayProfile?, b: XrayProfile?): Boolean {
        if (a == null || b == null) return false
        return a.address == b.address && a.port == b.port && a.protocol == b.protocol
    }
}
