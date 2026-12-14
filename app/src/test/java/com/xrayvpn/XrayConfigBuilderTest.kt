package com.xrayvpn

import com.xrayvpn.core.XrayConfigBuilder
import com.xrayvpn.model.Profile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class XrayConfigBuilderTest {
    private val realityProfile = Profile(
        id = "test-id",
        remark = "test",
        type = Profile.TYPE_VLESS,
        address = "example.com",
        port = 443,
        uuid = "b831381d-6324-4d53-ad4f-8cda48b30811",
        security = Profile.SECURITY_REALITY,
        sni = "www.microsoft.com",
        fingerprint = "chrome",
        publicKey = "pbkvalue",
        shortId = "6ba85179",
        flow = "xtls-rprx-vision",
    )

    @Test
    fun `tun inbound present when enabled`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = true),
        ).jsonObject
        val inbounds = config["inbounds"]!!.jsonArray
        assertTrue(inbounds.any { it.jsonObject["protocol"]!!.jsonPrimitive.content == "tun" })
        assertTrue(inbounds.any { it.jsonObject["protocol"]!!.jsonPrimitive.content == "socks" })
    }

    @Test
    fun `tun inbound absent when disabled`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false),
        ).jsonObject
        val inbounds = config["inbounds"]!!.jsonArray
        assertTrue(inbounds.none { it.jsonObject["protocol"]!!.jsonPrimitive.content == "tun" })
    }

    @Test
    fun `vless reality outbound is generated`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = true),
        ).jsonObject
        val outbounds = config["outbounds"]!!.jsonArray
        val proxy = outbounds.first { it.jsonObject["tag"]!!.jsonPrimitive.content == "proxy" }.jsonObject
        assertEquals("vless", proxy["protocol"]!!.jsonPrimitive.content)
        val stream = proxy["streamSettings"]!!.jsonObject
        assertEquals("tcp", stream["network"]!!.jsonPrimitive.content)
        assertEquals("reality", stream["security"]!!.jsonPrimitive.content)
        val reality = stream["realitySettings"]!!.jsonObject
        assertEquals("www.microsoft.com", reality["serverName"]!!.jsonPrimitive.content)
        assertEquals("pbkvalue", reality["publicKey"]!!.jsonPrimitive.content)
        assertEquals("6ba85179", reality["shortId"]!!.jsonPrimitive.content)
        val user = proxy["settings"]!!.jsonObject["vnext"]!!.jsonArray[0]
            .jsonObject["users"]!!.jsonArray[0].jsonObject
        assertEquals("xtls-rprx-vision", user["flow"]!!.jsonPrimitive.content)
    }

    @Test
    fun `fallback outbounds exist`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false),
        ).jsonObject
        val tags = config["outbounds"]!!.jsonArray.map { it.jsonObject["tag"]!!.jsonPrimitive.content }
        assertTrue("direct" in tags)
        assertTrue("block" in tags)
    }

    @Test
    fun `socks inbound listens on local port`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false),
        ).jsonObject
        val socks = config["inbounds"]!!.jsonArray
            .first { it.jsonObject["protocol"]!!.jsonPrimitive.content == "socks" }.jsonObject
        assertEquals("127.0.0.1", socks["listen"]!!.jsonPrimitive.content)
        assertEquals(XrayConfigBuilder.SOCKS_PORT, socks["port"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `block ads rule emitted when enabled`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false, blockAds = true),
        ).jsonObject
        val rules = config["routing"]!!.jsonObject["rules"]!!.jsonArray
        assertTrue(
            rules.any {
                it.jsonObject["outboundTag"]!!.jsonPrimitive.content == "block" &&
                    it.jsonObject["domain"]!!.jsonArray.any { d -> d.jsonPrimitive.content == "geosite:category-ads-all" }
            },
        )
    }

    @Test
    fun `block ads rule absent when disabled`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false, blockAds = false),
        ).jsonObject
        val rules = config["routing"]!!.jsonObject["rules"]!!.jsonArray
        assertTrue(
            rules.none {
                it.jsonObject["outboundTag"]!!.jsonPrimitive.content == "block"
            },
        )
    }

    @Test
    fun `bypass lan rule emitted when enabled`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false, bypassLan = true),
        ).jsonObject
        val rules = config["routing"]!!.jsonObject["rules"]!!.jsonArray
        assertTrue(
            rules.any {
                it.jsonObject["outboundTag"]!!.jsonPrimitive.content == "direct" &&
                    it.jsonObject["ip"]!!.jsonArray.any { d -> d.jsonPrimitive.content == "geoip:private" }
            },
        )
    }

    @Test
    fun `dns outbound and dns routing rule present when tun enabled`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = true),
        ).jsonObject
        val outbounds = config["outbounds"]!!.jsonArray
        assertTrue(
            outbounds.any {
                it.jsonObject["tag"]!!.jsonPrimitive.content == "dns-out" &&
                    it.jsonObject["protocol"]!!.jsonPrimitive.content == "dns"
            },
        )
        val rules = config["routing"]!!.jsonObject["rules"]!!.jsonArray
        assertTrue(
            rules.any {
                it.jsonObject["outboundTag"]!!.jsonPrimitive.content == "dns-out" &&
                    it.jsonObject["port"]!!.jsonPrimitive.content == "53" &&
                    it.jsonObject["inboundTag"]!!.jsonArray.any { t -> t.jsonPrimitive.content == "tun" }
            },
        )
    }

    @Test
    fun `dns section with ipv4 query strategy by default`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false),
        ).jsonObject
        val dns = config["dns"]!!.jsonObject
        assertEquals("UseIPv4", dns["queryStrategy"]!!.jsonPrimitive.content)
        val servers = dns["servers"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue("1.1.1.1" in servers)
        assertTrue("localhost" !in servers)
    }

    @Test
    fun `bypass lan adds localhost dns server and ipv6 enables UseIP`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false, bypassLan = true, ipv6 = true),
        ).jsonObject
        val dns = config["dns"]!!.jsonObject
        assertEquals("UseIP", dns["queryStrategy"]!!.jsonPrimitive.content)
        val servers = dns["servers"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals("localhost", servers.first())
    }

    @Test
    fun `socks port override for speed test instance`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false, socksPort = 10901),
        ).jsonObject
        val socks = config["inbounds"]!!.jsonArray
            .first { it.jsonObject["protocol"]!!.jsonPrimitive.content == "socks" }.jsonObject
        assertEquals(10901, socks["port"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `custom dns replaces default servers`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(realityProfile, tunEnabled = false, customDns = "9.9.9.9"),
        ).jsonObject
        val servers = config["dns"]!!.jsonObject["servers"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("9.9.9.9"), servers)
    }

    @Test
    fun `custom dns kept alongside localhost when bypass lan`() {
        val config = Json.parseToJsonElement(
            XrayConfigBuilder.build(
                realityProfile,
                tunEnabled = false,
                bypassLan = true,
                customDns = "https://dns.google/dns-query",
            ),
        ).jsonObject
        val servers = config["dns"]!!.jsonObject["servers"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals("localhost", servers.first())
        assertEquals("https://dns.google/dns-query", servers.last())
    }

    @Test
    fun `kill switch config blocks all tun traffic`() {
        val config = Json.parseToJsonElement(XrayConfigBuilder.buildKillSwitchConfig()).jsonObject
        val outbounds = config["outbounds"]!!.jsonArray
        assertTrue(
            outbounds.any {
                it.jsonObject["tag"]!!.jsonPrimitive.content == "block" &&
                    it.jsonObject["protocol"]!!.jsonPrimitive.content == "blackhole"
            },
        )
        val rules = config["routing"]!!.jsonObject["rules"]!!.jsonArray
        assertTrue(
            rules.any {
                it.jsonObject["outboundTag"]!!.jsonPrimitive.content == "block" &&
                    it.jsonObject["inboundTag"]!!.jsonArray.any { t -> t.jsonPrimitive.content == "tun" }
            },
        )
        val inbounds = config["inbounds"]!!.jsonArray
        assertEquals("tun", inbounds.first().jsonObject["protocol"]!!.jsonPrimitive.content)
    }
}
