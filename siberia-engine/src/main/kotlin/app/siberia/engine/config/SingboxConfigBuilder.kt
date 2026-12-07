package app.siberia.engine.config

import app.siberia.engine.model.Protocol
import app.siberia.engine.model.ServerProfile
import app.siberia.engine.model.TlsSettings
import app.siberia.engine.model.TransportSettings
import app.siberia.engine.model.TransportType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

data class EngineOptions(
    val mtu: Int = 9000,
    val strictRoute: Boolean = true,
    val ipv6: Boolean = false,
    val routeRuDirect: Boolean = true,
    val blockAds: Boolean = false,
    val blockQuic: Boolean = false,
    val remoteDns: String = "https://1.1.1.1/dns-query",
    val clashApiPort: Int = 19090,
    val mixedPort: Int = 9091,
)

object SingboxConfigBuilder {

    const val SELECTOR_TAG = "Siberia"
    const val AUTO_TAG = "auto"
    const val DIRECT_TAG = "direct-out"
    const val BLOCK_TAG = "block-out"
    const val DNS_OUT_TAG = "dns-out"

    fun build(profiles: List<ServerProfile>, selectedId: String?, options: EngineOptions = EngineOptions()): String {
        val selected = profiles.firstOrNull { it.id == selectedId } ?: profiles.firstOrNull()
            ?: throw IllegalArgumentException("no profiles")
        val config = buildJsonObject {
            put("log", buildJsonObject {
                put("level", "warn")
                put("timestamp", true)
            })
            put("dns", buildDns(options))
            put("ntp", buildJsonObject {
                put("enabled", true)
                put("server", "time.apple.com")
                put("detour", DIRECT_TAG)
            })
            putJsonArray("inbounds") {
                add(buildTunInbound(options))
                add(buildMixedInbound(options))
            }
            putJsonArray("outbounds") {
                add(buildSelector(profiles, selected))
                add(buildUrlTest(profiles))
                for (profile in profiles) {
                    add(buildOutbound(profile, options))
                    if (profile.protocol == Protocol.SHADOWTLS) {
                        add(buildShadowsocksInner(profile))
                    }
                }
                add(buildJsonObject {
                    put("type", "dns")
                    put("tag", DNS_OUT_TAG)
                })
                add(buildJsonObject {
                    put("type", "direct")
                    put("tag", DIRECT_TAG)
                })
                add(buildJsonObject {
                    put("type", "block")
                    put("tag", BLOCK_TAG)
                })
            }
            put("route", buildRoute(options))
            put("experimental", buildJsonObject {
                putJsonObject("clash_api") {
                    put("external_controller", "127.0.0.1:${options.clashApiPort}")
                    put("default_mode", "rule")
                }
                putJsonObject("cache_file") {
                    put("enabled", true)
                    put("store_rdrc", true)
                }
            })
        }
        return Json.encodeToString(JsonElement.serializer(), config)
    }

    private fun buildDns(options: EngineOptions): JsonObject = buildJsonObject {
        putJsonArray("servers") {
            add(buildJsonObject {
                put("tag", "dns-proxy")
                put("address", options.remoteDns)
                put("detour", SELECTOR_TAG)
                put("address_resolver", "dns-direct")
                put("strategy", if (options.ipv6) "prefer_ipv4" else "ipv4_only")
            })
            add(buildJsonObject {
                put("tag", "dns-direct")
                put("address", "local")
                put("detour", DIRECT_TAG)
            })
            add(buildJsonObject {
                put("tag", "dns-block")
                put("address", "rcode://success")
            })
        }
        putJsonArray("rules") {
            add(buildJsonObject {
                put("outbound", "any")
                put("server", "dns-direct")
            })
            add(buildJsonObject {
                put("clash_mode", "Direct")
                put("server", "dns-direct")
            })
            add(buildJsonObject {
                put("clash_mode", "Global")
                put("server", "dns-proxy")
            })
            if (options.blockAds) {
                add(buildJsonObject {
                    put("rule_set", JsonArray(listOf(JsonPrimitive("geosite-ads"))))
                    put("server", "dns-block")
                })
            }
            if (options.routeRuDirect) {
                add(buildJsonObject {
                    put("rule_set", JsonArray(listOf(JsonPrimitive("geosite-ru"))))
                    put("server", "dns-direct")
                })
            }
        }
        put("final", "dns-proxy")
        put("strategy", if (options.ipv6) "prefer_ipv4" else "ipv4_only")
        put("independent_cache", true)
    }

    private fun buildTunInbound(options: EngineOptions): JsonObject = buildJsonObject {
        put("type", "tun")
        put("tag", "tun-in")
        put("interface_name", "siberia0")
        put("mtu", options.mtu)
        putJsonArray("inet4_address") { add(JsonPrimitive("172.19.0.1/30")) }
        if (options.ipv6) {
            putJsonArray("inet6_address") { add(JsonPrimitive("fdfe:dcba:9876::1/126")) }
        }
        put("auto_route", true)
        put("strict_route", options.strictRoute)
        put("stack", "mixed")
        put("sniff", true)
        put("sniff_override_destination", false)
    }

    private fun buildMixedInbound(options: EngineOptions): JsonObject = buildJsonObject {
        put("type", "mixed")
        put("tag", "mixed-in")
        put("listen", "127.0.0.1")
        put("listen_port", options.mixedPort)
        put("sniff", true)
    }

    private fun buildSelector(profiles: List<ServerProfile>, selected: ServerProfile?): JsonObject {
        val tags = profiles.map { it.tag }
        return buildJsonObject {
            put("type", "selector")
            put("tag", SELECTOR_TAG)
            put("outbounds", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
            put("default", selected?.tag ?: tags.firstOrNull() ?: AUTO_TAG)
            put("interrupt_exist_connections", true)
        }
    }

    private fun buildUrlTest(profiles: List<ServerProfile>): JsonObject = buildJsonObject {
        put("type", "urltest")
        put("tag", AUTO_TAG)
        put("outbounds", buildJsonArray { profiles.forEach { add(JsonPrimitive(it.tag)) } })
        put("url", "https://www.gstatic.com/generate_204")
        put("interval", "3m")
        put("tolerance", 50)
    }

    private fun buildOutbound(profile: ServerProfile, options: EngineOptions): JsonObject = buildJsonObject {
        when (profile.protocol) {
            Protocol.VLESS -> {
                put("type", "vless")
                put("uuid", profile.uuid ?: "")
                if (!profile.flow.isNullOrEmpty()) put("flow", profile.flow)
                put("packet_encoding", "xudp")
                profile.tls?.let { put("tls", buildTls(it)) }
                profile.transport?.let { put("transport", buildTransport(it)) }
            }
            Protocol.VMESS -> {
                put("type", "vmess")
                put("uuid", profile.uuid ?: "")
                put("security", profile.security ?: "auto")
                put("alter_id", profile.alterId)
                put("packet_encoding", "xudp")
                profile.tls?.let { put("tls", buildTls(it)) }
                profile.transport?.let { put("transport", buildTransport(it)) }
            }
            Protocol.TROJAN -> {
                put("type", "trojan")
                put("password", profile.password ?: "")
                profile.tls?.let { put("tls", buildTls(it)) }
                profile.transport?.let { put("transport", buildTransport(it)) }
            }
            Protocol.SHADOWSOCKS -> {
                put("type", "shadowsocks")
                put("method", profile.method ?: "2022-blake3-aes-128-gcm")
                put("password", profile.password ?: "")
            }
            Protocol.SHADOWTLS -> {
                put("type", "shadowtls")
                put("version", 3)
                put("password", profile.password ?: "")
                put("tls", buildTls(profile.tls ?: TlsSettings(serverName = profile.server)))
            }
            Protocol.HYSTERIA2 -> {
                put("type", "hysteria2")
                if (!profile.password.isNullOrEmpty()) put("password", profile.password)
                if (!profile.obfsPassword.isNullOrEmpty()) {
                    put("obfs", buildJsonObject {
                        put("type", "salamander")
                        put("password", profile.obfsPassword)
                    })
                }
                put("tls", buildTls(profile.tls ?: TlsSettings(serverName = profile.server)))
            }
            Protocol.TUIC -> {
                put("type", "tuic")
                if (!profile.uuid.isNullOrEmpty()) put("uuid", profile.uuid)
                if (!profile.password.isNullOrEmpty()) put("password", profile.password)
                put("congestion_control", profile.congestionControl ?: "bbr")
                put("udp_relay_mode", profile.udpRelayMode ?: "native")
                put("tls", buildTls(profile.tls ?: TlsSettings(serverName = profile.server, alpn = listOf("h3"))))
            }
            Protocol.WIREGUARD -> {
                put("type", "wireguard")
                put("private_key", profile.privateKey ?: "")
                put("peer_public_key", profile.peerPublicKey ?: "")
                if (!profile.presharedKey.isNullOrEmpty()) put("preshared_key", profile.presharedKey)
                putJsonArray("local_address") {
                    profile.localAddress.forEach { add(JsonPrimitive(it)) }
                }
                if (!profile.reserved.isNullOrEmpty()) {
                    putJsonArray("reserved") {
                        profile.reserved.forEach { add(JsonPrimitive(it)) }
                    }
                }
                if (profile.mtu > 0) put("mtu", profile.mtu)
            }
            Protocol.SSH -> {
                put("type", "ssh")
                put("user", profile.authUser ?: "root")
                if (!profile.password.isNullOrEmpty()) put("password", profile.password)
                if (!profile.privateKey.isNullOrEmpty()) put("private_key", profile.privateKey)
                if (!profile.hostKey.isNullOrEmpty()) {
                    putJsonArray("host_key") { add(JsonPrimitive(profile.hostKey)) }
                }
            }
            Protocol.SOCKS -> {
                put("type", "socks")
                put("version", "5")
                if (!profile.authUser.isNullOrEmpty()) {
                    put("username", profile.authUser)
                    put("password", profile.password ?: "")
                }
            }
            Protocol.HTTP -> {
                put("type", "http")
                if (!profile.authUser.isNullOrEmpty()) {
                    put("username", profile.authUser)
                    put("password", profile.password ?: "")
                }
            }
        }
        put("tag", profile.tag)
        put("server", profile.server)
        put("server_port", profile.serverPort)
    }

    private fun buildShadowsocksInner(profile: ServerProfile): JsonObject = buildJsonObject {
        put("type", "shadowsocks")
        put("tag", profile.tag + "-ss")
        put("method", profile.method ?: "2022-blake3-aes-128-gcm")
        put("password", profile.innerPassword ?: profile.obfsPassword ?: "")
        put("detour", profile.tag)
    }

    private fun buildTls(tls: TlsSettings): JsonObject = buildJsonObject {
        put("enabled", true)
        if (tls.serverName.isNotEmpty()) put("server_name", tls.serverName)
        if (tls.insecure) put("insecure", true)
        if (tls.alpn.isNotEmpty()) {
            putJsonArray("alpn") { tls.alpn.forEach { add(JsonPrimitive(it)) } }
        }
        if (!tls.utlsFingerprint.isNullOrEmpty()) {
            put("utls", buildJsonObject {
                put("enabled", true)
                put("fingerprint", tls.utlsFingerprint)
            })
        }
        if (tls.reality != null) {
            put("reality", buildJsonObject {
                put("enabled", true)
                put("public_key", tls.reality.publicKey)
                if (tls.reality.shortId.isNotEmpty()) put("short_id", tls.reality.shortId)
            })
        }
    }

    private fun buildTransport(transport: TransportSettings): JsonObject = buildJsonObject {
        when (transport.type) {
            TransportType.WS -> {
                put("type", "ws")
                if (transport.path.isNotEmpty()) put("path", transport.path)
                if (transport.host.isNotEmpty()) {
                    put("headers", buildJsonObject { put("Host", transport.host) })
                }
                if (transport.maxEarlyData > 0) {
                    put("max_early_data", transport.maxEarlyData)
                    if (transport.earlyDataHeaderName.isNotEmpty()) {
                        put("early_data_header_name", transport.earlyDataHeaderName)
                    }
                }
            }
            TransportType.HTTP -> {
                put("type", "http")
                if (transport.path.isNotEmpty()) put("path", transport.path)
                if (transport.host.isNotEmpty()) {
                    putJsonArray("host") { add(JsonPrimitive(transport.host)) }
                }
                if (transport.method.isNotEmpty()) put("method", transport.method)
            }
            TransportType.HTTPUPGRADE -> {
                put("type", "httpupgrade")
                if (transport.path.isNotEmpty()) put("path", transport.path)
                if (transport.host.isNotEmpty()) put("host", transport.host)
            }
            TransportType.GRPC -> {
                put("type", "grpc")
                if (transport.serviceName.isNotEmpty()) put("service_name", transport.serviceName)
            }
            TransportType.QUIC -> put("type", "quic")
        }
    }

    private fun buildRoute(options: EngineOptions): JsonObject {
        val ruleSets = mutableListOf<JsonObject>()
        if (options.blockAds) {
            ruleSets += remoteRuleSet("geosite-ads", "https://raw.githubusercontent.com/SagerNet/sing-geosite/rule-set/geosite/category-ads-all.srs")
        }
        if (options.routeRuDirect) {
            ruleSets += remoteRuleSet("geosite-ru", "https://raw.githubusercontent.com/SagerNet/sing-geosite/rule-set/geosite/category-ru.srs")
            ruleSets += remoteRuleSet("geoip-ru", "https://raw.githubusercontent.com/SagerNet/sing-geoip/rule-set/geoip-ru.srs")
        }
        return buildJsonObject {
            putJsonArray("rules") {
                add(buildJsonObject {
                    put("protocol", "dns")
                    put("outbound", DNS_OUT_TAG)
                })
                if (options.blockAds) {
                    add(buildJsonObject {
                        put("rule_set", JsonArray(listOf(JsonPrimitive("geosite-ads"))))
                        put("outbound", BLOCK_TAG)
                    })
                }
                if (options.blockQuic) {
                    add(buildJsonObject {
                        put("port", 443)
                        put("network", "udp")
                        put("outbound", BLOCK_TAG)
                    })
                }
                add(buildJsonObject {
                    put("ip_is_private", true)
                    put("outbound", DIRECT_TAG)
                })
                if (options.routeRuDirect) {
                    add(buildJsonObject {
                        put("rule_set", JsonArray(listOf(JsonPrimitive("geosite-ru"), JsonPrimitive("geoip-ru"))))
                        put("outbound", DIRECT_TAG)
                    })
                }
            }
            if (ruleSets.isNotEmpty()) {
                putJsonArray("rule_set") { ruleSets.forEach { add(it) } }
            }
            put("final", SELECTOR_TAG)
            put("auto_detect_interface", true)
        }
    }

    private fun remoteRuleSet(tag: String, url: String): JsonObject = buildJsonObject {
        put("type", "remote")
        put("tag", tag)
        put("format", "binary")
        put("url", url)
        put("download_detour", DIRECT_TAG)
        put("update_interval", "7d")
    }
}
