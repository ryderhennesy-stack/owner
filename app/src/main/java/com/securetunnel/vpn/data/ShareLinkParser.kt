package com.securetunnel.vpn.data

import android.net.Uri
import android.util.Base64
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object ShareLinkParser {

    fun parseLink(link: String): ServerProfile? {
        val trimmed = link.trim()
        if (trimmed.isEmpty()) return null
        return when (ConfigType.from(trimmed.substringBefore("://"))) {
            ConfigType.VLESS -> parseVless(trimmed)
            ConfigType.VMESS -> parseVmess(trimmed)
            ConfigType.TROJAN -> parseTrojan(trimmed)
            ConfigType.SHADOWSOCKS -> parseShadowsocks(trimmed)
            null -> null
        }
    }

    fun parseMany(text: String): List<ServerProfile> {
        val input = text.trim()
        val result = mutableListOf<ServerProfile>()
        if (input.contains("://") && input.lines().size == 1 && !input.startsWith("http")) {
            parseLink(input)?.let { result.add(it); return result }
        }
        val decoded = if (!input.contains("://")) {
            runCatching {
                String(Base64.decode(input, Base64.DEFAULT), StandardCharsets.UTF_8)
            }.getOrDefault(input)
        } else input
        for (line in decoded.lines()) {
            if (line.isBlank()) continue
            parseLink(line)?.let { result.add(it) }
        }
        return result.distinctBy { listOf(it.type, it.address, it.port, it.secret) }
    }

    private fun parseVless(link: String): ServerProfile? = runCatching {
        val uri = Uri.parse(link)
        val userInfo = uri.userInfo ?: return null
        val q = { k: String -> runCatching { uri.getQueryParameter(k) }.getOrNull().orEmpty() }
        ServerProfile(
            type = ConfigType.VLESS.scheme,
            name = URLDecoder.decode(uri.fragment.orEmpty(), "UTF-8"),
            address = uri.host.orEmpty(),
            port = uri.port,
            uuid = userInfo,
            flow = q("flow"),
            encryption = "none",
            network = q("type").ifEmpty { "tcp" },
            security = q("security").ifEmpty { "none" },
            sni = q("sni"),
            fingerprint = q("fp"),
            alpn = q("alpn"),
            publicKey = q("pbk"),
            shortId = q("sid"),
            spiderX = q("spx"),
            path = q("path"),
            host = q("host"),
            grpcService = q("serviceName"),
            grpcMode = q("mode") == "multi",
            headerType = q("headerType")
        )
    }.getOrNull()?.takeIf { it.address.isNotBlank() && it.port > 0 && it.uuid.isNotBlank() }

    private fun parseTrojan(link: String): ServerProfile? = runCatching {
        val uri = Uri.parse(link)
        val q = { k: String -> runCatching { uri.getQueryParameter(k) }.getOrNull().orEmpty() }
        ServerProfile(
            type = ConfigType.TROJAN.scheme,
            name = URLDecoder.decode(uri.fragment.orEmpty(), "UTF-8"),
            address = uri.host.orEmpty(),
            port = uri.port,
            password = uri.userInfo.orEmpty(),
            network = q("type").ifEmpty { "tcp" },
            security = q("security").ifEmpty { "tls" },
            sni = q("sni"),
            fingerprint = q("fp"),
            alpn = q("alpn"),
            publicKey = q("pbk"),
            shortId = q("sid"),
            path = q("path"),
            host = q("host"),
            grpcService = q("serviceName"),
            grpcMode = q("mode") == "multi",
            headerType = q("headerType")
        )
    }.getOrNull()?.takeIf { it.address.isNotBlank() && it.port > 0 && it.password.isNotBlank() }

    private fun parseVmess(link: String): ServerProfile? = runCatching {
        val body = link.removePrefix("vmess://")
        val json = String(Base64.decode(body, Base64.DEFAULT), StandardCharsets.UTF_8)
        val obj = com.google.gson.JsonParser.parseString(json).asJsonObject
        fun s(k: String): String = obj.get(k)?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        fun i(k: String): Int = obj.get(k)?.takeIf { !it.isJsonNull }?.asInt ?: 0
        ServerProfile(
            type = ConfigType.VMESS.scheme,
            name = s("ps"),
            address = s("add"),
            port = i("port"),
            uuid = s("id"),
            encryption = s("scy").ifEmpty { "auto" },
            network = s("net").ifEmpty { "tcp" },
            security = s("tls").ifEmpty { "none" }.let { if (it == "tls") "tls" else "none" },
            sni = s("sni"),
            fingerprint = s("fp"),
            alpn = s("alpn"),
            path = s("path"),
            host = s("host"),
            headerType = s("type")
        )
    }.getOrNull()?.takeIf { it.address.isNotBlank() && it.port > 0 && it.uuid.isNotBlank() }

    private fun parseShadowsocks(link: String): ServerProfile? {
        return runCatching {
            val uri = Uri.parse(link)
            val body = link.removePrefix("ss://").substringBefore("#")
            val userInfo: String
            val hostPort: String
            val ui = uri.userInfo.orEmpty()
            if (ui.contains("@")) {
                userInfo = ui.substringBefore("@")
                hostPort = ui.substringAfter("@") + ":" + uri.port
            } else if (body.contains("@")) {
                val decoded = String(Base64.decode(body.substringBefore("@"), Base64.NO_WRAP), StandardCharsets.UTF_8)
                userInfo = decoded
                hostPort = body.substringAfter("@")
            } else {
                val decoded = String(Base64.decode(body, Base64.DEFAULT), StandardCharsets.UTF_8)
                userInfo = decoded.substringBefore("@")
                hostPort = decoded.substringAfter("@")
            }
            val method = userInfo.substringBefore(":")
            val password = userInfo.substringAfter(":")
            val host = hostPort.substringBeforeLast(":")
            val port = hostPort.substringAfterLast(":").toInt()
            val name = URLDecoder.decode(uri.fragment.orEmpty(), "UTF-8")
            ServerProfile(
                type = ConfigType.SHADOWSOCKS.scheme,
                name = name,
                address = host,
                port = port,
                method = method,
                password = password
            )
        }.getOrNull()?.takeIf { it.address.isNotBlank() && it.port > 0 && it.password.isNotBlank() && it.method.isNotBlank() }
    }

    fun toShareLink(p: ServerProfile): String = runCatching {
        val q = StringBuilder()
        fun add(k: String, v: String) {
            if (v.isNotEmpty()) q.append(if (q.isEmpty()) "?" else "&").append(k).append("=").append(Uri.encode(v))
        }
        val frag = Uri.encode(p.name)
        return when (p.configType) {
            ConfigType.VLESS -> {
                add("type", p.network); add("security", p.security); add("encryption", "none")
                add("flow", p.flow); add("sni", p.sni); add("fp", p.fingerprint); add("alpn", p.alpn)
                add("pbk", p.publicKey); add("sid", p.shortId); add("path", p.path); add("host", p.host)
                add("serviceName", p.grpcService)
                "vless://${p.uuid}@${p.address}:${p.port}$q#$frag"
            }
            ConfigType.TROJAN -> {
                add("type", p.network); add("security", p.security)
                add("sni", p.sni); add("fp", p.fingerprint); add("alpn", p.alpn)
                add("pbk", p.publicKey); add("sid", p.shortId); add("path", p.path); add("host", p.host)
                "trojan://${Uri.encode(p.password)}@${p.address}:${p.port}$q#$frag"
            }
            ConfigType.SHADOWSOCKS -> {
                val userinfo = Base64.encodeToString("${p.method}:${p.password}".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
                "ss://$userinfo@${p.address}:${p.port}#$frag"
            }
            ConfigType.VMESS -> {
                val obj = linkedMapOf(
                    "v" to "2", "ps" to p.name, "add" to p.address, "port" to p.port.toString(),
                    "id" to p.uuid, "aid" to "0", "scy" to p.encryption, "net" to p.network,
                    "type" to p.headerType, "host" to p.host, "path" to p.path,
                    "tls" to p.security, "sni" to p.sni, "alpn" to p.alpn, "fp" to p.fingerprint
                )
                val json = com.google.gson.Gson().toJson(obj)
                "vmess://" + Base64.encodeToString(json.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
            }
        }
    }.getOrDefault("")
}
