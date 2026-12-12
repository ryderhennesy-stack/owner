package com.xrayvpn.handler

import android.net.Uri
import android.util.Base64
import com.xrayvpn.model.Profile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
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

    private fun parseVless(link: String): Profile? {
        val uri = parseUri(link) ?: return null
        val host = uri.host ?: return null
        val q = uri.queryParams()
        return Profile(
            id = UUID.randomUUID().toString(),
            remark = uri.fragment ?: "",
            type = Profile.TYPE_VLESS,
            address = host,
            port = uri.port.takeIf { it > 0 } ?: 443,
            uuid = uri.userInfo ?: return null,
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
        val uri = parseUri(link) ?: return null
        val host = uri.host ?: return null
        val q = uri.queryParams()
        return Profile(
            id = UUID.randomUUID().toString(),
            remark = uri.fragment ?: "",
            type = Profile.TYPE_TROJAN,
            address = host,
            port = uri.port.takeIf { it > 0 } ?: 443,
            password = uri.userInfo ?: return null,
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
            sni = (str("sni") ?: str("host")),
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
        if (fragment.isNotEmpty()) body = body.removeSuffix("#$fragment")
        val remark = Uri.decode(fragment)

        val queryPart = body.substringAfter('?', "")
        val basePart = if (queryPart.isNotEmpty()) body.removeSuffix("?$queryPart") else body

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
        }.entries.joinToString("&") { "${it.key}=${Uri.encode(it.value)}" }
        return "vless://$uuid@${p.address}:${p.port}?$query#${Uri.encode(p.remark)}"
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
        }.entries.joinToString("&") { "${it.key}=${Uri.encode(it.value)}" }
        return "trojan://$password@${p.address}:${p.port}?$query#${Uri.encode(p.remark)}"
    }

    private fun toVmess(p: Profile): String {
        val payload = json.encodeToString(
            kotlinx.serialization.json.JsonObject(
                mapOf(
                    "v" to kotlinx.serialization.json.JsonPrimitive("2"),
                    "ps" to kotlinx.serialization.json.JsonPrimitive(p.remark),
                    "add" to kotlinx.serialization.json.JsonPrimitive(p.address),
                    "port" to kotlinx.serialization.json.JsonPrimitive(p.port.toString()),
                    "id" to kotlinx.serialization.json.JsonPrimitive(p.uuid ?: ""),
                    "aid" to kotlinx.serialization.json.JsonPrimitive(p.alterId.toString()),
                    "scy" to kotlinx.serialization.json.JsonPrimitive(p.encryption ?: "auto"),
                    "net" to kotlinx.serialization.json.JsonPrimitive(p.network),
                    "type" to kotlinx.serialization.json.JsonPrimitive("none"),
                    "host" to kotlinx.serialization.json.JsonPrimitive(p.host ?: ""),
                    "path" to kotlinx.serialization.json.JsonPrimitive(p.path ?: p.serviceName ?: ""),
                    "tls" to kotlinx.serialization.json.JsonPrimitive(p.security ?: ""),
                    "sni" to kotlinx.serialization.json.JsonPrimitive(p.sni ?: ""),
                    "fp" to kotlinx.serialization.json.JsonPrimitive(p.fingerprint ?: ""),
                    "alpn" to kotlinx.serialization.json.JsonPrimitive(p.alpn ?: ""),
                ),
            ),
        )
        return "vmess://" + base64Encode(payload.toByteArray(Charsets.UTF_8))
    }

    private fun toShadowsocks(p: Profile): String {
        val method = p.method ?: throw IllegalArgumentException("missing method")
        val password = p.password ?: throw IllegalArgumentException("missing password")
        val userInfo = base64Encode("$method:$password".toByteArray(Charsets.UTF_8))
        return "ss://$userInfo@${p.address}:${p.port}#${Uri.encode(p.remark)}"
    }

    private fun parseUri(link: String): Uri? = try {
        Uri.parse(link)
    } catch (_: Exception) {
        null
    }

    private fun Uri.queryParams(): Map<String, String> =
        parseQuery(query ?: "")

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&')
            .filter { it.contains('=') }
            .associate {
                val i = it.indexOf('=')
                val key = Uri.decode(it.substring(0, i))
                val value = Uri.decode(it.substring(i + 1))
                key to value
            }

    fun base64Decode(data: String): ByteArray {
        val normalized = data.trim().replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return Base64.decode(padded, Base64.DEFAULT)
    }

    fun base64Encode(data: ByteArray): String =
        Base64.encodeToString(data, Base64.NO_WRAP or Base64.NO_PADDING)
}
