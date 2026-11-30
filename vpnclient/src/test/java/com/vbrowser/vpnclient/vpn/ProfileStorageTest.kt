package com.vbrowser.vpnclient.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileStorageTest {

    @Test
    fun roundTripsMultipleProfiles() {
        val profiles = listOf(
            XrayProfile(
                name = "DE Reality",
                protocol = ShareLinkParser.PROTOCOL_VLESS,
                address = "a.example.com",
                port = 443,
                id = "uuid-1",
                tlsMode = ShareLinkParser.SECURITY_REALITY,
                publicKey = "pbk-value",
                shortId = "01ab",
                fingerprint = "chrome",
                sni = "www.microsoft.com",
                network = "tcp"
            ),
            XrayProfile(
                name = "NL vmess",
                protocol = ShareLinkParser.PROTOCOL_VMESS,
                address = "b.example.com",
                port = 8080,
                id = "uuid-2",
                alterId = 0,
                network = "ws",
                wsPath = "/ws",
                wsHost = "cdn.example.com"
            )
        )
        val json = ProfileStorage.toJson(profiles)
        val restored = ProfileStorage.fromJson(json)
        assertEquals(profiles, restored)
    }

    @Test
    fun roundTripsParsedSubscriptionLines() {
        val links = """
            vless://uuid-1@a.example.com:443?sni=www.microsoft.com&security=reality&pbk=K&sid=01&fp=chrome&type=tcp#DE%20Reality
            trojan://pass@b.example.com:443?sni=b.example.com#NL%20Trojan
            ss://YWVzLTI1Ni1nY206cGFzc3dvcmQ=@c.example.com:8388#SS%20Node
        """.trimIndent()
        val parsed = ShareLinkParser.parse(links)
        assertEquals(3, parsed.size)
        val restored = ProfileStorage.fromJson(ProfileStorage.toJson(parsed))
        assertEquals(parsed, restored)
        assertEquals("DE Reality", restored[0].name)
        assertEquals(ShareLinkParser.PROTOCOL_TROJAN, restored[1].protocol)
        assertEquals("aes-256-gcm", restored[2].method)
    }

    @Test
    fun toleratesCorruptedJson() {
        assertTrue(ProfileStorage.fromJson("not json at all").isEmpty())
        assertTrue(ProfileStorage.fromJson("").isEmpty())
        assertTrue(ProfileStorage.fromJson("[{\"port\":\"oops\"}]").isEmpty())
    }
}
