package com.vbrowser.vpnclient.vpn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildConfigTest {

    @Test
    fun buildsValidJsonForVlessReality() {
        val profile = ShareLinkParser.parseLink(
            "vless://uuid-1@a.example.com:443?security=reality&pbk=K&sid=01&fp=chrome&sni=www.microsoft.com&type=tcp#DE"
        ) ?: throw AssertionError("link must parse")
        val json = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val inbound = json.getJSONArray("inbounds").getJSONObject(0)
        assertEquals(10808, inbound.getInt("port"))
        assertEquals("socks", inbound.getString("protocol"))
        assertTrue(inbound.getJSONObject("sniffing").getBoolean("enabled"))
        val outbound = json.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vless", outbound.getString("protocol"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        assertEquals("reality", stream.getString("security"))
        assertEquals("K", stream.getJSONObject("realitySettings").getString("publicKey"))
    }

    @Test
    fun buildsValidJsonForHttpUpgradeTransport() {
        val profile = ShareLinkParser.parseLink(
            "vless://uuid-1@b.example.com:443?security=tls&type=httpupgrade&path=%2Fp&host=cdn.example.com#NL"
        ) ?: throw AssertionError("link must parse")
        val json = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val stream = json.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("httpupgrade", stream.getString("network"))
        assertEquals("/p", stream.getJSONObject("httpupgradeSettings").getString("path"))
        assertEquals("cdn.example.com", stream.getJSONObject("httpupgradeSettings").getString("host"))
    }

    @Test
    fun buildsValidJsonForXhttpTransport() {
        val profile = ShareLinkParser.parseLink(
            "vless://uuid-1@c.example.com:443?security=tls&type=xhttp&path=%2Fx&host=cdn.example.com#X"
        ) ?: throw AssertionError("link must parse")
        val json = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val stream = json.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("xhttp", stream.getString("network"))
        assertEquals("/x", stream.getJSONObject("xhttpSettings").getString("path"))
    }

    @Test
    fun mapsRemovedH2TransportToXhttp() {
        val profile = ShareLinkParser.parseLink(
            "vless://uuid-1@fi.example.com:443?security=tls&type=h2&path=%2Fh2&host=cdn.example.com#FI"
        ) ?: throw AssertionError("link must parse")
        val json = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val stream = json.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("xhttp", stream.getString("network"))
        assertEquals("/h2", stream.getJSONObject("xhttpSettings").getString("path"))
    }

    @Test
    fun buildsValidJsonForPlainVmess() {
        val vmessJson = """{"v":"2","ps":"VM","add":"d.example.com","port":"8880","id":"uuid-2","aid":"0","net":"tcp","type":"none","tls":""}"""
        val encoded = java.util.Base64.getEncoder().encodeToString(vmessJson.toByteArray(Charsets.UTF_8))
        val profile = ShareLinkParser.parseLink("vmess://" + encoded)
            ?: throw AssertionError("link must parse")
        val json = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val outbound = json.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vmess", outbound.getString("protocol"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        assertTrue(!stream.has("security"))
    }
}
