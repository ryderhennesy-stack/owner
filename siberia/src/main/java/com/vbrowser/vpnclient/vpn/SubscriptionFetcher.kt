package com.vbrowser.vpnclient.vpn

import java.net.HttpURLConnection
import java.net.URL

/** Информация о подписке из HTTP-заголовка Subscription-Userinfo (как в v2rayNG). */
data class SubUserInfo(
    val upload: Long = 0L,
    val download: Long = 0L,
    val total: Long = 0L,
    val expire: Long = 0L
)

data class FetchResult(
    val profiles: List<XrayProfile>,
    val userInfo: SubUserInfo?
)

object SubscriptionFetcher {

    fun fetch(url: String): List<XrayProfile> = fetchWithInfo(url).profiles

    fun fetchWithInfo(url: String): FetchResult {
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val userInfo = parseUserInfo(connection)
            val body = connection.inputStream.use { stream ->
                stream.readBytes().toString(Charsets.UTF_8)
            }
            val content = if (body.contains("://")) {
                body
            } else {
                try {
                    String(ShareLinkParser.decodeBase64(body), Charsets.UTF_8)
                } catch (_: IllegalArgumentException) {
                    body
                }
            }
            FetchResult(ShareLinkParser.parse(content), userInfo)
        } catch (_: Exception) {
            FetchResult(emptyList(), null)
        }
    }

    private fun parseUserInfo(connection: HttpURLConnection): SubUserInfo? {
        val header = runCatching {
            connection.headerFields
                ?.filterKeys { it != null && it.equals("Subscription-Userinfo", ignoreCase = true) }
                ?.values
                ?.firstOrNull()
                ?.firstOrNull()
        }.getOrNull() ?: return null
        val values = HashMap<String, Long>()
        header.split(";").forEach { part ->
            val kv = part.split("=", limit = 2)
            if (kv.size == 2) {
                values[kv[0].trim().lowercase()] = kv[1].trim().toLongOrNull() ?: 0L
            }
        }
        if (values.isEmpty()) return null
        val info = SubUserInfo(
            upload = values["upload"] ?: 0L,
            download = values["download"] ?: 0L,
            total = values["total"] ?: 0L,
            expire = values["expire"] ?: 0L
        )
        return if (info.total > 0 || info.expire > 0) info else null
    }

    private const val CONNECT_TIMEOUT_MS = 10000
    private const val READ_TIMEOUT_MS = 15000
    private const val USER_AGENT = "VBrowser/1.1 (Android)"
}
