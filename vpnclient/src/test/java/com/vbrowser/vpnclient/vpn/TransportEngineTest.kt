package com.vbrowser.vpnclient.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit-тесты адаптивного движка транспорта (4.8.0): приоритеты транспортов,
 * ранжирование по живости и выбор лучшей альтернативы.
 */
class TransportEngineTest {

    private fun profile(
        name: String,
        protocol: String = ShareLinkParser.PROTOCOL_VLESS,
        tlsMode: String = ShareLinkParser.SECURITY_TLS,
        address: String = "a.example.com",
        port: Int = 443
    ) = XrayProfile(
        name = name,
        address = address,
        port = port,
        id = "00000000-0000-0000-0000-000000000000",
        protocol = protocol,
        tlsMode = tlsMode
    )

    @Test
    fun `reality has highest priority`() {
        val reality = profile("reality", tlsMode = ShareLinkParser.SECURITY_REALITY)
        val tls = profile("tls")
        val ss = profile("ss", protocol = ShareLinkParser.PROTOCOL_SHADOWSOCKS, tlsMode = "")
        assertTrue(TransportEngine.priority(reality) < TransportEngine.priority(tls))
        assertTrue(TransportEngine.priority(tls) < TransportEngine.priority(ss))
    }

    @Test
    fun `plain tcp has lowest priority`() {
        val plain = profile("plain", tlsMode = "")
        val ss = profile("ss", protocol = ShareLinkParser.PROTOCOL_SHADOWSOCKS, tlsMode = "")
        assertTrue(TransportEngine.priority(plain) > TransportEngine.priority(ss))
    }

    @Test
    fun `bestAlternative skips dead and current profiles`() {
        val current = profile("current", address = "cur.example.com", port = 1)
        val dead = profile("dead", address = "dead.example.com", port = 2)
        val live = profile("live", address = "live.example.com", port = 3)
        val results = mapOf(
            current to TransportEngine.ProbeResult(true, 50, true),
            dead to TransportEngine.ProbeResult(false, -1, false),
            live to TransportEngine.ProbeResult(true, 120, true)
        )
        val alt = TransportEngine.bestAlternativeTestable(listOf(current, dead, live), current) { p ->
            results[p] ?: TransportEngine.ProbeResult(false, -1, false)
        }
        assertEquals(live, alt)
    }

    @Test
    fun `bestAlternative returns null when only current is alive`() {
        val current = profile("current", address = "cur.example.com", port = 1)
        val dead = profile("dead", address = "dead.example.com", port = 2)
        val results = mapOf(
            current to TransportEngine.ProbeResult(true, 50, true),
            dead to TransportEngine.ProbeResult(false, -1, false)
        )
        val alt = TransportEngine.bestAlternativeTestable(listOf(current, dead), current) { p ->
            results[p] ?: TransportEngine.ProbeResult(false, -1, false)
        }
        assertEquals(null, alt)
    }

    @Test
    fun `bestAlternative prefers better transport over lower latency`() {
        val current = profile("current", address = "cur.example.com", port = 1)
        // Живой TLS с минимальной задержкой, но Reality приоритетнее.
        val tls = profile("tls", tlsMode = ShareLinkParser.SECURITY_TLS)
        val reality = profile("reality", tlsMode = ShareLinkParser.SECURITY_REALITY)
        val results = mapOf(
            current to TransportEngine.ProbeResult(true, 30, true),
            tls to TransportEngine.ProbeResult(true, 40, true),
            reality to TransportEngine.ProbeResult(true, 90, true)
        )
        val alt = TransportEngine.bestAlternativeTestable(listOf(current, tls, reality), current) { p ->
            results[p] ?: TransportEngine.ProbeResult(false, -1, false)
        }
        assertEquals(reality, alt)
    }

    @Test
    fun `probe result flags unreachable as not ok`() {
        val r = TransportEngine.ProbeResult(false, -1, false)
        assertFalse(r.ok)
        assertTrue(r.latencyMs < 0)
    }
}
