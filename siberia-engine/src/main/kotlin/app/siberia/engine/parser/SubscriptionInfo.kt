package app.siberia.engine.parser

data class SubscriptionUserInfo(
    val uploadBytes: Long = 0,
    val downloadBytes: Long = 0,
    val totalBytes: Long = 0,
    val expireTimestampSeconds: Long? = null,
) {
    val usedBytes: Long get() = uploadBytes + downloadBytes

    val totalKnown: Boolean get() = totalBytes > 0

    val usedRatio: Double
        get() = if (totalKnown) usedBytes.toDouble() / totalBytes else 0.0

    val expired: Boolean
        get() = expireTimestampSeconds?.let { it * 1000 <= System.currentTimeMillis() } == true
}

object SubscriptionInfoParser {

    fun parse(headerValue: String?): SubscriptionUserInfo? {
        if (headerValue.isNullOrBlank()) return null
        var upload = 0L
        var download = 0L
        var total = 0L
        var expire: Long? = null
        for (part in headerValue.split(";")) {
            val idx = part.indexOf('=')
            if (idx < 0) continue
            val key = part.substring(0, idx).trim().lowercase()
            val value = part.substring(idx + 1).trim().toLongOrNull() ?: continue
            when (key) {
                "upload" -> upload = value
                "download" -> download = value
                "total" -> total = value
                "expire" -> if (value > 0) expire = value
            }
        }
        if (upload == 0L && download == 0L && total == 0L && expire == null) return null
        return SubscriptionUserInfo(
            uploadBytes = upload,
            downloadBytes = download,
            totalBytes = total,
            expireTimestampSeconds = expire,
        )
    }
}
