package com.xrayvpn.model

import kotlinx.serialization.Serializable

@Serializable
data class Profile(
    val id: String,
    val remark: String = "",
    val type: String = TYPE_VLESS,
    val address: String = "",
    val port: Int = 443,
    val uuid: String? = null,
    val password: String? = null,
    val method: String? = null,
    val encryption: String? = null,
    val alterId: Int = 0,
    val flow: String? = null,
    val security: String? = null,
    val sni: String? = null,
    val fingerprint: String? = null,
    val publicKey: String? = null,
    val shortId: String? = null,
    val spiderX: String? = null,
    val alpn: String? = null,
    val allowInsecure: Boolean = false,
    val network: String = NETWORK_TCP,
    val host: String? = null,
    val path: String? = null,
    val serviceName: String? = null,
    val subscriptionId: String? = null,
) {
    val displayName: String
        get() = remark.ifBlank { "$address:$port" }

    val subtitle: String
        get() {
            val securityLabel = when (security) {
                SECURITY_TLS -> "TLS"
                SECURITY_REALITY -> "Reality"
                else -> null
            }
            val parts = listOfNotNull(type.uppercase(), network, securityLabel)
            return parts.joinToString(" · ") + "\n$address:$port"
        }

    companion object {
        const val TYPE_VLESS = "vless"
        const val TYPE_VMESS = "vmess"
        const val TYPE_TROJAN = "trojan"
        const val TYPE_SHADOWSOCKS = "shadowsocks"

        const val NETWORK_TCP = "tcp"
        const val NETWORK_WS = "ws"
        const val NETWORK_GRPC = "grpc"
        const val NETWORK_HTTPUPGRADE = "httpupgrade"

        const val SECURITY_TLS = "tls"
        const val SECURITY_REALITY = "reality"

        val TYPES = listOf(TYPE_VLESS, TYPE_VMESS, TYPE_TROJAN, TYPE_SHADOWSOCKS)
        val NETWORKS = listOf(NETWORK_TCP, NETWORK_WS, NETWORK_GRPC, NETWORK_HTTPUPGRADE)
    }
}
