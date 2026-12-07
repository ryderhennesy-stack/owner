package app.siberia.vpn.data

import app.siberia.engine.model.Protocol
import app.siberia.engine.model.ServerProfile
import app.siberia.engine.model.TransportType
import com.vbrowser.vpnclient.vpn.ShareLinkParser
import com.vbrowser.vpnclient.vpn.XrayProfile

/**
 * Мост между движком парсинга (ServerProfile, все протоколы) и ядром Astra
 * (Xray). Xray поддерживает vless / vmess / trojan / shadowsocks / wireguard;
 * остальные протоколы возвращают null с причиной.
 */
object AstraCoreAdapter {

    data class Conversion(val profile: XrayProfile?, val unsupportedReason: String? = null)

    fun convert(profile: ServerProfile): Conversion {
        if (profile.transport?.type == TransportType.QUIC) {
            return Conversion(null, "QUIC-транспорт не поддерживается ядром Xray")
        }
        val reason = when (profile.protocol) {
            Protocol.VLESS, Protocol.VMESS, Protocol.TROJAN, Protocol.SHADOWSOCKS, Protocol.WIREGUARD -> null
            Protocol.HYSTERIA2 -> "Hysteria2 не поддерживается ядром Xray"
            Protocol.TUIC -> "TUIC не поддерживается ядром Xray"
            Protocol.SHADOWTLS -> "ShadowTLS не поддерживается ядром Xray"
            Protocol.SSH -> "SSH не поддерживается ядром Xray"
            Protocol.SOCKS, Protocol.HTTP -> "SOCKS/HTTP-серверы не поддерживаются ядром Xray"
        }
        if (reason != null) return Conversion(null, reason)
        val xray = if (profile.protocol == Protocol.WIREGUARD) {
            wireguardIni(profile)?.let { ini ->
                XrayProfile(
                    name = profile.name,
                    protocol = ShareLinkParser.PROTOCOL_WIREGUARD,
                    address = profile.server,
                    port = profile.serverPort,
                    id = "",
                    wireguardIni = ini,
                )
            }
        } else {
            XrayProfile(
                name = profile.name,
                protocol = when (profile.protocol) {
                    Protocol.VLESS -> ShareLinkParser.PROTOCOL_VLESS
                    Protocol.VMESS -> ShareLinkParser.PROTOCOL_VMESS
                    Protocol.TROJAN -> ShareLinkParser.PROTOCOL_TROJAN
                    else -> ShareLinkParser.PROTOCOL_SHADOWSOCKS
                },
                address = profile.server,
                port = profile.serverPort,
                id = when (profile.protocol) {
                    Protocol.TROJAN, Protocol.SHADOWSOCKS -> profile.password.orEmpty()
                    else -> profile.uuid.orEmpty()
                },
                alterId = profile.alterId,
                security = profile.security?.takeIf { it.isNotEmpty() } ?: "auto",
                method = profile.method.orEmpty(),
                tlsMode = tlsMode(profile),
                sni = profile.tls?.serverName.orEmpty(),
                fingerprint = profile.tls?.utlsFingerprint.orEmpty(),
                publicKey = profile.tls?.reality?.publicKey.orEmpty(),
                shortId = profile.tls?.reality?.shortId.orEmpty(),
                flow = profile.flow.orEmpty(),
                network = network(profile),
                wsPath = profile.transport?.path.orEmpty(),
                wsHost = profile.transport?.host.orEmpty(),
                serviceName = profile.transport?.serviceName.orEmpty(),
                alpn = profile.tls?.alpn?.joinToString(",").orEmpty(),
                allowInsecure = profile.tls?.insecure == true,
            )
        }
        return Conversion(xray)
    }

    private fun tlsMode(profile: ServerProfile): String {
        val reality = profile.tls?.reality
        if (reality != null && reality.publicKey.isNotEmpty()) return ShareLinkParser.SECURITY_REALITY
        if (profile.tls != null) return ShareLinkParser.SECURITY_TLS
        return ShareLinkParser.SECURITY_NONE
    }

    private fun network(profile: ServerProfile): String = when (profile.transport?.type) {
        TransportType.WS -> "ws"
        TransportType.GRPC -> "grpc"
        TransportType.HTTP -> "h2"
        TransportType.HTTPUPGRADE -> "httpupgrade"
        TransportType.QUIC -> "tcp"
        null -> "tcp"
    }

    private fun wireguardIni(profile: ServerProfile): String? {
        val privateKey = profile.privateKey?.takeIf { it.isNotEmpty() } ?: return null
        val sb = StringBuilder()
        sb.append("[Interface]\n")
        sb.append("PrivateKey = ").append(privateKey).append('\n')
        val addresses = profile.localAddress.takeIf { it.isNotEmpty() }
            ?: listOf("172.16.0.2/32")
        sb.append("Address = ").append(addresses.joinToString(", ")).append('\n')
        if (profile.mtu > 0) sb.append("MTU = ").append(profile.mtu).append('\n')
        sb.append("[Peer]\n")
        sb.append("PublicKey = ").append(profile.peerPublicKey.orEmpty()).append('\n')
        profile.presharedKey?.takeIf { it.isNotEmpty() }?.let {
            sb.append("PresharedKey = ").append(it).append('\n')
        }
        sb.append("AllowedIPs = 0.0.0.0/0, ::/0\n")
        sb.append("Endpoint = ").append(profile.server).append(':').append(profile.serverPort).append('\n')
        if (profile.keepAliveInterval > 0) {
            sb.append("PersistentKeepalive = ").append(profile.keepAliveInterval).append('\n')
        }
        return sb.toString()
    }
}
