package app.siberia.engine.model

enum class Protocol {
    VLESS,
    VMESS,
    TROJAN,
    SHADOWSOCKS,
    SHADOWTLS,
    HYSTERIA2,
    TUIC,
    WIREGUARD,
    SSH,
    SOCKS,
    HTTP,
}

enum class TransportType {
    WS,
    GRPC,
    HTTP,
    HTTPUPGRADE,
    QUIC,
}

@kotlinx.serialization.Serializable
data class RealitySettings(
    val publicKey: String,
    val shortId: String = "",
)

@kotlinx.serialization.Serializable
data class TlsSettings(
    val serverName: String = "",
    val insecure: Boolean = false,
    val alpn: List<String> = emptyList(),
    val reality: RealitySettings? = null,
    val utlsFingerprint: String? = null,
) {
    val enabled: Boolean get() = serverName.isNotEmpty() || reality != null || alpn.isNotEmpty()
}

@kotlinx.serialization.Serializable
data class TransportSettings(
    val type: TransportType,
    val path: String = "",
    val host: String = "",
    val serviceName: String = "",
    val method: String = "",
    val maxEarlyData: Int = 0,
    val earlyDataHeaderName: String = "",
    val headers: Map<String, String> = emptyMap(),
)

@kotlinx.serialization.Serializable
data class ServerProfile(
    val id: String = newId(),
    val name: String,
    val protocol: Protocol,
    val server: String,
    val serverPort: Int,
    val tls: TlsSettings? = null,
    val transport: TransportSettings? = null,
    val uuid: String? = null,
    val flow: String? = null,
    val alterId: Int = 0,
    val security: String? = null,
    val password: String? = null,
    val method: String? = null,
    val innerPassword: String? = null,
    val authUser: String? = null,
    val obfsPassword: String? = null,
    val congestionControl: String? = null,
    val udpRelayMode: String? = null,
    val privateKey: String? = null,
    val peerPublicKey: String? = null,
    val presharedKey: String? = null,
    val localAddress: List<String> = emptyList(),
    val keepAliveInterval: Int = 0,
    val reserved: List<Int>? = null,
    val mtu: Int = 0,
    val hostKey: String? = null,
    val sourceUrl: String? = null,
) {
    companion object {
        fun newId(): String = java.util.UUID.randomUUID().toString()
    }

    val tag: String get() = "out-$id"

    val supportsUdp: Boolean
        get() = protocol != Protocol.HTTP
}
