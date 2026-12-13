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
}
