package com.vbrowser.vpnclient.vpn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TunnelConfigTest {

    private val profile = XrayProfile(
        name = "test",
        protocol = ShareLinkParser.PROTOCOL_VLESS,
        address = "example.com",
        port = 443,
        id = "12345678-1234-1234-1234-123456789abc",
        tlsMode = ShareLinkParser.SECURITY_TLS
    )

    @Test
    fun tunnelConfigContainsSocksHttpAndTunInbounds() {
        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808, 10809, 1500))
        val inbounds = config.getJSONArray("inbounds")
        assertEquals(3, inbounds.length())
        val byTag = (0 until inbounds.length()).associate {
            val inbound = inbounds.getJSONObject(it)
            inbound.getString("tag") to inbound
        }
        assertEquals(setOf("socks-in", "http-in", "tun"), byTag.keys)
        assertEquals(10808, byTag["socks-in"]!!.getInt("port"))
        assertEquals("127.0.0.1", byTag["socks-in"]!!.getString("listen"))
        val http = byTag["http-in"]!!
        assertEquals("http", http.getString("protocol"))
        assertEquals(10809, http.getInt("port"))
        assertEquals("127.0.0.1", http.getString("listen"))
        val tun = byTag["tun"]!!
        assertEquals("tun", tun.getString("protocol"))
        assertEquals(1500, tun.getJSONObject("settings").getInt("MTU"))
        assertTrue(tun.getJSONObject("sniffing").getBoolean("enabled"))
    }

    @Test
    fun legacyConfigKeepsSingleSocksInbound() {
        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val inbounds = config.getJSONArray("inbounds")
        assertEquals(1, inbounds.length())
        assertEquals("socks-in", inbounds.getJSONObject(0).getString("tag"))
    }

    @Test
    fun tunnelConfigKeepsProxyOutboundBeforeDirect() {
        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808, 10809, 1500))
        val outbounds = config.getJSONArray("outbounds")
        assertEquals(2, outbounds.length())
        assertEquals("vless", outbounds.getJSONObject(0).getString("protocol"))
        assertEquals("direct", outbounds.getJSONObject(1).getString("tag"))
    }

    @Test
    fun bypassLanUsesPlainCidrsWithoutGeoip() {
        val config = JSONObject(
            ShareLinkParser.buildConfig(
                profile,
                10808,
                10809,
                1500,
                CoreOptions(bypassLan = true)
            )
        )
        val rule = config.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)
        assertEquals("direct", rule.getString("outboundTag"))
        val ips = rule.getJSONArray("ip")
        assertTrue(ips.length() > 0)
        for (i in 0 until ips.length()) {
            assertTrue(!ips.getString(i).startsWith("geoip:"))
        }
    }

    @Test
    fun buildsDnsOnlyConfigWithoutSubscription() {
        val config = JSONObject(ShareLinkParser.buildDnsOnlyConfig(listOf("9.9.9.9", "149.112.112.112"), 1500))
        val inbounds = config.getJSONArray("inbounds")
        assertEquals(1, inbounds.length())
        assertEquals("tun", inbounds.getJSONObject(0).getString("protocol"))
        assertEquals(1500, inbounds.getJSONObject(0).getJSONObject("settings").getInt("MTU"))
        val outbounds = config.getJSONArray("outbounds")
        assertEquals("freedom", outbounds.getJSONObject(0).getString("protocol"))
        assertEquals("direct", outbounds.getJSONObject(0).getString("tag"))
        assertEquals("dns", outbounds.getJSONObject(1).getString("protocol"))
        val dnsSettings = outbounds.getJSONObject(1).getJSONObject("settings")
        assertEquals("9.9.9.9", dnsSettings.getString("address"))
        assertEquals(53, dnsSettings.getInt("port"))
        val rule = config.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)
        assertEquals("53", rule.getString("port"))
        assertEquals("dns-out", rule.getString("outboundTag"))
    }

    @Test
    fun buildsRedirectInboundsForRootMode() {
        val config = JSONObject(
            ShareLinkParser.buildConfig(
                profile,
                10808,
                0,
                0,
                CoreOptions(redirectTcpPort = 10811, redirectDnsPort = 10812, redirectDnsAddress = "9.9.9.9")
            )
        )
        val inbounds = config.getJSONArray("inbounds")
        val byTag = (0 until inbounds.length()).associate {
            val inbound = inbounds.getJSONObject(it)
            inbound.getString("tag") to inbound
        }
        assertTrue(byTag.containsKey("redirect-in"))
        assertTrue(byTag.containsKey("dns-in"))
        val redirect = byTag["redirect-in"]!!
        assertEquals("dokodemo-door", redirect.getString("protocol"))
        assertEquals(10811, redirect.getInt("port"))
        assertTrue(redirect.getJSONObject("settings").getBoolean("followRedirect"))
        assertTrue(redirect.getJSONObject("sniffing").getBoolean("enabled"))
        val dns = byTag["dns-in"]!!
        assertEquals(10812, dns.getInt("port"))
        assertEquals("9.9.9.9", dns.getJSONObject("settings").getString("address"))
        assertEquals(53, dns.getJSONObject("settings").getInt("port"))
    }

    @Test
    fun parsesSocks5LinkForBuiltinEngine() {
        val parsed = ShareLinkParser.parseLink("socks5://user:secret@proxy.example.com:1080#My%20Proxy")
            ?: throw AssertionError("socks5 link must parse")
        assertEquals("socks5", parsed.protocol)
        assertEquals("proxy.example.com", parsed.address)
        assertEquals(1080, parsed.port)
        assertEquals("user", parsed.id)
        assertEquals("secret", parsed.method)
        assertEquals("My Proxy", parsed.name)
    }
}
