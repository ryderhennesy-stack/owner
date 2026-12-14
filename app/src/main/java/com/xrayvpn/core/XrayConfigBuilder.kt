package com.xrayvpn.core

import com.xrayvpn.model.Profile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object XrayConfigBuilder {
    const val SOCKS_PORT = 10808
    private val json = Json { prettyPrint = false }

    fun build(
        profile: Profile,
        tunEnabled: Boolean,
        blockAds: Boolean = false,
        bypassLan: Boolean = false,
        ipv6: Boolean = false,
        socksPort: Int = SOCKS_PORT,
        logDir: String? = null,
        customDns: String = "",
    ): String {
        val inbounds = buildJsonArray {
            if (tunEnabled) {
                add(
                    buildJsonObject {
                        put("tag", "tun")
                        put("protocol", "tun")
                        put("port", 0)
                        put("settings", buildJsonObject { put("mtu", 8500) })
                        put(
                            "sniffing",
                            buildJsonObject {
                                put("enabled", true)
                                put("destOverride", JsonArray(listOf(JsonPrimitive("http"), JsonPrimitive("tls"), JsonPrimitive("quic"))))
                            },
                        )
                    },
                )
            }
            add(
                buildJsonObject {
                    put("tag", "socks-in")
                    put("listen", "127.0.0.1")
                    put("port", socksPort)
                    put("protocol", "socks")
                    put("settings", buildJsonObject { put("udp", true); put("auth", "noauth") })
                    put(
                        "sniffing",
                        buildJsonObject {
                            put("enabled", true)
                            put("destOverride", JsonArray(listOf(JsonPrimitive("http"), JsonPrimitive("tls"), JsonPrimitive("quic"))))
                        },
                    )
                },
            )
        }

        val outbounds = buildJsonArray {
            add(buildOutbound(profile))
            add(
                buildJsonObject {
                    put("tag", "direct")
                    put("protocol", "freedom")
                },
            )
            add(
                buildJsonObject {
                    put("tag", "block")
                    put("protocol", "blackhole")
                },
            )
            add(
                buildJsonObject {
                    put("tag", "dns-out")
                    put("protocol", "dns")
                },
            )
        }

        val config = buildJsonObject {
            put(
                "log",
                buildJsonObject {
                    if (logDir != null) {
                        put("access", "$logDir/access.log")
                        put("error", "$logDir/error.log")
                        put("loglevel", "info")
                    } else {
                        put("loglevel", "warning")
                    }
                },
            )
            put(
                "dns",
                buildJsonObject {
                    put("queryStrategy", if (ipv6) "UseIP" else "UseIPv4")
                    put(
                        "servers",
                        JsonArray(
                            buildList {
                                if (bypassLan) add(JsonPrimitive("localhost"))
                                if (customDns.isNotBlank()) {
                                    add(JsonPrimitive(customDns))
                                } else {
                                    add(JsonPrimitive("1.1.1.1"))
                                    add(JsonPrimitive("8.8.8.8"))
                                }
                            },
                        ),
                    )
                },
            )
            put("inbounds", inbounds)
            put("outbounds", outbounds)
            put(
                "routing",
                buildJsonObject {
                    put("domainStrategy", "AsIs")
                    put("rules", buildRoutingRules(tunEnabled, blockAds, bypassLan))
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), config)
    }

    private fun buildRoutingRules(
        tunEnabled: Boolean,
        blockAds: Boolean,
        bypassLan: Boolean,
    ): JsonArray =
        buildJsonArray {
            if (tunEnabled) {
                add(
                    buildJsonObject {
                        put("type", "field")
                        put(
                            "inboundTag",
                            JsonArray(listOf(JsonPrimitive("tun"))),
                        )
                        put("port", "53")
                        put("outboundTag", "dns-out")
                    },
                )
            }
            if (blockAds) {
                add(
                    buildJsonObject {
                        put("type", "field")
                        put("outboundTag", "block")
                        put(
                            "domain",
                            JsonArray(listOf(JsonPrimitive("geosite:category-ads-all"))),
                        )
                    },
                )
            }
            if (bypassLan) {
                add(
                    buildJsonObject {
                        put("type", "field")
                        put("outboundTag", "direct")
                        put(
                            "ip",
                            JsonArray(listOf(JsonPrimitive("geoip:private"))),
                        )
                    },
                )
            }
        }

    private fun buildOutbound(p: Profile) = buildJsonObject {
        put("tag", "proxy")
        when (p.type) {
            Profile.TYPE_VLESS -> {
                put("protocol", "vless")
                put(
                    "settings",
                    buildJsonObject {
                        put(
                            "vnext",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("address", p.address)
                                        put("port", p.port)
                                        put(
                                            "users",
                                            buildJsonArray {
                                                add(
                                                    buildJsonObject {
                                                        put("id", p.uuid ?: "")
                                                        put("encryption", p.encryption ?: "none")
                                                        p.flow?.let { put("flow", it) }
                                                        put("level", 0)
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
            }
            Profile.TYPE_VMESS -> {
                put("protocol", "vmess")
                put(
                    "settings",
                    buildJsonObject {
                        put(
                            "vnext",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("address", p.address)
                                        put("port", p.port)
                                        put(
                                            "users",
                                            buildJsonArray {
                                                add(
                                                    buildJsonObject {
                                                        put("id", p.uuid ?: "")
                                                        put("security", p.encryption ?: "auto")
                                                        put("alterId", p.alterId)
                                                        put("level", 0)
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            },
                        )
                    },
                )
            }
            Profile.TYPE_TROJAN -> {
                put("protocol", "trojan")
                put(
                    "settings",
                    buildJsonObject {
                        put(
                            "servers",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("address", p.address)
                                        put("port", p.port)
                                        put("password", p.password ?: "")
                                        put("level", 0)
                                    },
                                )
                            },
                        )
                    },
                )
            }
            Profile.TYPE_SHADOWSOCKS -> {
                put("protocol", "shadowsocks")
                put(
                    "settings",
                    buildJsonObject {
                        put(
                            "servers",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("address", p.address)
                                        put("port", p.port)
                                        put("method", p.method ?: "")
                                        put("password", p.password ?: "")
                                        put("uot", true)
                                    },
                                )
                            },
                        )
                    },
                )
            }
        }
        put("streamSettings", buildStreamSettings(p))
        put("mux", buildJsonObject { put("enabled", false) })
    }

    private fun buildStreamSettings(p: Profile) = buildJsonObject {
        put("network", p.network)
        val security = p.security?.takeIf { it.isNotBlank() }
        put("security", security ?: "none")
        when (security) {
            Profile.SECURITY_TLS -> {
                put(
                    "tlsSettings",
                    buildJsonObject {
                        put("serverName", p.sni ?: p.host ?: p.address)
                        p.fingerprint?.let { put("fingerprint", it) }
                        p.alpn?.let { put("alpn", splitAlpn(it)) }
                        if (p.allowInsecure) put("allowInsecure", true)
                    },
                )
            }
            Profile.SECURITY_REALITY -> {
                put(
                    "realitySettings",
                    buildJsonObject {
                        put("serverName", p.sni ?: p.host ?: p.address)
                        p.fingerprint?.let { put("fingerprint", it) }
                        put("publicKey", p.publicKey ?: "")
                        put("shortId", p.shortId ?: "")
                        p.spiderX?.let { put("spiderX", it) }
                    },
                )
            }
        }
        when (p.network) {
            Profile.NETWORK_WS -> {
                put(
                    "wsSettings",
                    buildJsonObject {
                        put("path", p.path ?: "/")
                        p.host?.let { host ->
                            put("headers", buildJsonObject { put("Host", host) })
                        }
                    },
                )
            }
            Profile.NETWORK_GRPC -> {
                put(
                    "grpcSettings",
                    buildJsonObject {
                        put("serviceName", p.serviceName ?: "")
                    },
                )
            }
            Profile.NETWORK_HTTPUPGRADE -> {
                put(
                    "httpupgradeSettings",
                    buildJsonObject {
                        put("host", p.host ?: p.sni ?: p.address)
                        put("path", p.path ?: "/")
                    },
                )
            }
        }
    }

    private fun splitAlpn(alpn: String): JsonArray =
        buildJsonArray {
            alpn.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
                .forEach { add(JsonPrimitive(it)) }
        }

    fun buildKillSwitchConfig(): String {
        val config = buildJsonObject {
            put("log", buildJsonObject { put("loglevel", "warning") })
            put(
                "inbounds",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("tag", "tun")
                            put("protocol", "tun")
                            put("port", 0)
                            put("settings", buildJsonObject { put("mtu", 8500) })
                        },
                    )
                },
            )
            put(
                "outbounds",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("tag", "block")
                            put("protocol", "blackhole")
                        },
                    )
                },
            )
            put(
                "routing",
                buildJsonObject {
                    put(
                        "rules",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("type", "field")
                                    put(
                                        "inboundTag",
                                        JsonArray(listOf(JsonPrimitive("tun"))),
                                    )
                                    put("outboundTag", "block")
                                },
                            )
                        },
                    )
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), config)
    }
}
