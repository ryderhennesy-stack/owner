package com.xrayvpn

import com.xrayvpn.handler.ShareLink
import com.xrayvpn.model.Profile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShareLinkTest {
    @Test
    fun `parses vless reality link`() {
        val link =
            "vless://b831381d-6324-4d53-ad4f-8cda48b30811@example.com:443?encryption=none&security=reality&sni=www.microsoft.com&fp=chrome&pbk=SbVKOEMjK0sIlbwg4akyBg5mL5KZwwB-ed4eEE7YnRc&sid=6ba85179&type=tcp&flow=xtls-rprx-vision#My%20Server"
        val p = ShareLink.parse(link)
        assertNotNull(p)
        p!!
        assertEquals(Profile.TYPE_VLESS, p.type)
        assertEquals("example.com", p.address)
        assertEquals(443, p.port)
        assertEquals("b831381d-6324-4d53-ad4f-8cda48b30811", p.uuid)
        assertEquals(Profile.SECURITY_REALITY, p.security)
        assertEquals("www.microsoft.com", p.sni)
        assertEquals("SbVKOEMjK0sIlbwg4akyBg5mL5KZwwB-ed4eEE7YnRc", p.publicKey)
        assertEquals("6ba85179", p.shortId)
        assertEquals("xtls-rprx-vision", p.flow)
        assertEquals("chrome", p.fingerprint)
        assertEquals("My Server", p.remark)
    }

    @Test
    fun `parses vmess base64 link`() {
        val payload = """
            {"v":"2","ps":"Test VMess","add":"vm.example.com","port":"8443","id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","aid":"0","scy":"auto","net":"ws","host":"cdn.example.com","path":"/ws","tls":"tls","sni":"vm.example.com"}
        """.trimIndent()
        val link = "vmess://" + ShareLink.base64Encode(payload.toByteArray(Charsets.UTF_8))
        val p = ShareLink.parse(link)
        assertNotNull(p)
        p!!
        assertEquals(Profile.TYPE_VMESS, p.type)
        assertEquals("vm.example.com", p.address)
        assertEquals(8443, p.port)
        assertEquals("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", p.uuid)
        assertEquals(Profile.SECURITY_TLS, p.security)
        assertEquals(Profile.NETWORK_WS, p.network)
        assertEquals("cdn.example.com", p.host)
        assertEquals("/ws", p.path)
    }

    @Test
    fun `parses trojan link`() {
        val link = "trojan://pass-word@t.example.com:443?sni=t.example.com&type=tcp#Trojan"
        val p = ShareLink.parse(link)
        assertNotNull(p)
        p!!
        assertEquals(Profile.TYPE_TROJAN, p.type)
        assertEquals("pass-word", p.password)
        assertEquals(Profile.SECURITY_TLS, p.security)
    }

    @Test
    fun `parses shadowsocks link with base64 userinfo`() {
        val userInfo = ShareLink.base64Encode("aes-256-gcm:secret123".toByteArray(Charsets.UTF_8))
        val link = "ss://$userInfo@ss.example.com:8388#SS"
        val p = ShareLink.parse(link)
        assertNotNull(p)
        p!!
        assertEquals(Profile.TYPE_SHADOWSOCKS, p.type)
        assertEquals("aes-256-gcm", p.method)
        assertEquals("secret123", p.password)
        assertEquals("ss.example.com", p.address)
        assertEquals(8388, p.port)
    }

    @Test
    fun `parses shadowsocks link with fully encoded body`() {
        val body = ShareLink.base64Encode("aes-128-gcm:pw@1.2.3.4:9999".toByteArray(Charsets.UTF_8))
        val p = ShareLink.parse("ss://$body#encoded")
        assertNotNull(p)
        p!!
        assertEquals("1.2.3.4", p.address)
        assertEquals(9999, p.port)
        assertEquals("encoded", p.remark)
    }

    @Test
    fun `rejects invalid links`() {
        assertNull(ShareLink.parse("https://example.com"))
        assertNull(ShareLink.parse("vless://not-a-uuid@host:1#x".replace("not-a-uuid", "")))
        assertNull(ShareLink.parse("vmess://!!!not-base64!!!"))
        assertNull(ShareLink.parse("garbage"))
    }

    @Test
    fun `roundtrips vless link`() {
        val link =
            "vless://b831381d-6324-4d53-ad4f-8cda48b30811@example.com:443?encryption=none&security=reality&sni=www.microsoft.com&fp=chrome&pbk=pbkvalue&sid=6ba85179&type=tcp&flow=xtls-rprx-vision#Roundtrip"
        val parsed = ShareLink.parse(link)!!
        val exported = ShareLink.toLink(parsed)!!
        val reparsed = ShareLink.parse(exported)!!
        assertEquals(parsed.address, reparsed.address)
        assertEquals(parsed.port, reparsed.port)
        assertEquals(parsed.uuid, reparsed.uuid)
        assertEquals(parsed.security, reparsed.security)
        assertEquals(parsed.publicKey, reparsed.publicKey)
        assertEquals(parsed.shortId, reparsed.shortId)
        assertEquals(parsed.flow, reparsed.flow)
        assertEquals(parsed.remark, reparsed.remark)
    }

    @Test
    fun `roundtrips shadowsocks link`() {
        val link = "ss://" + ShareLink.base64Encode("aes-256-gcm:pw".toByteArray()) + "@5.6.7.8:1234#r"
        val p = ShareLink.parse(link)!!
        val exported = ShareLink.toLink(p)!!
        assertTrue(exported.startsWith("ss://"))
        val reparsed = ShareLink.parse(exported)!!
        assertEquals(p.method, reparsed.method)
        assertEquals(p.password, reparsed.password)
        assertEquals(p.address, reparsed.address)
        assertEquals(p.port, reparsed.port)
    }
}
