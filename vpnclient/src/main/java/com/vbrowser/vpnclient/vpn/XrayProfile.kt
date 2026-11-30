package com.vbrowser.vpnclient.vpn

import java.util.Base64

data class XrayProfile(
    val name: String,
    val protocol: String,
    val address: String,
    val port: Int,
    val id: String,
    val alterId: Int = 0,
    val security: String = "auto",
    val method: String = "",
    val tlsMode: String = "",
    val sni: String = "",
    val fingerprint: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val spiderX: String = "",
    val flow: String = "",
    val network: String = "tcp",
    val wsPath: String = "",
    val wsHost: String = "",
    val serviceName: String = "",
    val alpn: String = "",
    val allowInsecure: Boolean = false
)

object ShareLinkParser {

    fun parse(input: String): List<XrayProfile> =
        input.split('\n')
            .map { it.trim().replace("\r", "") }
            .filter { it.isNotEmpty() }
            .mapNotNull(::parseLink)

    fun parseAuto(input: String): List<XrayProfile> {
        val direct = parse(input)
        if (direct.isNotEmpty()) return direct
        return try {
            parse(decodeString(decodeBase64(input)))
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    fun parseLink(link: String): XrayProfile? = when {
        link.startsWith("vless://", ignoreCase = true) -> parseQueryLink(link, PROTOCOL_VLESS)
        link.startsWith("trojan://", ignoreCase = true) -> parseQueryLink(link, PROTOCOL_TROJAN)
        link.startsWith("vmess://", ignoreCase = true) -> parseVmess(link)
        link.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(link)
        else -> null
    }

    private fun parseQueryLink(link: String, protocol: String): XrayProfile? {
        val body = link.substringAfter("://", "").substringBefore('#')
        val fragment = link.substringAfterLast('#', "")
        val name = urlDecode(fragment)
        val queryPart = body.substringAfter('?', "")
        val authority = body.substringBefore('?')
        val separator = authority.indexOf('@')
        if (separator < 0) return null
        val credentials = urlDecode(authority.substring(0, separator)).trim()
        val hostPort = authority.substring(separator + 1).trim()
        if (credentials.isEmpty() || hostPort.isEmpty()) return null
        val host = hostPort.substringBeforeLast(':').trim()
        val port = hostPort.substringAfterLast(':', "").trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        val params = parseQueryParams(queryPart)
        val rawSecurity = (params["security"] ?: "").lowercase()
        val tlsMode = when {
            rawSecurity == "reality" || params["pbk"]?.isNotEmpty() == true -> SECURITY_REALITY
            rawSecurity == "tls" || rawSecurity == "xtls" || protocol == PROTOCOL_TROJAN -> SECURITY_TLS
            else -> SECURITY_NONE
        }
        return XrayProfile(
            name = name.ifEmpty { host },
            protocol = protocol,
            address = host,
            port = port,
            id = credentials,
            security = (params["scy"] ?: "auto"),
            tlsMode = tlsMode,
            sni = (params["sni"] ?: params["peer"] ?: "").trim(),
            fingerprint = (params["fp"] ?: "").trim(),
            publicKey = (params["pbk"] ?: "").trim(),
            shortId = (params["sid"] ?: "").trim(),
            spiderX = (params["spx"] ?: "").trim(),
            flow = (params["flow"] ?: "").trim(),
            network = (params["type"] ?: "tcp").trim().ifEmpty { "tcp" },
            wsPath = urlDecode(params["path"] ?: "").trim(),
            wsHost = (params["host"] ?: "").trim(),
            serviceName = urlDecode(params["serviceName"] ?: "").trim(),
            alpn = (params["alpn"] ?: "").trim(),
            allowInsecure = (params["allowInsecure"] ?: params["insecure"] ?: "") in setOf("1", "true")
        )
    }

    private fun parseVmess(link: String): XrayProfile? {
        val payload = link.substringAfter("://", "").substringBefore('#')
        val name = urlDecode(link.substringAfterLast('#', ""))
        val json = try {
            decodeString(decodeBase64(payload))
        } catch (_: IllegalArgumentException) {
            return null
        }
        val values = flattenJson(json) ?: return null
        val address = values["add"]?.trim() ?: return null
        val port = values["port"]?.trim()?.toIntOrNull() ?: return null
        val id = values["id"]?.trim() ?: return null
        if (address.isEmpty() || id.isEmpty() || port !in 1..65535) return null
        val network = values["net"]?.trim().takeUnless { it.isNullOrEmpty() } ?: "tcp"
        val tlsRequested = values["tls"]?.trim().equals("tls", ignoreCase = true) ||
            values["tls"]?.trim().equals("true", ignoreCase = true)
        return XrayProfile(
            name = values["ps"]?.trim().takeUnless { it.isNullOrEmpty() } ?: name.ifEmpty { address },
            protocol = PROTOCOL_VMESS,
            address = address,
            port = port,
            id = id,
            alterId = values["aid"]?.trim()?.toIntOrNull() ?: 0,
            security = values["scy"]?.trim().takeUnless { it.isNullOrEmpty() } ?: "auto",
            tlsMode = if (tlsRequested) SECURITY_TLS else SECURITY_NONE,
            sni = values["sni"]?.trim().orEmpty(),
            fingerprint = values["fp"]?.trim().orEmpty(),
            network = network,
            wsPath = values["path"]?.trim().orEmpty(),
            wsHost = values["host"]?.trim().orEmpty(),
            alpn = values["alpn"]?.trim().orEmpty(),
            allowInsecure = values["allowInsecure"] == "1"
        )
    }

    private fun parseShadowsocks(link: String): XrayProfile? {
        val rawBody = link.substringAfter("://", "")
        val name = urlDecode(rawBody.substringAfterLast('#', ""))
        val body = rawBody.substringBefore('#').substringBefore('?')
        val at = body.lastIndexOf('@')
        val userPart: String
        val hostPort: String
        if (at >= 0) {
            val userinfo = body.substring(0, at)
            hostPort = body.substring(at + 1)
            userPart = try {
                decodeString(decodeBase64(userinfo))
            } catch (_: IllegalArgumentException) {
                userinfo
            }
        } else {
            val decoded = try {
                decodeString(decodeBase64(body))
            } catch (_: IllegalArgumentException) {
                return null
            }
            val separator = decoded.lastIndexOf('@')
            if (separator < 0) return null
            userPart = decoded.substring(0, separator)
            hostPort = decoded.substring(separator + 1)
        }
        val credentialsSeparator = userPart.indexOf(':')
        if (credentialsSeparator < 0) return null
        val method = userPart.substring(0, credentialsSeparator).trim()
        val password = userPart.substring(credentialsSeparator + 1).trim()
        if (method.isEmpty() || password.isEmpty()) return null
        val host = hostPort.substringBeforeLast(':').trim()
        val port = hostPort.substringAfterLast(':', "").trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        return XrayProfile(
            name = name.ifEmpty { host },
            protocol = PROTOCOL_SHADOWSOCKS,
            address = host,
            port = port,
            id = password,
            method = method
        )
    }

    fun decodeBase64(text: String): ByteArray {
        val normalized = text.trim()
            .replace('-', '+')
            .replace('_', '/')
            .replace("\n", "")
            .replace("\r", "")
            .trimEnd('=')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return Base64.getDecoder().decode(padded)
    }

    private fun decodeString(bytes: ByteArray): String = String(bytes, Charsets.UTF_8)

    private fun parseQueryParams(query: String): Map<String, String> =
        query.split('&')
            .filter { it.isNotEmpty() }
            .mapNotNull { pair ->
                val separator = pair.indexOf('=')
                if (separator < 0) {
                    pair to ""
                } else {
                    pair.substring(0, separator) to pair.substring(separator + 1)
                }
            }
            .associate { (key, value) -> key.trim().lowercase() to value }

    private fun flattenJson(json: String): Map<String, String>? {
        val values = mutableMapOf<String, String>()
        for (match in STRING_FIELD.findAll(json)) {
            values[match.groupValues[1]] = unescapeJson(match.groupValues[2])
        }
        for (match in NUMBER_FIELD.findAll(json)) {
            values.putIfAbsent(match.groupValues[1], match.groupValues[2])
        }
        return if (values.isEmpty()) null else values
    }

    private fun unescapeJson(value: String): String {
        val builder = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val ch = value[index]
            if (ch == '\\' && index + 1 < value.length) {
                when (val next = value[index + 1]) {
                    '"' -> builder.append('"')
                    '\\' -> builder.append('\\')
                    '/' -> builder.append('/')
                    'n' -> builder.append('\n')
                    't' -> builder.append('\t')
                    'r' -> builder.append('\r')
                    'u' -> {
                        val end = index + 6
                        if (end <= value.length) {
                            val code = value.substring(index + 2, end).toIntOrNull(16)
                            if (code != null) {
                                builder.append(code.toChar())
                                index = end
                                continue
                            }
                        }
                        builder.append(next)
                    }
                    else -> builder.append(next)
                }
                index += 2
            } else {
                builder.append(ch)
                index += 1
            }
        }
        return builder.toString()
    }

    private fun urlDecode(value: String): String = try {
        java.net.URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        value
    }

    fun buildConfig(profile: XrayProfile, socksPort: Int): String =
        buildConfig(profile, socksPort, 0, 0)

    fun buildConfig(profile: XrayProfile, socksPort: Int, httpPort: Int, tunMtu: Int): String {
        val builder = StringBuilder()
        builder.append("{\"log\":{\"loglevel\":\"warning\"},\"inbounds\":[")
        builder.append("{\"tag\":\"socks-in\",\"listen\":\"127.0.0.1\",\"port\":")
            .append(socksPort)
            .append(",\"protocol\":\"socks\",\"settings\":{\"auth\":\"noauth\",\"udp\":true,\"userLevel\":0},")
            .append("\"sniffing\":{\"enabled\":true,\"destOverride\":[\"http\",\"tls\"]}}")
        if (httpPort > 0) {
            builder.append(",{\"tag\":\"http-in\",\"listen\":\"127.0.0.1\",\"port\":")
                .append(httpPort)
                .append(",\"protocol\":\"http\",\"settings\":{\"auth\":\"noauth\",\"udp\":false},")
                .append("\"sniffing\":{\"enabled\":true,\"destOverride\":[\"http\",\"tls\"]}}")
        }
        if (tunMtu > 0) {
            builder.append(",{\"tag\":\"tun\",\"protocol\":\"tun\",\"settings\":{\"name\":\"xray0\",\"MTU\":")
                .append(tunMtu)
                .append(",\"userLevel\":0},")
                .append("\"sniffing\":{\"enabled\":true,\"destOverride\":[\"http\",\"tls\"]}}")
        }
        builder.append("],")
        builder.append("\"outbounds\":[").append(buildOutbound(profile))
            .append(",{\"protocol\":\"freedom\",\"tag\":\"direct\"}]}")
        return builder.toString()
    }

    private fun buildOutbound(profile: XrayProfile): String {
        val builder = StringBuilder()
        when (profile.protocol) {
            PROTOCOL_VLESS -> {
                val user = StringBuilder()
                user.append("{\"id\":").append(jstr(profile.id))
                    .append(",\"encryption\":\"none\"")
                if (profile.flow.isNotEmpty()) {
                    user.append(",\"flow\":").append(jstr(profile.flow))
                }
                user.append("}")
                builder.append("{\"protocol\":\"vless\",\"settings\":{\"vnext\":[{")
                    .append("\"address\":").append(jstr(profile.address))
                    .append(",\"port\":").append(profile.port)
                    .append(",\"users\":[").append(user).append("]}]}")
            }
            PROTOCOL_VMESS -> {
                builder.append("{\"protocol\":\"vmess\",\"settings\":{\"vnext\":[{")
                    .append("\"address\":").append(jstr(profile.address))
                    .append(",\"port\":").append(profile.port)
                    .append(",\"users\":[{\"id\":").append(jstr(profile.id))
                    .append(",\"alterId\":").append(profile.alterId)
                    .append(",\"security\":").append(jstr(profile.security.ifEmpty { "auto" }))
                    .append("}]}]}")
            }
            PROTOCOL_TROJAN -> {
                builder.append("{\"protocol\":\"trojan\",\"settings\":{\"servers\":[{")
                    .append("\"address\":").append(jstr(profile.address))
                    .append(",\"port\":").append(profile.port)
                    .append(",\"password\":").append(jstr(profile.id))
                    .append("}]}")
            }
            else -> {
                builder.append("{\"protocol\":\"shadowsocks\",\"settings\":{\"servers\":[{")
                    .append("\"address\":").append(jstr(profile.address))
                    .append(",\"port\":").append(profile.port)
                    .append(",\"method\":").append(jstr(profile.method))
                    .append(",\"password\":").append(jstr(profile.id))
                    .append("}]}")
            }
        }
        builder.append(",\"streamSettings\":").append(buildStreamSettings(profile))
        builder.append("}")
        return builder.toString()
    }

    private fun buildStreamSettings(profile: XrayProfile): String {
        val builder = StringBuilder()
        val security = when (profile.tlsMode) {
            SECURITY_TLS -> "tls"
            SECURITY_REALITY -> "reality"
            else -> ""
        }
        builder.append("{\"network\":").append(jstr(normalizeNetwork(profile.network)))
        if (security.isNotEmpty()) {
            builder.append(",\"security\":").append(jstr(security))
        }
        if (security == "tls") {
            val sni = profile.sni.ifEmpty { profile.address }
            builder.append(",\"tlsSettings\":{\"serverName\":").append(jstr(sni))
                .append(",\"allowInsecure\":").append(profile.allowInsecure)
            if (profile.fingerprint.isNotEmpty()) {
                builder.append(",\"fingerprint\":").append(jstr(profile.fingerprint))
            }
            val alpn = profile.alpn.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (alpn.isNotEmpty()) {
                builder.append(",\"alpn\":[").append(alpn.joinToString(",") { jstr(it) }).append("]")
            }
            builder.append("}")
        }
        if (security == "reality") {
            val sni = profile.sni.ifEmpty { profile.address }
            builder.append(",\"realitySettings\":{\"show\":false")
                .append(",\"fingerprint\":").append(jstr(profile.fingerprint.ifEmpty { "chrome" }))
                .append(",\"serverName\":").append(jstr(sni))
                .append(",\"publicKey\":").append(jstr(profile.publicKey))
            if (profile.shortId.isNotEmpty()) {
                builder.append(",\"shortId\":").append(jstr(profile.shortId))
            }
            if (profile.spiderX.isNotEmpty()) {
                builder.append(",\"spiderX\":").append(jstr(profile.spiderX))
            }
            builder.append("}")
        }
        when (normalizeNetwork(profile.network)) {
            "ws" -> {
                builder.append(",\"wsSettings\":{\"path\":").append(jstr(profile.wsPath.ifEmpty { "/" }))
                if (profile.wsHost.isNotEmpty()) {
                    builder.append(",\"headers\":{\"Host\":").append(jstr(profile.wsHost)).append("}")
                }
                builder.append("}")
            }
            "grpc" -> {
                builder.append(",\"grpcSettings\":{\"serviceName\":")
                    .append(jstr(profile.serviceName.ifEmpty { profile.wsHost }))
                    .append(",\"multiMode\":false}")
            }
            "httpupgrade" -> {
                builder.append(",\"httpupgradeSettings\":{\"host\":")
                    .append(jstr(profile.wsHost.ifEmpty { profile.sni.ifEmpty { profile.address } }))
                    .append(",\"path\":").append(jstr(profile.wsPath.ifEmpty { "/" })).append("}")
            }
            "xhttp" -> {
                builder.append(",\"xhttpSettings\":{\"host\":")
                    .append(jstr(profile.wsHost.ifEmpty { profile.sni.ifEmpty { profile.address } }))
                    .append(",\"path\":").append(jstr(profile.wsPath.ifEmpty { "/" })).append("}")
            }
        }
        builder.append("}")
        return builder.toString()
    }

    private fun normalizeNetwork(network: String): String = when (network.lowercase()) {
        "http", "h2" -> "xhttp"
        "websocket" -> "ws"
        "httpupgrade", "splithttp" -> "httpupgrade"
        "xhttp" -> "xhttp"
        else -> network.lowercase().ifEmpty { "tcp" }
    }

    private fun jstr(value: String): String {
        val builder = StringBuilder(value.length + 2)
        builder.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> builder.append("\\\\")
                '"' -> builder.append("\\\"")
                '\n' -> builder.append("\\n")
                '\r' -> builder.append("\\r")
                '\t' -> builder.append("\\t")
                else -> builder.append(ch)
            }
        }
        builder.append('"')
        return builder.toString()
    }

    private val STRING_FIELD = Regex("\"([A-Za-z0-9_\\-]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val NUMBER_FIELD = Regex("\"([A-Za-z0-9_\\-]+)\"\\s*:\\s*(-?\\d+)")

    const val PROTOCOL_VLESS = "vless"
    const val PROTOCOL_VMESS = "vmess"
    const val PROTOCOL_TROJAN = "trojan"
    const val PROTOCOL_SHADOWSOCKS = "shadowsocks"
    const val SECURITY_NONE = "none"
    const val SECURITY_TLS = "tls"
    const val SECURITY_REALITY = "reality"
}
