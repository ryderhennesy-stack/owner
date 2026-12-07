package app.siberia.engine

import app.siberia.engine.config.EngineOptions
import app.siberia.engine.config.SingboxConfigBuilder
import app.siberia.engine.model.Protocol
import app.siberia.engine.model.RealitySettings
import app.siberia.engine.model.ServerProfile
import app.siberia.engine.model.TlsSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SingboxConfigBuilderTest {

    private val reality = ServerProfile(
        id = "p1",
        name = "Reality node",
        protocol = Protocol.VLESS,
        server = "vpn.example.com",
        serverPort = 443,
        uuid = "uuid-1",
        flow = "xtls-rprx-vision",
        tls = TlsSettings(
            serverName = "www.microsoft.com",
            reality = RealitySettings(publicKey = "PBK", shortId = "01ab"),
            utlsFingerprint = "chrome",
        ),
    )

    private val hysteria = ServerProfile(
        id = "p2",
        name = "Hy2 node",
        protocol = Protocol.HYSTERIA2,
        server = "hy.example.com",
        serverPort = 36712,
        password = "pass",
        tls = TlsSettings(serverName = "hy.example.com", insecure = true),
    )

    @Test
    fun buildsValidConfigForSelectorOfAllProtocols() {
        val profiles = listOf(
            reality,
            hysteria,
            ServerProfile(id = "p3", name = "SS", protocol = Protocol.SHADOWSOCKS, server = "s", serverPort = 1, method = "m", password = "p"),
            ServerProfile(id = "p4", name = "TUIC", protocol = Protocol.TUIC, server = "t", serverPort = 2, uuid = "u", password = "p"),
            ServerProfile(id = "p5", name = "WG", protocol = Protocol.WIREGUARD, server = "w", serverPort = 3, privateKey = "k", peerPublicKey = "pk", localAddress = listOf("10.7.0.2")),
            ServerProfile(id = "p6", name = "SSH", protocol = Protocol.SSH, server = "x", serverPort = 4, authUser = "root", privateKey = "pem"),
        )
        val config = Json.parseToJsonElement(
            SingboxConfigBuilder.build(profiles, "p2", EngineOptions(routeRuDirect = true, blockAds = true)),
        ).jsonObject

        val outbounds = config["outbounds"] as JsonArray
        val selector = outbounds.first { (it as JsonObject)["tag"]?.toString() == "\"${SingboxConfigBuilder.SELECTOR_TAG}\"" } as JsonObject
        assertEquals("out-p2", (selector["default"] as kotlinx.serialization.json.JsonPrimitive).content)
        val tags = (selector["outbounds"] as JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }
        assertEquals(listOf("out-p1", "out-p2", "out-p3", "out-p4", "out-p5", "out-p6"), tags)

        val urlTest = outbounds.first { (it as JsonObject)["type"]?.let { t -> (t as kotlinx.serialization.json.JsonPrimitive).content } == "urltest" } as JsonObject
        assertNotNull(urlTest["outbounds"])

        val inbounds = config["inbounds"] as JsonArray
        val tun = (inbounds.first() as JsonObject)
        assertEquals("tun", (tun["type"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertTrue(((tun["inet4_address"] as JsonArray)[0] as kotlinx.serialization.json.JsonPrimitive).content.startsWith("172.19."))

        val route = config["route"]!!.jsonObject
        val rules = route["rules"] as JsonArray
        assertTrue(rules.any { (it as JsonObject)["outbound"]?.let { o -> (o as kotlinx.serialization.json.JsonPrimitive).content } == "direct-out" && it.jsonObject.containsKey("rule_set") })

        val ruleSets = route["rule_set"] as JsonArray
        assertEquals(3, ruleSets.size)

        val experimental = config["experimental"]!!.jsonObject
        val clashApi = experimental["clash_api"]!!.jsonObject
        assertEquals("127.0.0.1:19090", (clashApi["external_controller"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun blockQuicAddsUdp443Rule() {
        val config = Json.parseToJsonElement(
            SingboxConfigBuilder.build(listOf(reality), null, EngineOptions(blockQuic = true)),
        ).jsonObject
        val rules = config["route"]!!.jsonObject["rules"] as JsonArray
        assertTrue(rules.any { rule ->
            val obj = rule as JsonObject
            obj.containsKey("port") && obj.containsKey("network")
        })
    }

    @Test
    fun ipv6DisabledOmitsInet6() {
        val config = Json.parseToJsonElement(
            SingboxConfigBuilder.build(listOf(reality), null, EngineOptions(ipv6 = false)),
        ).jsonObject
        val tun = ((config["inbounds"] as JsonArray).first() as JsonObject)
        assertTrue(tun["inet6_address"] == null)
    }

    @Test
    fun realityNodeOutboundHasRealityTls() {
        val config = Json.parseToJsonElement(
            SingboxConfigBuilder.build(listOf(reality), null),
        ).jsonObject
        val vless = ((config["outbounds"] as JsonArray).first { it is JsonObject && (it as JsonObject)["tag"]?.let { t -> (t as kotlinx.serialization.json.JsonPrimitive).content } == "out-p1" } as JsonObject)
        assertEquals("vless", (vless["type"] as kotlinx.serialization.json.JsonPrimitive).content)
        val tls = vless["tls"]!!.jsonObject
        val realityObj = tls["reality"]!!.jsonObject
        assertEquals("PBK", (realityObj["public_key"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("chrome", (tls["utls"]!!.jsonObject["fingerprint"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun mixedInboundIsAdded() {
        val config = Json.parseToJsonElement(
            SingboxConfigBuilder.build(listOf(reality), null, EngineOptions(mixedPort = 9123)),
        ).jsonObject
        val inbounds = config["inbounds"] as JsonArray
        val mixed = inbounds.map { it.jsonObject }.first { (it["type"] as kotlinx.serialization.json.JsonPrimitive).content == "mixed" }
        assertEquals("mixed-in", (mixed["tag"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("127.0.0.1", (mixed["listen"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(9123, (mixed["listen_port"] as kotlinx.serialization.json.JsonPrimitive).content.toInt())
    }

    @Test
    fun emptyProfilesFails() {
        try {
            SingboxConfigBuilder.build(emptyList(), null)
            error("must fail")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("no profiles"))
        }
    }
}
