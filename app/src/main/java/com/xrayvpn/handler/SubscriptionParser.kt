package com.xrayvpn.handler

object SubscriptionParser {
    private val schemes = listOf("vless://", "vmess://", "trojan://", "ss://")

    fun isSupportedLink(link: String): Boolean =
        schemes.any { link.startsWith(it) }

    fun parse(body: String): List<String> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (schemes.any { trimmed.contains(it) }) {
            return trimmed.lines()
                .map { it.trim() }
                .filter { isSupportedLink(it) }
        }
        return try {
            val compact = trimmed.replace("\n", "").replace("\r", "").replace(" ", "")
            val decoded = String(ShareLink.base64Decode(compact), Charsets.UTF_8)
            decoded.lines()
                .map { it.trim() }
                .filter { isSupportedLink(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
