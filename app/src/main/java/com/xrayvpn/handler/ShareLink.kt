package com.xrayvpn.handler

import com.xrayvpn.model.Profile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.util.Base64
import java.util.UUID

object ShareLink {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(link: String): Profile? {
        val trimmed = link.trim()
        return when {
            trimmed.startsWith("vless://") -> parseVless(trimmed)
            trimmed.startsWith("trojan://") -> parseTrojan(trimmed)
            trimmed.startsWith("vmess://") -> parseVmess(trimmed)
            trimmed.startsWith("ss://") -> parseShadowsocks(trimmed)
            else -> null
        }
    }

    fun toLink(profile: Profile): String? = try {
        when (profile.type) {
            Profile.TYPE_VLESS -> toVless(profile)
            Profile.TYPE_TROJAN -> toTrojan(profile)
            Profile.TYPE_VMESS -> toVmess(profile)
            Profile.TYPE_SHADOWSOCKS -> toShadowsocks(profile)
            else -> null
        }
    } catch (_: IllegalArgumentException) {
        null
    }

    private class RawLink(
        val scheme: String,
        val authority: String,
        val query: Map<String, String>,
        val fragment: String,
    ) {
        val userInfo: String?
            get() = authority.substringBeforeLast('@', "").takeIf { authority.contains('@') }

        val hostPort: String
            get() = authority.substringAfterLast('@', authority)

        val host: String?
            get() {
                if (hostPort.startsWith("[")) {
                    val end = hostPort.indexOf(']')
                    return if (end > 0) hostPort.substring(1, end) else null
                }
                return hostPort.substringBeforeLast(':').takeIf { it.isNotEmpty() }
            }

        val port: Int?
            get() {
                if (hostPort.startsWith("[")) {
                    val end = hostPort.indexOf(']')
                    if (end < 0 || !hostPort.startsWith("]:", end)) return null
                    return hostPort.substring(end + 2).toIntOrNull()
                }
                val portText = hostPort.substringAfterLast(':', "")
                return portText.toIntOrNull()
            }
    }

    private fun parseRaw(link: String): RawLink? {
        val schemeEnd = link.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = link.substring(0, schemeEnd)
        var rest = link.substring(schemeEnd + 3)

        val fragment = rest.substringAfter('#', "")
        if (rest.contains('#')) rest = rest.substringBeforeLast('#')

        val queryText = rest.substringAfter('?', "")
        if (rest.contains('?')) rest = rest.substringBefore('?')

        val authority = rest.substringBefore('/')
        return RawLink(scheme, authority, parseQuery(queryText), percentDecode(fragment))
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&')
            .filter { it.contains('=') }
            .associate {
                val i = it.indexOf('=')
                percentDecode(it.substring(0, i)) to percentDecode(it.substring(i + 1))
            }

    private fun percentDecode(text: String): String {
        if ('%' !in text) return text
        val out = java.io.ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val value = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (value != null) {
                    out.write(value)
                    i += 3
                    continue
                }
            }
            if (c.code < 0x80) {
                out.write(c.code)
                i++
            } else {
                var end = i + 1
                while (end < text.length && text[end].code in 0x80..0xBF) end++
                out.write(text.substring(i, end).toByteArray(Charsets.UTF_8))
                i = end
            }
        }
        return out.toString(Charsets.UTF_8)
    }

    private fun parseVless(link: String): Profile? {
        val raw = parseRaw(link) ?: return null
        val host = raw.host ?: return null
        val q = raw.query
        return Profile(
            id = UUID.randomUUID().toString(),
            remark = raw.fragment,
            type = Profile.TYPE_VLESS,
            address = host,
            port = raw.port ?: 443,
            uuid = raw.userInfo?.takeIf { it.isNotBlank() } ?: return null,
            encryption = q["encryption"] ?: "none",
            flow = q["flow"]?.takeIf { it.isNotBlank() },
            security = q["security"]?.takeIf { it.isNotBlank() },
            sni = (q["sni"] ?: q["host"])?.takeIf { it.isNotBlank() },
            fingerprint = q["fp"]?.takeIf { it.isNotBlank() },
            publicKey = q["pbk"]?.takeIf { it.isNotBlank() },
            shortId = q["sid"]?.takeIf { it.isNotBlank() },
            spiderX = q["spx"]?.takeIf { it.isNotBlank() },
            alpn = q["alpn"]?.takeIf { it.isNotBlank() },
            allowInsecure = q["allowInsecure"] == "1" || q["allowInsecure"] == "true",
            network = q["type"]?.takeIf { it.isNotBlank() } ?: Profile.NETWORK_TCP,
            host = q["host"]?.takeIf { it.isNotBlank() },
            path = q["path"]?.takeIf { it.isNotBlank() },
            serviceName = q["serviceName"]?.takeIf { it.isNotBlank() },
        )
    }

    private fun parseTrojan(link: String): Profile? {
        val raw = parseRaw(link) ?: return null
        val host = raw.host ?: return null
        val q = raw.query
        return Profile(
            id = UUID.randomUUID().toString(),
            remark = raw.fragment,
            type = Profile.TYPE_TROJAN,
            address = host,
            port = raw.port ?: 443,
            password = raw.userInfo?.takeIf { it.isNotBlank() } ?: return null,
            security = q["security"]?.takeIf { it.isNotBlank() } ?: Profile.SECURITY_TLS,
            sni = (q["sni"] ?: q["peer"])?.takeIf { it.isNotBlank() },
            fingerprint = q["fp"]?.takeIf { it.isNotBlank() },
            alpn = q["alpn"]?.takeIf { it.isNotBlank() },
            allowInsecure = q["allowInsecure"] == "1" || q["allowInsecure"] == "true",
            network = q["type"]?.takeIf { it.isNotBlank() } ?: Profile.NETWORK_TCP,
            host = q["host"]?.takeIf { it.isNotBlank() },
            path = q["path"]?.takeIf { it.isNotBlank() },
            serviceName = q["serviceName"]?.takeIf { it.isNotBlank() },
        )
    }

    private fun parseVmess(link: String): Profile? {
        val decoded = try {
            String(base64Decode(link.removePrefix("vmess://")), Charsets.UTF_8)
        } catch (_: Exception) {
            return null
        }
        val obj: JsonObject = try {
            json.parseToJsonElement(decoded).jsonObject
        } catch (_: Exception) {
            return null
        }
        fun str(key: String): String? =
            (obj[key]?.toString()?.removeSurrounding("\""))?.takeIf { it.isNotBlank() }

        fun int(key: String): Int? = str(key)?.toIntOrNull()
        val address = str("add") ?: return null
        val port = int("port") ?: return null
        val id = str("id") ?: return null
        val net = str("net") ?: Profile.NETWORK_TCP
        return Profile(
            id = UUID.randomUUID().toString(),
            remark = str("ps") ?: "",
            type = Profile.TYPE_VMESS,
            address = address,
            port = port,
            uuid = id,
            encryption = str("scy") ?: "auto",
            alterId = int("aid") ?: 0,
            security = str("tls")?.takeIf { it == Profile.SECURITY_TLS || it == Profile.SECURITY_REALITY },
            sni = str("sni") ?: str("host"),
            fingerprint = str("fp"),
            alpn = str("alpn"),
            network = net,
            host = str("host"),
            path = str("path"),
            serviceName = if (net == Profile.NETWORK_GRPC) str("path") else null,
        )
    }

    private fun parseShadowsocks(link: String): Profile? {
        var body = link.removePrefix("ss://")
        val fragment = body.substringAfterLast('#', "")
        if (body.contains('#')) body = body.substringBeforeLast('#')
        val remark = percentDecode(fragment)

        val queryPart = body.substringAfter('?', "")
        val basePart = if (body.contains('?')) body.substringBefore('?') else body

        val decoded = try {
            if (basePart.contains('@')) {
                val idx = basePart.lastIndexOf('@')
                val userInfo = decodeUserInfo(basePart.substring(0, idx))
                val hostPart = basePart.substring(idx + 1).trimEnd('/')
                listOf(userInfo.first, userInfo.second, hostPart.substringBeforeLast(':'),
                    hostPart.substringAfterLast(':'))
            } else {
                val text = String(base64Decode(basePart), Charsets.UTF_8)
                val idx = text.lastIndexOf('@')
                val userInfo = decodeUserInfo(text.substring(0, idx))
                val hostPart = text.substring(idx + 1)
                listOf(userInfo.first, userInfo.second, hostPart.substringBeforeLast(':'),
                    hostPart.substringAfterLast(':'))
            }
        } catch (_: Exception) {
            return null
        }
        val (method, password, host, portText) = decoded
        val port = portText.toIntOrNull() ?: return null
        if (method.isBlank() || password.isBlank() || host.isBlank()) return null

        return Profile(
            id = UUID.randomUUID().toString(),
            remark = remark,
            type = Profile.TYPE_SHADOWSOCKS,
            address = host,
            port = port,
            method = method,
            password = password,
        )
    }

    private fun decodeUserInfo(raw: String): Pair<String, String> {
        val decoded = if (raw.contains(':')) raw else String(base64Decode(raw), Charsets.UTF_8)
        val idx = decoded.indexOf(':')
        if (idx < 0) return "" to ""
        return decoded.substring(0, idx) to decoded.substring(idx + 1)
    }

    private fun toVless(p: Profile): String {
        val uuid = p.uuid ?: throw IllegalArgumentException("missing uuid")
        val query = buildMap {
            put("encryption", p.encryption ?: "none")
            p.security?.let { put("security", it) }
            p.sni?.let { put("sni", it) }
            p.fingerprint?.let { put("fp", it) }
            p.publicKey?.let { put("pbk", it) }
            p.shortId?.let { put("sid", it) }
            p.spiderX?.let { put("spx", it) }
            p.flow?.let { put("flow", it) }
            p.alpn?.let { put("alpn", it) }
            if (p.allowInsecure) put("allowInsecure", "1")
            put("type", p.network)
            p.host?.let { put("host", it) }
            p.path?.let { put("path", it) }
            p.serviceName?.let { put("serviceName", it) }
        }.entries.joinToString("&") { "${it.key}=${percentEncode(it.value)}" }
        return "vless://$uuid@${p.address}:${p.port}?$query#${percentEncode(p.remark)}"
    }

    private fun toTrojan(p: Profile): String {
        val password = p.password ?: throw IllegalArgumentException("missing password")
        val query = buildMap {
            p.sni?.let { put("sni", it) }
            p.fingerprint?.let { put("fp", it) }
            p.alpn?.let { put("alpn", it) }
            if (p.allowInsecure) put("allowInsecure", "1")
            put("type", p.network)
            p.host?.let { put("host", it) }
            p.path?.let { put("path", it) }
            p.serviceName?.let { put("serviceName", it) }
        }.entries.joinToString("&") { "${it.key}=${percentEncode(it.value)}" }
        return "trojan://$password@${p.address}:${p.port}?$query#${percentEncode(p.remark)}"
    }

    private fun toVmess(p: Profile): String {
        fun j(key: String, value: String) = "\"$key\":\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        val payload = "{" + listOf(
            j("v", "2"),
            j("ps", p.remark),
            j("add", p.address),
            j("port", p.port.toString()),
            j("id", p.uuid ?: ""),
            j("aid", p.alterId.toString()),
            j("scy", p.encryption ?: "auto"),
            j("net", p.network),
            j("type", "none"),
            j("host", p.host ?: ""),
            j("path", p.path ?: p.serviceName ?: ""),
            j("tls", p.security ?: ""),
            j("sni", p.sni ?: ""),
            j("fp", p.fingerprint ?: ""),
            j("alpn", p.alpn ?: ""),
        ).joinToString(",") + "}"
        return "vmess://" + base64Encode(payload.toByteArray(Charsets.UTF_8))
    }

    private fun toShadowsocks(p: Profile): String {
        val method = p.method ?: throw IllegalArgumentException("missing method")
        val password = p.password ?: throw IllegalArgumentException("missing password")
        val userInfo = base64Encode("$method:$password".toByteArray(Charsets.UTF_8))
        return "ss://$userInfo@${p.address}:${p.port}#${percentEncode(p.remark)}"
    }

    private fun percentEncode(text: String): String {
        val sb = StringBuilder()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            if (c in '0'.code..'9'.code || c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
            ) {
                sb.append(c.toChar())
            } else {
                sb.append('%').append("%02X".format(c))
            }
        }
        return sb.toString()
    }

    fun base64Decode(data: String): ByteArray {
        val normalized = data.trim().replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return Base64.getMimeDecoder().decode(padded)
    }

    fun base64Encode(data: ByteArray): String =
        Base64.getEncoder().withoutPadding().encodeToString(data)
}
