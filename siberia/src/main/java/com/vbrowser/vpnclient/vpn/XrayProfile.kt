package com.vbrowser.vpnclient.vpn

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Настройки ядра Xray, применяемые при генерации конфига.
 * Значения по умолчанию повторяют историческое поведение приложения.
 */
data class CoreOptions(
    val logLevel: String = "warning",
    val sniffingEnabled: Boolean = true,
    val routeOnly: Boolean = false,
    val fakeDns: Boolean = false,
    val queryStrategy: String = "",
    val remoteDns: String = "",
    val directDns: String = "",
    val useLocalDns: Boolean = false,
    val bypassLan: Boolean = false,
    val domainStrategy: String = "",
    val socksUdp: Boolean = true,
    val allowLan: Boolean = false,
    val proxyUser: String = "",
    val proxyPassword: String = "",
    val muxEnabled: Boolean = false,
    val muxConcurrency: Int = 8,
    val fragmentEnabled: Boolean = false,
    val fragmentPackets: String = "10-20",
    val fragmentLength: String = "100-200",
    val fragmentInterval: String = "10-20",
    val adBlock: Boolean = false,
    val redirectTcpPort: Int = 0,
    val redirectDnsPort: Int = 0,
    val redirectDnsAddress: String = "",
    /** Путь к файлу access-лога ядра (для счётчика рекламы); пустая строка = stdout. */
    val accessLogPath: String = ""
)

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
    val allowInsecure: Boolean = false,
    val wireguardIni: String = ""
)

object ShareLinkParser {

    fun parse(input: String): List<XrayProfile> =
        input.split('\n')
            .map { it.trim().replace("\r", "") }
            .filter { it.isNotEmpty() }
            .mapNotNull(::parseLink)

    fun parseAuto(input: String): List<XrayProfile> {
        if (input.replace("\r", "").contains("[Interface]", ignoreCase = true)) {
            val wg = parseWireguardIni(input)
            if (wg != null) return listOf(wg)
        }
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
        link.startsWith("socks5://", ignoreCase = true) -> parseSocks5(link)
        link.startsWith("wg://", ignoreCase = true) -> parseWireguardLink(link)
        else -> null
    }

    /** WireGuard: ini-текст с секциями [Interface]/[Peer]. */
    fun parseWireguardIni(text: String): XrayProfile? {
        val clean = text.replace("\r", "")
        if (!clean.contains("[Interface]", ignoreCase = true)) return null
        var privateKey = ""
        var publicKey = ""
        var presharedKey = ""
        var endpoint = ""
        var dns = ""
        var keepalive = ""
        var section = ""
        clean.lines().forEach { raw ->
            val line = raw.trim()
            when {
                line.equals("[Interface]", true) -> section = "interface"
                line.equals("[Peer]", true) -> section = "peer"
                line.startsWith("[") -> section = ""
                line.contains('=') -> {
                    val key = line.substringBefore('=').trim().lowercase()
                    val value = line.substringAfter('=').trim()
                    when (key) {
                        "privatekey" -> privateKey = value
                        "publickey" -> publicKey = value
                        "presharedkey" -> presharedKey = value
                        "endpoint" -> endpoint = value
                        "dns" -> dns = value
                        "persistentkeepalive" -> keepalive = value
                    }
                }
            }
        }
        if (privateKey.isEmpty()) return null
        val hostPart = endpoint.substringBeforeLast(':')
        val host = hostPart.removeSurrounding("[", "]").trim()
        val port = endpoint.substringAfterLast(':', "").trim().toIntOrNull() ?: 51820
        if (host.isEmpty() || port !in 1..65535) return null
        return XrayProfile(
            name = "WireGuard $host",
            protocol = PROTOCOL_WIREGUARD,
            address = host,
            port = port,
            id = privateKey,
            publicKey = publicKey,
            sni = presharedKey,
            method = dns,
            flow = keepalive,
            wireguardIni = clean
        )
    }

    /** wg://<base64 ini>#имя — формат v2rayN. */
    private fun parseWireguardLink(link: String): XrayProfile? = runCatching {
        val body = link.substringAfter("://", "").substringBefore('#')
        if (body.isBlank()) return null
        val name = urlDecode(link.substringAfterLast('#', ""))
        val profile = parseWireguardIni(decodeString(decodeBase64(body))) ?: return null
        if (name.isNotEmpty()) profile.copy(name = name) else profile
    }.getOrNull()

    /** socks5://[user:pass@]host:port#имя — для встроенного ядра. */
    private fun parseSocks5(link: String): XrayProfile? {
        val body = link.substringAfter("://", "").substringBefore('#')
        val name = urlDecode(link.substringAfterLast('#', ""))
        var user = ""
        var password = ""
        var hostPort = body
        val at = body.lastIndexOf('@')
        if (at >= 0) {
            val credentials = urlDecode(body.substring(0, at))
            user = credentials.substringBefore(':')
            password = credentials.substringAfter(':', "")
            hostPort = body.substring(at + 1)
        }
        val host = hostPort.substringBeforeLast(':').trim()
        val port = hostPort.substringAfterLast(':', "").trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port !in 1..65535) return null
        return XrayProfile(
            name = name.ifEmpty { host },
            protocol = PROTOCOL_SOCKS5,
            address = host,
            port = port,
            id = user,
            method = password
        )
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

    fun buildConfig(profile: XrayProfile, socksPort: Int, httpPort: Int, tunMtu: Int): String =
        buildConfig(profile, socksPort, httpPort, tunMtu, CoreOptions())

    fun buildConfig(
        profile: XrayProfile,
        socksPort: Int,
        httpPort: Int,
        tunMtu: Int,
        options: CoreOptions
    ): String {
        val root = JSONObject()
        val log = JSONObject().put("loglevel", options.logLevel)
        if (options.adBlock) {
            // Access-лог в файл: приложение парсит строки "accepted ... [block]" и считает рекламу.
            // Пустая строка означает stdout (старое поведение).
            log.put("access", options.accessLogPath)
        }
        root.put("log", log)

        val destOverride = JSONArray().put("http").put("tls")
        if (options.fakeDns) destOverride.put("fakedns")
        val sniffing = JSONObject()
            .put("enabled", options.sniffingEnabled)
            .put("destOverride", destOverride)
            .put("routeOnly", options.routeOnly)

        val inbounds = JSONArray()
        val socksAuth = if (options.proxyUser.isNotEmpty()) "password" else "noauth"
        val socksSettings = JSONObject()
            .put("auth", socksAuth)
            .put("udp", options.socksUdp)
            .put("userLevel", 0)
        if (options.proxyUser.isNotEmpty()) {
            socksSettings.put(
                "accounts",
                JSONArray().put(
                    JSONObject().put("user", options.proxyUser).put("pass", options.proxyPassword)
                )
            )
        }
        inbounds.put(
            JSONObject()
                .put("tag", "socks-in")
                .put("listen", if (options.allowLan) "0.0.0.0" else "127.0.0.1")
                .put("port", socksPort)
                .put("protocol", "socks")
                .put("settings", socksSettings)
                .put("sniffing", sniffing)
        )
        if (httpPort > 0) {
            inbounds.put(
                JSONObject()
                    .put("tag", "http-in")
                    .put("listen", if (options.allowLan) "0.0.0.0" else "127.0.0.1")
                    .put("port", httpPort)
                    .put("protocol", "http")
                    .put("settings", JSONObject().put("auth", "noauth").put("udp", false))
                    .put("sniffing", sniffing)
            )
        }
        if (options.redirectTcpPort > 0) {
            inbounds.put(
                JSONObject()
                    .put("tag", "redirect-in")
                    .put("listen", "127.0.0.1")
                    .put("port", options.redirectTcpPort)
                    .put("protocol", "dokodemo-door")
                    .put(
                        "settings",
                        JSONObject().put("network", "tcp").put("followRedirect", true)
                    )
                    .put("sniffing", sniffing)
            )
        }
        if (options.redirectDnsPort > 0) {
            val dnsTarget = options.redirectDnsAddress.ifEmpty { "1.1.1.1" }
            inbounds.put(
                JSONObject()
                    .put("tag", "dns-in")
                    .put("listen", "127.0.0.1")
                    .put("port", options.redirectDnsPort)
                    .put("protocol", "dokodemo-door")
                    .put(
                        "settings",
                        JSONObject().put("network", "udp").put("address", dnsTarget).put("port", 53)
                    )
            )
        }
        if (tunMtu > 0) {
            inbounds.put(
                JSONObject()
                    .put("tag", "tun")
                    .put("protocol", "tun")
                    .put(
                        "settings",
                        JSONObject().put("name", "xray0").put("MTU", tunMtu).put("userLevel", 0)
                    )
                    .put("sniffing", sniffing)
            )
        }
        root.put("inbounds", inbounds)

        if (options.remoteDns.isNotEmpty() || options.directDns.isNotEmpty() ||
            options.useLocalDns || options.fakeDns || options.queryStrategy.isNotEmpty()
        ) {
            val dns = JSONObject()
            val servers = JSONArray()
            if (options.fakeDns) servers.put("fakedns")
            if (options.useLocalDns) servers.put("localhost")
            if (options.remoteDns.isNotEmpty()) servers.put(options.remoteDns)
            if (options.directDns.isNotEmpty()) servers.put(options.directDns)
            dns.put("servers", servers)
            if (options.queryStrategy.isNotEmpty()) dns.put("queryStrategy", options.queryStrategy)
            root.put("dns", dns)
        }
        if (options.fakeDns) {
            root.put(
                "fakedns",
                JSONArray().put(
                    JSONObject().put("ipRange", "198.18.0.0/15").put("poolSize", 10000)
                )
            )
        }
        val routingRules = JSONArray()
        if (options.adBlock) {
            val blocked = JSONArray()
            AdBlockList.rules().forEach { blocked.put(it) }
            routingRules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domains", blocked)
                    .put("outboundTag", "block")
            )
        }
        if (options.bypassLan || options.adBlock || options.domainStrategy.isNotEmpty()) {
            val routing = JSONObject()
            if (options.domainStrategy.isNotEmpty()) {
                routing.put("domainStrategy", options.domainStrategy)
            }
            if (options.bypassLan) {
                routingRules.put(
                    JSONObject()
                        .put("type", "field")
                        .put("ip", JSONArray(PRIVATE_IP_RANGES.map { it }))
                        .put("outboundTag", "direct")
                )
            }
            if (routingRules.length() > 0) {
                routing.put("rules", routingRules)
            }
            root.put("routing", routing)
        }

        val outbounds = JSONArray()
        val proxyOutbound = JSONObject(buildOutbound(profile))
        if (options.muxEnabled) {
            val settings = proxyOutbound.optJSONObject("settings")
                ?: JSONObject().also { proxyOutbound.put("settings", it) }
            settings.put(
                "mux",
                JSONObject().put("enabled", true).put("concurrency", options.muxConcurrency)
            )
        }
        if (options.fragmentEnabled) {
            outbounds.put(
                JSONObject()
                    .put("tag", "fragment-out")
                    .put("protocol", "freedom")
                    .put(
                        "settings",
                        JSONObject().put(
                            "fragment",
                            JSONObject()
                                .put("packets", options.fragmentPackets)
                                .put("length", options.fragmentLength)
                                .put("interval", options.fragmentInterval)
                        )
                    )
            )
            val stream = proxyOutbound.optJSONObject("streamSettings")
                ?: JSONObject().also { proxyOutbound.put("streamSettings", it) }
            val sockopt = stream.optJSONObject("sockopt")
                ?: JSONObject().also { stream.put("sockopt", it) }
            sockopt.put("dialerProxy", "fragment-out")
        }
        outbounds.put(proxyOutbound)
        outbounds.put(JSONObject().put("protocol", "freedom").put("tag", "direct"))
        if (options.adBlock) {
            outbounds.put(JSONObject().put("protocol", "blackhole").put("tag", "block"))
        }
        root.put("outbounds", outbounds)
        return root.toString()
    }

    /**
     * Конфиг режима «только DNS»: TUN-инбаунд перехватывает DNS-запросы (порт 53)
     * и пересылает их выбранному публичному резолверу, весь остальной трафик
     * уходит напрямую (freedom). Работает без подписки на сервер.
     */
    fun buildDnsOnlyConfig(dnsServers: List<String>, tunMtu: Int): String {
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", "warning"))
        val sniffing = JSONObject()
            .put("enabled", true)
            .put("destOverride", JSONArray().put("http").put("tls"))
            .put("routeOnly", false)
        val inbounds = JSONArray()
        if (tunMtu > 0) {
            inbounds.put(
                JSONObject()
                    .put("tag", "tun")
                    .put("protocol", "tun")
                    .put(
                        "settings",
                        JSONObject().put("name", "xray0").put("MTU", tunMtu).put("userLevel", 0)
                    )
                    .put("sniffing", sniffing)
            )
        }
        root.put("inbounds", inbounds)

        val routing = JSONObject()
        routing.put(
            "rules",
            JSONArray().put(
                JSONObject()
                    .put("type", "field")
                    .put("port", "53")
                    .put("network", "udp,tcp")
                    .put("outboundTag", "dns-out")
            )
        )
        root.put("routing", routing)

        val outbounds = JSONArray()
        // Первый outbound — default: весь не-DNS трафик идёт напрямую.
        outbounds.put(JSONObject().put("protocol", "freedom").put("tag", "direct"))
        val resolver = dnsServers.firstOrNull().orEmpty().ifEmpty { "1.1.1.1" }
        outbounds.put(
            JSONObject()
                .put("tag", "dns-out")
                .put("protocol", "dns")
                .put(
                    "settings",
                    JSONObject().put("address", resolver).put("port", 53).put("nonIPQuery", "drop")
                )
        )
        root.put("outbounds", outbounds)
        return root.toString()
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

    const val PROTOCOL_WIREGUARD = "wireguard"
    const val PROTOCOL_VLESS = "vless"
    const val PROTOCOL_VMESS = "vmess"
    const val PROTOCOL_TROJAN = "trojan"
    const val PROTOCOL_SHADOWSOCKS = "shadowsocks"
    const val PROTOCOL_SOCKS5 = "socks5"
    const val SECURITY_NONE = "none"
    const val SECURITY_TLS = "tls"
    const val SECURITY_REALITY = "reality"

    /** Приватные диапазоны IP без использования geoip.dat (его нет в AndroidLibXrayLite). */
    val PRIVATE_IP_RANGES = arrayOf(
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "169.254.0.0/16",
        "127.0.0.0/8",
        "100.64.0.0/10",
        "224.0.0.0/4",
        "::1/128",
        "fe80::/10",
        "fc00::/7",
        "ff00::/8"
    )
}
