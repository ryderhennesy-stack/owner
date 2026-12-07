package app.siberia.engine.parser

import java.util.Base64

object SubscriptionCodec {

    fun decode(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return emptyList()
        if (trimmed.contains("://")) return trimmed.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val decoded = tryBase64(trimmed) ?: return emptyList()
        return decoded.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }

    private fun tryBase64(text: String): String? {
        val normalized = text.replace("\n", "").replace("\r", "").replace(" ", "")
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        for (variant in listOf(padded, normalized)) {
            for (decoder in listOf(Base64.getDecoder(), Base64.getUrlDecoder())) {
                try {
                    return String(decoder.decode(variant), Charsets.UTF_8)
                } catch (_: IllegalArgumentException) {
                }
            }
        }
        return null
    }
}
