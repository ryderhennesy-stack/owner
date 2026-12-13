package com.xrayvpn.handler

object SubscriptionParser {
    private val schemes = listOf("vless://", "vmess://", "trojan://", "ss://")

    fun isSupportedLink(link: String): Boolean =
        schemes.any { link.startsWith(it) }

    fun parse(body: String): List<String> {
        val cleaned = body.replace("\uFEFF", "").trim()
        if (cleaned.isEmpty()) return emptyList()
        if (schemes.any { cleaned.contains(it) }) {
            return extractLinks(cleaned)
        }
        for (candidate in decodeAttempts(cleaned)) {
            val links = extractLinks(candidate)
            if (links.isNotEmpty()) return links
        }
        return emptyList()
    }

    private fun extractLinks(text: String): List<String> =
        text.split(Regex("[\\n\\r]+"))
            .map { it.trim() }
            .filter { isSupportedLink(it) }

    private fun decodeAttempts(body: String): List<String> {
        val compact = body.replace(Regex("\\s"), "")
        val variants = listOf(
            compact,
            compact.replace('-', '+').replace('_', '/'),
        )
        val attempts = mutableListOf<String>()
        for (variant in variants) {
            val padded = variant + "=".repeat((4 - variant.length % 4) % 4)
            for (candidate in listOf(padded, variant)) {
                try {
                    attempts.add(
                        String(java.util.Base64.getDecoder().decode(candidate), Charsets.UTF_8),
                    )
                } catch (_: Exception) {
                }
            }
        }
        return attempts
    }
}
