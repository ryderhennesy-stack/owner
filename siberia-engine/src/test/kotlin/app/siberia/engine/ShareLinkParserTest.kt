package app.siberia.engine

import app.siberia.engine.model.Protocol
import app.siberia.engine.model.TransportType
import app.siberia.engine.parser.ShareLinkParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareLinkParserTest {

    @Test
    fun parsesVlessReality() {
        val link = "vless://a3cf1c3a-7ab1-4b3c-9d9f-1e2f3a4b5c6d@vpn.example.com:443?" +
            "encryption=none&security=reality&sni=www.microsoft.com&fp=chrome&pbk=PUBKEY123&sid=ab12&type=tcp&flow=xtls-rprx-vision#Siberia%20Reality"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.VLESS, profile.protocol)
        assertEquals("vpn.example.com", profile.server)
        assertEquals(443, profile.serverPort)
        assertEquals("a3cf1c3a-7ab1-4b3c-9d9f-1e2f3a4b5c6d", profile.uuid)
        assertEquals("xtls-rprx-vision", profile.flow)
        assertEquals("Siberia Reality", profile.name)
        val reality = profile.tls?.reality
        assertNotNull(reality)
        assertEquals("PUBKEY123", reality.publicKey)
        assertEquals("ab12", reality.shortId)
        assertEquals("www.microsoft.com", profile.tls?.serverName)
        assertEquals("chrome", profile.tls?.utlsFingerprint)
    }

    @Test
    fun parsesVlessWsTls() {
        val link = "vless://uuid@1.2.3.4:8443?security=tls&sni=cdn.example.com&type=ws&path=%2Fws&host=cdn.example.com#node"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.VLESS, profile.protocol)
        assertEquals(TransportType.WS, profile.transport?.type)
        assertEquals("/ws", profile.transport?.path)
        assertEquals("cdn.example.com", profile.transport?.host)
        assertEquals("cdn.example.com", profile.tls?.serverName)
    }

    @Test
    fun parsesVmessBase64() {
        val json = """{"v":"2","ps":"Мой сервер","add":"5.6.7.8","port":"2052","id":"uuid-1","aid":"0",
            "scy":"auto","net":"ws","host":"example.com","path":"/ray","tls":"","sni":""}"""
        val encoded = java.util.Base64.getEncoder().encodeToString(json.toByteArray())
        val profile = ShareLinkParser.parseLine("vmess://$encoded")!!
        assertEquals(Protocol.VMESS, profile.protocol)
        assertEquals("5.6.7.8", profile.server)
        assertEquals(2052, profile.serverPort)
        assertEquals("Мой сервер", profile.name)
        assertEquals(TransportType.WS, profile.transport?.type)
        assertEquals("auto", profile.security)
    }

    @Test
    fun parsesTrojan() {
        val link = "trojan://pass123@t.example.org:443?security=tls&sni=t.example.org&type=tcp#trojan-node"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.TROJAN, profile.protocol)
        assertEquals("pass123", profile.password)
        assertEquals("t.example.org", profile.tls?.serverName)
    }

    @Test
    fun parsesShadowsocksSip002Base64Userinfo() {
        val userinfo = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("2022-blake3-aes-128-gcm:secretpass".toByteArray())
        val link = "ss://$userinfo@9.9.9.9:8388#ss-node"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.SHADOWSOCKS, profile.protocol)
        assertEquals("2022-blake3-aes-128-gcm", profile.method)
        assertEquals("secretpass", profile.password)
        assertEquals(8388, profile.serverPort)
    }

    @Test
    fun parsesShadowsocksLegacyBase64() {
        val legacy = java.util.Base64.getEncoder().encodeToString("aes-256-gcm:pw@10.0.0.1:443".toByteArray())
        val profile = ShareLinkParser.parseLine("ss://$legacy#legacy")!!
        assertEquals(Protocol.SHADOWSOCKS, profile.protocol)
        assertEquals("aes-256-gcm", profile.method)
        assertEquals("10.0.0.1", profile.server)
        assertEquals(443, profile.serverPort)
    }

    @Test
    fun parsesHysteria2() {
        val link = "hysteria2://hy-pass@hy.example.com:36712?insecure=1&obfs=salamander&obfs-password=obfssecret&sni=hy.example.com#hy2"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.HYSTERIA2, profile.protocol)
        assertEquals("hy-pass", profile.password)
        assertEquals("obfssecret", profile.obfsPassword)
        assertTrue(profile.tls?.insecure == true)
        assertEquals(listOf("h3"), profile.tls?.alpn)
    }

    @Test
    fun parsesTuic() {
        val link = "tuic://11111111-2222-3333-4444-555555555555:tuicpass@tuic.example.com:443?" +
            "congestion_control=bbr&udp_relay_mode=native&alpn=h3&sni=tuic.example.com#tuic-node"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.TUIC, profile.protocol)
        assertEquals("11111111-2222-3333-4444-555555555555", profile.uuid)
        assertEquals("tuicpass", profile.password)
        assertEquals("bbr", profile.congestionControl)
        assertEquals("native", profile.udpRelayMode)
    }

    @Test
    fun parsesWireguard() {
        val link = "wg://privKEY==@wg.example.com:51820?publicKey=peerPUB&presharedKey=psk&" +
            "address=10.7.0.2%2F32&mtu=1420&persistentKeepalive=25#wg-node"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.WIREGUARD, profile.protocol)
        assertEquals("privKEY==", profile.privateKey)
        assertEquals("peerPUB", profile.peerPublicKey)
        assertEquals("psk", profile.presharedKey)
        assertEquals(listOf("10.7.0.2"), profile.localAddress)
        assertEquals(1420, profile.mtu)
        assertEquals(25, profile.keepAliveInterval)
    }

    @Test
    fun parsesSsh() {
        val link = "ssh://root@ssh.example.com:22?private_key=PEMDATA#ssh-node"
        val profile = ShareLinkParser.parseLine(link)!!
        assertEquals(Protocol.SSH, profile.protocol)
        assertEquals("root", profile.authUser)
        assertEquals("PEMDATA", profile.privateKey)
        assertEquals(22, profile.serverPort)
    }

    @Test
    fun parsesSocks() {
        val profile = ShareLinkParser.parseLine("socks://user:pass@127.0.0.1:1080#local-socks")!!
        assertEquals(Protocol.SOCKS, profile.protocol)
        assertEquals("user", profile.authUser)
        assertEquals("pass", profile.password)
    }

    @Test
    fun rejectsPlainUrls() {
        assertNull(ShareLinkParser.parseLine("https://example.com/page"))
        assertNull(ShareLinkParser.parseLine("not a link"))
    }

    @Test
    fun parsesSubscriptionList() {
        val list = listOf(
            "vless://uuid1@1.1.1.1:443?security=reality&pbk=K&sid=s#n1",
            "trojan://pw@2.2.2.2:443#n2",
            "",
            "https://example.com",
        ).joinToString("\n")
        val profiles = ShareLinkParser.parse(list)
        assertEquals(2, profiles.size)
    }
}
