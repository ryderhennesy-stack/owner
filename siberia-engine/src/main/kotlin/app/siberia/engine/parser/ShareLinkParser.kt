package app.siberia.engine.parser

import app.siberia.engine.model.Protocol
import app.siberia.engine.model.RealitySettings
import app.siberia.engine.model.ServerProfile
import app.siberia.engine.model.TlsSettings
import app.siberia.engine.model.TransportSettings
import app.siberia.engine.model.TransportType
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

object ShareLinkParser {

    fun parse(text: String): List<ServerProfile> =
        SubscriptionCodec.decode(text).mapNotNull(::parseLine)

    fun parseLine(line: String): ServerProfile? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("#")) return null
        val uri = toUriSafe(trimmed)
        return when {
            trimmed.startsWith("vless://") -> uri?.let { runCatching { parseVless(it) }.getOrNull() }
            trimmed.startsWith("vmess://") -> runCatching { parseVmess(trimmed) }.getOrNull()
            trimmed.startsWith("trojan://") -> uri?.let { runCatching { parseTrojan(it) }.getOrNull() }
            trimmed.startsWith("ss://") -> runCatching { parseShadowsocks(trimmed) }.getOrNull()
            trimmed.startsWith("hysteria2://") || trimmed.startsWith("hy2://") -> runCatching { parseHysteria2(trimmed) }.getOrNull()
            trimmed.startsWith("tuic://") -> uri?.let { runCatching { parseTuic(it) }.getOrNull() }
            trimmed.startsWith("wireguard://") || trimmed.startsWith("wg://") -> runCatching { parseWireguard(trimmed) }.getOrNull()
            trimmed.startsWith("ssh://") -> uri?.let { runCatching { parseSsh(it) }.getOrNull() }
            trimmed.startsWith("socks://") || trimmed.startsWith("socks5://") -> uri?.let { runCatching { parseSocks(it) }.getOrNull() }
            else -> null
        }
    }

    private fun toUriSafe(line: String): URI? = try {
        URI(line)
    } catch (_: Exception) {
        val hashIdx = line.indexOf('#')
        if (hashIdx < 0) {
            null
        } else {
            try {
                val head = line.substring(0, hashIdx)
                val rawFragment = line.substring(hashIdx + 1)
                val encoded = java.net.URLEncoder.encode(rawFragment, Charsets.UTF_8)
                    .replace("+", "%20")
                URI("$head#$encoded")
            } catch (_: Exception) {
                null
            }
        }
    }

    private class ParsedQuery(val params: Map<String, String>) {
        operator fun get(vararg keys: String): String? {
            for (key in keys) {
                val value = params[key]
                if (!value.isNullOrEmpty()) return value
            }
            return null
        }
    }

    private fun queryOf(uri: URI): ParsedQuery {
        val raw = uri.rawQuery ?: return ParsedQuery(emptyMap())
        val map = mutableMapOf<String, String>()
        for (pair in raw.split("&")) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key: String
            val value: String
            if (idx < 0) {
                key = pair
                value = ""
            } else {
                key = pair.substring(0, idx)
                value = pair.substring(idx + 1)
            }
            map[decode(key)] = decode(value)
        }
        return ParsedQuery(map)
    }

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
        value
    }

    private fun nameOf(uri: URI, fallback: String): String {
        val fragment = uri.rawFragment ?: return fallback
        return decode(fragment).ifBlank { fallback }
    }

    private fun parseVless(uri: URI): ServerProfile? {
        val q = queryOf(uri)
        val host = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val security = q["security", "encryption"] ?: ""
        val tls = buildTls(
            uri = uri,
            q = q,
            security = security,
        )
        val transport = buildTransport(q)
        return ServerProfile(
            name = nameOf(uri, "$host:$port"),
            protocol = Protocol.VLESS,
            server = host,
            serverPort = port,
            uuid = uri.userInfo ?: q["uuid"] ?: return null,
            flow = q["flow"]?.takeIf { it.isNotEmpty() },
            tls = tls,
            transport = transport,
        )
    }

    private fun parseVmess(line: String): ServerProfile? {
        val payload = line.removePrefix("vmess://")
        val decoded = try {
            String(base64Flexible(payload), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (decoded != null && decoded.trim().startsWith("{")) {
            return parseVmessJson(decoded)
        }
        return try {
            val uri = URI(line)
            val q = queryOf(uri)
            val host = uri.host ?: return null
            val port = uri.port.takeIf { it > 0 } ?: 443
            ServerProfile(
                name = nameOf(uri, "$host:$port"),
                protocol = Protocol.VMESS,
                server = host,
                serverPort = port,
                uuid = uri.userInfo ?: return null,
                security = q["encryption"] ?: "auto",
                tls = buildTls(uri, q, q["security"] ?: ""),
                transport = buildTransport(q),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseVmessJson(json: String): ServerProfile? {
        return try {
            val obj = kotlinx.serialization.json.Json.parseToJsonElement(json).let {
                it as kotlinx.serialization.json.JsonObject
            }
        fun str(key: String): String = (obj[key] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: ""
        val host = str("add")
        val portRaw = str("port")
        val port = portRaw.toIntOrNull() ?: return null
        val net = str("net")
        val tlsEnabled = str("tls") == "tls"
        ServerProfile(
            name = str("ps").ifBlank { "$host:$port" },
            protocol = Protocol.VMESS,
            server = host,
            serverPort = port,
            uuid = str("id").takeIf { it.isNotEmpty() } ?: return null,
            alterId = str("aid").toIntOrNull() ?: 0,
            security = str("scy").ifBlank { "auto" },
            tls = if (tlsEnabled) {
                TlsSettings(
                    serverName = str("sni").ifBlank { host },
                    insecure = str("allowInsecure") == "1",
                    alpn = str("alpn").split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    utlsFingerprint = str("fp").takeIf { it.isNotEmpty() },
                )
            } else {
                null
            },
            transport = transportFromNet(net, str("path"), str("host"), str("type")),
        )
        } catch (_: Exception) {
            null
        }
    }

    private fun transportFromNet(net: String, path: String, host: String, headerType: String): TransportSettings? = when (net) {
        "ws" -> TransportSettings(type = TransportType.WS, path = path, host = host)
        "h2" -> TransportSettings(type = TransportType.HTTP, path = path, host = host)
        "httpupgrade" -> TransportSettings(type = TransportType.HTTPUPGRADE, path = path, host = host)
        "grpc" -> TransportSettings(type = TransportType.GRPC, serviceName = path)
        "quic" -> TransportSettings(type = TransportType.QUIC)
        else -> if (headerType == "http") TransportSettings(type = TransportType.HTTP, path = path, host = host) else null
    }

    private fun parseTrojan(uri: URI): ServerProfile? {
        val q = queryOf(uri)
        val host = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        return ServerProfile(
            name = nameOf(uri, "$host:$port"),
            protocol = Protocol.TROJAN,
            server = host,
            serverPort = port,
            password = uri.userInfo ?: q["password"] ?: return null,
            tls = buildTls(uri, q, "tls"),
            transport = buildTransport(q),
        )
    }

    private fun parseShadowsocks(line: String): ServerProfile? {
        val body = line.removePrefix("ss://")
        val hashIdx = body.indexOf('#')
        val name = if (hashIdx >= 0) decode(body.substring(hashIdx + 1)) else ""
        val main = if (hashIdx >= 0) body.substring(0, hashIdx) else body
        val queryIdx = main.indexOf('?')
        val query = if (queryIdx >= 0) main.substring(queryIdx + 1) else ""
        val base = if (queryIdx >= 0) main.substring(0, queryIdx) else main

        var method: String
        var password: String
        var host: String
        var port: Int

        val atIdx = base.lastIndexOf('@')
        if (atIdx >= 0) {
            val userinfo = base.substring(0, atIdx)
            val decodedUserinfo = if (userinfo.contains(':')) userinfo else try {
                String(base64Flexible(userinfo), Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                userinfo
            }
            val sep = decodedUserinfo.indexOf(':')
            if (sep < 0) return null
            method = decodedUserinfo.substring(0, sep)
            password = decodedUserinfo.substring(sep + 1)
            val hostport = base.substring(atIdx + 1)
            val colonIdx = hostport.lastIndexOf(':')
            if (colonIdx < 0) return null
            host = hostport.substring(0, colonIdx).trimStart('[').trimEnd(']')
            port = hostport.substring(colonIdx + 1).substringBefore('/').toIntOrNull() ?: return null
        } else {
            val decoded = try {
                String(base64Flexible(base), Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                return null
            }
            val sep = decoded.lastIndexOf('@')
            if (sep < 0) return null
            val methodPass = decoded.substring(0, sep)
            val colonIdx = methodPass.indexOf(':')
            if (colonIdx < 0) return null
            method = methodPass.substring(0, colonIdx)
            password = methodPass.substring(colonIdx + 1)
            val hostport = decoded.substring(sep + 1)
            val colon = hostport.lastIndexOf(':')
            if (colon < 0) return null
            host = hostport.substring(0, colon).trimStart('[').trimEnd(']')
            port = hostport.substring(colon + 1).toIntOrNull() ?: return null
        }

        val params = mutableMapOf<String, String>()
        if (query.isNotEmpty()) {
            for (pair in query.split("&")) {
                val idx = pair.indexOf('=')
                if (idx < 0) continue
                params[decode(pair.substring(0, idx))] = decode(pair.substring(idx + 1))
            }
        }

        val transport = when {
            params["plugin"]?.startsWith("v2ray-plugin") == true -> {
                val parts = params["plugin"]!!.split(";")
                if (parts.any { it == "mode=websocket" || it == "mode=websocket-tls" }) {
                    TransportSettings(
                        type = TransportType.WS,
                        path = parts.firstOrNull { it.startsWith("path=") }?.removePrefix("path=") ?: "",
                        host = parts.firstOrNull { it.startsWith("host=") }?.removePrefix("host=") ?: "",
                    )
                } else {
                    null
                }
            }
            else -> null
        }
        if (transport == null && params["plugin"]?.startsWith("v2ray-plugin") == true) return null

        return ServerProfile(
            name = name.ifBlank { "$host:$port" },
            protocol = Protocol.SHADOWSOCKS,
            server = host,
            serverPort = port,
            method = method.takeIf { it.isNotEmpty() },
            password = password.takeIf { it.isNotEmpty() } ?: return null,
            tls = if (transport?.type == TransportType.WS) {
                TlsSettings(serverName = transport.host.ifBlank { host })
            } else {
                null
            },
            transport = transport,
        )
    }

    private fun parseHysteria2(line: String): ServerProfile? {
        val uri = URI(line.replaceFirst("hy2://", "hysteria2://"))
        val q = queryOf(uri)
        val host = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val password = uri.userInfo ?: q["auth", "password"] ?: ""
        val obfs = q["obfs"] ?: ""
        return ServerProfile(
            name = nameOf(uri, "$host:$port"),
            protocol = Protocol.HYSTERIA2,
            server = host,
            serverPort = port,
            password = password.takeIf { it.isNotEmpty() },
            obfsPassword = if (obfs == "salamander") q["obfs-password", "obfsPassword"] else null,
            tls = TlsSettings(
                serverName = q["sni", "peer"] ?: host,
                insecure = q["insecure", "allowInsecure"] == "1",
                alpn = (q["alpn"] ?: "h3").split(",").map { it.trim() }.filter { it.isNotEmpty() },
                utlsFingerprint = q["fp"],
            ),
        )
    }

    private fun parseTuic(uri: URI): ServerProfile? {
        val q = queryOf(uri)
        val host = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 443
        val userinfo = uri.userInfo ?: ""
        val sep = userinfo.indexOf(':')
        val uuid = if (sep >= 0) userinfo.substring(0, sep) else userinfo
        val password = if (sep >= 0) userinfo.substring(sep + 1) else q["password"] ?: ""
        return ServerProfile(
            name = nameOf(uri, "$host:$port"),
            protocol = Protocol.TUIC,
            server = host,
            serverPort = port,
            uuid = uuid.takeIf { it.isNotEmpty() },
            password = password.takeIf { it.isNotEmpty() },
            congestionControl = q["congestion_control", "congestionControl"] ?: "bbr",
            udpRelayMode = q["udp_relay_mode", "udpRelayMode"] ?: "native",
            tls = TlsSettings(
                serverName = q["sni"] ?: host,
                insecure = q["allow_insecure", "allowInsecure"] == "1",
                alpn = (q["alpn"] ?: "h3").split(",").map { it.trim() }.filter { it.isNotEmpty() },
            ),
        )
    }

    private fun parseWireguard(line: String): ServerProfile? {
        val body = line.substringAfter("://")
        val queryIdx = body.indexOf('?')
        val fragmentIdx = if (queryIdx >= 0) body.indexOf('#', queryIdx) else body.indexOf('#')
        val name = if (fragmentIdx >= 0) decode(body.substring(fragmentIdx + 1)) else ""
        val main = body
            .let { if (queryIdx >= 0) it.substring(0, queryIdx) else it.substringBefore('#') }
        val q = ParsedQuery(
            (if (queryIdx >= 0) main.let { _ -> body.substring(queryIdx + 1).substringBefore('#') } else "")
                .split("&")
                .mapNotNull {
                    val idx = it.indexOf('=')
                    if (idx < 0) null else decode(it.substring(0, idx)) to decode(it.substring(idx + 1))
                }
                .toMap(),
        )
        val atIdx = main.lastIndexOf('@')
        if (atIdx < 0) return null
        val privateKey = decode(main.substring(0, atIdx))
        val hostport = main.substring(atIdx + 1)
        val colon = hostport.lastIndexOf(':')
        if (colon < 0) return null
        val host = hostport.substring(0, colon).trimStart('[').trimEnd(']')
        val port = hostport.substring(colon + 1).toIntOrNull() ?: return null
        val reserved = q["reserved"]?.let {
            val comma = it.split(",").mapNotNull { v -> v.trim().toIntOrNull() }
            if (comma.size == 3) {
                comma
            } else {
                try {
                    Base64.getDecoder().decode(it).map { b -> b.toInt() and 0xFF }
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
        return ServerProfile(
            name = name.ifBlank { "$host:$port" },
            protocol = Protocol.WIREGUARD,
            server = host,
            serverPort = port,
            privateKey = privateKey.takeIf { it.isNotEmpty() } ?: return null,
            peerPublicKey = q["publicKey", "peer", "peerPublicKey"],
            presharedKey = q["presharedKey", "presharedkey"],
            localAddress = (q["address", "ip", "allowedIPs"] ?: "").split(",")
                .map { v -> v.trim().substringBefore('/') }
                .filter { it.isNotEmpty() },
            keepAliveInterval = q["persistentKeepalive", "keepalive"]?.toIntOrNull() ?: 0,
            mtu = q["mtu"]?.toIntOrNull() ?: 0,
            reserved = reserved,
        )
    }

    private fun parseSsh(uri: URI): ServerProfile? {
        val q = queryOf(uri)
        val host = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 22
        return ServerProfile(
            name = nameOf(uri, "$host:$port"),
            protocol = Protocol.SSH,
            server = host,
            serverPort = port,
            authUser = (uri.userInfo ?: q["user"] ?: "root").takeIf { it.isNotEmpty() },
            password = q["password"],
            privateKey = q["private_key", "privateKey"],
            hostKey = q["host_key", "hostKey"],
        )
    }

    private fun parseSocks(uri: URI): ServerProfile? {
        val host = uri.host ?: return null
        val port = uri.port.takeIf { it > 0 } ?: 1080
        val userinfo = uri.userInfo ?: ""
        val sep = userinfo.indexOf(':')
        return ServerProfile(
            name = nameOf(uri, "$host:$port"),
            protocol = Protocol.SOCKS,
            server = host,
            serverPort = port,
            authUser = userinfo.takeIf { it.isNotEmpty() }?.substringBefore(':'),
            password = userinfo.takeIf { it.isNotEmpty() && sep >= 0 }?.substringAfter(':'),
        )
    }

    private fun buildTls(uri: URI, q: ParsedQuery, security: String): TlsSettings? {
        if (security != "tls" && security != "reality" && security != "xtls") return null
        val host = uri.host ?: ""
        return TlsSettings(
            serverName = q["sni", "peer", "host"] ?: host,
            insecure = q["allowInsecure", "insecure"] == "1",
            alpn = (q["alpn"] ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() },
            reality = if (security == "reality") {
                RealitySettings(
                    publicKey = q["pbk", "publicKey"] ?: return null,
                    shortId = q["sid", "shortId"] ?: "",
                )
            } else {
                null
            },
            utlsFingerprint = q["fp", "fingerprint"] ?: if (security == "reality") "chrome" else null,
        )
    }

    private fun buildTransport(q: ParsedQuery): TransportSettings? {
        val type = q["type", "net"] ?: return null
        val headerType = q["headerType"] ?: ""
        return when (type) {
            "ws" -> TransportSettings(
                type = TransportType.WS,
                path = q["path"] ?: "",
                host = q["host"] ?: "",
                maxEarlyData = q["ed"]?.toIntOrNull() ?: 0,
                earlyDataHeaderName = q["eh"] ?: "Sec-WebSocket-Protocol",
            )
            "http" -> TransportSettings(
                type = TransportType.HTTP,
                path = q["path"] ?: "",
                host = q["host"] ?: "",
                method = if (headerType == "http") "GET" else "",
            )
            "httpupgrade" -> TransportSettings(type = TransportType.HTTPUPGRADE, path = q["path"] ?: "", host = q["host"] ?: "")
            "grpc" -> TransportSettings(type = TransportType.GRPC, serviceName = q["serviceName", "path"] ?: "")
            "quic" -> TransportSettings(type = TransportType.QUIC)
            else -> null
        }
    }

    private fun base64Flexible(text: String): ByteArray {
        val normalized = text.replace("\n", "").replace("\r", "").replace(" ", "")
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return try {
            Base64.getDecoder().decode(padded)
        } catch (_: IllegalArgumentException) {
            Base64.getUrlDecoder().decode(padded)
        }
    }
}
