package com.securetunnel.vpn.core

import com.securetunnel.vpn.data.ConfigType
import com.securetunnel.vpn.data.ServerProfile
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress

object XrayConfigBuilder {

    fun build(
        profile: ServerProfile,
        mtu: Int,
        outboundInterface: String?,
        ruDirect: Boolean = false,
        mtuOnly: Boolean = false
    ): String {
        val resolvedAddress = resolveAddress(profile.address)
        val json = JSONObject()
        json.put("log", JSONObject().put("loglevel", "warning"))
        json.put("stats", JSONObject())
        json.put(
            "policy",
            JSONObject().put(
                "levels",
                JSONObject().put(
                    "0",
                    JSONObject()
                        .put("handshake", 4)
                        .put("connIdle", 300)
                        .put("uplinkOnly", 0)
                        .put("downlinkOnly", 0)
                )
            )
        )

        val tunSettings = JSONObject().put("mtu", mtu)
        if (!outboundInterface.isNullOrBlank()) {
            tunSettings.put("autoOutboundsInterface", outboundInterface)
        }
        val inbounds = JSONArray().put(
            JSONObject()
                .put("protocol", "tun")
                .put("settings", tunSettings)
                .put("tag", "tun_in")
                .put(
                    "sniffing",
                    JSONObject()
                        .put("enabled", true)
                        .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
                        .put("routeOnly", !ruDirect)
                )
        )
        json.put("inbounds", inbounds)

        val outbounds = JSONArray()
        if (!mtuOnly) {
            outbounds.put(buildProxyOutbound(profile, resolvedAddress))
        }
        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        outbounds.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        json.put("outbounds", outbounds)

        val rules = JSONArray()
        if (!mtuOnly) {
            if (ruDirect) {
                rules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("domain", JSONArray(listOf("geosite:category-ru")))
                        .put("outboundTag", "direct")
                )
                rules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("ip", JSONArray(listOf("geoip:ru", "geoip:private")))
                        .put("outboundTag", "direct")
                )
            }
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("inboundTag", JSONArray(listOf("tun_in")))
                    .put("outboundTag", "proxy")
            )
        }
        json.put(
            "routing",
            JSONObject()
                .put("domainStrategy", if (ruDirect) "IPIfNonMatch" else "AsIs")
                .put("rules", rules)
        )

        return json.toString()
    }

    private fun resolveAddress(address: String): String {
        if (address.isBlank()) return address
        return if (isIpAddress(address)) {
            address
        } else {
            runCatching { InetAddress.getByName(address).hostAddress }.getOrNull() ?: address
        }
    }

    private fun isIpAddress(value: String): Boolean =
        runCatching { InetAddress.getByName(value) }.getOrNull()?.hostAddress == value

    private fun streamSettings(p: ServerProfile): JSONObject {
        val stream = JSONObject().put("network", p.network)
        when (p.security) {
            "tls" -> {
                stream.put("security", "tls")
                val tls = JSONObject()
                val serverName = p.sni.ifBlank { p.host.ifBlank { p.address } }
                if (serverName.isNotBlank()) tls.put("serverName", serverName)
                if (p.fingerprint.isNotBlank()) tls.put("fingerprint", p.fingerprint)
                if (p.alpn.isNotBlank()) tls.put("alpn", JSONArray(p.alpn.split(",").map { it.trim() }))
                tls.put("allowInsecure", false)
                stream.put("tlsSettings", tls)
            }
            "reality" -> {
                stream.put("security", "reality")
                val reality = JSONObject()
                val serverName = p.sni.ifBlank { p.host.ifBlank { p.address } }
                if (serverName.isNotBlank()) reality.put("serverName", serverName)
                if (p.fingerprint.isNotBlank()) reality.put("fingerprint", p.fingerprint)
                if (p.publicKey.isNotBlank()) reality.put("publicKey", p.publicKey)
                if (p.shortId.isNotBlank()) reality.put("shortId", p.shortId)
                if (p.spiderX.isNotBlank()) reality.put("spiderX", p.spiderX)
                stream.put("realitySettings", reality)
            }
            else -> stream.put("security", "none")
        }
        when (p.network) {
            "ws" -> {
                val ws = JSONObject()
                if (p.path.isNotBlank()) ws.put("path", p.path)
                if (p.host.isNotBlank()) {
                    ws.put("headers", JSONObject().put("Host", p.host))
                }
                stream.put("wsSettings", ws)
            }
            "grpc" -> {
                val grpc = JSONObject()
                if (p.grpcService.isNotBlank()) grpc.put("serviceName", p.grpcService)
                grpc.put("multiMode", p.grpcMode)
                stream.put("grpcSettings", grpc)
            }
            "httpupgrade" -> {
                val hu = JSONObject()
                if (p.path.isNotBlank()) hu.put("path", p.path)
                if (p.host.isNotBlank()) hu.put("host", p.host)
                stream.put("httpupgradeSettings", hu)
            }
            else -> {
                if (p.headerType == "http") {
                    val request = JSONObject()
                        .put("version", "1.1")
                        .put("method", "GET")
                        .put("path", JSONArray(listOf(p.path.ifBlank { "/" })))
                    val headers = JSONObject()
                    if (p.host.isNotBlank()) headers.put("Host", JSONArray(p.host.split(",").map { it.trim() }))
                    headers.put(
                        "User-Agent",
                        JSONArray(
                            listOf(
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/127.0.0.0 Safari/537.36"
                            )
                        )
                    )
                    headers.put("Accept-Encoding", JSONArray(listOf("gzip, deflate")))
                    headers.put("Connection", JSONArray(listOf("keep-alive")))
                    headers.put("Pragma", "no-cache")
                    request.put("headers", headers)
                    stream.put(
                        "tcpSettings",
                        JSONObject().put("header", JSONObject().put("type", "http").put("request", request))
                    )
                }
            }
        }
        return stream
    }

    private fun buildProxyOutbound(p: ServerProfile, resolvedAddress: String): JSONObject {
        val outbound = JSONObject().put("tag", "proxy")
        val settings = JSONObject()
        when (p.configType) {
            ConfigType.VLESS -> {
                outbound.put("protocol", "vless")
                val user = JSONObject()
                    .put("id", p.uuid)
                    .put("encryption", "none")
                    .put("level", 8)
                if (p.flow.isNotBlank()) user.put("flow", p.flow)
                settings.put(
                    "vnext",
                    JSONArray().put(
                        JSONObject()
                            .put("address", resolvedAddress)
                            .put("port", p.port)
                            .put("users", JSONArray().put(user))
                    )
                )
            }
            ConfigType.VMESS -> {
                outbound.put("protocol", "vmess")
                val user = JSONObject()
                    .put("id", p.uuid)
                    .put("alterId", 0)
                    .put("security", p.encryption.ifBlank { "auto" })
                    .put("level", 8)
                settings.put(
                    "vnext",
                    JSONArray().put(
                        JSONObject()
                            .put("address", resolvedAddress)
                            .put("port", p.port)
                            .put("users", JSONArray().put(user))
                    )
                )
            }
            ConfigType.TROJAN -> {
                outbound.put("protocol", "trojan")
                settings.put(
                    "servers",
                    JSONArray().put(
                        JSONObject()
                            .put("address", resolvedAddress)
                            .put("port", p.port)
                            .put("password", p.password)
                            .put("level", 8)
                    )
                )
            }
            ConfigType.SHADOWSOCKS -> {
                outbound.put("protocol", "shadowsocks")
                settings.put(
                    "servers",
                    JSONArray().put(
                        JSONObject()
                            .put("address", resolvedAddress)
                            .put("port", p.port)
                            .put("method", p.method)
                            .put("password", p.password)
                            .put("ota", false)
                            .put("level", 8)
                    )
                )
            }
        }
        outbound.put("settings", settings)
        outbound.put("streamSettings", streamSettings(p))
        if (p.muxEnabled) {
            outbound.put("mux", JSONObject().put("enabled", true).put("concurrency", 8))
        }
        return outbound
    }
}
