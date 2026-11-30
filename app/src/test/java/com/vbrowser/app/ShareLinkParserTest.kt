package com.vbrowser.app

import com.vbrowser.app.vpn.ShareLinkParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ShareLinkParserTest {

    @Test
    fun parsesVlessReality() {
        val link = "vless://b831381d-6324-4d53-ad4f-8cda48b30811@example.com:443?" +
            "encryption=none&security=reality&sni=www.microsoft.com&fp=chrome" +
            "&pbk=SbVKOEMjK0sIlbwg4akyBg5mL5KZwwB-ed4eEE7YnRc&sid=6ba85179" +
            "&type=tcp&flow=xtls-rprx-vision#My%20Node"
        val profile = ShareLinkParser.parseLink(link)
        assertNotNull(profile)
        assertEquals("vless", profile!!.protocol)
        assertEquals("example.com", profile.address)
        assertEquals(443, profile.port)
        assertEquals("b831381d-6324-4d53-ad4f-8cda48b30811", profile.id)
        assertEquals("reality", profile.tlsMode)
        assertEquals("www.microsoft.com", profile.sni)
        assertEquals("chrome", profile.fingerprint)
        assertEquals("SbVKOEMjK0sIlbwg4akyBg5mL5KZwwB-ed4eEE7YnRc", profile.publicKey)
        assertEquals("6ba85179", profile.shortId)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertEquals("My Node", profile.name)

        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val inbound = config.getJSONArray("inbounds").getJSONObject(0)
        assertEquals("socks", inbound.getString("protocol"))
        assertEquals(10808, inbound.getInt("port"))
        assertEquals("127.0.0.1", inbound.getString("listen"))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vless", outbound.getString("protocol"))
        val vnext = outbound.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
        assertEquals("example.com", vnext.getString("address"))
        assertEquals(443, vnext.getInt("port"))
        val user = vnext.getJSONArray("users").getJSONObject(0)
        assertEquals(profile.id, user.getString("id"))
        assertEquals("none", user.getString("encryption"))
        assertEquals("xtls-rprx-vision", user.getString("flow"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        assertEquals("reality", stream.getString("security"))
        val reality = stream.getJSONObject("realitySettings")
        assertEquals("www.microsoft.com", reality.getString("serverName"))
        assertEquals("chrome", reality.getString("fingerprint"))
        assertEquals(profile.publicKey, reality.getString("publicKey"))
    }

    @Test
    fun parsesVmessBase64() {
        val json = "{\"v\":\"2\",\"ps\":\"Test Node\",\"add\":\"1.2.3.4\",\"port\":\"8443\"," +
            "\"id\":\"d342d11e-d424-4583-b36e-524ab1f0afa4\",\"aid\":\"0\",\"scy\":\"auto\"," +
            "\"net\":\"ws\",\"type\":\"none\",\"host\":\"cdn.example.com\",\"path\":\"/ws\"," +
            "\"tls\":\"tls\",\"sni\":\"cdn.example.com\"}"
        val encoded = Base64.getEncoder().encodeToString(json.toByteArray(Charsets.UTF_8))
        val profile = ShareLinkParser.parseLink("vmess://$encoded")
        assertNotNull(profile)
        assertEquals("vmess", profile!!.protocol)
        assertEquals("1.2.3.4", profile.address)
        assertEquals(8443, profile.port)
        assertEquals("d342d11e-d424-4583-b36e-524ab1f0afa4", profile.id)
        assertEquals(0, profile.alterId)
        assertEquals("auto", profile.security)
        assertEquals("ws", profile.network)
        assertEquals("/ws", profile.wsPath)
        assertEquals("cdn.example.com", profile.wsHost)
        assertEquals("tls", profile.tlsMode)
        assertEquals("Test Node", profile.name)

        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vmess", outbound.getString("protocol"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("ws", stream.getString("network"))
        assertEquals("tls", stream.getString("security"))
        assertEquals("/ws", stream.getJSONObject("wsSettings").getString("path"))
        assertEquals(
            "cdn.example.com",
            stream.getJSONObject("wsSettings").getJSONObject("headers").getString("Host")
        )
    }

    @Test
    fun parsesTrojan() {
        val link = "trojan://Str0ngPass@t.example.com:443?sni=t.example.com&type=ws&path=%2Ftrojan#T"
        val profile = ShareLinkParser.parseLink(link)
        assertNotNull(profile)
        assertEquals("trojan", profile!!.protocol)
        assertEquals("t.example.com", profile.address)
        assertEquals(443, profile.port)
        assertEquals("Str0ngPass", profile.id)
        assertEquals("tls", profile.tlsMode)
        assertEquals("ws", profile.network)
        assertEquals("/trojan", profile.wsPath)

        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("trojan", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("Str0ngPass", server.getString("password"))
        val stream = outbound.getJSONObject("streamSettings")
        assertEquals("t.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
        assertEquals("/trojan", stream.getJSONObject("wsSettings").getString("path"))
    }

    @Test
    fun parsesShadowsocksSip002() {
        val userInfo = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:secret-pass".toByteArray(Charsets.UTF_8))
        val link = "ss://$userInfo@1.2.3.4:8388#SS%20Node"
        val profile = ShareLinkParser.parseLink(link)
        assertNotNull(profile)
        assertEquals("shadowsocks", profile!!.protocol)
        assertEquals("1.2.3.4", profile.address)
        assertEquals(8388, profile.port)
        assertEquals("aes-256-gcm", profile.method)
        assertEquals("secret-pass", profile.id)
        assertEquals("SS Node", profile.name)

        val config = JSONObject(ShareLinkParser.buildConfig(profile, 10808))
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("shadowsocks", outbound.getString("protocol"))
        val server = outbound.getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
        assertEquals("aes-256-gcm", server.getString("method"))
        assertEquals("secret-pass", server.getString("password"))
    }

    @Test
    fun parsesShadowsocksLegacy() {
        val payload = Base64.getEncoder()
            .encodeToString("chacha20-ietf-poly1305:pw@example.org:9999".toByteArray(Charsets.UTF_8))
        val profile = ShareLinkParser.parseLink("ss://$payload#Legacy")
        assertNotNull(profile)
        assertEquals("shadowsocks", profile!!.protocol)
        assertEquals("example.org", profile.address)
        assertEquals(9999, profile.port)
        assertEquals("chacha20-ietf-poly1305", profile.method)
        assertEquals("pw", profile.id)
    }

    @Test
    fun parsesSubscriptionBody() {
        val first = "trojan://pw@a.example.com:443#A"
        val second = "vless://uuid@b.example.com:8443?security=tls#B"
        val body = Base64.getEncoder()
            .encodeToString("$first\n$second".toByteArray(Charsets.UTF_8))
        val profiles = ShareLinkParser.parseAuto(body)
        assertEquals(2, profiles.size)
        assertEquals("a.example.com", profiles[0].address)
        assertEquals("b.example.com", profiles[1].address)
        assertEquals("tls", profiles[1].tlsMode)
    }

    @Test
    fun rejectsGarbage() {
        assertTrue(ShareLinkParser.parse("hello world").isEmpty())
        assertTrue(ShareLinkParser.parse("https://duckduckgo.com").isEmpty())
        assertTrue(ShareLinkParser.parseLink("vmess://!!!not-base64!!!") == null)
    }
}
